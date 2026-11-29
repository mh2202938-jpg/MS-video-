package com.example.update.delta

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.ByteArrayInputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.zip.ZipFile

data class InspectedApkInfo(
    val packageName: String,
    val versionCode: Int,
    val versionName: String,
    val fileSizeBytes: Long,
    val apkSha256: String,
    val signingCertSha256: String
)

/**
 * Dual-mode APK Binary & Security Inspector + Update Strategy Selector.
 *
 * - On Android devices: inspects installed APK (`publicSourceDir`) and downloaded/reconstructed APKs
 *   via `PackageManager` (`GET_SIGNING_CERTIFICATES` / legacy `GET_SIGNATURES`) + SHA-256.
 * - On JVM / offline PC / CI: parses `AndroidManifest.xml` (AXML) + v1 `META-INF` or v2/v3 APK
 *   Signing Block certificates directly without requiring `adb` or external SDK binaries.
 */
object ApkBinaryInspector {

    private const val APK_SIG_BLOCK_V2_ID = 0x7109871a
    private const val APK_SIG_BLOCK_V3_ID = 0xf05368c0.toInt()
    private val APK_SIG_MAGIC = "APK Sig Block 42".toByteArray(Charsets.US_ASCII)

    fun getInstalledApkFile(context: Context): File? {
        val path = context.applicationInfo?.publicSourceDir
            ?: context.applicationInfo?.sourceDir
            ?: return null
        val file = File(path)
        return file.takeIf { it.exists() && it.isFile && it.length() > 0L }
    }

    fun getInstalledSigningCertSha256(context: Context): String? {
        return runCatching {
            val pm = context.packageManager
            val pkg = context.packageName
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
            }
            extractFirstCertSha256FromPackageInfo(pkgInfo)
        }.getOrNull()
    }

    fun getArchiveSigningCertSha256(context: Context, apkFile: File): String? {
        val fromPm = runCatching {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
            }
            pkgInfo?.let { extractFirstCertSha256FromPackageInfo(it) }
        }.getOrNull()

        return fromPm ?: extractSigningCertSha256FromApkFile(apkFile)
    }

    private fun extractFirstCertSha256FromPackageInfo(pkgInfo: PackageInfo): String? {
        val rawBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo
            val sigs = if (signingInfo != null) {
                if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners
                else signingInfo.signingCertificateHistory
            } else {
                null
            }
            sigs?.firstOrNull()?.toByteArray()
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.signatures?.firstOrNull()?.toByteArray()
        }
        return rawBytes?.takeIf { it.isNotEmpty() }?.let { BsDiffEngine.sha256Hex(it) }
    }

    /**
     * Pure-JVM offline APK inspection for Patch Generator & Robolectric tests.
     */
    fun inspectApkFileJvm(apkFile: File): Result<InspectedApkInfo> {
        return runCatching {
            require(apkFile.exists() && apkFile.isFile && apkFile.length() > 100L) {
                "Invalid APK file: ${apkFile.absolutePath}"
            }
            val apkSha = BsDiffEngine.sha256File(apkFile)
            val certSha = extractSigningCertSha256FromApkFile(apkFile).orEmpty()

            ZipFile(apkFile).use { zip ->
                val manifestEntry = zip.getEntry("AndroidManifest.xml")
                    ?: throw IllegalStateException("APK is missing AndroidManifest.xml")
                val manifestBytes = zip.getInputStream(manifestEntry).use { it.readBytes() }
                val parsed = parseManifestInfo(manifestBytes)
                    ?: throw IllegalStateException("Could not parse package metadata from AndroidManifest.xml")

                InspectedApkInfo(
                    packageName = parsed.packageName,
                    versionCode = parsed.versionCode,
                    versionName = parsed.versionName,
                    fileSizeBytes = apkFile.length(),
                    apkSha256 = apkSha,
                    signingCertSha256 = certSha
                )
            }
        }
    }

    fun extractSigningCertSha256FromApkFile(apkFile: File): String? {
        // 1) Try APK Signing Block v2 / v3
        extractV2OrV3CertSha256(apkFile)?.let { return it }

        // 2) Fallback to JAR v1 META-INF/*.RSA|DSA|EC certificate block
        return runCatching {
            ZipFile(apkFile).use { zip ->
                val entries = zip.entries()
                val certFactory = CertificateFactory.getInstance("X.509")
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val name = entry.name.uppercase(Locale.US)
                    if (name.startsWith("META-INF/") &&
                        (name.endsWith(".RSA") || name.endsWith(".DSA") || name.endsWith(".EC"))
                    ) {
                        val certs = zip.getInputStream(entry).use { certFactory.generateCertificates(it) }
                        val first = certs.firstOrNull() as? X509Certificate
                        if (first != null) {
                            return@use BsDiffEngine.sha256Hex(first.encoded)
                        }
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun extractV2OrV3CertSha256(apkFile: File): String? {
        return runCatching {
            RandomAccessFile(apkFile, "r").use { raf ->
                val fileLen = raf.length()
                if (fileLen < 64L) return@runCatching null

                // Find End of Central Directory (0x06054b50) near tail
                val tailSize = minOf(fileLen, 65_557L).toInt()
                val tailOffset = fileLen - tailSize
                val tailBuf = ByteArray(tailSize)
                raf.seek(tailOffset)
                raf.readFully(tailBuf)

                var eocdLocal = -1
                for (i in tailSize - 22 downTo 0) {
                    if (tailBuf[i] == 0x50.toByte() &&
                        tailBuf[i + 1] == 0x4b.toByte() &&
                        tailBuf[i + 2] == 0x05.toByte() &&
                        tailBuf[i + 3] == 0x06.toByte()
                    ) {
                        val commentLen = (tailBuf[i + 20].toInt() and 0xFF) or ((tailBuf[i + 21].toInt() and 0xFF) shl 8)
                        if (i + 22 + commentLen == tailSize) {
                            eocdLocal = i
                            break
                        }
                    }
                }
                if (eocdLocal < 0) return@runCatching null
                val cdOffset = ByteBuffer.wrap(tailBuf, eocdLocal + 16, 4)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .int.toLong() and 0xFFFFFFFFL
                if (cdOffset < 32L || cdOffset > fileLen) return@runCatching null

                val footer = ByteArray(24)
                raf.seek(cdOffset - 24L)
                raf.readFully(footer)
                if (!footer.copyOfRange(8, 24).contentEquals(APK_SIG_MAGIC)) return@runCatching null

                val blockSizeExcludingLen = ByteBuffer.wrap(footer, 0, 8)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .long
                if (blockSizeExcludingLen < 24L || blockSizeExcludingLen > cdOffset) return@runCatching null
                val blockStart = cdOffset - blockSizeExcludingLen - 8L
                if (blockStart < 0L) return@runCatching null

                val blockBytes = ByteArray((blockSizeExcludingLen - 16L).toInt())
                raf.seek(blockStart + 8L)
                raf.readFully(blockBytes)
                val buf = ByteBuffer.wrap(blockBytes).order(ByteOrder.LITTLE_ENDIAN)

                while (buf.remaining() >= 12) {
                    val pairLen = buf.long
                    if (pairLen < 4L || pairLen > buf.remaining()) break
                    val id = buf.int
                    val valueLen = (pairLen - 4L).toInt()
                    val value = ByteArray(valueLen)
                    buf.get(value)
                    if (id == APK_SIG_BLOCK_V2_ID || id == APK_SIG_BLOCK_V3_ID) {
                        extractCertFromSigBlockValue(value)?.let { return@runCatching it }
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun extractCertFromSigBlockValue(value: ByteArray): String? {
        val buf = ByteBuffer.wrap(value).order(ByteOrder.LITTLE_ENDIAN)
        if (buf.remaining() < 4) return null
        val signersLen = buf.int
        if (signersLen <= 0 || signersLen > buf.remaining()) return null
        if (buf.remaining() < 4) return null
        val signerLen = buf.int
        if (signerLen <= 0 || signerLen > buf.remaining()) return null
        val signerBytes = ByteArray(signerLen)
        buf.get(signerBytes)
        val sBuf = ByteBuffer.wrap(signerBytes).order(ByteOrder.LITTLE_ENDIAN)
        if (sBuf.remaining() < 4) return null
        val signedDataLen = sBuf.int
        if (signedDataLen <= 0 || signedDataLen > sBuf.remaining()) return null
        val signedData = ByteArray(signedDataLen)
        sBuf.get(signedData)
        val dBuf = ByteBuffer.wrap(signedData).order(ByteOrder.LITTLE_ENDIAN)
        // Skip digests
        if (dBuf.remaining() < 4) return null
        val digestsLen = dBuf.int
        if (digestsLen < 0 || digestsLen > dBuf.remaining()) return null
        dBuf.position(dBuf.position() + digestsLen)
        // Read certificates
        if (dBuf.remaining() < 4) return null
        val certsLen = dBuf.int
        if (certsLen <= 4 || certsLen > dBuf.remaining()) return null
        val firstCertLen = dBuf.int
        if (firstCertLen <= 0 || firstCertLen > dBuf.remaining()) return null
        val certBytes = ByteArray(firstCertLen)
        dBuf.get(certBytes)
        return BsDiffEngine.sha256Hex(certBytes)
    }

    /**
     * Evaluates whether a compatible Delta Patch can be used, or whether Full APK Fallback must run.
     */
    fun selectUpdatePlan(
        installedPackage: String,
        installedVersionCode: Int,
        installedApkSha256: String?,
        manifest: SmartUpdateManifest
    ): UpdateSelectionPlan {
        if (manifest.publishStatus != UpdatePublishStatus.PUBLISHED) {
            return UpdateSelectionPlan(
                deliveryMethod = UpdateDeliveryMethod.FULL_APK_ONLY,
                downloadUrl = manifest.fullApkUrl,
                fallbackUrl = manifest.fullApkUrl,
                reason = "Update is currently ${manifest.publishStatus.displayLabel.lowercase(Locale.US)}."
            )
        }
        if (manifest.packageId != installedPackage) {
            return UpdateSelectionPlan(
                deliveryMethod = UpdateDeliveryMethod.FULL_APK_FALLBACK,
                downloadUrl = manifest.fullApkUrl,
                fallbackUrl = manifest.fullApkUrl,
                reason = "Manifest package ID mismatch."
            )
        }

        val matchingPatch = manifest.patches.firstOrNull { patch ->
            patch.fromVersionCode == installedVersionCode
        }
        if (matchingPatch == null) {
            return UpdateSelectionPlan(
                deliveryMethod = UpdateDeliveryMethod.FULL_APK_FALLBACK,
                downloadUrl = manifest.fullApkUrl,
                fallbackUrl = manifest.fullApkUrl,
                reason = "No delta patch for installed vCode $installedVersionCode; using Full APK Update."
            )
        }

        if (matchingPatch.baseApkSha256.isNotBlank() &&
            !installedApkSha256.isNullOrBlank() &&
            !matchingPatch.baseApkSha256.equals(installedApkSha256, ignoreCase = true)
        ) {
            return UpdateSelectionPlan(
                deliveryMethod = UpdateDeliveryMethod.FULL_APK_FALLBACK,
                downloadUrl = manifest.fullApkUrl,
                fallbackUrl = manifest.fullApkUrl,
                reason = "Installed APK checksum differs from archived base APK; using Full APK Update."
            )
        }

        if (matchingPatch.patchSizeBytes > 0L &&
            manifest.fullApkSizeBytes > 0L &&
            matchingPatch.patchSizeBytes >= manifest.fullApkSizeBytes
        ) {
            return UpdateSelectionPlan(
                deliveryMethod = UpdateDeliveryMethod.FULL_APK_FALLBACK,
                downloadUrl = manifest.fullApkUrl,
                fallbackUrl = manifest.fullApkUrl,
                reason = "Delta patch is not smaller than Full APK; automatically switching to Full APK Update."
            )
        }

        return UpdateSelectionPlan(
            deliveryMethod = UpdateDeliveryMethod.DELTA_PATCH,
            patchEntry = matchingPatch,
            downloadUrl = matchingPatch.patchUrl,
            fallbackUrl = manifest.fullApkUrl,
            reason = "Compatible Delta Patch available (vCode $installedVersionCode → ${manifest.targetVersionCode})."
        )
    }

    /**
     * Pure-Kotlin parser for binary AndroidManifest.xml (or UTF-8 XML in unit test fixtures).
     */
    private data class ManifestMeta(
        val packageName: String,
        val versionCode: Int,
        val versionName: String
    )

    private fun parseManifestInfo(bytes: ByteArray): ManifestMeta? {
        if (bytes.size < 8) return null
        // Support plain UTF-8 XML fixtures as well as real AXML binary
        val head = String(bytes, 0, minOf(bytes.size, 64), Charsets.UTF_8).trimStart()
        if (head.startsWith("<")) {
            val xml = String(bytes, Charsets.UTF_8)
            val pkg = Regex("""package\s*=\s*["']([^"']+)["']""").find(xml)?.groupValues?.getOrNull(1)
                ?: return null
            val vCode = Regex("""versionCode\s*=\s*["'](\d+)["']""").find(xml)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: 1
            val vName = Regex("""versionName\s*=\s*["']([^"']+)["']""").find(xml)?.groupValues?.getOrNull(1)
                ?: "1.0"
            return ManifestMeta(pkg, vCode, vName)
        }

        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val type = buf.short.toInt() and 0xFFFF
        if (type != 0x0003) return null // RES_XML_TYPE
        buf.short // headerSize
        buf.int // totalSize

        var strings: List<String> = emptyList()
        while (buf.remaining() >= 8) {
            val chunkStart = buf.position()
            val chunkType = buf.short.toInt() and 0xFFFF
            val chunkHeaderSize = buf.short.toInt() and 0xFFFF
            val chunkSize = buf.int
            if (chunkSize < 8 || chunkStart + chunkSize > bytes.size) break

            when (chunkType) {
                0x0001 -> { // RES_STRING_POOL_TYPE
                    strings = parseStringPool(bytes, chunkStart, chunkHeaderSize)
                }
                0x0102 -> { // RES_XML_START_ELEMENT_TYPE
                    buf.position(chunkStart + chunkHeaderSize)
                    if (buf.remaining() >= 20) {
                        buf.int // ns
                        val nameIdx = buf.int
                        val attrStart = buf.short.toInt() and 0xFFFF
                        val attrSize = buf.short.toInt() and 0xFFFF
                        val attrCount = buf.short.toInt() and 0xFFFF
                        buf.short // idIndex
                        buf.short // classIndex
                        buf.short // styleIndex

                        val elemName = strings.getOrNull(nameIdx).orEmpty()
                        if (elemName == "manifest" && attrSize >= 20) {
                            var pkgName: String? = null
                            var vCode = 0
                            var vName = ""
                            val attrsBase = chunkStart + chunkHeaderSize + attrStart
                            for (i in 0 until attrCount) {
                                val pos = attrsBase + i * attrSize
                                if (pos + 20 > bytes.size) break
                                val attrBuf = ByteBuffer.wrap(bytes, pos, 20).order(ByteOrder.LITTLE_ENDIAN)
                                attrBuf.int // ns
                                val attrNameIdx = attrBuf.int
                                val rawValIdx = attrBuf.int
                                attrBuf.short // valueSize
                                attrBuf.get() // res0
                                val valType = attrBuf.get().toInt() and 0xFF
                                val valData = attrBuf.int

                                val attrName = strings.getOrNull(attrNameIdx).orEmpty()
                                when (attrName) {
                                    "package" -> {
                                        pkgName = if (rawValIdx >= 0) strings.getOrNull(rawValIdx)
                                        else if (valType == 0x03) strings.getOrNull(valData)
                                        else null
                                    }
                                    "versionCode" -> {
                                        if (valType in 0x10..0x1F) vCode = valData
                                    }
                                    "versionName" -> {
                                        vName = (if (rawValIdx >= 0) strings.getOrNull(rawValIdx)
                                        else if (valType == 0x03) strings.getOrNull(valData)
                                        else null).orEmpty()
                                    }
                                }
                            }
                            if (!pkgName.isNullOrBlank()) {
                                return ManifestMeta(pkgName, vCode, vName.ifBlank { "$vCode.0" })
                            }
                        }
                    }
                }
            }
            buf.position(chunkStart + chunkSize)
        }
        return null
    }

    private fun parseStringPool(bytes: ByteArray, chunkStart: Int, headerSize: Int): List<String> {
        val buf = ByteBuffer.wrap(bytes, chunkStart, bytes.size - chunkStart).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(chunkStart + 8)
        val stringCount = buf.int
        buf.int // styleCount
        val flags = buf.int
        val stringsStart = buf.int
        buf.int // stylesStart
        val isUtf8 = (flags and (1 shl 8)) != 0

        val offsets = IntArray(stringCount)
        for (i in 0 until stringCount) {
            offsets[i] = buf.int
        }
        val poolBase = chunkStart + stringsStart
        return List(stringCount) { idx ->
            val off = poolBase + offsets[idx]
            if (off < 0 || off >= bytes.size) return@List ""
            if (isUtf8) {
                var p = off
                // skip utf16 char len
                if ((bytes[p].toInt() and 0x80) != 0) p += 2 else p += 1
                if (p >= bytes.size) return@List ""
                var byteLen = bytes[p].toInt() and 0x7F
                if ((bytes[p].toInt() and 0x80) != 0 && p + 1 < bytes.size) {
                    byteLen = ((bytes[p].toInt() and 0x7F) shl 8) or (bytes[p + 1].toInt() and 0xFF)
                    p += 2
                } else {
                    p += 1
                }
                val end = minOf(p + byteLen, bytes.size)
                String(bytes, p, end - p, Charsets.UTF_8)
            } else {
                if (off + 2 > bytes.size) return@List ""
                var charLen = (bytes[off].toInt() and 0xFF) or ((bytes[off + 1].toInt() and 0xFF) shl 8)
                var p = off + 2
                if ((charLen and 0x8000) != 0 && p + 2 <= bytes.size) {
                    val low = (bytes[p].toInt() and 0xFF) or ((bytes[p + 1].toInt() and 0xFF) shl 8)
                    charLen = ((charLen and 0x7FFF) shl 16) or low
                    p += 2
                }
                val byteLen = minOf(charLen * 2, bytes.size - p)
                String(bytes, p, byteLen, Charsets.UTF_16LE)
            }
        }
    }
}
