@file:OptIn(UnstableApi::class)

package me.hassandev.phantom.ui.shorts.video

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import java.io.EOFException
import java.io.InputStream
import java.net.HttpURLConnection

/** Lets the player read a Drive file through [DriveHttp], from any position. */
class DriveDataSource(private val http: DriveHttp) : BaseDataSource(/* isNetwork = */ true) {
    private var uri: Uri? = null
    private var connection: HttpURLConnection? = null
    private var stream: InputStream? = null
    private var remaining = C.LENGTH_UNSET.toLong()
    private var started = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        val asked = dataSpec.length != C.LENGTH_UNSET.toLong()
        val range = if (dataSpec.position == 0L && !asked) null
            else "bytes=${dataSpec.position}-" + if (asked) dataSpec.position + dataSpec.length - 1 else ""
        val conn = try {
            http.get(dataSpec.uri.toString(), range)
        } catch (e: DriveException) {
            if (e.kind != DriveException.Kind.BadRange) throw e
            // Asking for what comes right after the last byte is fine: there's just nothing there.
            if (e.contentRange?.substringAfterLast('/')?.toLongOrNull() != dataSpec.position) {
                throw DataSourceException(e, PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
            }
            remaining = 0
            begin(dataSpec)
            return if (asked) dataSpec.length else 0
        }
        connection = conn
        val body = conn.inputStream
        stream = body
        // A server may ignore the range and send everything.
        val skip = if (range != null && conn.responseCode == 200) dataSpec.position else 0L
        skip(body, skip)
        val length = conn.contentLengthLong
        remaining = when {
            asked -> dataSpec.length
            length >= 0 -> length - skip
            else -> C.LENGTH_UNSET.toLong()
        }
        begin(dataSpec)
        return remaining
    }

    private fun begin(dataSpec: DataSpec) {
        started = true
        transferStarted(dataSpec)
    }

    private fun skip(body: InputStream, count: Long) {
        val buffer = ByteArray(8_192)
        var left = count
        while (left > 0) {
            val read = body.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            if (read < 0) throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
            left -= read
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val known = remaining != C.LENGTH_UNSET.toLong()
        val read = stream!!.read(buffer, offset, if (known) minOf(remaining, length.toLong()).toInt() else length)
        if (read < 0) {
            if (known) throw EOFException("The connection closed early")
            return C.RESULT_END_OF_INPUT
        }
        if (known) remaining -= read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        // Not closing the stream first: that could read the rest of the file to reuse the connection.
        connection?.disconnect()
        connection = null
        stream = null
        uri = null
        if (started) {
            started = false
            transferEnded()
        }
    }

    class Factory(private val http: DriveHttp) : DataSource.Factory {
        override fun createDataSource() = DriveDataSource(http)
    }
}
