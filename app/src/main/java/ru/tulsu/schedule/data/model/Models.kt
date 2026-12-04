package ru.tulsu.schedule.data.model

import com.google.gson.annotations.SerializedName

data class DictionaryItem(
    @SerializedName("value")
    val value: String,
    @SerializedName("SORT")
    val sort: String
) {
    fun getTypeDisplayName(): String = when (sort) {
        "1" -> "Группа"
        "2" -> "Преподаватель"
        "3" -> "Аудитория"
        "4" -> "Дисциплина"
        else -> "Объект"
    }

    val isGroup: Boolean get() = sort == "1"
    val isTeacher: Boolean get() = sort == "2"
    val isAuditorium: Boolean get() = sort == "3"
    val isDiscipline: Boolean get() = sort == "4"
}

data class DateBounds(
    @SerializedName("MIN_DATE")
    val minDate: String? = null,
    @SerializedName("MAX_DATE")
    val maxDate: String? = null,
    @SerializedName("SEARCH_FIELD")
    val searchField: String? = null
)

data class TimeSlot(
    @SerializedName("TIME_START")
    val timeStart: String,
    @SerializedName("TIME_END")
    val timeEnd: String
) {
    val intervalFormatted: String get() = "$timeStart - $timeEnd"
}

data class GroupInfo(
    @SerializedName("GROUP_P")
    val groupName: String,
    @SerializedName("PRIM")
    val subgroup: String? = null
) {
    val displayName: String
        get() = if (!subgroup.isNullOrBlank()) "$groupName ($subgroup)" else groupName
}

fun mergeLessonGroups(baseGroups: List<GroupInfo>, extraGroups: List<GroupInfo>): List<GroupInfo> {
    if (extraGroups.isEmpty()) return baseGroups
    val result = ArrayList<GroupInfo>(baseGroups.size + extraGroups.size)
    val seenDisplay = HashSet<String>()
    val baseNamesWithSubgroup = HashSet<String>()

    for (g in baseGroups) {
        val key = g.displayName.trim().lowercase()
        if (seenDisplay.add(key)) {
            result.add(g)
            if (!g.subgroup.isNullOrBlank()) {
                baseNamesWithSubgroup.add(g.groupName.trim().lowercase())
            }
        }
    }

    for (g in extraGroups) {
        val groupKey = g.groupName.trim().lowercase()
        if (g.subgroup.isNullOrBlank() && baseNamesWithSubgroup.contains(groupKey)) {
            continue
        }
        val key = g.displayName.trim().lowercase()
        if (seenDisplay.add(key)) {
            result.add(g)
        }
    }
    return result
}

fun orderGroupsWithActiveFirst(groups: List<GroupInfo>, activeGroupQuery: String?): List<GroupInfo> {
    val active = activeGroupQuery?.trim().orEmpty()
    if (active.isEmpty() || groups.isEmpty()) return groups
    val (matching, others) = groups.partition { it.groupName.trim().equals(active, ignoreCase = true) }
    return matching + others
}

data class Lesson(
    @SerializedName("DATE_Z")
    val date: String,
    @SerializedName("TIME_Z")
    val time: String,
    @SerializedName("DISCIP")
    val discipline: String,
    @SerializedName("KOW")
    val kindOfWork: String,
    @SerializedName("AUD")
    val auditorium: String? = null,
    @SerializedName("PREP")
    val teacher: String? = null,
    @SerializedName("GROUPS")
    val groups: List<GroupInfo> = emptyList(),
    @SerializedName("CLASS")
    val lessonClass: String? = null
) {
    val normalizedClass: String
        get() = when (lessonClass?.lowercase()) {
            "lecture" -> "lecture"
            "lab" -> "lab"
            "practice" -> "practice"
            "default" -> "session"
            else -> when {
                kindOfWork.contains("лекци", ignoreCase = true) -> "lecture"
                kindOfWork.contains("лаборатор", ignoreCase = true) -> "lab"
                kindOfWork.contains("практик", ignoreCase = true) -> "practice"
                else -> "session"
            }
        }

    val isSession: Boolean
        get() = normalizedClass == "session"

    val kindOfWorkDisplay: String
        get() = when (kindOfWork.trim().lowercase()) {
            "э" -> "Экзамен"
            "зч" -> "Зачёт"
            "дз" -> "Диф. зачёт"
            "кр" -> "Курсовая работа"
            "кп" -> "Курсовой проект"
            "э консультации", "консультация" -> "Консультация к экзамену"
            else -> kindOfWork.trim()
        }
}

data class LessonVariant(
    val auditorium: String?,
    val teacher: String?,
    val groups: List<GroupInfo>
)

data class MergedLesson(
    val id: String,
    val date: String,
    val time: String,
    val discipline: String,
    val kindOfWork: String,
    val kindOfWorkDisplay: String,
    val normalizedClass: String,
    val isSession: Boolean,
    val variants: List<LessonVariant>
) {
    val isMerged: Boolean get() = variants.size > 1

    val primaryAuditorium: String? get() = variants.firstOrNull()?.auditorium?.takeIf { it.isNotBlank() }

    val primaryTeacher: String? get() = variants.firstOrNull()?.teacher?.takeIf { it.isNotBlank() }

    val uniqueAuditoriums: List<String>
        get() = variants.mapNotNull { it.auditorium?.trim()?.takeIf { s -> s.isNotEmpty() } }.distinct()

    val uniqueTeachers: List<String>
        get() = variants.mapNotNull { it.teacher?.trim()?.takeIf { s -> s.isNotEmpty() } }.distinct()

    val allGroups: List<GroupInfo>
        get() = variants.flatMap { it.groups }.distinctBy { it.displayName }

    val subgroupNote: String?
        get() = variants.firstOrNull()?.groups?.firstOrNull()?.subgroup?.takeIf { it.isNotBlank() }

    val timeStart: String
        get() = time.substringBefore("-").trim()

    val timeEnd: String
        get() = time.substringAfter("-", "").trim()

    val startMinutes: Int?
        get() = parseMinutes(timeStart)

    val endMinutes: Int?
        get() = parseMinutes(timeEnd)

    private fun parseMinutes(hhmm: String): Int? {
        val parts = hhmm.split(":")
        if (parts.size < 2) return null
        val h = parts[0].trim().toIntOrNull() ?: return null
        val m = parts[1].trim().toIntOrNull() ?: return null
        return h * 60 + m
    }
}

enum class LessonTimeState {
    PAST,
    ONGOING,
    UPCOMING
}

data class CalendarEvent(
    @SerializedName("BEGIN_DATE")
    val beginDate: String,
    @SerializedName("END_DATE")
    val endDate: String,
    @SerializedName("VID")
    val title: String
) {
    val isSessionOrControl: Boolean
        get() = title.contains("сесси", ignoreCase = true) ||
            title.contains("экзамен", ignoreCase = true) ||
            title.contains("контроль", ignoreCase = true) ||
            title.contains("задолж", ignoreCase = true)
}

data class ScheduleDay(
    val dateStr: String,
    val dayOfWeek: String,
    val formattedDate: String,
    val shortDate: String,
    val isToday: Boolean,
    val isPast: Boolean,
    val hasSession: Boolean,
    val lessons: List<MergedLesson>
)

sealed class ScheduleListItem {
    abstract val itemId: String

    data class DayHeader(val day: ScheduleDay) : ScheduleListItem() {
        override val itemId: String = "header_${day.dateStr}"
    }

    data class LessonItem(
        val lesson: MergedLesson,
        val isToday: Boolean,
        val isPast: Boolean,
        val searchField: String,
        val isLastInDay: Boolean
    ) : ScheduleListItem() {
        override val itemId: String = "lesson_${lesson.id}"
    }
}

// --- Academic Progress (https://tulsu.ru/progress/) ---

enum class GradeStatus {
    EXCELLENT,
    GOOD,
    PASS,
    SATISFACTORY,
    FAIL,
    NEUTRAL
}

private val ATTESTATION_DISCIPLINE_REGEX = Regex(
    """\(\s*(?:[а-яa-z]*\s+)?(?:\d+\s*)?атт(?:естац[а-я]*)?\.?\s*\d*\s*\)|\bатт\.?\s*\d+\b|\bаттестац[а-я]*\s*\d+\b""",
    RegexOption.IGNORE_CASE
)
private val ATTESTATION_NUMBER_REGEX = Regex("""\d+""")
private val MULTI_WHITESPACE_REGEX = Regex("""\s+""")

data class MarkItem(
    @SerializedName("TERM")
    val term: String = "",
    @SerializedName("DISCIPLINE")
    val discipline: String = "",
    @SerializedName("MARK")
    val mark: String = "",
    @SerializedName("MARK_TITLE")
    val markTitle: String = "",
    @SerializedName("TEACHER_MARK")
    val teacherMark: String = "",
    @SerializedName("RETAKE")
    val retake: String = "",
    @SerializedName("RECREDIT")
    val recredit: String = ""
) {
    val termInt: Int get() = term.trim().toIntOrNull() ?: 0

    val hasRecredit: Boolean get() = (recredit.trim().toIntOrNull() ?: 0) > 0

    val hasRetake: Boolean get() = retake.isNotBlank()

    val hasGrade: Boolean get() = markTitle.isNotBlank() || mark.isNotBlank()

    val isAttestation: Boolean
        get() {
            val disc = discipline.trim()
            val title = markTitle.trim().lowercase()
            return ATTESTATION_DISCIPLINE_REGEX.containsMatchIn(disc) ||
                title.contains("аттестов") ||
                title.contains("не аттест")
        }

    val attestationBadgeLabel: String
        get() {
            val match = ATTESTATION_DISCIPLINE_REGEX.find(discipline)?.value
            val num = match?.let { ATTESTATION_NUMBER_REGEX.find(it)?.value }
            return if (num != null) "Атт $num" else "Атт"
        }

    val disciplineWithoutAttestation: String
        get() {
            val cleaned = ATTESTATION_DISCIPLINE_REGEX.replace(discipline, "")
                .replace(MULTI_WHITESPACE_REGEX, " ")
                .trim()
                .trimEnd('-', '—', ',', ':', ';')
                .trim()
            return cleaned.ifEmpty { discipline.trim() }
        }

    val isNotRequired: Boolean
        get() {
            val title = markTitle.trim().lowercase()
            return title.contains("не должен") || title.contains("не предусмотрен")
        }

    val gradeStatus: GradeStatus
        get() {
            val title = markTitle.trim().lowercase()
            return when {
                title.isEmpty() -> GradeStatus.NEUTRAL
                title.contains("не должен") || title.contains("не предусмотрен") -> GradeStatus.NEUTRAL
                title.contains("неудовлетв") ||
                    title.contains("незач") ||
                    title.contains("не зач") ||
                    title.contains("не аттест") ||
                    title.contains("не явил") ||
                    title.contains("не допущ") ||
                    title == "2" -> GradeStatus.FAIL
                title.contains("отличн") || title == "5" -> GradeStatus.EXCELLENT
                title.contains("хорош") || title == "4" -> GradeStatus.GOOD
                title.contains("зачет") || title.contains("зачёт") || title.contains("аттестов") -> GradeStatus.PASS
                title.contains("удовлетв") || title == "3" -> GradeStatus.SATISFACTORY
                else -> {
                    val numeric = mark.trim().toIntOrNull()
                    when {
                        numeric == null -> GradeStatus.NEUTRAL
                        numeric >= 85 -> GradeStatus.EXCELLENT
                        numeric >= 70 -> GradeStatus.GOOD
                        numeric >= 40 -> GradeStatus.SATISFACTORY
                        numeric > 0 -> GradeStatus.FAIL
                        else -> GradeStatus.NEUTRAL
                    }
                }
            }
        }

    val isPassed: Boolean
        get() = gradeStatus == GradeStatus.EXCELLENT ||
            gradeStatus == GradeStatus.GOOD ||
            gradeStatus == GradeStatus.PASS ||
            gradeStatus == GradeStatus.SATISFACTORY

    val isFailed: Boolean
        get() = gradeStatus == GradeStatus.FAIL

    val countsAsPassed: Boolean
        get() = !isAttestation && isPassed

    val countsAsDebt: Boolean
        get() = !isAttestation && isFailed

    val countsForRetake: Boolean
        get() = hasRetake && !isNotRequired
}

data class TermGroup(
    val termNumber: Int,
    val termLabel: String,
    val regularItems: List<MarkItem>,
    val attestationItems: List<MarkItem>,
    val isExpanded: Boolean,
    val isAttestationsExpanded: Boolean,
    val hasMarks: Boolean,
    val failedCount: Int,
    val passedCount: Int
)

sealed class ProgressListItem {
    abstract val itemId: String

    data class TermHeader(val group: TermGroup) : ProgressListItem() {
        override val itemId: String = "term_${group.termNumber}"
    }

    data class AttestationHeader(
        val termNumber: Int,
        val count: Int,
        val isExpanded: Boolean
    ) : ProgressListItem() {
        override val itemId: String = "att_header_$termNumber"
    }

    data class MarkRowItem(
        val termNumber: Int,
        val index: Int,
        val item: MarkItem
    ) : ProgressListItem() {
        override val itemId: String = "mark_${termNumber}_${index}_${item.discipline}"
    }

    data class AttestationRowItem(
        val termNumber: Int,
        val index: Int,
        val item: MarkItem,
        val isLast: Boolean
    ) : ProgressListItem() {
        override val itemId: String = "att_mark_${termNumber}_${index}_${item.discipline}"
    }
}

data class EntityDetailInfo(
    val query: String,
    val searchField: String,
    val typeDisplayName: String,
    val dateRange: String? = null,
    val totalLessons: Int = 0,
    val lecturesCount: Int = 0,
    val practicesCount: Int = 0,
    val labsCount: Int = 0,
    val sessionsCount: Int = 0,
    val relatedDisciplines: List<String> = emptyList(),
    val relatedTeachers: List<String> = emptyList(),
    val relatedGroups: List<String> = emptyList(),
    val relatedAuditoriums: List<String> = emptyList(),
    val calendarEvents: List<CalendarEvent> = emptyList(),
    val teacherProfileUrl: String? = null,
    val teacherProfileFields: List<Pair<String, String>> = emptyList(),
    val groupInfoFields: List<Pair<String, String>> = emptyList()
)
