package me.hassandev.phantom.data

import kotlinx.coroutines.test.runTest
import me.hassandev.phantom.data.sheet.AuthRequiredException
import me.hassandev.phantom.data.sheet.CellWrite
import me.hassandev.phantom.data.sheet.HttpRequest
import me.hassandev.phantom.data.sheet.HttpResponse
import me.hassandev.phantom.data.sheet.HttpSheetsApi
import me.hassandev.phantom.data.sheet.SheetsHttpException
import me.hassandev.phantom.data.sheet.TokenSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class HttpSheetsApiTest {
    private val sent = mutableListOf<HttpRequest>()
    private val dropped = mutableListOf<String>()
    private val tokens = object : TokenSource {
        override suspend fun token() = "token-${dropped.size}"
        override suspend fun invalidate(token: String) { dropped += token }
    }
    private fun api(vararg answers: HttpResponse) = answers.iterator().let { next -> HttpSheetsApi(tokens) { sent += it; next.next() } }

    @Test fun readsTabsInTheOrderAsked() = runTest {
        val json = """{"valueRanges":[{"range":"x","values":[["Idea"],["=not a formula",7,true]]},{"range":"y"}]}"""
        val grids = api(HttpResponse(200, json)).read("id", listOf("Ideas", "Ideas Archive"))
        assertEquals(listOf(listOf("Idea"), listOf("=not a formula", "7", "true")), grids["Ideas"])
        assertEquals(emptyList<List<String>>(), grids["Ideas Archive"])
        assertTrue(sent.single().url.endsWith("&ranges=%27Ideas%27&ranges=%27Ideas%20Archive%27"))
    }

    @Test fun writesTextRaw() = runTest {
        api(HttpResponse(200, "{}")).write("id", listOf(CellWrite("'Written'!A2", "=SUM(\"a\")\nb")))
        assertEquals("""{"valueInputOption":"RAW","data":[{"range":"'Written'!A2","values":[["=SUM(\"a\")\nb"]]}]}""", sent.single().body)
    }

    @Test fun appendsRawAsNewRows() = runTest {
        api(HttpResponse(200, "{}")).append("id", "Ideas", listOf("=a", ""))
        assertTrue(sent.single().url.endsWith("/values/%27Ideas%27%21A1:append?valueInputOption=RAW&insertDataOption=INSERT_ROWS"))
        assertEquals("""{"values":[["=a",""]]}""", sent.single().body)
    }

    @Test fun anExpiredTokenIsReplacedOnce() = runTest {
        api(HttpResponse(401, ""), HttpResponse(200, "{}")).info("id")
        assertEquals(listOf("token-0", "token-1"), sent.map { it.token })
        try {
            api(HttpResponse(401, ""), HttpResponse(401, "")).info("id")
            fail()
        } catch (_: AuthRequiredException) {}
    }

    @Test fun errorsSayWhetherToTryAgain() = runTest {
        suspend fun failure(code: Int, body: String = "") = try { api(HttpResponse(code, body)).info("id"); null } catch (e: SheetsHttpException) { e }!!
        assertTrue(failure(429).isTemporary && failure(503).isTemporary)
        assertFalse(failure(404).isTemporary || failure(400).isTemporary)
        val refused = """{"error":{"code":403,"message":"The caller does not have permission","status":"PERMISSION_DENIED"}}"""
        assertEquals("This Google account can't open the sheet.", failure(403, refused).message)
        val write = try { api(HttpResponse(403, refused)).write("id", emptyList()); null } catch (e: SheetsHttpException) { e }
        assertEquals("This Google account can't edit the sheet.", write!!.message)
        assertTrue("tick every box" in failure(403, """{"error":{"message":"Request had insufficient authentication scopes."}}""").message!!)
        assertTrue("turned off" in failure(403, """{"error":{"details":[{"reason":"SERVICE_DISABLED"}]}}""").message!!)
        assertEquals("Bad range", failure(400, """{"error":{"message":"Bad range"}}""").message)
    }
}
