package com.example.update.delta

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

data class DeltaPatchHeader(
    val packageId: String,
    val fromVersionCode: Int,
    val toVersionCode: Int,
    val baseApkSha256: String,
    val targetApkSha256: String,
    val signingCertSha256: String,
    val newSizeBytes: Long,
    val ctrlCompressedSize: Long,
    val diffCompressedSize: Long,
    val extraCompressedSize: Long,
    val payloadOffsetBytes: Long
)

/**
 * Pure-Kotlin Offline Differential Patch Engine (BSDiff algorithm + Zlib streams).
 *
 * Uses suffix-array differential matching (Larsson-Sadakane `qsufsort` + binary search extension)
 * identical to BSDiff, wrapped in an authenticated `MSPATCH1` binary envelope carrying SHA-256
 * hashes, version codes, Package ID, and Signing Certificate fingerprint.
 *
 * - Runs 100% offline with zero native `.so` dependencies or paid libraries.
 * - On-device `applyPatch` streams output directly to an isolated staging file via `RandomAccessFile`
 *   so installed app binaries and user data are never modified or held entirely in heap.
 */
object BsDiffEngine {

    private val MAGIC = byteArrayOf(
        'M'.code.toByte(), 'S'.code.toByte(), 'P'.code.toByte(), 'A'.code.toByte(),
        'T'.code.toByte(), 'C'.code.toByte(), 'H'.code.toByte(), '1'.code.toByte()
    )
    private const val MAX_PATCH_SIZE_BYTES = 256L * 1024L * 1024L
    private const val MAX_STRING_BYTES = 1024
    private const val HASH_HEX_LEN = 64

    fun createPatch(
        oldFile: File,
        newFile: File,
        outPatchFile: File,
        packageId: String = SmartUpdateManifest.EXPECTED_MS_PLAYER_PACKAGE,
        fromVersionCode: Int,
        toVersionCode: Int,
        signingCertSha256: String = ""
    ): DeltaPatchHeader {
        require(oldFile.exists() && oldFile.isFile) { "Previous APK file does not exist: ${oldFile.absolutePath}" }
        require(newFile.exists() && newFile.isFile) { "New APK file does not exist: ${newFile.absolutePath}" }
        require(fromVersionCode > 0 && toVersionCode > fromVersionCode) {
            "Invalid version range: $fromVersionCode -> $toVersionCode"
        }

        val oldBytes = oldFile.readBytes()
        val newBytes = newFile.readBytes()
        val baseSha256 = sha256Hex(oldBytes)
        val targetSha256 = sha256Hex(newBytes)

        val ctrlBuf = ByteArrayOutputStream()
        val diffBuf = ByteArrayOutputStream()
        val extraBuf = ByteArrayOutputStream()

        DeflaterOutputStream(ctrlBuf, Deflater(Deflater.BEST_COMPRESSION)).use { ctrlOut ->
            DeflaterOutputStream(diffBuf, Deflater(Deflater.BEST_COMPRESSION)).use { diffOut ->
                DeflaterOutputStream(extraBuf, Deflater(Deflater.BEST_COMPRESSION)).use { extraOut ->
                    computeBsDiffStreams(
                        old = oldBytes,
                        new = newBytes,
                        ctrlOut = DataOutputStream(ctrlOut),
                        diffOut = diffOut,
                        extraOut = extraOut
                    )
                }
            }
        }

        val ctrlBytes = ctrlBuf.toByteArray()
        val diffBytes = diffBuf.toByteArray()
        val extraBytes = extraBuf.toByteArray()

        outPatchFile.parentFile?.mkdirs()
        val header = DeltaPatchHeader(
            packageId = packageId,
            fromVersionCode = fromVersionCode,
            toVersionCode = toVersionCode,
            baseApkSha256 = baseSha256,
            targetApkSha256 = targetSha256,
            signingCertSha256 = signingCertSha256.lowercase(),
            newSizeBytes = newBytes.size.toLong(),
            ctrlCompressedSize = ctrlBytes.size.toLong(),
            diffCompressedSize = diffBytes.size.toLong(),
            extraCompressedSize = extraBytes.size.toLong(),
            payloadOffsetBytes = 0L
        )

        FileOutputStream(outPatchFile).use { fos ->
            val dos = DataOutputStream(fos)
            dos.write(MAGIC)
            val pkgBytes = packageId.toByteArray(Charsets.UTF_8)
            dos.writeInt(pkgBytes.size)
            dos.write(pkgBytes)
            dos.writeInt(fromVersionCode)
            dos.writeInt(toVersionCode)
            writeFixedAscii(dos, baseSha256, HASH_HEX_LEN)
            writeFixedAscii(dos, targetSha256, HASH_HEX_LEN)
            writeFixedAscii(dos, signingCertSha256.lowercase().padEnd(HASH_HEX_LEN, '0').take(HASH_HEX_LEN), HASH_HEX_LEN)
            dos.writeLong(newBytes.size.toLong())
            dos.writeLong(ctrlBytes.size.toLong())
            dos.writeLong(diffBytes.size.toLong())
            dos.writeLong(extraBytes.size.toLong())
            dos.write(ctrlBytes)
            dos.write(diffBytes)
            dos.write(extraBytes)
            dos.flush()
        }

        return inspectPatchHeader(outPatchFile) ?: header
    }

    fun inspectPatchHeader(patchFile: File): DeltaPatchHeader? {
        if (!patchFile.exists() || !patchFile.isFile || patchFile.length() < 240L) return null
        return runCatching {
            FileInputStream(patchFile).use { fis ->
                val dis = DataInputStream(fis)
                val magic = ByteArray(MAGIC.size)
                dis.readFully(magic)
                if (!magic.contentEquals(MAGIC)) return null

                val pkgLen = dis.readInt()
                if (pkgLen <= 0 || pkgLen > MAX_STRING_BYTES) return null
                val pkgBytes = ByteArray(pkgLen)
                dis.readFully(pkgBytes)
                val packageId = String(pkgBytes, Charsets.UTF_8)

                val fromVersionCode = dis.readInt()
                val toVersionCode = dis.readInt()
                val baseSha = readFixedAscii(dis, HASH_HEX_LEN)
                val targetSha = readFixedAscii(dis, HASH_HEX_LEN)
                val certRaw = readFixedAscii(dis, HASH_HEX_LEN)
                val signingCertSha = if (certRaw.all { it == '0' }) "" else certRaw
                val newSize = dis.readLong()
                val ctrlLen = dis.readLong()
                val diffLen = dis.readLong()
                val extraLen = dis.readLong()

                if (newSize < 0L || ctrlLen < 0L || diffLen < 0L || extraLen < 0L) return null
                val payloadOffset = (MAGIC.size + 4 + pkgLen + 4 + 4 + HASH_HEX_LEN * 3 + 8 * 4).toLong()
                if (payloadOffset + ctrlLen + diffLen + extraLen > patchFile.length()) return null

                DeltaPatchHeader(
                    packageId = packageId,
                    fromVersionCode = fromVersionCode,
                    toVersionCode = toVersionCode,
                    baseApkSha256 = baseSha,
                    targetApkSha256 = targetSha,
                    signingCertSha256 = signingCertSha,
                    newSizeBytes = newSize,
                    ctrlCompressedSize = ctrlLen,
                    diffCompressedSize = diffLen,
                    extraCompressedSize = extraLen,
                    payloadOffsetBytes = payloadOffset
                )
            }
        }.getOrNull()
    }

    /**
     * Reconstructs [outNewFile] from [oldBaseFile] + [patchFile] locally in streaming fashion.
     * Verifies base SHA-256 and output SHA-256 strictly before returning success.
     */
    fun applyPatch(
        oldBaseFile: File,
        patchFile: File,
        outNewFile: File,
        onProgress: (Int) -> Unit = {}
    ): Result<DeltaPatchHeader> {
        return runCatching {
            if (!oldBaseFile.exists() || !oldBaseFile.isFile) {
                throw IllegalStateException("Installed base APK file cannot be read.")
            }
            if (!patchFile.exists() || !patchFile.isFile) {
                throw IllegalStateException("Downloaded patch file is missing.")
            }
            if (patchFile.length() > MAX_PATCH_SIZE_BYTES) {
                throw IllegalStateException("Patch file exceeds safe size limit.")
            }

            val header = inspectPatchHeader(patchFile)
                ?: throw IllegalStateException("Invalid or corrupted delta patch header.")

            val actualBaseSha = sha256File(oldBaseFile)
            if (!actualBaseSha.equals(header.baseApkSha256, ignoreCase = true)) {
                throw SecurityException(
                    "Installed base APK checksum does not match patch target (expected ${header.baseApkSha256.take(12)}..., got ${actualBaseSha.take(12)}...)."
                )
            }

            outNewFile.parentFile?.mkdirs()
            val tempOut = File(outNewFile.parentFile, "${outNewFile.name}.staging")
            runCatching { tempOut.delete() }

            try {
                val ctrlOff = header.payloadOffsetBytes
                val diffOff = ctrlOff + header.ctrlCompressedSize
                val extraOff = diffOff + header.diffCompressedSize

                RandomAccessFile(oldBaseFile, "r").use { oldRaf ->
                    BoundedFileInputStream(patchFile, ctrlOff, header.ctrlCompressedSize).use { ctrlRaw ->
                        BoundedFileInputStream(patchFile, diffOff, header.diffCompressedSize).use { diffRaw ->
                            BoundedFileInputStream(patchFile, extraOff, header.extraCompressedSize).use { extraRaw ->
                                InflaterInputStream(ctrlRaw, Inflater()).use { ctrlInfl ->
                                    InflaterInputStream(diffRaw, Inflater()).use { diffInfl ->
                                        InflaterInputStream(extraRaw, Inflater()).use { extraInfl ->
                                            val ctrlIn = DataInputStream(ctrlInfl)
                                            FileOutputStream(tempOut).use { outFos ->
                                                reconstructStreams(
                                                    oldRaf = oldRaf,
                                                    oldSize = oldBaseFile.length(),
                                                    newSize = header.newSizeBytes,
                                                    ctrlIn = ctrlIn,
                                                    diffIn = diffInfl,
                                                    extraIn = extraInfl,
                                                    out = outFos,
                                                    onProgress = onProgress
                                                )
                                                outFos.flush()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (tempOut.length() != header.newSizeBytes) {
                    throw IllegalStateException(
                        "Reconstructed APK size mismatch (expected ${header.newSizeBytes}, got ${tempOut.length()})."
                    )
                }

                val reconstructedSha = sha256File(tempOut)
                if (!reconstructedSha.equals(header.targetApkSha256, ignoreCase = true)) {
                    throw SecurityException("Reconstructed APK SHA-256 verification failed.")
                }

                runCatching { outNewFile.delete() }
                if (!tempOut.renameTo(outNewFile)) {
                    tempOut.copyTo(outNewFile, overwrite = true)
                    runCatching { tempOut.delete() }
                }
                onProgress(100)
                header
            } catch (e: Exception) {
                runCatching { tempOut.delete() }
                throw e
            }
        }
    }

    private fun reconstructStreams(
        oldRaf: RandomAccessFile,
        oldSize: Long,
        newSize: Long,
        ctrlIn: DataInputStream,
        diffIn: InputStream,
        extraIn: InputStream,
        out: OutputStream,
        onProgress: (Int) -> Unit
    ) {
        var oldPos = 0L
        var newPos = 0L
        val chunkBuf = ByteArray(64 * 1024)
        val oldBuf = ByteArray(64 * 1024)
        var lastPct = -1

        while (newPos < newSize) {
            val addLen = ctrlIn.readLong()
            val copyLen = ctrlIn.readLong()
            val seekOffset = ctrlIn.readLong()

            if (addLen < 0L || copyLen < 0L || newPos + addLen + copyLen > newSize) {
                throw IllegalStateException("Corrupted delta patch control tuple.")
            }

            // 1) Add bytes (diff + old)
            var remAdd = addLen
            while (remAdd > 0L) {
                val step = minOf(remAdd, chunkBuf.size.toLong()).toInt()
                readFully(diffIn, chunkBuf, step)
                if (oldPos in 0L until oldSize) {
                    val readableOld = minOf(step.toLong(), oldSize - oldPos).toInt()
                    oldRaf.seek(oldPos)
                    oldRaf.readFully(oldBuf, 0, readableOld)
                    for (i in 0 until readableOld) {
                        chunkBuf[i] = ((chunkBuf[i].toInt() and 0xFF) + (oldBuf[i].toInt() and 0xFF)).toByte()
                    }
                }
                out.write(chunkBuf, 0, step)
                oldPos += step
                newPos += step
                remAdd -= step
            }

            // 2) Copy raw extra bytes
            var remCopy = copyLen
            while (remCopy > 0L) {
                val step = minOf(remCopy, chunkBuf.size.toLong()).toInt()
                readFully(extraIn, chunkBuf, step)
                out.write(chunkBuf, 0, step)
                newPos += step
                remCopy -= step
            }

            // 3) Seek in old file
            oldPos += seekOffset

            if (newSize > 0L) {
                val pct = ((newPos * 100L) / newSize).toInt().coerceIn(0, 99)
                if (pct != lastPct) {
                    lastPct = pct
                    onProgress(pct)
                }
            }
        }
    }

    private fun computeBsDiffStreams(
        old: ByteArray,
        new: ByteArray,
        ctrlOut: DataOutputStream,
        diffOut: OutputStream,
        extraOut: OutputStream
    ) {
        val oldSize = old.size
        val newSize = new.size

        val suffix = IntArray(oldSize + 1)
        val inv = IntArray(oldSize + 1)
        qsufsort(suffix, inv, old, oldSize)

        var scan = 0
        var len = 0
        var pos = 0
        var lastScan = 0
        var lastPos = 0
        var lastOffset = 0

        val diffChunk = ByteArrayOutputStream()
        val extraChunk = ByteArrayOutputStream()

        while (scan < newSize) {
            var oldScore = 0
            scan += len
            var scsc = scan

            while (scan < newSize) {
                val match = search(suffix, old, oldSize, new, newSize, scan, 0, oldSize)
                pos = match.pos
                len = match.len

                while (scsc < scan + len) {
                    if (scsc + lastOffset < oldSize &&
                        scsc + lastOffset >= 0 &&
                        old[scsc + lastOffset] == new[scsc]
                    ) {
                        oldScore++
                    }
                    scsc++
                }

                if ((len == oldScore && len != 0) || (len > oldScore + 8)) {
                    break
                }

                if (scan + lastOffset < oldSize &&
                    scan + lastOffset >= 0 &&
                    old[scan + lastOffset] == new[scan]
                ) {
                    oldScore--
                }
                scan++
            }

            if (len != oldScore || scan == newSize) {
                var s = 0
                var sf = 0
                var lenF = 0
                var i = 0
                while (lastScan + i < scan && lastPos + i < oldSize) {
                    if (old[lastPos + i] == new[lastScan + i]) s++
                    i++
                    if (s * 2 - i > sf * 2 - lenF) {
                        sf = s
                        lenF = i
                    }
                }

                var lenB = 0
                if (scan < newSize) {
                    s = 0
                    var sb = 0
                    i = 1
                    while (scan >= lastScan + i && pos >= i) {
                        if (old[pos - i] == new[scan - i]) s++
                        if (s * 2 - i > sb * 2 - lenB) {
                            sb = s
                            lenB = i
                        }
                        i++
                    }
                }

                if (lastScan + lenF > scan - lenB) {
                    val overlap = (lastScan + lenF) - (scan - lenB)
                    s = 0
                    var ss = 0
                    var lenS = 0
                    for (k in 0 until overlap) {
                        if (new[lastScan + lenF - overlap + k] == old[lastPos + lenF - overlap + k]) s++
                        if (new[scan - lenB + k] == old[pos - lenB + k]) s--
                        if (s > ss) {
                            ss = s
                            lenS = k + 1
                        }
                    }
                    lenF += lenS - overlap
                    lenB -= lenS
                }

                for (k in 0 until lenF) {
                    val diffByte = ((new[lastScan + k].toInt() and 0xFF) - (old[lastPos + k].toInt() and 0xFF)).toByte()
                    diffChunk.write(diffByte.toInt() and 0xFF)
                }
                val extraLen = (scan - lenB) - (lastScan + lenF)
                if (extraLen > 0) {
                    extraChunk.write(new, lastScan + lenF, extraLen)
                }

                ctrlOut.writeLong(lenF.toLong())
                ctrlOut.writeLong(extraLen.toLong())
                ctrlOut.writeLong(((pos - lenB) - (lastPos + lenF)).toLong())

                lastScan = scan - lenB
                lastPos = pos - lenB
                lastOffset = pos - scan
            }
        }

        ctrlOut.flush()
        diffChunk.writeTo(diffOut)
        diffOut.flush()
        extraChunk.writeTo(extraOut)
        extraOut.flush()
    }

    private data class MatchResult(val pos: Int, val len: Int)

    private fun search(
        suffix: IntArray,
        old: ByteArray,
        oldSize: Int,
        new: ByteArray,
        newSize: Int,
        newPos: Int,
        start: Int,
        end: Int
    ): MatchResult {
        var st = start
        var en = end
        while (en - st >= 2) {
            val mid = st + (en - st) / 2
            val cmp = memcmp(old, oldSize, suffix[mid], new, newSize, newPos)
            if (cmp < 0) {
                st = mid
            } else {
                en = mid
            }
        }
        val x = matchLen(old, oldSize, suffix[st], new, newSize, newPos)
        val y = matchLen(old, oldSize, suffix[en], new, newSize, newPos)
        return if (x > y) MatchResult(suffix[st], x) else MatchResult(suffix[en], y)
    }

    private fun memcmp(
        a: ByteArray,
        aSize: Int,
        aOff: Int,
        b: ByteArray,
        bSize: Int,
        bOff: Int
    ): Int {
        val n = minOf(aSize - aOff, bSize - bOff)
        for (i in 0 until n) {
            val av = a[aOff + i].toInt() and 0xFF
            val bv = b[bOff + i].toInt() and 0xFF
            if (av != bv) return av - bv
        }
        return 0
    }

    private fun matchLen(
        old: ByteArray,
        oldSize: Int,
        oldOff: Int,
        new: ByteArray,
        newSize: Int,
        newOff: Int
    ): Int {
        val max = minOf(oldSize - oldOff, newSize - newOff)
        var i = 0
        while (i < max && old[oldOff + i] == new[newOff + i]) {
            i++
        }
        return i
    }

    private fun qsufsort(I: IntArray, V: IntArray, old: ByteArray, oldSize: Int) {
        if (oldSize == 0) {
            I[0] = 0
            V[0] = 0
            return
        }
        val buckets = IntArray(256)
        for (i in 0 until oldSize) {
            buckets[old[i].toInt() and 0xFF]++
        }
        for (c in 1 until 256) buckets[c] += buckets[c - 1]
        for (c in 255 downTo 1) buckets[c] = buckets[c - 1]
        buckets[0] = 0

        for (i in 0 until oldSize) {
            val b = old[i].toInt() and 0xFF
            buckets[b]++
            I[buckets[b]] = i
        }
        I[0] = oldSize
        for (i in 0 until oldSize) {
            V[i] = buckets[old[i].toInt() and 0xFF]
        }
        V[oldSize] = 0
        for (c in 255 downTo 1) buckets[c] = buckets[c - 1]
        buckets[0] = 0

        for (i in 1 until 256) {
            if (buckets[i] == buckets[i - 1] + 1) {
                I[buckets[i]] = -1
            }
        }
        I[0] = -1

        var h = 1
        while (I[0] != -(oldSize + 1)) {
            var len = 0
            var i = 0
            while (i < oldSize + 1) {
                if (I[i] < 0) {
                    len -= I[i]
                    i -= I[i]
                } else {
                    if (len != 0) I[i - len] = -len
                    len = V[I[i]] + 1 - i
                    split(I, V, i, len, h)
                    i += len
                    len = 0
                }
            }
            if (len != 0) I[i - len] = -len
            h += h
        }

        for (i in 0 until oldSize + 1) {
            I[V[i]] = i
        }
    }

    private fun split(I: IntArray, V: IntArray, start: Int, len: Int, h: Int) {
        if (len < 16) {
            var k = start
            while (k < start + len) {
                var j = 1
                var x = V[I[k] + h]
                var i = 1
                while (k + i < start + len) {
                    val v = V[I[k + i] + h]
                    if (v < x) {
                        x = v
                        j = 0
                    }
                    if (v == x) {
                        val tmp = I[k + j]
                        I[k + j] = I[k + i]
                        I[k + i] = tmp
                        j++
                    }
                    i++
                }
                for (iIdx in 0 until j) V[I[k + iIdx]] = k + j - 1
                if (j == 1) I[k] = -1
                k += j
            }
            return
        }

        val x = V[I[start + len / 2] + h]
        var jj = 0
        var kk = 0
        for (i in start until start + len) {
            val v = V[I[i] + h]
            if (v < x) jj++
            if (v == x) kk++
        }
        jj += start
        kk += jj

        var i = start
        var j = 0
        var k = 0
        while (i < jj) {
            val v = V[I[i] + h]
            when {
                v < x -> i++
                v == x -> {
                    val tmp = I[i]
                    I[i] = I[jj + j]
                    I[jj + j] = tmp
                    j++
                }
                else -> {
                    val tmp = I[i]
                    I[i] = I[kk + k]
                    I[kk + k] = tmp
                    k++
                }
            }
        }
        while (jj + j < kk) {
            if (V[I[jj + j] + h] == x) {
                j++
            } else {
                val tmp = I[jj + j]
                I[jj + j] = I[kk + k]
                I[kk + k] = tmp
                k++
            }
        }

        if (jj > start) split(I, V, start, jj - start, h)
        for (idx in jj until kk) V[I[idx]] = kk - 1
        if (jj == kk - 1) I[jj] = -1
        if (start + len > kk) split(I, V, kk, start + len - kk, h)
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun sha256File(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        FileInputStream(file).use { fis ->
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun readFully(stream: InputStream, buf: ByteArray, length: Int) {
        var offset = 0
        while (offset < length) {
            val n = stream.read(buf, offset, length - offset)
            if (n < 0) throw EOFException("Unexpected end of delta patch stream.")
            offset += n
        }
    }

    private fun writeFixedAscii(dos: DataOutputStream, text: String, width: Int) {
        val padded = text.padEnd(width, '0').take(width)
        dos.write(padded.toByteArray(Charsets.US_ASCII))
    }

    private fun readFixedAscii(dis: DataInputStream, width: Int): String {
        val buf = ByteArray(width)
        dis.readFully(buf)
        return String(buf, Charsets.US_ASCII)
    }

    private class BoundedFileInputStream(
        file: File,
        offset: Long,
        private var remaining: Long
    ) : InputStream() {
        private val fis = FileInputStream(file)

        init {
            var skipped = 0L
            while (skipped < offset) {
                val s = fis.skip(offset - skipped)
                if (s <= 0L) {
                    if (fis.read() < 0) break
                    skipped += 1L
                } else {
                    skipped += s
                }
            }
        }

        override fun read(): Int {
            if (remaining <= 0L) return -1
            val b = fis.read()
            if (b >= 0) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0L) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val n = fis.read(b, off, toRead)
            if (n > 0) remaining -= n
            return n
        }

        override fun close() {
            fis.close()
        }
    }
}
