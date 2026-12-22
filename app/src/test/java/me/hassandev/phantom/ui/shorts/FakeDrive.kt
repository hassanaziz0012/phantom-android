package me.hassandev.phantom.ui.shorts

import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import me.hassandev.phantom.data.sheet.TokenSource

class Seen(val path: String, val headers: Map<String, String>) {
    val auth get() = headers["authorization"]
    val range get() = headers["range"]
}

class Answer(val code: Int, val body: ByteArray = ByteArray(0), val headers: Map<String, String> = emptyMap(), val claimedLength: Int = body.size)

/** A web server on this machine, one connection per request. */
class FakeServer(private val answer: (Seen) -> Answer) : Closeable {
    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val url = "http://127.0.0.1:${socket.localPort}/"
    val seen = CopyOnWriteArrayList<Seen>()

    init { thread(isDaemon = true) { while (!socket.isClosed) runCatching { socket.accept().use(::serve) } } }

    private fun serve(s: Socket) {
        val lines = generateSequence(s.getInputStream().bufferedReader()::readLine).takeWhile { it.isNotEmpty() }.toList()
        if (lines.isEmpty()) return
        val headers = lines.drop(1).associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        val request = Seen(lines[0].split(' ')[1], headers).also { seen += it }
        val a = answer(request)
        val head = (listOf("HTTP/1.1 ${a.code} X", "Content-Length: ${a.claimedLength}", "Connection: close") + a.headers.map { "${it.key}: ${it.value}" })
        s.getOutputStream().run { write((head.joinToString("\r\n") + "\r\n\r\n").toByteArray()); write(a.body); flush() }
    }

    override fun close() = socket.close()
}

/** Drive's two calls for one file. [md5] and [content] change together when it's replaced. */
class FakeDrive(var content: ByteArray, var md5: String = "v1") {
    var status = 200
    var validToken = "token-0"
    val server = FakeServer(::answer)
    val base get() = server.url + "files/"

    private fun answer(r: Seen): Answer = when {
        r.auth != "Bearer $validToken" -> Answer(401)
        status != 200 -> Answer(status)
        "alt=media" in r.path -> slice(content, r.range)
        else -> Answer(200, """{"md5Checksum":"$md5","trashed":false}""".toByteArray())
    }
}

fun slice(content: ByteArray, range: String?): Answer {
    val (from, to) = Regex("""bytes=(\d+)-(\d*)""").matchEntire(range ?: return Answer(200, content))!!.destructured
    val start = from.toInt()
    if (start >= content.size) return Answer(416, headers = mapOf("Content-Range" to "bytes */${content.size}"))
    val end = (to.toIntOrNull() ?: Int.MAX_VALUE).coerceAtMost(content.size - 1)
    return Answer(206, content.copyOfRange(start, end + 1), mapOf("Content-Range" to "bytes $start-$end/${content.size}"))
}

/** Hands out token-0, then token-1 once that one is dropped, and so on. */
class FakeTokens : TokenSource {
    val dropped = CopyOnWriteArrayList<String>()
    override suspend fun token() = "token-${dropped.size}"
    override suspend fun invalidate(token: String) { dropped += token }
}
