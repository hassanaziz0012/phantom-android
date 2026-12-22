package me.hassandev.phantom.data.sheet

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import me.hassandev.phantom.data.AppJson

data class SheetInfo(val title: String, val tabs: List<String>)

/** One cell to write. [range] is A1 notation with its tab: 'Ideas'!F12. */
data class CellWrite(val range: String, val value: String)

/** The few Sheets calls the app makes. Text always goes in RAW, so "=" never becomes a formula. */
interface SheetsApi {
    suspend fun info(sheetId: String): SheetInfo
    /** Each tab's cells as displayed, row 1 first. */
    suspend fun read(sheetId: String, tabs: List<String>): Map<String, List<List<String>>>
    suspend fun write(sheetId: String, cells: List<CellWrite>)
    suspend fun append(sheetId: String, tab: String, values: List<String>)
}

/** Where access tokens come from. */
interface TokenSource {
    /** A token that works now. Throws [AuthRequiredException] when the user has to sign in, IOException when offline. */
    suspend fun token(): String
    /** Google refused [token]: forget it so the next [token] call gets a new one. */
    suspend fun invalidate(token: String)
}

/** Google needs the user: signed out, access removed, or never granted. */
class AuthRequiredException(message: String = "Sign in with Google again.") : Exception(message)

/** Google answered with an error. Rate limits and server errors are worth another try later. */
class SheetsHttpException(val code: Int, message: String) : IOException(message) {
    val isTemporary: Boolean get() = code == 429 || code == 408 || code >= 500
}

data class HttpRequest(val method: String, val url: String, val token: String, val body: String? = null)
data class HttpResponse(val code: Int, val body: String)

fun interface HttpTransport {
    suspend fun send(request: HttpRequest): HttpResponse
}

object UrlConnectionTransport : HttpTransport {
    override suspend fun send(request: HttpRequest): HttpResponse = withContext(Dispatchers.IO) {
        require(request.url.startsWith("https://")) { "Only https addresses" }
        val conn = URI(request.url).toURL().openConnection() as HttpURLConnection
        try {
            conn.requestMethod = request.method
            conn.connectTimeout = 15_000
            conn.readTimeout = 45_000
            conn.setRequestProperty("Authorization", "Bearer ${request.token}")
            conn.setRequestProperty("Accept", "application/json")
            if (request.body != null) {
                conn.doOutput = true
                val body = request.body.toByteArray()
                // Without a fixed length Android keeps the body and quietly sends it again when a connection
                // breaks: an appended row that had landed would be there twice. The queue checks before it retries.
                conn.setFixedLengthStreamingMode(body.size)
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(body) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            HttpResponse(code, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
        } finally {
            conn.disconnect()
        }
    }
}

class HttpSheetsApi(private val tokens: TokenSource, private val http: HttpTransport = UrlConnectionTransport) : SheetsApi {

    override suspend fun info(sheetId: String): SheetInfo {
        val json = call("GET", "${base(sheetId)}?fields=properties.title,sheets.properties.title")
        return SheetInfo(
            title = json["properties"]?.jsonObject?.get("title")?.jsonPrimitive?.contentOrNull.orEmpty(),
            tabs = json["sheets"]?.jsonArray.orEmpty().mapNotNull {
                it.jsonObject["properties"]?.jsonObject?.get("title")?.jsonPrimitive?.contentOrNull
            },
        )
    }

    override suspend fun read(sheetId: String, tabs: List<String>): Map<String, List<List<String>>> {
        if (tabs.isEmpty()) return emptyMap()
        val ranges = tabs.joinToString("&") { "ranges=" + encode(quotedTab(it)) }
        val json = call("GET", "${base(sheetId)}/values:batchGet?majorDimension=ROWS&valueRenderOption=FORMATTED_VALUE&$ranges")
        val answers = json["valueRanges"]?.jsonArray.orEmpty()
        if (answers.size != tabs.size) throw IOException("Google left out part of the sheet.")
        // Google answers in the order asked.
        return tabs.zip(answers).associate { (tab, answer) -> tab to grid(answer.jsonObject["values"] as? JsonArray) }
    }

    override suspend fun write(sheetId: String, cells: List<CellWrite>) {
        val body = buildJsonObject {
            put("valueInputOption", "RAW")
            putJsonArray("data") {
                cells.forEach { cell ->
                    addJsonObject {
                        put("range", cell.range)
                        putJsonArray("values") { addJsonArray { add(cell.value) } }
                    }
                }
            }
        }
        call("POST", "${base(sheetId)}/values:batchUpdate", body)
    }

    override suspend fun append(sheetId: String, tab: String, values: List<String>) {
        val body = buildJsonObject {
            putJsonArray("values") { addJsonArray { values.forEach { add(it) } } }
        }
        val range = encode(quotedTab(tab) + "!A1")
        call("POST", "${base(sheetId)}/values/$range:append?valueInputOption=RAW&insertDataOption=INSERT_ROWS", body)
    }

    private suspend fun call(method: String, url: String, body: JsonObject? = null): JsonObject {
        val token = tokens.token()
        var response = http.send(HttpRequest(method, url, token, body?.toString()))
        if (response.code == 401) {
            tokens.invalidate(token)
            response = http.send(HttpRequest(method, url, tokens.token(), body?.toString()))
            if (response.code == 401) throw AuthRequiredException()
        }
        if (response.code !in 200..299) throw SheetsHttpException(response.code, errorMessage(response, writing = method != "GET"))
        return runCatching { AppJson.parseToJsonElement(response.body).jsonObject }.getOrElse { throw IOException("Google's answer made no sense.", it) }
    }

    private fun errorMessage(r: HttpResponse, writing: Boolean): String = when (r.code) {
        403 -> when {
            // "insufficientPermissions" also comes with a sheet that isn't shared, so go by the scopes.
            "authentication scopes" in r.body || "SCOPE_INSUFFICIENT" in r.body -> "Phantom wasn't allowed to use Google Sheets. Sign in again and tick every box."
            "SERVICE_DISABLED" in r.body || "accessNotConfigured" in r.body -> "The Google Sheets API is turned off in Phantom's Google Cloud project."
            writing -> "This Google account can't edit the sheet."
            else -> "This Google account can't open the sheet."
        }
        404 -> "Google can't find this sheet. Check the link in Settings."
        429 -> "Google is limiting requests right now."
        else -> runCatching {
            AppJson.parseToJsonElement(r.body).jsonObject["error"]!!.jsonObject["message"]!!.jsonPrimitive.content
        }.getOrDefault("Google answered ${r.code}.")
    }

    private fun base(sheetId: String) = "https://sheets.googleapis.com/v4/spreadsheets/${encode(sheetId)}"
    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
    private fun grid(values: JsonArray?): List<List<String>> = values.orEmpty().map { row ->
        row.jsonArray.map { cell -> if (cell is JsonNull) "" else (cell as? JsonPrimitive)?.content.orEmpty() }
    }
}

private val sheetLink = Regex("""/spreadsheets/(?:u/\d+/)?d/([A-Za-z0-9_-]{20,})""")
private val bareId = Regex("""[A-Za-z0-9_-]{30,}""")

/** The sheet's ID from a pasted link (or the ID itself), or null when it's something else. */
fun parseSheetLink(text: String): String? {
    val clean = text.trim()
    return sheetLink.find(clean)?.groupValues?.get(1) ?: clean.takeIf { bareId.matches(it) }
}
