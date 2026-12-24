package il.elharar.keyboard

import java.net.ServerSocket

/** A tiny local HTTP/1.1 server for tests (one request per connection). Records what it received. */
class FakeAiServer : AutoCloseable {
    private val server = ServerSocket(0)
    @Volatile var status = 200
    @Volatile var reply = ""
    @Volatile var path = ""; @Volatile var auth = ""; @Volatile var googKey = ""; @Volatile var body = ""
    @Volatile var requests = 0
    /** The answer to the request after the next one. */
    @Volatile var later: String? = null
    @Volatile var type = "application/json"
    @Volatile var delayMs = 0L
    val base get() = "http://127.0.0.1:${server.localPort}"

    init {
        Thread {
            while (!server.isClosed) {
                val sock = try { server.accept() } catch (e: Exception) { break }
                sock.use { so ->
                    val inp = so.getInputStream()
                    fun line(): String { val sb = StringBuilder(); while (true) { val c = inp.read(); if (c < 0 || c == '\n'.code) break; if (c != '\r'.code) sb.append(c.toChar()) }; return sb.toString() }
                    path = line().split(' ').getOrElse(1) { "" }
                    var len = 0; auth = ""; googKey = ""
                    while (true) {
                        val h = line(); if (h.isEmpty()) break
                        val k = h.substringBefore(':').trim().lowercase(); val v = h.substringAfter(':').trim()
                        when (k) { "content-length" -> len = v.toInt(); "authorization" -> auth = v; "x-goog-api-key" -> googKey = v }
                    }
                    val b = ByteArray(len); var read = 0
                    while (read < len) { val n = inp.read(b, read, len - read); if (n < 0) break; read += n }
                    body = String(b, Charsets.UTF_8)
                    requests++
                    if (delayMs > 0) Thread.sleep(delayMs)
                    val out = reply.toByteArray(); later?.let { reply = it; later = null }
                    val o = so.getOutputStream()
                    o.write("HTTP/1.1 $status X\r\nContent-Type: $type\r\nContent-Length: ${out.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    o.write(out); o.flush()
                }
            }
        }.apply { isDaemon = true }.start()
    }

    override fun close() = server.close()
}
