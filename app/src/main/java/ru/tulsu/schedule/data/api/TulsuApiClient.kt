package ru.tulsu.schedule.data.api

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import ru.tulsu.schedule.data.model.CalendarEvent
import ru.tulsu.schedule.data.model.DateBounds
import ru.tulsu.schedule.data.model.DictionaryItem
import ru.tulsu.schedule.data.model.Lesson
import ru.tulsu.schedule.data.model.MarkItem
import ru.tulsu.schedule.data.model.TimeSlot
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class TulsuApiClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
    private val gson: Gson = Gson()
) {
    companion object {
        private const val SCHEDULE_BASE_URL = "https://tulsu.ru/schedule/queries/"
        private const val PROGRESS_BASE_URL = "https://tulsu.ru/progress/queries/"
        private const val TULSU_SEARCH_URL = "https://tulsu.ru/polytech/search"
        private const val USER_AGENT = "TulsuScheduleApp/2.0 (Android)"

        private val EMPLOYEES_SECTION_REGEX = Regex(
            """<h3>\s*Сотрудники\s*</h3>\s*<ul>(.*?)</ul>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        private val EMPLOYEE_HREF_REGEX = Regex(
            """href="(https?://tulsu\.ru/employees/\d+)"""",
            RegexOption.IGNORE_CASE
        )
        private val PROFILE_ROW_REGEX = Regex(
            """<div class="flex-shrink-0">\s*<span>(.*?)</span>\s*</div>\s*<div class="flex-grow-1[^"]*">\s*<p class="card-text">(.*?)</p>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
        private val MULTI_SPACE_REGEX = Regex("""\s+""")
        private val HEX_ENTITY_REGEX = Regex("""&#x([0-9a-fA-F]+);""")
        private val DEC_ENTITY_REGEX = Regex("""&#(\d+);""")

        fun buildTeacherSearchFallbackUrl(teacherName: String): String {
            val encoded = URLEncoder.encode(teacherName.trim(), "UTF-8")
            return "$TULSU_SEARCH_URL?text=$encoded&accurate=on"
        }
    }

    suspend fun searchDictionaries(term: String): Result<List<DictionaryItem>> = withContext(Dispatchers.IO) {
        try {
            val url = (SCHEDULE_BASE_URL + "GetDictionaries.php").toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("term", term)
                ?.build() ?: return@withContext Result.failure(IOException("Invalid URL"))

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IOException("HTTP error code: ${response.code}"))
                }
                val body = response.body?.string().orEmpty()
                val type = object : TypeToken<List<DictionaryItem>>() {}.type
                val items: List<DictionaryItem> = gson.fromJson(body, type) ?: emptyList()
                Result.success(items)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getDateBounds(searchValue: String): Result<DateBounds> = withContext(Dispatchers.IO) {
        try {
            val url = (SCHEDULE_BASE_URL + "GetDates.php").toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("search_value", searchValue)
                ?.build() ?: return@withContext Result.failure(IOException("Invalid URL"))

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IOException("HTTP error code: ${response.code}"))
                }
                val body = response.body?.string().orEmpty()
                val bounds = gson.fromJson(body, DateBounds::class.java)
                Result.success(bounds)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getTimeGroups(searchField: String, searchValue: String): Result<List<TimeSlot>> = withContext(Dispatchers.IO) {
        try {
            val url = (SCHEDULE_BASE_URL + "GetTimeGroups.php").toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("search_field", searchField)
                ?.addQueryParameter("search_value", searchValue)
                ?.build() ?: return@withContext Result.failure(IOException("Invalid URL"))

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IOException("HTTP error code: ${response.code}"))
                }
                val body = response.body?.string().orEmpty()
                val type = object : TypeToken<List<TimeSlot>>() {}.type
                val items: List<TimeSlot> = gson.fromJson(body, type) ?: emptyList()
                Result.success(items)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getSchedule(searchField: String, searchValue: String): Result<List<Lesson>> = withContext(Dispatchers.IO) {
        try {
            val url = (SCHEDULE_BASE_URL + "GetSchedule.php").toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("search_field", searchField)
                ?.addQueryParameter("search_value", searchValue)
                ?.build() ?: return@withContext Result.failure(IOException("Invalid URL"))

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IOException("HTTP error: ${response.code}"))
                }
                val body = response.body?.string().orEmpty()
                val type = object : TypeToken<List<Lesson>>() {}.type
                val items: List<Lesson> = gson.fromJson(body, type) ?: emptyList()
                Result.success(items)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getCalendar(searchValue: String): Result<List<CalendarEvent>> = withContext(Dispatchers.IO) {
        try {
            val url = (SCHEDULE_BASE_URL + "GetCalendar.php").toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("search_value", searchValue)
                ?.build() ?: return@withContext Result.failure(IOException("Invalid URL"))

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IOException("HTTP error: ${response.code}"))
                }
                val body = response.body?.string().orEmpty()
                val type = object : TypeToken<List<CalendarEvent>>() {}.type
                val items: List<CalendarEvent> = gson.fromJson(body, type) ?: emptyList()
                Result.success(items)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getAnnouncement(): Result<String?> = withContext(Dispatchers.IO) {
        try {
            val url = (SCHEDULE_BASE_URL + "GetInfo.php").toHttpUrlOrNull()
                ?: return@withContext Result.failure(IOException("Invalid URL"))
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string()?.trim()
                if (body.isNullOrEmpty()) {
                    Result.success(null)
                } else {
                    Result.success(body)
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getMarks(affair: String, group: String): Result<List<MarkItem>> = withContext(Dispatchers.IO) {
        try {
            val url = (PROGRESS_BASE_URL + "GetMarks.php").toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("PERSONALAFFAIR", affair.trim())
                ?.addQueryParameter("GROUP_TITLE", group.trim())
                ?.build() ?: return@withContext Result.failure(IOException("Invalid URL"))

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string()?.trim().orEmpty()
                if (!response.isSuccessful) {
                    val msg = body.ifBlank { "HTTP error: ${response.code}" }
                    return@withContext Result.failure(IOException(msg))
                }
                if (body.isEmpty() || body == "[]") {
                    return@withContext Result.success(emptyList())
                }
                if (!body.startsWith("[")) {
                    return@withContext Result.failure(IOException(body))
                }
                val type = object : TypeToken<List<MarkItem>>() {}.type
                val items: List<MarkItem> = gson.fromJson(body, type) ?: emptyList()
                Result.success(items)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Searches tulsu.ru/polytech/search for the teacher and extracts their direct
     * https://tulsu.ru/employees/<id> profile URL if present.
     */
    suspend fun findTeacherProfileUrl(teacherName: String): String? = withContext(Dispatchers.IO) {
        try {
            val cleanName = teacherName.trim()
            if (cleanName.isEmpty()) return@withContext null

            val url = TULSU_SEARCH_URL.toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("text", cleanName)
                ?.addQueryParameter("accurate", "on")
                ?.build() ?: return@withContext null

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val html = response.body?.string().orEmpty()

                val sectionMatch = EMPLOYEES_SECTION_REGEX.find(html)
                if (sectionMatch != null) {
                    val sectionHtml = sectionMatch.groupValues[1]
                    val linkMatch = EMPLOYEE_HREF_REGEX.find(sectionHtml)
                    if (linkMatch != null) {
                        return@withContext linkMatch.groupValues[1]
                    }
                }
                // Fallback: look anywhere in page for employees/<id>
                EMPLOYEE_HREF_REGEX.find(html)?.groupValues?.getOrNull(1)
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Fetches official employee metadata (Должность, Учёная степень, Подразделение, etc.)
     * from a https://tulsu.ru/employees/<id> profile page.
     */
    suspend fun fetchTeacherProfileDetails(profileUrl: String): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        try {
            if (!profileUrl.contains("/employees/")) return@withContext emptyList()
            val url = profileUrl.toHttpUrlOrNull() ?: return@withContext emptyList()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext emptyList()
                val html = response.body?.string().orEmpty()

                val results = mutableListOf<Pair<String, String>>()
                for (match in PROFILE_ROW_REGEX.findAll(html)) {
                    val label = cleanHtmlText(match.groupValues[1])
                    val rawVal = match.groupValues[2]
                    // If multiple <a> tags (e.g. multiple departments), join with ", "
                    val linkMatches = Regex("""<a[^>]*>(.*?)</a>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                        .findAll(rawVal)
                        .map { cleanHtmlText(it.groupValues[1]) }
                        .filter { it.isNotEmpty() }
                        .toList()
                    val value = if (linkMatches.size > 1) {
                        linkMatches.joinToString(", ")
                    } else {
                        cleanHtmlText(rawVal)
                    }
                    if (label.isNotEmpty() && value.isNotEmpty()) {
                        results.add(label to value)
                    }
                }
                results
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun cleanHtmlText(raw: String): String {
        var text = raw
            .replace(HTML_TAG_REGEX, " ")
            .replace("&nbsp;", " ")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&laquo;", "«")
            .replace("&raquo;", "»")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")

        // Decode hex HTML entities (e.g. &#x76; -> 'v', used by tulsu.ru to obfuscate emails)
        text = HEX_ENTITY_REGEX.replace(text) { match ->
            val code = match.groupValues[1].toIntOrNull(16)
            if (code != null) code.toChar().toString() else match.value
        }
        // Decode decimal HTML entities (e.g. &#64; -> '@', &#114; -> 'r')
        text = DEC_ENTITY_REGEX.replace(text) { match ->
            val code = match.groupValues[1].toIntOrNull(10)
            if (code != null) code.toChar().toString() else match.value
        }

        return text.replace(MULTI_SPACE_REGEX, " ").trim()
    }
}
