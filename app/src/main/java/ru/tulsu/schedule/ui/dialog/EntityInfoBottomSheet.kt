package ru.tulsu.schedule.ui.dialog

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.activityViewModels
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.Chip
import ru.tulsu.schedule.R
import ru.tulsu.schedule.data.model.EntityDetailInfo
import ru.tulsu.schedule.databinding.DialogEntityInfoBinding
import ru.tulsu.schedule.ui.MainActivity
import ru.tulsu.schedule.ui.viewmodel.MainViewModel

class EntityInfoBottomSheet : BottomSheetDialogFragment() {

    private var _binding: DialogEntityInfoBinding? = null
    private val binding get() = _binding!!

    private val viewModel: MainViewModel by activityViewModels()

    private var query: String = ""
    private var onOpenSchedule: ((String) -> Unit)? = null

    companion object {
        private const val ARG_QUERY = "arg_query"

        fun newInstance(
            query: String,
            onOpenSchedule: (String) -> Unit
        ): EntityInfoBottomSheet {
            return EntityInfoBottomSheet().apply {
                arguments = Bundle().apply { putString(ARG_QUERY, query) }
                this.onOpenSchedule = onOpenSchedule
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogEntityInfoBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        query = arguments?.getString(ARG_QUERY).orEmpty()
        if (query.isBlank()) {
            dismiss()
            return
        }

        binding.tvEntityName.text = query
        binding.tvEntityType.text = "Загрузка…"
        updateFavoriteIcon(viewModel.isFavorite(query))

        binding.btnEntityFavorite.setOnClickListener {
            val isNowFav = viewModel.toggleFavoriteFor(query)
            updateFavoriteIcon(isNowFav)
            Toast.makeText(
                requireContext(),
                if (isNowFav) "Добавлено в избранное" else "Убрано из избранного",
                Toast.LENGTH_SHORT
            ).show()
        }

        binding.btnEntityOpenSchedule.setOnClickListener {
            dismiss()
            onOpenSchedule?.invoke(query)
        }

        binding.layoutEntityLoading.visibility = View.VISIBLE
        binding.scrollEntityContent.visibility = View.GONE

        viewModel.loadEntityInfo(query) { result ->
            if (_binding == null) return@loadEntityInfo
            binding.layoutEntityLoading.visibility = View.GONE
            binding.scrollEntityContent.visibility = View.VISIBLE

            if (result.isSuccess) {
                renderInfo(result.getOrThrow())
            } else {
                binding.tvEntityType.text = "Информация"
                binding.tvEntityDateRange.text = "Нет данных офлайн"
                binding.tvEntityStatsSummary.text = "Откройте расписание при подключении к интернету."
            }
        }
    }

    private fun updateFavoriteIcon(isFav: Boolean) {
        val ctx = requireContext()
        binding.btnEntityFavorite.setImageResource(
            if (isFav) R.drawable.ic_star else R.drawable.ic_star_border
        )
        binding.btnEntityFavorite.setColorFilter(
            ContextCompat.getColor(ctx, if (isFav) R.color.gold else R.color.white)
        )
    }

    private fun renderInfo(info: EntityDetailInfo) {
        val ctx = requireContext()
        binding.tvEntityType.text = info.typeDisplayName

        // Official TulSU Teacher Profile
        if (info.searchField == "PREP") {
            binding.cardTeacherProfile.visibility = View.VISIBLE
            binding.layoutTeacherFields.removeAllViews()
            if (info.teacherProfileFields.isNotEmpty()) {
                for ((label, value) in info.teacherProfileFields) {
                    val row = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(0, 0, 0, (resources.displayMetrics.density * 6).toInt())
                    }
                    val labelTv = TextView(ctx).apply {
                        text = label
                        textSize = 11f
                        setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                    }
                    val valTv = TextView(ctx).apply {
                        text = value
                        textSize = 13f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                    }
                    row.addView(labelTv)
                    row.addView(valTv)
                    binding.layoutTeacherFields.addView(row)
                }
            } else {
                val hintTv = TextView(ctx).apply {
                    text = "Подробные сведения доступны на сайте ТулГУ"
                    textSize = 12f
                    setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                }
                binding.layoutTeacherFields.addView(hintTv)
            }

            binding.btnEntityOpenSite.setOnClickListener {
                val url = info.teacherProfileUrl
                if (!url.isNullOrBlank()) {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    } catch (_: Exception) {
                        Toast.makeText(ctx, "Не удалось открыть браузер", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    (activity as? MainActivity)?.openTeacherPageOnTulsu(info.query)
                }
            }
        } else {
            binding.cardTeacherProfile.visibility = View.GONE
        }

        // Group Academic Metadata (Institute, Direction/Specialty, Course)
        if (info.groupInfoFields.isNotEmpty()) {
            binding.cardGroupInfo.visibility = View.VISIBLE
            binding.layoutGroupFields.removeAllViews()
            for ((label, value) in info.groupInfoFields) {
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, 0, 0, (resources.displayMetrics.density * 6).toInt())
                }
                val labelTv = TextView(ctx).apply {
                    text = label
                    textSize = 11f
                    setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                }
                val valTv = TextView(ctx).apply {
                    text = value
                    textSize = 13f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                }
                row.addView(labelTv)
                row.addView(valTv)
                binding.layoutGroupFields.addView(row)
            }
        } else {
            binding.cardGroupInfo.visibility = View.GONE
        }

        // Schedule stats
        if (info.totalLessons > 0) {
            binding.cardScheduleStats.visibility = View.VISIBLE
            binding.tvEntityDateRange.visibility = if (info.dateRange != null) View.VISIBLE else View.GONE
            binding.tvEntityDateRange.text = "Период: ${info.dateRange}"

            val parts = mutableListOf("Всего пар: ${info.totalLessons}")
            if (info.lecturesCount > 0) parts.add("Лекции: ${info.lecturesCount}")
            if (info.practicesCount > 0) parts.add("Практика: ${info.practicesCount}")
            if (info.labsCount > 0) parts.add("Лабы: ${info.labsCount}")
            if (info.sessionsCount > 0) parts.add("Сессия: ${info.sessionsCount}")
            binding.tvEntityStatsSummary.text = parts.joinToString(" • ")
        } else {
            binding.cardScheduleStats.visibility = View.GONE
        }

        // Academic calendar (for groups)
        if (info.calendarEvents.isNotEmpty()) {
            binding.layoutEntityCalendar.visibility = View.VISIBLE
            binding.layoutEntityCalendarItems.removeAllViews()
            for (ev in info.calendarEvents) {
                val tv = TextView(ctx).apply {
                    text = "${ev.beginDate} — ${ev.endDate}: ${ev.title}"
                    textSize = 12f
                    setPadding(0, 3, 0, 3)
                    setTextColor(
                        ContextCompat.getColor(
                            ctx,
                            if (ev.isSessionOrControl) R.color.accent_adaptive else R.color.text_primary
                        )
                    )
                    if (ev.isSessionOrControl) setTypeface(null, Typeface.BOLD)
                }
                binding.layoutEntityCalendarItems.addView(tv)
            }
        } else {
            binding.layoutEntityCalendar.visibility = View.GONE
        }

        // Related lists depending on entity type (full expandable lists, no hard 15-item cap!)
        when (info.searchField) {
            "GROUP_P" -> {
                populateRelated(
                    binding.layoutRelated1,
                    binding.tvRelated1Title,
                    binding.chipGroupRelated1,
                    "Дисциплины (${info.relatedDisciplines.size})",
                    info.relatedDisciplines
                )
                populateRelated(
                    binding.layoutRelated2,
                    binding.tvRelated2Title,
                    binding.chipGroupRelated2,
                    "Преподаватели (${info.relatedTeachers.size})",
                    info.relatedTeachers
                )
            }
            "PREP" -> {
                populateRelated(
                    binding.layoutRelated1,
                    binding.tvRelated1Title,
                    binding.chipGroupRelated1,
                    "Дисциплины (${info.relatedDisciplines.size})",
                    info.relatedDisciplines
                )
                populateRelated(
                    binding.layoutRelated2,
                    binding.tvRelated2Title,
                    binding.chipGroupRelated2,
                    "Группы (${info.relatedGroups.size})",
                    info.relatedGroups
                )
            }
            "DISCIP" -> {
                populateRelated(
                    binding.layoutRelated1,
                    binding.tvRelated1Title,
                    binding.chipGroupRelated1,
                    "Преподаватели (${info.relatedTeachers.size})",
                    info.relatedTeachers
                )
                populateRelated(
                    binding.layoutRelated2,
                    binding.tvRelated2Title,
                    binding.chipGroupRelated2,
                    "Группы (${info.relatedGroups.size})",
                    info.relatedGroups
                )
            }
            else -> {
                populateRelated(
                    binding.layoutRelated1,
                    binding.tvRelated1Title,
                    binding.chipGroupRelated1,
                    "Дисциплины (${info.relatedDisciplines.size})",
                    info.relatedDisciplines
                )
                populateRelated(
                    binding.layoutRelated2,
                    binding.tvRelated2Title,
                    binding.chipGroupRelated2,
                    "Преподаватели (${info.relatedTeachers.size})",
                    info.relatedTeachers
                )
            }
        }
    }

    private fun populateRelated(
        container: View,
        titleView: TextView,
        chipGroup: com.google.android.material.chip.ChipGroup,
        title: String,
        items: List<String>,
        expanded: Boolean = false
    ) {
        if (items.isEmpty()) {
            container.visibility = View.GONE
            return
        }
        val ctx = requireContext()
        val previewLimit = 8
        container.visibility = View.VISIBLE
        titleView.text = title
        chipGroup.removeAllViews()

        val visibleItems = if (expanded || items.size <= previewLimit) items else items.take(previewLimit)

        for (value in visibleItems) {
            val chip = Chip(ctx).apply {
                text = value
                textSize = 12f
                isCheckable = false
                chipMinHeight = (ctx.resources.displayMetrics.density * 30).toFloat()
                chipBackgroundColor = ContextCompat.getColorStateList(ctx, R.color.chip_bg)
                setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                chipStrokeWidth = 0f
                setOnClickListener {
                    dismiss()
                    onOpenSchedule?.invoke(value)
                }
            }
            chipGroup.addView(chip)
        }

        if (items.size > previewLimit) {
            val toggleChip = Chip(ctx).apply {
                text = if (expanded) "Свернуть" else "Показать все (${items.size})"
                textSize = 12f
                isCheckable = false
                chipMinHeight = (ctx.resources.displayMetrics.density * 30).toFloat()
                chipBackgroundColor = ContextCompat.getColorStateList(ctx, R.color.tonal_container)
                setTextColor(ContextCompat.getColor(ctx, R.color.tonal_on_container))
                chipStrokeColor = ContextCompat.getColorStateList(ctx, R.color.today_border)
                chipStrokeWidth = ctx.resources.displayMetrics.density
                setOnClickListener {
                    populateRelated(container, titleView, chipGroup, title, items, expanded = !expanded)
                }
            }
            chipGroup.addView(toggleChip)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
