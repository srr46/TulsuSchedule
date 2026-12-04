package ru.tulsu.schedule.ui.dialog

import android.graphics.Typeface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.Chip
import kotlinx.coroutines.launch
import ru.tulsu.schedule.R
import ru.tulsu.schedule.data.model.GroupInfo
import ru.tulsu.schedule.data.model.MergedLesson
import ru.tulsu.schedule.data.model.orderGroupsWithActiveFirst
import ru.tulsu.schedule.databinding.DialogLessonDetailsBinding
import ru.tulsu.schedule.ui.adapter.FlatScheduleAdapter
import ru.tulsu.schedule.ui.viewmodel.MainViewModel

class LessonDetailsBottomSheet : BottomSheetDialogFragment() {

    private var _binding: DialogLessonDetailsBinding? = null
    private val binding get() = _binding!!

    private val viewModel: MainViewModel by activityViewModels()

    private var lesson: MergedLesson? = null
    private var onEntityClick: ((String) -> Unit)? = null
    private var onTeacherSiteClick: ((String) -> Unit)? = null
    private var displayedGroups: List<GroupInfo> = emptyList()
    private var activeGroupQuery: String? = null

    companion object {
        fun newInstance(
            lesson: MergedLesson,
            onEntityClick: (String) -> Unit,
            onTeacherSiteClick: (String) -> Unit
        ): LessonDetailsBottomSheet {
            return LessonDetailsBottomSheet().apply {
                this.lesson = lesson
                this.onEntityClick = onEntityClick
                this.onTeacherSiteClick = onTeacherSiteClick
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogLessonDetailsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val data = lesson ?: run {
            dismiss()
            return
        }

        val ctx = requireContext()
        binding.layoutDetailsHeader.setBackgroundColor(
            FlatScheduleAdapter.getLessonCardColor(ctx, data.normalizedClass)
        )
        binding.tvDetailsKind.text = data.kindOfWorkDisplay
        binding.tvDetailsDateTime.text = "${data.date} • ${data.time}"
        binding.tvDetailsDiscipline.text = data.discipline

        // Teacher row: tap -> schedule, long-press -> context menu, right button -> tulsu.ru
        val teacher = data.primaryTeacher
        if (!teacher.isNullOrBlank()) {
            binding.cardActionTeacherSchedule.visibility = View.VISIBLE
            binding.tvActionTeacherName.text = teacher
            binding.layoutActionTeacherMain.setOnClickListener {
                dismiss()
                onEntityClick?.invoke(teacher)
            }
            binding.layoutActionTeacherMain.setOnLongClickListener { v ->
                showQuickEntityContextMenu(v, teacher)
                true
            }
            binding.btnActionTeacherSite.setOnClickListener {
                dismiss()
                onTeacherSiteClick?.invoke(teacher)
            }
        } else {
            binding.cardActionTeacherSchedule.visibility = View.GONE
        }

        // Auditorium action (tap -> schedule, long-press -> context menu)
        val aud = data.primaryAuditorium
        if (!aud.isNullOrBlank()) {
            binding.cardActionAuditorium.visibility = View.VISIBLE
            binding.tvActionAuditoriumName.text = aud
            binding.cardActionAuditorium.setOnClickListener {
                dismiss()
                onEntityClick?.invoke(aud)
            }
            binding.cardActionAuditorium.setOnLongClickListener { v ->
                showQuickEntityContextMenu(v, aud)
                true
            }
        } else {
            binding.cardActionAuditorium.visibility = View.GONE
        }

        // Discipline action (tap -> schedule, long-press -> context menu)
        binding.cardActionDiscipline.setOnClickListener {
            dismiss()
            onEntityClick?.invoke(data.discipline)
        }
        binding.cardActionDiscipline.setOnLongClickListener { v ->
            showQuickEntityContextMenu(v, data.discipline)
            true
        }

        // Groups chips (active group first and highlighted, followed by other groups)
        activeGroupQuery = if (viewModel.currentSearchField == "GROUP_P") viewModel.currentQuery else null
        renderGroupChips(data.allGroups)

        if (!activeGroupQuery.isNullOrBlank()) {
            binding.progressDetailsGroups.visibility = View.VISIBLE
            viewLifecycleOwner.lifecycleScope.launch {
                val fullGroups = viewModel.loadAllGroupsForLesson(data)
                val b = _binding ?: return@launch
                b.progressDetailsGroups.visibility = View.GONE
                if (fullGroups.size > displayedGroups.size) {
                    renderGroupChips(fullGroups)
                    expandBottomSheetIfNeeded()
                }
            }
        }
    }

    private fun expandBottomSheetIfNeeded() {
        val bottomSheet = (dialog as? BottomSheetDialog)
            ?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            ?: return
        BottomSheetBehavior.from(bottomSheet).apply {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
    }

    private fun renderGroupChips(groups: List<GroupInfo>) {
        val ctx = context ?: return
        val binding = _binding ?: return
        displayedGroups = groups
        val ordered = orderGroupsWithActiveFirst(groups, activeGroupQuery)
        if (ordered.isEmpty()) {
            binding.layoutDetailsGroups.visibility = View.GONE
            return
        }

        binding.layoutDetailsGroups.visibility = View.VISIBLE
        binding.chipGroupDetailsGroups.removeAllViews()
        val density = ctx.resources.displayMetrics.density
        val active = activeGroupQuery?.trim()

        for (g in ordered) {
            val isActive = !active.isNullOrBlank() && g.groupName.trim().equals(active, ignoreCase = true)
            val isFav = viewModel.isFavorite(g.groupName)
            val chip = Chip(ctx).apply {
                text = if (isFav) "★ ${g.displayName}" else g.displayName
                textSize = 12f
                isCheckable = false
                chipMinHeight = density * 32f
                when {
                    isActive -> {
                        chipBackgroundColor = ContextCompat.getColorStateList(ctx, R.color.tulsu_red_primary)
                        setTextColor(ContextCompat.getColor(ctx, R.color.white))
                        setTypeface(typeface, Typeface.BOLD)
                        chipStrokeWidth = 0f
                    }
                    isFav -> {
                        chipBackgroundColor = ContextCompat.getColorStateList(ctx, R.color.tonal_container)
                        setTextColor(ContextCompat.getColor(ctx, R.color.tonal_on_container))
                        chipStrokeColor = ContextCompat.getColorStateList(ctx, R.color.today_border)
                        chipStrokeWidth = density * 1f
                    }
                    else -> {
                        chipBackgroundColor = ContextCompat.getColorStateList(ctx, R.color.chip_bg)
                        setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                        chipStrokeWidth = 0f
                    }
                }
                setOnClickListener {
                    dismiss()
                    onEntityClick?.invoke(g.groupName)
                }
                setOnLongClickListener { v ->
                    showQuickEntityContextMenu(v, g.groupName)
                    true
                }
            }
            binding.chipGroupDetailsGroups.addView(chip)
        }
    }

    private fun showQuickEntityContextMenu(anchor: View, targetQuery: String) {
        val ctx = requireContext()
        val isFav = viewModel.isFavorite(targetQuery)
        val popup = PopupMenu(ctx, anchor)
        popup.menu.add(0, 1, 0, "Информация")
        popup.menu.add(0, 2, 1, if (isFav) "Убрать из избранного" else "Добавить в избранное")
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> {
                    val parentFm = parentFragmentManager
                    val callback = onEntityClick
                    dismiss()
                    EntityInfoBottomSheet.newInstance(targetQuery) { selected ->
                        callback?.invoke(selected)
                    }.show(parentFm, "entity_info")
                    true
                }
                2 -> {
                    val added = viewModel.toggleFavoriteFor(targetQuery)
                    renderGroupChips(displayedGroups)
                    Toast.makeText(
                        ctx,
                        if (added) "«$targetQuery» добавлено в избранное" else "«$targetQuery» убрано из избранного",
                        Toast.LENGTH_SHORT
                    ).show()
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
