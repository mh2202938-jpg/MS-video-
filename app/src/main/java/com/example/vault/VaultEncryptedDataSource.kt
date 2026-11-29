package com.example.vault

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.IOException
import java.io.RandomAccessFile
import javax.crypto.Cipher
import kotlin.math.min

/**
 * Real Media3 DataSource that streams & seeks encrypted Vault videos (msvault://<id>)
 * directly from internal private storage:
 * - MSV2: Continuous zero-overhead AES-256-CTR streaming with O(1) instant byte-exact seeking.
 * - MSV1: Backward-compatible 64 KB AES-256-GCM authenticated chunk streaming.
 *
 * Security guarantee:
 * - Zero decrypted temp video files are ever written to public or cache storage.
 * - Rejects playback immediately if the Vault session is locked.
 */
@OptIn(UnstableApi::class)
class VaultEncryptedDataSource(
    private val vaultManager: VaultManager
) : BaseDataSource(/* isNetwork = */ false) {

    private var currentUri: Uri? = null
    private var raf: RandomAccessFile? = null
    private var header: EncryptedFileHeader? = null
    private var currentPosition: Long = 0L
    private var bytesRemaining: Long = 0L
    private var cachedChunkIndex: Int = -1
    private var cachedChunkPlaintext: ByteArray? = null
    private var v2Cipher: Cipher? = null
    private var v2ScratchIn: ByteArray? = null
    private var v2ScratchOut: ByteArray? = null
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        currentUri = uri
        if (!vaultManager.uiState.value.isUnlocked) {
            throw IOException("Lock Folder is locked. Authentication required.")
        }

        val itemId = VaultItem.extractId(uri.toString())
            ?: throw IOException("Invalid vault media URI")
        val file = vaultManager.resolveVaultMediaFile(itemId)
            ?: throw IOException("Encrypted vault file not found")

        transferInitializing(dataSpec)

        val localRaf = RandomAccessFile(file, "r")
        val parsedHeader = try {
            vaultManager.crypto.readHeaderFromRaf(localRaf)
        } catch (e: Exception) {
            localRaf.close()
            throw IOException("Failed to unlock encrypted video header", e)
        }

        if (dataSpec.position > parsedHeader.plaintextSize) {
            localRaf.close()
            throw IOException("Requested position beyond end of encrypted video")
        }

        raf = localRaf
        header = parsedHeader
        currentPosition = dataSpec.position
        val available = parsedHeader.plaintextSize - dataSpec.position
        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            min(available, dataSpec.length)
        } else {
            available
        }
        cachedChunkIndex = -1
        cachedChunkPlaintext = null
        v2Cipher = null

        if (parsedHeader.isV2Ctr) {
            try {
                val (cipher, skip) = vaultManager.crypto.createV2SeekableCipher(parsedHeader, currentPosition)
                localRaf.seek(parsedHeader.headerSizeBytes + (currentPosition - skip))
                if (skip > 0) {
                    // Advance AES-CTR keystream past the intra-block prefix bytes (0..15)
                    val prefix = ByteArray(skip)
                    localRaf.readFully(prefix)
                    cipher.update(prefix)
                }
                v2Cipher = cipher
            } catch (e: Exception) {
                localRaf.close()
                raf = null
                header = null
                throw IOException("Failed to initialize AES-CTR stream", e)
            }
        }

        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining <= 0L) return C.RESULT_END_OF_INPUT
        if (!vaultManager.uiState.value.isUnlocked) {
            throw IOException("Lock Folder was locked during playback")
        }

        val localRaf = raf ?: return C.RESULT_END_OF_INPUT
        val localHeader = header ?: return C.RESULT_END_OF_INPUT

        if (localHeader.isV2Ctr) {
            val cipher = v2Cipher ?: return C.RESULT_END_OF_INPUT
            val toRead = min(length.toLong(), bytesRemaining).toInt()
            var inBuf = v2ScratchIn
            if (inBuf == null || inBuf.size < toRead) {
                inBuf = ByteArray(maxOf(toRead, 65_536))
                v2ScratchIn = inBuf
            }
            var outBuf = v2ScratchOut
            if (outBuf == null || outBuf.size < toRead + 32) {
                outBuf = ByteArray(maxOf(toRead + 32, 65_568))
                v2ScratchOut = outBuf
            }
            val read = localRaf.read(inBuf, 0, toRead)
            if (read <= 0) return C.RESULT_END_OF_INPUT
            val decLen = try {
                cipher.update(inBuf, 0, read, outBuf, 0)
            } catch (e: Exception) {
                throw IOException("Vault stream decryption failed", e)
            }
            if (decLen > 0) {
                System.arraycopy(outBuf, 0, buffer, offset, decLen)
            }
            currentPosition += decLen
            bytesRemaining -= decLen
            bytesTransferred(decLen)
            return decLen
        }

        // Legacy MSV1 64 KB chunked AES-GCM path
        val chunkSize = localHeader.chunkSize
        val targetChunkIndex = (currentPosition / chunkSize).toInt()
        val offsetInChunk = (currentPosition % chunkSize).toInt()

        val plainChunk = if (cachedChunkIndex == targetChunkIndex && cachedChunkPlaintext != null) {
            cachedChunkPlaintext!!
        } else {
            val decrypted = try {
                vaultManager.crypto.decryptChunk(localRaf, localHeader, targetChunkIndex)
            } catch (e: Exception) {
                throw IOException("Vault chunk decryption failed", e)
            }
            cachedChunkIndex = targetChunkIndex
            cachedChunkPlaintext = decrypted
            decrypted
        }

        val availableInChunk = plainChunk.size - offsetInChunk
        if (availableInChunk <= 0) return C.RESULT_END_OF_INPUT

        val toCopy = min(length.toLong(), min(availableInChunk.toLong(), bytesRemaining)).toInt()
        System.arraycopy(plainChunk, offsetInChunk, buffer, offset, toCopy)
        currentPosition += toCopy
        bytesRemaining -= toCopy
        bytesTransferred(toCopy)
        return toCopy
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        currentUri = null
        cachedChunkPlaintext?.fill(0)
        cachedChunkPlaintext = null
        cachedChunkIndex = -1
        v2ScratchOut?.fill(0)
        v2ScratchIn = null
        v2ScratchOut = null
        v2Cipher = null
        header = null
        runCatching { raf?.close() }
        raf = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }
}

/**
 * Delegating DataSource.Factory that routes `msvault://` URIs to VaultEncryptedDataSource
 * and all standard local/HTTP/HTTPS URIs to ExoPlayer's DefaultDataSource.Factory.
 */
@OptIn(UnstableApi::class)
class MsRoutingDataSourceFactory(
    private val defaultFactory: DataSource.Factory,
    private val vaultManager: VaultManager
) : DataSource.Factory {

    override fun createDataSource(): DataSource {
        return RoutingDataSource(defaultFactory.createDataSource(), VaultEncryptedDataSource(vaultManager))
    }

    private class RoutingDataSource(
        private val standardDataSource: DataSource,
        private val vaultDataSource: DataSource
    ) : DataSource {
        private var active: DataSource? = null

        override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
            standardDataSource.addTransferListener(transferListener)
            vaultDataSource.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val chosen = if (dataSpec.uri.scheme == VaultItem.VAULT_URI_SCHEME) {
                vaultDataSource
            } else {
                standardDataSource
            }
            active = chosen
            return chosen.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            return active?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
        }

        override fun getUri(): Uri? = active?.uri

        override fun getResponseHeaders(): MutableMap<String, MutableList<String>> {
            return active?.responseHeaders ?: mutableMapOf()
        }

        override fun close() {
            active?.close()
            active = null
        }
    }
}
