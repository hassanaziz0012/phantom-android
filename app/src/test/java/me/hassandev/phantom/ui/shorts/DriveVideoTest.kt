package me.hassandev.phantom.ui.shorts

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSourceUtil
import androidx.media3.datasource.DataSpec
import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import me.hassandev.phantom.data.sheet.AuthRequiredException
import me.hassandev.phantom.data.sheet.TokenSource
import me.hassandev.phantom.ui.shorts.video.DriveDataSource
import me.hassandev.phantom.ui.shorts.video.DriveException
import me.hassandev.phantom.ui.shorts.video.DriveHttp
import me.hassandev.phantom.ui.shorts.video.ShortVideos
import me.hassandev.phantom.ui.shorts.video.VideoProblem
import me.hassandev.phantom.ui.shorts.video.videoProblem
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class DriveVideoTest {
    private val video = ByteArray(50_000) { (it * 31).toByte() }
    private val drive = FakeDrive(video)
    private val tokens = FakeTokens()
    private val servers = mutableListOf(drive.server)
    private var videos: ShortVideos? = null

    @After fun close() {
        servers.forEach { it.close() }
        videos?.cache?.release()
    }

    private fun server(answer: (Seen) -> Answer) = FakeServer(answer).also { servers += it }
    private fun http(base: String = drive.base) = DriveHttp(tokens, base)
    private fun read(base: String = drive.base, position: Long = 0, length: Long = C.LENGTH_UNSET.toLong()): ByteArray {
        val http = http(base)
        val source = DriveDataSource(http)
        try {
            source.open(DataSpec(Uri.parse(http.mediaUrl("abc")), position, length))
            return DataSourceUtil.readToEnd(source)
        } finally {
            source.close()
        }
    }
    private fun kindOf(block: () -> Unit) = assertThrows(DriveException::class.java) { block() }.kind

    @Test fun sendsTheTokenInTheHeaderOnly() {
        assertArrayEquals(video, read())
        val request = drive.server.seen.single()
        assertEquals("Bearer token-0", request.auth)
        assertEquals("/files/abc?alt=media", request.path)
        assertNull(request.range)
    }

    @Test fun readsFromAnyPosition() {
        assertArrayEquals(video.copyOfRange(40_000, 50_000), read(position = 40_000))
        assertArrayEquals(video.copyOfRange(100, 300), read(position = 100, length = 200))
        assertEquals(listOf("bytes=40000-", "bytes=100-299"), drive.server.seen.map { it.range })
    }

    @Test fun copesWithAServerThatIgnoresTheRange() {
        val whole = server { Answer(200, video) }
        assertArrayEquals(video.copyOfRange(49_000, 50_000), read(whole.url, position = 49_000))
        assertArrayEquals(video.copyOfRange(9_000, 9_010), read(whole.url, position = 9_000, length = 10))
    }

    @Test fun theEndIsNotAnErrorButBeyondItIs() {
        assertEquals(0, read(position = 50_000).size)
        val e = assertThrows(DataSourceException::class.java) { read(position = 50_001) }
        assertEquals(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE, e.reason)
    }

    @Test fun aCutConnectionIsAnErrorNotAShorterVideo() {
        val cut = server { Answer(200, video.copyOf(1_000), claimedLength = 50_000) }
        assertThrows(IOException::class.java) { read(cut.url) }
    }

    @Test fun replacesAnExpiredTokenOnce() {
        drive.validToken = "token-1"
        assertArrayEquals(video, read())
        assertEquals(listOf("token-0"), tokens.dropped)
        assertEquals(listOf("Bearer token-0", "Bearer token-1"), drive.server.seen.map { it.auth })

        drive.validToken = "none"
        assertEquals(DriveException.Kind.SignIn, kindOf { read() })
        assertEquals("one more try, not a loop", 4, drive.server.seen.size)
    }

    @Test fun neverSendsTheTokenToAnotherHost() {
        val other = server { slice(video, it.range) }
        val home = server { Answer(302, headers = mapOf("Location" to other.url + "download")) }
        assertArrayEquals(video.copyOfRange(5, 15), read(home.url, position = 5, length = 10))
        assertEquals("Bearer token-0", home.seen.single().auth)
        assertNull(other.seen.single().auth)
        assertEquals("bytes=5-14", other.seen.single().range)
        assertFalse(other.seen.single().headers.values.any { "token" in it })
    }

    @Test fun followsARedirectOnItsOwnHostWithTheToken() {
        val home = server { if (it.path == "/moved") slice(video, it.range) else Answer(307, headers = mapOf("Location" to "/moved")) }
        assertArrayEquals(video.copyOfRange(10, 20), read(home.url, position = 10, length = 10))
        assertEquals(listOf("Bearer token-0", "Bearer token-0"), home.seen.map { it.auth })
        assertEquals(listOf("bytes=10-19", "bytes=10-19"), home.seen.map { it.range })
    }

    @Test fun givesUpOnARedirectLoop() {
        val home = server { Answer(302, headers = mapOf("Location" to "/again")) }
        assertEquals(DriveException.Kind.Other, kindOf { read(home.url) })
    }

    @Test fun tellsProblemsApart() {
        fun problem(code: Int, body: String = ""): VideoProblem {
            val s = server { Answer(code, body.toByteArray()) }
            return videoProblem(assertThrows(IOException::class.java) { read(s.url) })
        }
        assertEquals(VideoProblem.Gone, problem(404))
        assertEquals(VideoProblem.NoAccess, problem(403))
        assertEquals(VideoProblem.Busy, problem(403, """{"reason":"userRateLimitExceeded"}"""))
        assertEquals(VideoProblem.Busy, problem(503))
        assertEquals(VideoProblem.SignIn, problem(401))
        assertEquals(VideoProblem.Offline, videoProblem(assertThrows(IOException::class.java) { read("http://127.0.0.1:1/") }))
        assertEquals(VideoProblem.CantPlay, videoProblem(PlaybackException("x", null, PlaybackException.ERROR_CODE_DECODING_FAILED)))
        assertEquals(VideoProblem.Damaged, videoProblem(PlaybackException("x", null, PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED)))

        val signedOut = object : TokenSource {
            override suspend fun token(): String = throw AuthRequiredException()
            override suspend fun invalidate(token: String) = Unit
        }
        assertEquals(DriveException.Kind.SignIn, kindOf { DriveHttp(signedOut, drive.base).file("abc") })
    }

    @Test fun aTrashedFileIsGone() {
        val s = server { Answer(200, """{"md5Checksum":"x","trashed":true}""".toByteArray()) }
        assertEquals(DriveException.Kind.NotFound, kindOf { http(s.url).file("abc") })
    }

    // The cache

    private fun videos() = ApplicationProvider.getApplicationContext<Context>().let { app ->
        shadowOf(app.getSystemService(ConnectivityManager::class.java)).setActiveNetworkInfo(null)
        ShortVideos(app, tokens, CoroutineScope(Dispatchers.Default), http = http()).also { videos = it }
    }

    private fun ShortVideos.fetch(id: String) = runBlocking {
        download(resolve(id))!!.cache()
    }

    @Test fun aShortRenderedAgainDropsTheOldCopy() = runBlocking {
        val v = videos()
        v.fetch("abc")
        assertEquals(setOf("abc:v1"), v.cache.keys)
        assertEquals(50_000, v.cache.cacheSpace)

        drive.md5 = "v2"
        assertEquals("abc:v2", v.resolve("abc").localConfiguration!!.customCacheKey)
        assertFalse("abc:v1" in v.cache.keys)
    }

    @Test fun offlineTheSavedCopyPlaysAndOthersDont() = runBlocking {
        val v = videos()
        v.fetch("abc")
        drive.server.close()
        assertEquals("abc:v1", v.resolve("abc").localConfiguration!!.customCacheKey)
        assertEquals(VideoProblem.Offline, videoProblem(runCatching { v.resolve("other") }.exceptionOrNull()!!))
    }

    @Test fun aDeletedShortLeavesThePhoneToo() = runBlocking {
        val v = videos()
        v.fetch("abc")
        drive.status = 404
        assertEquals(VideoProblem.Gone, videoProblem(runCatching { v.resolve("abc") }.exceptionOrNull()!!))
        assertTrue(v.cache.keys.isEmpty())
    }

    @Test fun signingOutRemovesEveryVideo() = runBlocking {
        val v = videos()
        v.fetch("abc")
        v.fetch("def")
        v.clear()
        assertEquals(0, v.cache.cacheSpace)
    }
}
