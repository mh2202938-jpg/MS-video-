package com.example.cast

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiManager
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.Locale

data class CastTvDevice(
    val id: String,
    val friendlyName: String,
    val modelName: String,
    val locationUrl: String,
    val avTransportControlUrl: String
)

data class TvCastUiState(
    val isServerRunning: Boolean = false,
    val isDiscovering: Boolean = false,
    val videoTitle: String = "",
    val videoUri: String? = null,
    val watchPageUrl: String? = null,
    val directStreamUrl: String? = null,
    val localIp: String? = null,
    val discoveredDevices: List<CastTvDevice> = emptyList(),
    val connectedDevice: CastTvDevice? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

/**
 * Real Cast to TV Engine for MS Player:
 * 1. Built-in local HTTP Range-Streaming Server (supports seeking on Smart TVs, Fire TV, Android TV, PC & browsers).
 * 2. Real SSDP / UPnP DLNA Smart TV Auto-Discovery (`MediaRenderer:1`) + SOAP AVTransport Play/Pause/Stop.
 * 3. Instant Smart TV Web Watch Page (`/watch`) with scannable QR code.
 * 4. 1-tap Android System Cast / Wireless Display / Smart View shortcut.
 */
class TvCastEngine(context: Context) {

    companion object {
        private const val TAG = "TvCastEngine"
        private const val SSDP_ADDR = "239.255.255.250"
        private const val SSDP_PORT = 1900
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(TvCastUiState())
    val state: StateFlow<TvCastUiState> = _state.asStateFlow()

    @Volatile
    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private var discoveryJob: Job? = null

    @Volatile
    private var activeVideoUri: String? = null
    @Volatile
    private var activeVideoTitle: String = "MS Player Video"
    @Volatile
    private var activeMimeType: String = "video/mp4"
    @Volatile
    private var activeIsOnline: Boolean = false

    fun startCastSession(
        uriString: String,
        title: String,
        mimeType: String = "video/mp4",
        isOnline: Boolean = false
    ) {
        activeVideoUri = uriString
        activeVideoTitle = title.ifBlank { "MS Player Video" }
        activeMimeType = mimeType.ifBlank { "video/mp4" }
        activeIsOnline = isOnline

        val ip = findLocalWifiIpv4()
        if (ip == null) {
            _state.update {
                it.copy(
                    videoTitle = activeVideoTitle,
                    videoUri = uriString,
                    isServerRunning = false,
                    localIp = null,
                    watchPageUrl = null,
                    directStreamUrl = null,
                    errorMessage = "Connect to the same Wi-Fi or Hotspot as your Smart TV to cast."
                )
            }
            return
        }

        ensureHttpServerStarted(ip)
        discoverDlnaSmartTvs()
    }

    fun refreshDevices() {
        val ip = findLocalWifiIpv4()
        if (ip != null && !state.value.isServerRunning && activeVideoUri != null) {
            ensureHttpServerStarted(ip)
        }
        discoverDlnaSmartTvs()
    }

    fun stopCasting() {
        val connected = _state.value.connectedDevice
        if (connected != null) {
            scope.launch {
                runCatching { sendAvTransportSoap(connected.avTransportControlUrl, "Stop", "") }
            }
        }
        discoveryJob?.cancel()
        discoveryJob = null
        serverJob?.cancel()
        serverJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        _state.value = TvCastUiState()
    }

    fun castToDlnaDevice(device: CastTvDevice) {
        val streamUrl = if (activeIsOnline && activeVideoUri?.startsWith("http", ignoreCase = true) == true) {
            activeVideoUri!!
        } else {
            _state.value.directStreamUrl
        }
        if (streamUrl.isNullOrBlank()) {
            _state.update { it.copy(errorMessage = "Start a video first before casting to TV.") }
            return
        }
        scope.launch {
            _state.update {
                it.copy(
                    statusMessage = "Connecting to ${device.friendlyName}...",
                    errorMessage = null
                )
            }
            try {
                val escapedUrl = xmlEscape(streamUrl)
                val escapedTitle = xmlEscape(activeVideoTitle)
                val mime = activeMimeType.ifBlank { "video/mp4" }
                val didl = """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"><item id="0" parentID="-1" restricted="1"><dc:title>$escapedTitle</dc:title><upnp:class>object.item.videoItem</upnp:class><res protocolInfo="http-get:*:$mime:*">$escapedUrl</res></item></DIDL-Lite>"""
                val setBody = """<InstanceID>0</InstanceID><CurrentURI>$escapedUrl</CurrentURI><CurrentURIMetaData>${xmlEscape(didl)}</CurrentURIMetaData>"""

                sendAvTransportSoap(device.avTransportControlUrl, "SetAVTransportURI", setBody)
                sendAvTransportSoap(
                    device.avTransportControlUrl,
                    "Play",
                    "<InstanceID>0</InstanceID><Speed>1</Speed>"
                )
                _state.update {
                    it.copy(
                        connectedDevice = device,
                        statusMessage = "Casting \"${activeVideoTitle}\" on ${device.friendlyName}!",
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "DLNA cast failed for ${device.friendlyName}", e)
                _state.update {
                    it.copy(
                        statusMessage = null,
                        errorMessage = "TV rejected direct DLNA stream (${e.localizedMessage ?: "error"}). Open the TV Browser Link or Wireless Display below!"
                    )
                }
            }
        }
    }

    fun sendRemotePause() {
        val device = _state.value.connectedDevice ?: return
        scope.launch {
            runCatching {
                sendAvTransportSoap(device.avTransportControlUrl, "Pause", "<InstanceID>0</InstanceID>")
                _state.update { it.copy(statusMessage = "Paused on ${device.friendlyName}") }
            }
        }
    }

    fun sendRemotePlay() {
        val device = _state.value.connectedDevice ?: return
        scope.launch {
            runCatching {
                sendAvTransportSoap(
                    device.avTransportControlUrl,
                    "Play",
                    "<InstanceID>0</InstanceID><Speed>1</Speed>"
                )
                _state.update { it.copy(statusMessage = "Playing on ${device.friendlyName}") }
            }
        }
    }

    fun openAndroidCastSettings(context: Context): Boolean {
        val candidates = listOf(
            Intent(Settings.ACTION_CAST_SETTINGS),
            Intent("android.settings.WIFI_DISPLAY_SETTINGS"),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in candidates) {
            val ok = runCatching {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    private fun ensureHttpServerStarted(ip: String) {
        val existing = serverSocket
        if (existing != null && !existing.isClosed) {
            val port = existing.localPort
            publishServerUrls(ip, port)
            return
        }
        serverJob?.cancel()
        serverJob = scope.launch {
            try {
                val ss = ServerSocket(0)
                serverSocket = ss
                val port = ss.localPort
                publishServerUrls(ip, port)

                while (isActive && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch { handleHttpClient(client) }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Cast HTTP server error", e)
                _state.update {
                    it.copy(
                        isServerRunning = false,
                        errorMessage = "Could not start local TV Cast server: ${e.localizedMessage ?: "error"}"
                    )
                }
            }
        }
    }

    private fun publishServerUrls(ip: String, port: Int) {
        val base = "http://$ip:$port"
        _state.update {
            it.copy(
                isServerRunning = true,
                videoTitle = activeVideoTitle,
                videoUri = activeVideoUri,
                localIp = ip,
                watchPageUrl = "$base/watch",
                directStreamUrl = "$base/video",
                errorMessage = null,
                statusMessage = "TV Cast server ready on Wi-Fi"
            )
        }
    }

    private fun handleHttpClient(socket: Socket) {
        try {
            socket.soTimeout = 20_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            val method = parts.getOrNull(0)?.uppercase(Locale.US) ?: "GET"
            val path = parts.getOrNull(1)?.substringBefore('?') ?: "/watch"

            var rangeHeader: String? = null
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) break
                if (line.startsWith("Range:", ignoreCase = true)) {
                    rangeHeader = line.substringAfter(':').trim()
                }
            }

            val out = BufferedOutputStream(socket.getOutputStream())
            when {
                path == "/" || path == "/watch" -> serveHtmlWatchPage(out)
                path.startsWith("/video") -> serveVideoStream(out, method == "HEAD", rangeHeader)
                else -> {
                    val msg = "Not Found".toByteArray()
                    out.write(
                        "HTTP/1.1 404 Not Found\r\nContent-Length: ${msg.size}\r\nConnection: close\r\n\r\n"
                            .toByteArray()
                    )
                    out.write(msg)
                    out.flush()
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Cast client disconnected: ${e.message}")
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun serveHtmlWatchPage(out: BufferedOutputStream) {
        val safeTitle = htmlEscape(activeVideoTitle)
        val streamSrc = if (activeIsOnline && activeVideoUri?.startsWith("http", ignoreCase = true) == true) {
            activeVideoUri!!
        } else {
            "/video"
        }
        val html = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8"/>
              <meta name="viewport" content="width=device-width,initial-scale=1"/>
              <title>$safeTitle — MS Player TV Cast</title>
              <style>
                *{box-sizing:border-box;margin:0;padding:0}
                body{background:#090914;color:#fff;font-family:system-ui,-apple-system,sans-serif;display:flex;flex-direction:column;height:100vh;overflow:hidden}
                header{padding:12px 20px;background:linear-gradient(90deg,#1b123a,#0c1c36);display:flex;align-items:center;justify-content:space-between;border-bottom:1px solid rgba(0,229,255,.25)}
                .brand{font-weight:800;font-size:18px;color:#00e5ff}
                .title{font-size:15px;opacity:.9;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;max-width:65%}
                main{flex:1;display:flex;align-items:center;justify-content:center;background:#000}
                video{width:100%;height:100%;max-height:calc(100vh - 54px);background:#000}
              </style>
            </head>
            <body>
              <header>
                <div class="brand">MS Player TV Cast</div>
                <div class="title">$safeTitle</div>
              </header>
              <main>
                <video id="v" controls autoplay playsinline src="$streamSrc"></video>
              </main>
            </body>
            </html>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val headers = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: text/html; charset=utf-8\r\n")
            append("Content-Length: ${html.size}\r\n")
            append("Cache-Control: no-cache\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray())
        out.write(html)
        out.flush()
    }

    private fun serveVideoStream(out: BufferedOutputStream, headOnly: Boolean, rangeHeader: String?) {
        val uriStr = activeVideoUri ?: return
        val uri = Uri.parse(uriStr)

        if (activeIsOnline && uriStr.startsWith("http", ignoreCase = true)) {
            val redirect = "HTTP/1.1 302 Found\r\nLocation: $uriStr\r\nConnection: close\r\n\r\n"
            out.write(redirect.toByteArray())
            out.flush()
            return
        }

        val totalSize = queryLocalLength(uri)
        val mime = activeMimeType.ifBlank { "video/mp4" }

        var start = 0L
        var end = if (totalSize > 0L) totalSize - 1L else -1L
        var partial = false

        if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=", ignoreCase = true) && totalSize > 0L) {
            val spec = rangeHeader.substringAfter("bytes=").substringBefore(',').trim()
            val dash = spec.indexOf('-')
            if (dash >= 0) {
                val sStr = spec.substring(0, dash).trim()
                val eStr = spec.substring(dash + 1).trim()
                val parsedStart = sStr.toLongOrNull()
                val parsedEnd = eStr.toLongOrNull()
                if (parsedStart != null) {
                    start = parsedStart.coerceIn(0L, totalSize - 1L)
                    end = (parsedEnd ?: (totalSize - 1L)).coerceIn(start, totalSize - 1L)
                    partial = true
                }
            }
        }

        val contentLength = if (totalSize > 0L && end >= start) (end - start + 1L) else -1L

        val headers = buildString {
            append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
            append("Content-Type: $mime\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            if (contentLength >= 0L) {
                append("Content-Length: $contentLength\r\n")
            }
            if (partial && totalSize > 0L) {
                append("Content-Range: bytes $start-$end/$totalSize\r\n")
            }
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray())
        out.flush()

        if (headOnly) return

        val input = openLocalInputStream(uri) ?: return
        input.use { stream ->
            if (start > 0L) {
                var toSkip = start
                while (toSkip > 0L) {
                    val skipped = stream.skip(toSkip)
                    if (skipped <= 0L) break
                    toSkip -= skipped
                }
            }
            val buffer = ByteArray(64 * 1024)
            var remaining = if (contentLength >= 0L) contentLength else Long.MAX_VALUE
            while (remaining > 0L) {
                val maxRead = minOf(buffer.size.toLong(), remaining).toInt()
                val read = stream.read(buffer, 0, maxRead)
                if (read <= 0) break
                out.write(buffer, 0, read)
                remaining -= read
            }
            out.flush()
        }
    }

    private fun openLocalInputStream(uri: Uri) = when (uri.scheme?.lowercase(Locale.US)) {
        "file" -> uri.path?.let { FileInputStream(File(it)) }
        else -> appContext.contentResolver.openInputStream(uri)
    }

    private fun queryLocalLength(uri: Uri): Long {
        if (uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank()) {
            return File(uri.path!!).length()
        }
        return runCatching {
            appContext.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        }.getOrDefault(-1L)
    }

    private fun discoverDlnaSmartTvs() {
        discoveryJob?.cancel()
        discoveryJob = scope.launch {
            _state.update { it.copy(isDiscovering = true) }
            val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val multicastLock = runCatching {
                wifiManager?.createMulticastLock("ms_player_tv_cast")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }.getOrNull()

            val locations = linkedSetOf<String>()
            try {
                DatagramSocket().use { socket ->
                    socket.soTimeout = 1400
                    val searchPayload = (
                        "M-SEARCH * HTTP/1.1\r\n" +
                            "HOST: $SSDP_ADDR:$SSDP_PORT\r\n" +
                            "MAN: \"ssdp:discover\"\r\n" +
                            "MX: 2\r\n" +
                            "ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n"
                        ).toByteArray(Charsets.UTF_8)

                    val group = InetAddress.getByName(SSDP_ADDR)
                    val packet = DatagramPacket(searchPayload, searchPayload.size, group, SSDP_PORT)
                    repeat(2) {
                        runCatching { socket.send(packet) }
                    }

                    val deadline = System.currentTimeMillis() + 3000L
                    val buf = ByteArray(2048)
                    while (System.currentTimeMillis() < deadline && isActive) {
                        val resp = DatagramPacket(buf, buf.size)
                        try {
                            socket.receive(resp)
                            val text = String(resp.data, 0, resp.length, Charsets.UTF_8)
                            val loc = text.lines()
                                .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
                                ?.substringAfter(':')
                                ?.trim()
                            if (!loc.isNullOrBlank() && loc.startsWith("http", ignoreCase = true)) {
                                locations.add(loc)
                            }
                        } catch (_: Exception) {
                            break
                        }
                    }
                }

                val devices = locations.mapNotNull { loc -> fetchDlnaDeviceDescription(loc) }
                _state.update {
                    it.copy(
                        isDiscovering = false,
                        discoveredDevices = devices
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "DLNA SSDP discovery ended: ${e.message}")
                _state.update { it.copy(isDiscovering = false) }
            } finally {
                runCatching { if (multicastLock?.isHeld == true) multicastLock.release() }
            }
        }
    }

    private fun fetchDlnaDeviceDescription(locationUrl: String): CastTvDevice? {
        return runCatching {
            val url = URL(locationUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 2500
                readTimeout = 2500
            }
            val xml = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()

            val friendlyName = extractXmlTag(xml, "friendlyName") ?: "Smart TV"
            val modelName = extractXmlTag(xml, "modelName") ?: "DLNA Media Renderer"
            val serviceBlock = Regex(
                "<service>.*?AVTransport:1.*?</service>",
                setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
            ).find(xml)?.value ?: return null
            val rawControl = extractXmlTag(serviceBlock, "controlURL") ?: return null
            val resolvedControl = URL(url, rawControl).toString()

            CastTvDevice(
                id = locationUrl,
                friendlyName = friendlyName,
                modelName = modelName,
                locationUrl = locationUrl,
                avTransportControlUrl = resolvedControl
            )
        }.getOrNull()
    }

    private suspend fun sendAvTransportSoap(controlUrl: String, action: String, innerBody: String) =
        withContext(Dispatchers.IO) {
            val soapEnvelope = """
                <?xml version="1.0" encoding="utf-8"?>
                <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
                  <s:Body>
                    <u:$action xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
                      $innerBody
                    </u:$action>
                  </s:Body>
                </s:Envelope>
            """.trimIndent().toByteArray(Charsets.UTF_8)

            val conn = (URL(controlUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 4000
                readTimeout = 4000
                setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
                setRequestProperty("SOAPACTION", "\"urn:schemas-upnp-org:service:AVTransport:1#$action\"")
                setRequestProperty("Content-Length", soapEnvelope.size.toString())
            }
            conn.outputStream.use { it.write(soapEnvelope) }
            val code = conn.responseCode
            conn.disconnect()
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
        }

    fun findLocalWifiIpv4(): String? {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            var fallback: String? = null
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val name = nif.name.lowercase(Locale.US)
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan")) {
                            return ip
                        }
                        if (fallback == null) fallback = ip
                    }
                }
            }
            fallback
        }.getOrNull()
    }

    private fun extractXmlTag(xml: String, tag: String): String? {
        val m = Regex("<$tag[^>]*>(.*?)</$tag>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .find(xml)
        return m?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun xmlEscape(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun htmlEscape(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
