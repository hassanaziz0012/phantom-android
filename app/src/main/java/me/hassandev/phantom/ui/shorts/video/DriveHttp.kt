package me.hassandev.phantom.ui.shorts.video

import java.io.IOException
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.hassandev.phantom.data.AppJson
import me.hassandev.phantom.data.sheet.AuthRequiredException
import me.hassandev.phantom.data.sheet.TokenSource

/** Google Drive answered, but not with the video. A lost connection is a plain IOException instead. */
class DriveException(val kind: Kind, val code: Int = 0, val contentRange: String? = null, cause: Throwable? = null) :
    IOException("Drive: $kind ($code)", cause) {
    enum class Kind {
        SignIn,
        /** Deleted, or never visible to this account: Drive doesn't say which. */
        NotFound,
        NoAccess,
        /** The asked-for bytes are past the end. */
        BadRange,
        /** Rate limits and server trouble: worth another try. */
        Busy,
        Other,
    }
}

/** The current content of a Drive file. A Short that's rendered again keeps its ID but gets another [md5]. */
data class DriveFile(val id: String, val md5: String)

/**
 * Reads files from Drive with the user's token. The token only ever travels in the Authorization
 * header, and only to [base]'s own host: redirects are followed by hand so another host never sees it.
 * Calls block, so keep them off the main thread.
 */
class DriveHttp(private val tokens: TokenSource, private val base: String = "https://www.googleapis.com/drive/v3/files/") {
    private val home = URI(base)

    fun mediaUrl(fileId: String): String = "$base${encode(fileId)}?alt=media"

    fun file(fileId: String): DriveFile {
        val conn = get("$base${encode(fileId)}?fields=md5Checksum,trashed")
        val json = try {
            AppJson.parseToJsonElement(conn.inputStream.bufferedReader().use { it.readText() }).jsonObject
        } catch (e: IllegalArgumentException) {
            throw DriveException(DriveException.Kind.Other, cause = e)
        } finally {
            conn.disconnect()
        }
        if (json["trashed"]?.jsonPrimitive?.contentOrNull == "true") throw DriveException(DriveException.Kind.NotFound)
        return DriveFile(fileId, json["md5Checksum"]?.jsonPrimitive?.contentOrNull.orEmpty())
    }

    /** A connection with a 2xx answer, ready to read. An expired token is replaced once. The caller disconnects. */
    fun get(url: String, range: String? = null): HttpURLConnection {
        val token = token()
        return try {
            follow(url, range, token)
        } catch (e: DriveException) {
            if (e.code != 401) throw e
            blocking { tokens.invalidate(token) }
            follow(url, range, token())
        }
    }

    private fun follow(start: String, range: String?, token: String): HttpURLConnection {
        var url = URI(start).toURL()
        repeat(MAX_HOPS) {
            val conn = url.openConnection() as HttpURLConnection
            var keep = false
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 15_000
                conn.readTimeout = 20_000
                // Compressed answers would have other byte positions.
                conn.setRequestProperty("Accept-Encoding", "identity")
                if (range != null) conn.setRequestProperty("Range", range)
                if (isHome(url)) conn.setRequestProperty("Authorization", "Bearer $token")
                val code = conn.responseCode
                if (code in 200..299) {
                    keep = true
                    return conn
                }
                if (code !in redirects) throw failure(code, conn)
                val next = conn.getHeaderField("Location")?.let { runCatching { URL(url, it) }.getOrNull() }
                if (next == null || (next.protocol != "https" && next.protocol != home.scheme)) throw DriveException(DriveException.Kind.Other, code)
                url = next
            } finally {
                if (!keep) conn.disconnect()
            }
        }
        throw DriveException(DriveException.Kind.Other, 310)
    }

    private fun isHome(url: URL) =
        url.protocol == home.scheme && url.host.equals(home.host, ignoreCase = true) && url.port.orDefault(url) == home.port.orDefault(url)

    private fun Int.orDefault(url: URL) = if (this == -1) url.defaultPort else this

    private fun failure(code: Int, conn: HttpURLConnection): DriveException {
        val limited = code == 403 && runCatching { conn.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
            .contains("LimitExceeded", ignoreCase = true)
        val kind = when {
            code == 401 -> DriveException.Kind.SignIn
            limited || code == 408 || code == 429 || code >= 500 -> DriveException.Kind.Busy
            code == 403 -> DriveException.Kind.NoAccess
            code == 404 || code == 410 -> DriveException.Kind.NotFound
            code == 416 -> DriveException.Kind.BadRange
            else -> DriveException.Kind.Other
        }
        return DriveException(kind, code, conn.getHeaderField("Content-Range"))
    }

    private fun token(): String = try {
        blocking { tokens.token() }
    } catch (e: AuthRequiredException) {
        throw DriveException(DriveException.Kind.SignIn, cause = e)
    }

    /** The player stops a load by interrupting its thread, and expects an IOException for it. */
    private fun <T> blocking(block: suspend () -> T): T = try {
        runBlocking { block() }
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        throw InterruptedIOException()
    }

    private fun encode(id: String) = URLEncoder.encode(id, "UTF-8")

    private companion object {
        const val MAX_HOPS = 6
        val redirects = setOf(301, 302, 303, 307, 308)
    }
}
