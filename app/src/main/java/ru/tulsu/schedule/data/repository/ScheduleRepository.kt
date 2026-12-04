package ru.tulsu.schedule.data.repository

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import ru.tulsu.schedule.data.api.TulsuApiClient
import ru.tulsu.schedule.data.model.CalendarEvent
import ru.tulsu.schedule.data.model.DateBounds
import ru.tulsu.schedule.data.model.DictionaryItem
import ru.tulsu.schedule.data.model.EntityDetailInfo
import ru.tulsu.schedule.data.model.GroupInfo
import ru.tulsu.schedule.data.model.Lesson
import ru.tulsu.schedule.data.model.LessonVariant
import ru.tulsu.schedule.data.model.MarkItem
import ru.tulsu.schedule.data.model.MergedLesson
import ru.tulsu.schedule.data.model.ScheduleDay
import ru.tulsu.schedule.data.model.TermGroup
import ru.tulsu.schedule.data.model.TimeSlot
import ru.tulsu.schedule.data.model.mergeLessonGroups
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class ScheduleRepository(
    private val context: Context,
    private val api: TulsuApiClient = TulsuApiClient(),
    private val gson: Gson = Gson()
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("tulsu_schedule_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_SAVED_QUERY = "saved_query"
        private const val KEY_THEME_MODE = "theme_mode" // "dark" or "light"
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_FAVORITES_ORDERED = "favorites_ordered"
        private const val KEY_CACHED_SCHEDULE_PREFIX = "cache_schedule_"
        private const val KEY_CACHED_CALENDAR_PREFIX = "cache_calendar_"
        private const val KEY_CACHED_BOUNDS_PREFIX = "cache_bounds_"
        private const val KEY_CACHED_TIMESLOTS_PREFIX = "cache_timeslots_"
        private const val KEY_RECENT_QUERIES = "recent_queries"
        private const val KEY_TEACHER_URL_PREFIX = "teacher_url_"

        // Progress keys
        private const val KEY_SAVED_AFFAIR = "progress_affair"
        private const val KEY_SAVED_PROGRESS_GROUP = "progress_group"
        private const val KEY_CACHED_MARKS_PREFIX = "cache_marks_"

        private val teacherUrlMemCache = ConcurrentHashMap<String, String>()
        private val lessonLookupMemCache = ConcurrentHashMap<String, List<Lesson>>()
    }

    var savedQuery: String?
        get() = prefs.getString(KEY_SAVED_QUERY, null)
        set(value) = prefs.edit().putString(KEY_SAVED_QUERY, value).apply()

    var themeMode: String
        get() = prefs.getString(KEY_THEME_MODE, "dark") ?: "dark"
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value).apply()

    var savedAffair: String?
        get() = prefs.getString(KEY_SAVED_AFFAIR, null)
        set(value) = prefs.edit().putString(KEY_SAVED_AFFAIR, value).apply()

    var savedProgressGroup: String?
        get() = prefs.getString(KEY_SAVED_PROGRESS_GROUP, null)
        set(value) = prefs.edit().putString(KEY_SAVED_PROGRESS_GROUP, value).apply()

    fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val activeNetwork = cm.activeNetwork ?: return false
            val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return false
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } else {
            @Suppress("DEPRECATION")
            val networkInfo = cm.activeNetworkInfo
            @Suppress("DEPRECATION")
            networkInfo != null && networkInfo.isConnected
        }
    }

    fun getFavorites(): List<String> {
        val raw = prefs.getString(KEY_FAVORITES_ORDERED, null)
        if (raw != null) {
            val type = object : TypeToken<List<String>>() {}.type
            return try {
                gson.fromJson(raw, type) ?: emptyList()
            } catch (_: Exception) {
                emptyList()
            }
        }
        // One-time migration from legacy unordered StringSet
        val legacy = prefs.getStringSet(KEY_FAVORITES, emptySet())?.toList()?.sorted().orEmpty()
        if (legacy.isNotEmpty()) {
            prefs.edit().putString(KEY_FAVORITES_ORDERED, gson.toJson(legacy)).apply()
        }
        return legacy
    }

    fun isFavorite(query: String): Boolean = getFavorites().contains(query)

    fun toggleFavorite(query: String): Boolean {
        val favs = getFavorites().toMutableList()
        val newState = if (favs.contains(query)) {
            favs.remove(query)
            false
        } else {
            favs.add(0, query)
            true
        }
        prefs.edit().putString(KEY_FAVORITES_ORDERED, gson.toJson(favs)).apply()
        return newState
    }

    fun getRecentQueries(): List<String> {
        val raw = prefs.getString(KEY_RECENT_QUERIES, null) ?: return emptyList()
        val type = object : TypeToken<List<String>>() {}.type
        return try {
            gson.fromJson(raw, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addRecentQuery(query: String) {
        val list = getRecentQueries().toMutableList()
        list.remove(query)
        list.add(0, query)
        if (list.size > 15) {
            list.removeAt(list.size - 1)
        }
        prefs.edit().putString(KEY_RECENT_QUERIES, gson.toJson(list)).apply()
    }

    fun removeRecentQuery(query: String) {
        val list = getRecentQueries().toMutableList()
        list.remove(query)
        prefs.edit().putString(KEY_RECENT_QUERIES, gson.toJson(list)).apply()
    }

    fun clearRecentQueries() {
        prefs.edit().remove(KEY_RECENT_QUERIES).apply()
    }

    suspend fun search(term: String): Result<List<DictionaryItem>> {
        if (!isOnline()) {
            val recents = getRecentQueries().filter { it.contains(term, ignoreCase = true) }
            val items = recents.map { DictionaryItem(value = it, sort = "1") }
            return Result.success(items)
        }
        return api.searchDictionaries(term)
    }

    /**
     * Resolves a direct https://tulsu.ru/employees/<id> link for the teacher,
     * falling back to the TulSU search URL if no exact employee profile is found.
     */
    suspend fun resolveTeacherPageUrl(teacherName: String): String = withContext(Dispatchers.IO) {
        val clean = teacherName.trim()
        if (clean.isEmpty()) return@withContext "https://tulsu.ru"

        teacherUrlMemCache[clean]?.let { return@withContext it }

        val cachedPref = prefs.getString(KEY_TEACHER_URL_PREFIX + clean, null)
        if (!cachedPref.isNullOrBlank()) {
            teacherUrlMemCache[clean] = cachedPref
            return@withContext cachedPref
        }

        if (isOnline()) {
            val direct = api.findTeacherProfileUrl(clean)
            if (!direct.isNullOrBlank()) {
                teacherUrlMemCache[clean] = direct
                prefs.edit().putString(KEY_TEACHER_URL_PREFIX + clean, direct).apply()
                return@withContext direct
            }
        }

        TulsuApiClient.buildTeacherSearchFallbackUrl(clean)
    }

    /**
     * Loads detailed information about a group, teacher, auditorium, or discipline.
     * Uses cached schedule when available, or fetches fresh metadata + TulSU teacher profile.
     */
    suspend fun loadEntityInfo(query: String): Result<EntityDetailInfo> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext Result.failure(Exception("Пустой запрос"))

        // Try cached schedule first; if absent and online, fetch full bundle
        var bundle = getCachedSchedule(clean)
        if (bundle == null && isOnline()) {
            val loaded = loadSchedule(clean, forceRefresh = false)
            if (loaded.isSuccess) {
                bundle = loaded.getOrNull()
            }
        }

        val searchField = bundle?.searchField ?: guessSearchField(clean)
        val typeDisplay = when (searchField) {
            "GROUP_P" -> "Учебная группа"
            "PREP" -> "Преподаватель"
            "AUD" -> "Аудитория"
            "DISCIP" -> "Дисциплина"
            else -> "Объект"
        }

        val allMerged = bundle?.days?.flatMap { it.lessons }.orEmpty()
        val lectures = allMerged.count { it.normalizedClass == "lecture" }
        val practices = allMerged.count { it.normalizedClass == "practice" }
        val labs = allMerged.count { it.normalizedClass == "lab" }
        val sessions = allMerged.count { it.isSession }

        val disciplines = allMerged.map { it.discipline }.distinct().sorted()
        val teachers = allMerged.flatMap { it.uniqueTeachers }.distinct().sorted()
        val groups = allMerged.flatMap { it.allGroups }.map { it.groupName }.distinct().sorted()
        val auditoriums = allMerged.flatMap { it.uniqueAuditoriums }.distinct().sorted()

        val dateRange = if (bundle != null && bundle.days.isNotEmpty()) {
            "${bundle.days.first().dateStr} — ${bundle.days.last().dateStr}"
        } else null

        var teacherUrl: String? = null
        var teacherFields: List<Pair<String, String>> = emptyList()
        if (searchField == "PREP") {
            teacherUrl = resolveTeacherPageUrl(clean)
            if (isOnline() && teacherUrl.contains("/employees/")) {
                teacherFields = api.fetchTeacherProfileDetails(teacherUrl)
            }
        }

        val groupFields = if (searchField == "GROUP_P") {
            TulsuGroupDecoder.decode(clean)
        } else {
            emptyList()
        }

        Result.success(
            EntityDetailInfo(
                query = clean,
                searchField = searchField,
                typeDisplayName = typeDisplay,
                dateRange = dateRange,
                totalLessons = allMerged.size,
                lecturesCount = lectures,
                practicesCount = practices,
                labsCount = labs,
                sessionsCount = sessions,
                relatedDisciplines = disciplines,
                relatedTeachers = teachers,
                relatedGroups = groups,
                relatedAuditoriums = auditoriums,
                calendarEvents = bundle?.calendarEvents.orEmpty(),
                teacherProfileUrl = teacherUrl,
                teacherProfileFields = teacherFields,
                groupInfoFields = groupFields
            )
        )
    }

    private fun guessSearchField(query: String): String {
        val trimmed = query.trim()
        return when {
            Regex("""^[БВЗбвз]?\d{6}(?:[-/:].*|[а-яА-Яa-zA-Z.].*)?$""").matches(trimmed) -> "GROUP_P"
            Regex("""^\d[а-яА-Яa-zA-Z]?-\d{6}.*$""").matches(trimmed) -> "GROUP_P"
            trimmed.split(" ").size == 3 && trimmed.all { it.isLetter() || it == ' ' || it == '-' } -> "PREP"
            Regex("""^(Гл\.|Спорткорп|ФОК|\d+-)""", RegexOption.IGNORE_CASE).containsMatchIn(trimmed) -> "AUD"
            else -> "DISCIP"
        }
    }

    /**
     * Loads schedule with parallelized API requests and deduplicated/merged lessons.
     */
    suspend fun loadSchedule(
        query: String,
        forceRefresh: Boolean = false
    ): Result<ScheduleBundle> = withContext(Dispatchers.IO) {
        if (!isOnline()) {
            val cached = getCachedSchedule(query)
            return@withContext if (cached != null) {
                Result.success(cached.copy(isFromCache = true))
            } else {
                Result.failure(
                    Exception("Нет интернета. Расписание для «$query» пока недоступно офлайн.")
                )
            }
        }

        try {
            val boundsResult = api.getDateBounds(query)
            if (boundsResult.isFailure) {
                getCachedSchedule(query)?.let { return@withContext Result.success(it.copy(isFromCache = true)) }
                return@withContext Result.failure(
                    boundsResult.exceptionOrNull() ?: Exception("Не удалось загрузить параметры дат")
                )
            }

            val bounds = boundsResult.getOrThrow()
            if (bounds.minDate.isNullOrEmpty() || bounds.searchField.isNullOrEmpty()) {
                getCachedSchedule(query)?.let { return@withContext Result.success(it.copy(isFromCache = true)) }
                return@withContext Result.failure(Exception("Расписание для «$query» не найдено"))
            }

            val searchField = bounds.searchField

            // Fetch lessons, time slots, calendar, and announcement in PARALLEL!
            val (scheduleResult, timeGroups, calendarEvents, announcement) = coroutineScope {
                val lessonsDeferred = async { api.getSchedule(searchField, query) }
                val timeGroupsDeferred = async { api.getTimeGroups(searchField, query).getOrDefault(emptyList()) }
                val calendarDeferred = async { api.getCalendar(query).getOrDefault(emptyList()) }
                val announcementDeferred = async { api.getAnnouncement().getOrNull() }
                Quadruple(
                    lessonsDeferred.await(),
                    timeGroupsDeferred.await(),
                    calendarDeferred.await(),
                    announcementDeferred.await()
                )
            }

            if (scheduleResult.isFailure) {
                getCachedSchedule(query)?.let { return@withContext Result.success(it.copy(isFromCache = true)) }
                return@withContext Result.failure(
                    scheduleResult.exceptionOrNull() ?: Exception("Не удалось загрузить занятия")
                )
            }

            val lessons = scheduleResult.getOrThrow()
            if (searchField != "GROUP_P" && lessons.isNotEmpty()) {
                lessonLookupMemCache["$searchField|$query"] = lessons
            }
            val days = withContext(Dispatchers.Default) {
                organizeAndMergeLessons(lessons)
            }

            val sessionCount = days.sumOf { d -> d.lessons.count { it.isSession } }

            val bundle = ScheduleBundle(
                query = query,
                searchField = searchField,
                bounds = bounds,
                timeSlots = timeGroups,
                rawLessons = lessons,
                days = days,
                sessionCount = sessionCount,
                calendarEvents = calendarEvents,
                announcement = announcement,
                isFromCache = false
            )

            saveScheduleToCache(query, bundle)
            addRecentQuery(query)

            Result.success(bundle)
        } catch (e: Exception) {
            getCachedSchedule(query)?.let { return@withContext Result.success(it.copy(isFromCache = true)) }
            Result.failure(e)
        }
    }

    /**
     * Groups lessons by date and merges duplicate/parallel lessons in the same time slot
     * (e.g., 36 Physical Education electives or multiple language subgroups) into a single
     * clean MergedLesson card.
     */
    private fun organizeAndMergeLessons(lessons: List<Lesson>): List<ScheduleDay> {
        val ruLocale = Locale.forLanguageTag("ru")
        val dateFormat = SimpleDateFormat("dd.MM.yyyy", ruLocale)
        val dayNameFormat = SimpleDateFormat("EEEE", ruLocale)
        val displayDateFormat = SimpleDateFormat("d MMMM", ruLocale)
        val shortDateFormat = SimpleDateFormat("dd.MM", ruLocale)

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startOfToday = cal.timeInMillis
        val endOfToday = startOfToday + 86_400_000L

        val lessonsByDate = lessons.groupBy { it.date }

        // Parse each date ONCE instead of repeatedly during sorting
        val parsedDatePairs = lessonsByDate.keys.map { dateStr ->
            val parsed = try {
                dateFormat.parse(dateStr)
            } catch (_: Exception) {
                null
            }
            Pair(dateStr, parsed)
        }.sortedBy { it.second?.time ?: Long.MAX_VALUE }

        val result = ArrayList<ScheduleDay>(parsedDatePairs.size)

        for ((dateStr, parsed) in parsedDatePairs) {
            val dayLessons = lessonsByDate[dateStr].orEmpty()
            var dayOfWeek = ""
            var formattedDate = dateStr
            var shortDate = dateStr.take(5)
            var isToday = false
            var isPast = false

            if (parsed != null) {
                val rawDay = dayNameFormat.format(parsed)
                dayOfWeek = rawDay.replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase(ruLocale) else it.toString()
                }
                formattedDate = displayDateFormat.format(parsed)
                shortDate = shortDateFormat.format(parsed)

                val time = parsed.time
                isToday = time in startOfToday until endOfToday
                isPast = time < startOfToday
            }

            val mergedLessons = mergeDayLessons(dateStr, dayLessons)
            val hasSession = mergedLessons.any { it.isSession }

            result.add(
                ScheduleDay(
                    dateStr = dateStr,
                    dayOfWeek = dayOfWeek,
                    formattedDate = formattedDate,
                    shortDate = shortDate,
                    isToday = isToday,
                    isPast = isPast,
                    hasSession = hasSession,
                    lessons = mergedLessons
                )
            )
        }

        return result
    }

    private fun mergeDayLessons(dateStr: String, dayLessons: List<Lesson>): List<MergedLesson> {
        if (dayLessons.isEmpty()) return emptyList()

        // Sort chronologically by start time first
        val sorted = dayLessons.sortedBy { parseTimeMinutes(it.time) }

        // Group identical time + discipline + kindOfWork + class (e.g., 36 PE variants -> 1 merged card)
        val grouped = LinkedHashMap<String, MutableList<Lesson>>()
        for (lesson in sorted) {
            val key = "${lesson.time.trim()}|${lesson.discipline.trim().lowercase()}|${lesson.kindOfWork.trim().lowercase()}|${lesson.normalizedClass}"
            grouped.getOrPut(key) { ArrayList() }.add(lesson)
        }

        val mergedList = ArrayList<MergedLesson>(grouped.size)
        for ((key, group) in grouped) {
            val first = group.first()

            // Deduplicate identical (auditorium, teacher) pairs and merge their groups
            val variantMap = LinkedHashMap<String, LessonVariant>()
            for (l in group) {
                val aud = l.auditorium?.trim()?.takeIf { it.isNotEmpty() }
                val prep = l.teacher?.trim()?.takeIf { it.isNotEmpty() }
                val vKey = "${aud.orEmpty()}|${prep.orEmpty()}"
                val existing = variantMap[vKey]
                if (existing == null) {
                    variantMap[vKey] = LessonVariant(
                        auditorium = aud,
                        teacher = prep,
                        groups = l.groups
                    )
                } else {
                    val combinedGroups = (existing.groups + l.groups).distinctBy { it.displayName }
                    variantMap[vKey] = existing.copy(groups = combinedGroups)
                }
            }

            val variants = variantMap.values.toList()
            mergedList.add(
                MergedLesson(
                    id = "$dateStr|$key",
                    date = dateStr,
                    time = first.time.trim(),
                    discipline = first.discipline.trim(),
                    kindOfWork = first.kindOfWork.trim(),
                    kindOfWorkDisplay = first.kindOfWorkDisplay,
                    normalizedClass = first.normalizedClass,
                    isSession = first.isSession,
                    variants = variants
                )
            )
        }

        return mergedList
    }

    private fun parseTimeMinutes(timeRange: String): Int {
        val start = timeRange.substringBefore("-").trim()
        val parts = start.split(":")
        if (parts.size < 2) return 0
        val h = parts[0].toIntOrNull() ?: 0
        val m = parts[1].toIntOrNull() ?: 0
        return h * 60 + m
    }

    fun getCachedSchedule(query: String): ScheduleBundle? {
        return try {
            val raw = prefs.getString(KEY_CACHED_SCHEDULE_PREFIX + query, null) ?: return null
            val rawCalendar = prefs.getString(KEY_CACHED_CALENDAR_PREFIX + query, null)
            val rawBounds = prefs.getString(KEY_CACHED_BOUNDS_PREFIX + query, null)
            val rawTimeSlots = prefs.getString(KEY_CACHED_TIMESLOTS_PREFIX + query, null)

            val lessonsType = object : TypeToken<List<Lesson>>() {}.type
            val lessons: List<Lesson> = gson.fromJson(raw, lessonsType) ?: return null

            val bounds: DateBounds = if (rawBounds != null) {
                gson.fromJson(rawBounds, DateBounds::class.java)
            } else {
                DateBounds(searchField = "GROUP_P")
            }

            val calendarType = object : TypeToken<List<CalendarEvent>>() {}.type
            val calendarEvents: List<CalendarEvent> = if (rawCalendar != null) {
                gson.fromJson(rawCalendar, calendarType) ?: emptyList()
            } else emptyList()

            val timeSlotsType = object : TypeToken<List<TimeSlot>>() {}.type
            val timeSlots: List<TimeSlot> = if (rawTimeSlots != null) {
                gson.fromJson(rawTimeSlots, timeSlotsType) ?: emptyList()
            } else emptyList()

            val days = organizeAndMergeLessons(lessons)
            val sessionCount = days.sumOf { d -> d.lessons.count { it.isSession } }

            ScheduleBundle(
                query = query,
                searchField = bounds.searchField ?: "GROUP_P",
                bounds = bounds,
                timeSlots = timeSlots,
                rawLessons = lessons,
                days = days,
                sessionCount = sessionCount,
                calendarEvents = calendarEvents,
                announcement = null,
                isFromCache = true
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun saveScheduleToCache(query: String, bundle: ScheduleBundle) {
        try {
            prefs.edit()
                .putString(KEY_CACHED_SCHEDULE_PREFIX + query, gson.toJson(bundle.rawLessons))
                .putString(KEY_CACHED_CALENDAR_PREFIX + query, gson.toJson(bundle.calendarEvents))
                .putString(KEY_CACHED_BOUNDS_PREFIX + query, gson.toJson(bundle.bounds))
                .putString(KEY_CACHED_TIMESLOTS_PREFIX + query, gson.toJson(bundle.timeSlots))
                .apply()
        } catch (_: Exception) {
            // Ignore cache save failures
        }
    }

    suspend fun loadAllGroupsForLesson(lesson: MergedLesson): List<GroupInfo> = withContext(Dispatchers.IO) {
        val lookupTargets = buildList {
            lesson.primaryTeacher?.takeIf { it.isNotBlank() }?.let { add("PREP" to it.trim()) }
            lesson.primaryAuditorium?.takeIf { it.isNotBlank() }?.let { add("AUD" to it.trim()) }
            add("DISCIP" to lesson.discipline.trim())
        }

        var bestGroups = lesson.allGroups
        for ((field, value) in lookupTargets) {
            val candidates = fetchLessonsForLookup(field, value)
            if (candidates.isNotEmpty()) {
                val matched = extractMatchingGroups(lesson, candidates)
                if (matched.isNotEmpty()) {
                    val merged = mergeLessonGroups(bestGroups, matched)
                    if (merged.size > bestGroups.size) {
                        return@withContext merged
                    }
                }
            }
        }
        bestGroups
    }

    private suspend fun fetchLessonsForLookup(searchField: String, searchValue: String): List<Lesson> {
        val cacheKey = "$searchField|$searchValue"
        lessonLookupMemCache[cacheKey]?.let { return it }

        if (isOnline()) {
            val res = api.getSchedule(searchField, searchValue)
            if (res.isSuccess) {
                val lessons = res.getOrThrow()
                if (lessons.isNotEmpty()) {
                    lessonLookupMemCache[cacheKey] = lessons
                    return lessons
                }
            }
        }

        return getCachedSchedule(searchValue)?.rawLessons.orEmpty()
    }

    // --- Academic Progress (Успеваемость) ---

    suspend fun loadProgress(
        affair: String,
        group: String,
        forceRefresh: Boolean = false
    ): Result<ProgressBundle> = withContext(Dispatchers.IO) {
        val cleanAffair = affair.trim()
        val cleanGroup = group.trim()

        if (cleanAffair.isEmpty()) {
            return@withContext Result.failure(Exception("Введите номер зачётной книжки"))
        }
        if (cleanGroup.isEmpty()) {
            return@withContext Result.failure(Exception("Введите номер учебной группы"))
        }

        if (!isOnline()) {
            val cached = getCachedProgress(cleanAffair, cleanGroup)
            return@withContext if (cached != null) {
                Result.success(cached.copy(isFromCache = true))
            } else {
                Result.failure(Exception("Нет интернета. Данные об успеваемости пока недоступны офлайн."))
            }
        }

        val result = api.getMarks(cleanAffair, cleanGroup)
        if (result.isFailure) {
            getCachedProgress(cleanAffair, cleanGroup)?.let {
                return@withContext Result.success(it.copy(isFromCache = true))
            }
            return@withContext Result.failure(
                result.exceptionOrNull() ?: Exception("Не удалось загрузить успеваемость")
            )
        }

        val marks = result.getOrThrow()
        if (marks.isEmpty()) {
            return@withContext Result.failure(Exception("Ничего не найдено. Проверьте номер зачётной книжки и группы."))
        }

        val bundle = buildProgressBundle(cleanAffair, cleanGroup, marks, isFromCache = false)
        saveProgressToCache(cleanAffair, cleanGroup, marks)
        savedAffair = cleanAffair
        savedProgressGroup = cleanGroup
        Result.success(bundle)
    }

    private fun getCachedProgress(affair: String, group: String): ProgressBundle? {
        return try {
            val raw = prefs.getString("${KEY_CACHED_MARKS_PREFIX}${affair}_$group", null) ?: return null
            val type = object : TypeToken<List<MarkItem>>() {}.type
            val marks: List<MarkItem> = gson.fromJson(raw, type) ?: return null
            buildProgressBundle(affair, group, marks, isFromCache = true)
        } catch (_: Exception) {
            null
        }
    }

    private fun saveProgressToCache(affair: String, group: String, marks: List<MarkItem>) {
        try {
            prefs.edit()
                .putString("${KEY_CACHED_MARKS_PREFIX}${affair}_$group", gson.toJson(marks))
                .apply()
        } catch (_: Exception) {
            // Ignore
        }
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

data class ScheduleBundle(
    val query: String,
    val searchField: String,
    val bounds: DateBounds,
    val timeSlots: List<TimeSlot>,
    val rawLessons: List<Lesson>,
    val days: List<ScheduleDay>,
    val sessionCount: Int,
    val calendarEvents: List<CalendarEvent>,
    val announcement: String?,
    val isFromCache: Boolean
)

data class ProgressBundle(
    val affair: String,
    val group: String,
    val rawMarks: List<MarkItem>,
    val terms: List<TermGroup>,
    val hasAnyRecredit: Boolean,
    val isFromCache: Boolean
)

internal fun extractMatchingGroups(lesson: MergedLesson, candidates: List<Lesson>): List<GroupInfo> {
    fun normSpace(s: String): String = s.trim().replace(Regex("""\s+"""), " ")
    fun normTime(s: String): String = s.replace(Regex("""\s+"""), "")

    val targetDate = lesson.date.trim()
    val targetTime = normTime(lesson.time)
    val targetDisc = normSpace(lesson.discipline)
    val targetKow = normSpace(lesson.kindOfWork)
    val targetAud = lesson.primaryAuditorium?.let(::normSpace)
    val targetTeacher = lesson.primaryTeacher?.let(::normSpace)

    val slotMatches = candidates.filter { candidate ->
        candidate.date.trim() == targetDate &&
            normTime(candidate.time) == targetTime &&
            normSpace(candidate.discipline).equals(targetDisc, ignoreCase = true) &&
            normSpace(candidate.kindOfWork).equals(targetKow, ignoreCase = true)
    }
    if (slotMatches.isEmpty()) return emptyList()

    val strictMatches = slotMatches.filter { candidate ->
        val audOk = targetAud.isNullOrBlank() ||
            candidate.auditorium.isNullOrBlank() ||
            normSpace(candidate.auditorium).equals(targetAud, ignoreCase = true)
        val teacherOk = targetTeacher.isNullOrBlank() ||
            candidate.teacher.isNullOrBlank() ||
            normSpace(candidate.teacher).equals(targetTeacher, ignoreCase = true)
        audOk && teacherOk
    }

    val chosen = strictMatches.ifEmpty { slotMatches }
    return chosen.flatMap { it.groups }
}

internal fun buildProgressBundle(
    affair: String,
    group: String,
    marks: List<MarkItem>,
    isFromCache: Boolean
): ProgressBundle {
    val groupedByTerm = marks.groupBy { it.termInt }
    val sortedTerms = groupedByTerm.keys.sortedDescending()

    val terms = sortedTerms.map { termNum ->
        val termItems = groupedByTerm[termNum].orEmpty()
        val (attestationItems, regularItems) = termItems.partition { it.isAttestation }
        val hasRegularMarks = regularItems.any { it.markTitle.isNotBlank() }
        val hasAttestationMarks = attestationItems.any { it.markTitle.isNotBlank() || it.mark.isNotBlank() }
        val hasMarks = hasRegularMarks || hasAttestationMarks
        val failedCount = regularItems.count { it.countsAsDebt }
        val passedCount = regularItems.count { it.countsAsPassed }
        TermGroup(
            termNumber = termNum,
            termLabel = "$termNum семестр",
            regularItems = regularItems,
            attestationItems = attestationItems,
            isExpanded = hasMarks,
            isAttestationsExpanded = !hasRegularMarks && hasAttestationMarks,
            hasMarks = hasMarks,
            failedCount = failedCount,
            passedCount = passedCount
        )
    }

    val hasAnyRecredit = marks.any { it.hasRecredit }
    return ProgressBundle(
        affair = affair,
        group = group,
        rawMarks = marks,
        terms = terms,
        hasAnyRecredit = hasAnyRecredit,
        isFromCache = isFromCache
    )
}
