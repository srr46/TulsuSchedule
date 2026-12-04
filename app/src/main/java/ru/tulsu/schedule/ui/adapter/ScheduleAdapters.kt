package ru.tulsu.schedule.ui.adapter

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import ru.tulsu.schedule.R
import ru.tulsu.schedule.data.model.LessonTimeState
import ru.tulsu.schedule.data.model.MergedLesson
import ru.tulsu.schedule.data.model.ScheduleDay
import ru.tulsu.schedule.data.model.ScheduleListItem
import ru.tulsu.schedule.databinding.ItemLessonCardBinding
import ru.tulsu.schedule.databinding.ItemScheduleDayBinding
import java.util.Calendar

/**
 * High-performance flat RecyclerView adapter (no nested RecyclerViews!)
 * matching the official https://tulsu.ru/schedule solid-colored card design.
 */
class FlatScheduleAdapter(
    private val onLessonClick: (lesson: MergedLesson) -> Unit
) : ListAdapter<ScheduleListItem, RecyclerView.ViewHolder>(DIFF_CALLBACK) {

    companion object {
        private const val VIEW_TYPE_DAY_HEADER = 0
        private const val VIEW_TYPE_LESSON = 1

        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<ScheduleListItem>() {
            override fun areItemsTheSame(oldItem: ScheduleListItem, newItem: ScheduleListItem): Boolean {
                return oldItem.itemId == newItem.itemId
            }

            override fun areContentsTheSame(oldItem: ScheduleListItem, newItem: ScheduleListItem): Boolean {
                return oldItem == newItem
            }
        }

        fun getLessonCardColor(context: Context, normalizedClass: String): Int {
            val resId = when (normalizedClass) {
                "lecture" -> R.color.lesson_lecture_bg
                "practice" -> R.color.lesson_practice_bg
                "lab" -> R.color.lesson_lab_bg
                else -> R.color.lesson_session_bg // Red (#CA202E) for sessions/exams/credits
            }
            return ContextCompat.getColor(context, resId)
        }

        fun currentMinutesOfDay(): Int {
            val nowCal = Calendar.getInstance()
            return nowCal.get(Calendar.HOUR_OF_DAY) * 60 + nowCal.get(Calendar.MINUTE)
        }

        fun resolveLessonTimeState(
            lesson: MergedLesson,
            isToday: Boolean,
            isPastDay: Boolean,
            nowMinutes: Int = currentMinutesOfDay()
        ): LessonTimeState {
            if (isPastDay) return LessonTimeState.PAST
            if (!isToday) return LessonTimeState.UPCOMING

            val start = lesson.startMinutes ?: return LessonTimeState.UPCOMING
            val end = lesson.endMinutes ?: return LessonTimeState.UPCOMING

            return when {
                nowMinutes in start until end -> LessonTimeState.ONGOING
                nowMinutes >= end -> LessonTimeState.PAST
                else -> LessonTimeState.UPCOMING
            }
        }

        /**
         * Returns the startMinutes of the immediate next upcoming lesson today ONLY when
         * no lesson today is currently ongoing (i.e. the previous lesson has already ended).
         */
        fun findNextUpcomingStartMinutesIfNoOngoing(
            items: List<ScheduleListItem>,
            nowMinutes: Int = currentMinutesOfDay()
        ): Int? {
            var hasOngoingToday = false
            var earliestUpcomingStart: Int? = null

            for (item in items) {
                if (item !is ScheduleListItem.LessonItem || !item.isToday) continue
                val start = item.lesson.startMinutes ?: continue
                val end = item.lesson.endMinutes ?: continue

                if (nowMinutes in start until end) {
                    hasOngoingToday = true
                    break
                }
                if (nowMinutes < start) {
                    if (earliestUpcomingStart == null || start < earliestUpcomingStart) {
                        earliestUpcomingStart = start
                    }
                }
            }

            return if (hasOngoingToday) null else earliestUpcomingStart
        }

        fun computeOngoingProgressPercent(
            lesson: MergedLesson,
            nowMinutes: Int = currentMinutesOfDay()
        ): Int {
            val start = lesson.startMinutes ?: return 0
            val end = lesson.endMinutes ?: return 0
            val total = (end - start).coerceAtLeast(1)
            return (((nowMinutes - start) * 100) / total).coerceIn(0, 100)
        }

        fun formatDurationRu(totalMinutes: Int): String {
            if (totalMinutes <= 0) return "< 1 мин"
            val hours = totalMinutes / 60
            val mins = totalMinutes % 60
            return when {
                hours == 0 -> "$mins мин"
                mins == 0 -> "$hours ч"
                else -> "$hours ч $mins мин"
            }
        }
    }

    /**
     * Finds the exact adapter position of Today's header, or the nearest upcoming day header.
     */
    fun findTodayPosition(): Int {
        val list = currentList
        if (list.isEmpty()) return -1

        val todayIdx = list.indexOfFirst { it is ScheduleListItem.DayHeader && it.day.isToday }
        if (todayIdx != -1) return todayIdx

        val upcomingIdx = list.indexOfFirst { it is ScheduleListItem.DayHeader && !it.day.isPast }
        if (upcomingIdx != -1) return upcomingIdx

        // All days are in the past -> jump to last day header
        return list.indexOfLast { it is ScheduleListItem.DayHeader }.coerceAtLeast(0)
    }

    override fun getItemViewType(position: Int): Int {
        return when (getItem(position)) {
            is ScheduleListItem.DayHeader -> VIEW_TYPE_DAY_HEADER
            is ScheduleListItem.LessonItem -> VIEW_TYPE_LESSON
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            VIEW_TYPE_DAY_HEADER -> {
                val binding = ItemScheduleDayBinding.inflate(inflater, parent, false)
                DayHeaderViewHolder(binding)
            }
            else -> {
                val binding = ItemLessonCardBinding.inflate(inflater, parent, false)
                LessonViewHolder(binding, onLessonClick)
            }
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is ScheduleListItem.DayHeader -> (holder as DayHeaderViewHolder).bind(item.day)
            is ScheduleListItem.LessonItem -> {
                val nowMinutes = currentMinutesOfDay()
                val nextUpcomingStart = if (item.isToday) {
                    findNextUpcomingStartMinutesIfNoOngoing(currentList, nowMinutes)
                } else {
                    null
                }
                (holder as LessonViewHolder).bind(item, nowMinutes, nextUpcomingStart)
            }
        }
    }

    class DayHeaderViewHolder(
        private val binding: ItemScheduleDayBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(day: ScheduleDay) {
            val ctx = binding.root.context
            binding.tvDayTitle.text = "${day.dayOfWeek}, ${day.formattedDate}"

            binding.tvSessionBadge.visibility = if (day.hasSession) View.VISIBLE else View.GONE

            when {
                day.isToday -> {
                    binding.root.alpha = 1.0f
                    binding.layoutDayHeaderRoot.setBackgroundResource(R.drawable.bg_today_header)
                    binding.tvTodayBadge.visibility = View.VISIBLE
                    binding.tvDayTitle.setTextColor(ContextCompat.getColor(ctx, R.color.today_title_text))
                }
                day.isPast -> {
                    binding.root.alpha = 0.50f
                    binding.layoutDayHeaderRoot.setBackgroundResource(R.drawable.bg_day_header)
                    binding.tvTodayBadge.visibility = View.GONE
                    binding.tvDayTitle.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                }
                else -> {
                    binding.root.alpha = 1.0f
                    binding.layoutDayHeaderRoot.setBackgroundResource(R.drawable.bg_day_header)
                    binding.tvTodayBadge.visibility = View.GONE
                    binding.tvDayTitle.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                }
            }
        }
    }

    class LessonViewHolder(
        private val binding: ItemLessonCardBinding,
        private val onLessonClick: (lesson: MergedLesson) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(
            item: ScheduleListItem.LessonItem,
            nowMinutes: Int,
            nextUpcomingStartMinutes: Int?
        ) {
            val ctx = binding.root.context
            val lesson = item.lesson
            val timeState = resolveLessonTimeState(lesson, item.isToday, item.isPast, nowMinutes)

            // Past days AND classes that already finished today become semi-transparent
            binding.root.alpha = if (timeState == LessonTimeState.PAST) 0.50f else 1.0f

            // Time column: always clean neutral theme colors (never red)
            binding.tvTimeStart.text = lesson.timeStart
            binding.tvTimeEnd.text = lesson.timeEnd
            binding.tvTimeStart.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
            binding.tvTimeEnd.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))

            // Solid official tulsu.ru/schedule card color
            val cardColor = getLessonCardColor(ctx, lesson.normalizedClass)
            binding.cardLesson.setCardBackgroundColor(cardColor)
            binding.cardLesson.strokeWidth = 0
            binding.cardLesson.cardElevation = if (timeState == LessonTimeState.ONGOING) 6f else 2f

            // Sleek live status footer inside the card (harmonizes with all 4 lesson colors)
            if (item.isToday && timeState == LessonTimeState.ONGOING) {
                val end = lesson.endMinutes
                val leftText = if (end != null) "осталось ${formatDurationRu(end - nowMinutes)}" else ""

                binding.layoutLiveStatus.visibility = View.VISIBLE
                binding.tvLiveStatusLeft.text = "● Идёт сейчас"
                binding.tvLiveStatusRight.visibility = if (leftText.isNotEmpty()) View.VISIBLE else View.GONE
                binding.tvLiveStatusRight.text = leftText
                binding.progressLesson.visibility = View.VISIBLE
                binding.progressLesson.progress = computeOngoingProgressPercent(lesson, nowMinutes)
            } else if (
                item.isToday &&
                timeState == LessonTimeState.UPCOMING &&
                nextUpcomingStartMinutes != null &&
                lesson.startMinutes == nextUpcomingStartMinutes
            ) {
                val start = lesson.startMinutes
                if (start != null) {
                    binding.layoutLiveStatus.visibility = View.VISIBLE
                    binding.tvLiveStatusLeft.text = "Начнётся через ${formatDurationRu(start - nowMinutes)}"
                    binding.tvLiveStatusRight.visibility = View.GONE
                    binding.progressLesson.visibility = View.GONE
                } else {
                    binding.layoutLiveStatus.visibility = View.GONE
                }
            } else {
                binding.layoutLiveStatus.visibility = View.GONE
            }

            binding.tvKindOfWork.text = lesson.kindOfWorkDisplay
            binding.tvDiscipline.text = lesson.discipline

            // Subgroup badge when searching by group
            val subgroup = if (item.searchField == "GROUP_P") lesson.subgroupNote else null
            if (!subgroup.isNullOrBlank()) {
                binding.tvSubgroup.visibility = View.VISIBLE
                binding.tvSubgroup.text = subgroup
            } else {
                binding.tvSubgroup.visibility = View.GONE
            }

            // Tapping anywhere on the card opens the lesson action menu (or variants sheet for merged lessons)
            binding.cardLesson.setOnClickListener { onLessonClick(lesson) }

            // Merged vs Single Lesson UI
            if (lesson.isMerged) {
                binding.layoutMergedBadge.visibility = View.VISIBLE
                binding.tvMergedCount.text = "${lesson.variants.size} вар."
                binding.layoutMergedSummary.visibility = View.VISIBLE
                binding.layoutSingleDetails.visibility = View.GONE

                val auds = lesson.uniqueAuditoriums
                val teachers = lesson.uniqueTeachers
                val summaryText = buildString {
                    if (auds.isNotEmpty()) {
                        append(auds.take(2).joinToString(", "))
                        if (auds.size > 2) append(" и ещё ${auds.size - 2}")
                    } else if (teachers.isNotEmpty()) {
                        append(teachers.take(2).joinToString(", "))
                        if (teachers.size > 2) append(" и ещё ${teachers.size - 2}")
                    } else {
                        append("Несколько вариантов")
                    }
                    append(" • Нажмите, чтобы раскрыть")
                }
                binding.tvMergedSummary.text = summaryText
                binding.layoutMergedSummary.setOnClickListener { onLessonClick(lesson) }
            } else {
                binding.layoutMergedBadge.visibility = View.GONE
                binding.layoutMergedSummary.visibility = View.GONE
                binding.layoutSingleDetails.visibility = View.VISIBLE

                // Auditorium (display only)
                val aud = lesson.primaryAuditorium
                if (!aud.isNullOrBlank() && item.searchField != "AUD") {
                    binding.layoutAuditorium.visibility = View.VISIBLE
                    binding.tvAuditorium.text = aud
                } else {
                    binding.layoutAuditorium.visibility = View.GONE
                }

                // Teacher (display only)
                val teacher = lesson.primaryTeacher
                if (!teacher.isNullOrBlank() && item.searchField != "PREP") {
                    binding.layoutTeacherRow.visibility = View.VISIBLE
                    binding.tvTeacher.text = teacher
                } else {
                    binding.layoutTeacherRow.visibility = View.GONE
                }

                // Groups (display only, shown when not viewing a single group)
                val groups = lesson.allGroups
                if (groups.isNotEmpty() && item.searchField != "GROUP_P") {
                    binding.layoutGroups.visibility = View.VISIBLE
                    val maxPreview = 4
                    if (groups.size > maxPreview) {
                        val preview = groups.take(maxPreview).joinToString(", ") { it.displayName }
                        binding.tvGroupsList.text = "$preview (+${groups.size - maxPreview})"
                    } else {
                        binding.tvGroupsList.text = groups.joinToString(", ") { it.displayName }
                    }
                } else {
                    binding.layoutGroups.visibility = View.GONE
                }
            }
        }
    }
}
