package ru.tulsu.schedule.ui.dialog

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import ru.tulsu.schedule.data.model.LessonVariant
import ru.tulsu.schedule.data.model.MergedLesson
import ru.tulsu.schedule.databinding.DialogLessonVariantsBinding
import ru.tulsu.schedule.databinding.ItemLessonVariantBinding
import ru.tulsu.schedule.ui.adapter.FlatScheduleAdapter

class LessonVariantsBottomSheet : BottomSheetDialogFragment() {

    private var _binding: DialogLessonVariantsBinding? = null
    private val binding get() = _binding!!

    private var lesson: MergedLesson? = null
    private var onEntityClick: ((String) -> Unit)? = null
    private var onTeacherSiteClick: ((String) -> Unit)? = null

    companion object {
        fun newInstance(
            lesson: MergedLesson,
            onEntityClick: (String) -> Unit,
            onTeacherSiteClick: (String) -> Unit
        ): LessonVariantsBottomSheet {
            return LessonVariantsBottomSheet().apply {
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
        _binding = DialogLessonVariantsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val data = lesson ?: run {
            dismiss()
            return
        }

        binding.layoutVariantsHeader.setBackgroundColor(
            FlatScheduleAdapter.getLessonCardColor(requireContext(), data.normalizedClass)
        )
        binding.tvVariantsKind.text = data.kindOfWorkDisplay
        binding.tvVariantsTitle.text = data.discipline
        binding.tvVariantsSubtitle.text = "${data.date} • ${data.time} • ${data.variants.size} вар."

        val allVariants = data.variants
        val adapter = VariantsAdapter(
            onVariantClick = { variant ->
                val singleLesson = data.copy(
                    id = "${data.id}|${variant.auditorium.orEmpty()}|${variant.teacher.orEmpty()}",
                    variants = listOf(variant)
                )
                LessonDetailsBottomSheet.newInstance(
                    lesson = singleLesson,
                    onEntityClick = { query ->
                        dismissAllowingStateLoss()
                        onEntityClick?.invoke(query)
                    },
                    onTeacherSiteClick = { teacher ->
                        dismissAllowingStateLoss()
                        onTeacherSiteClick?.invoke(teacher)
                    }
                ).show(parentFragmentManager, "lesson_details")
            },
            onTeacherSiteClick = { teacher ->
                dismiss()
                onTeacherSiteClick?.invoke(teacher)
            }
        )

        binding.rvVariants.layoutManager = LinearLayoutManager(requireContext())
        binding.rvVariants.adapter = adapter
        adapter.submitList(allVariants)

        binding.editVariantFilter.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                val q = s?.toString()?.trim().orEmpty()
                if (q.isEmpty()) {
                    adapter.submitList(allVariants)
                } else {
                    adapter.submitList(
                        allVariants.filter {
                            (it.teacher?.contains(q, ignoreCase = true) == true) ||
                                (it.auditorium?.contains(q, ignoreCase = true) == true)
                        }
                    )
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private class VariantsAdapter(
        private val onVariantClick: (LessonVariant) -> Unit,
        private val onTeacherSiteClick: (String) -> Unit
    ) : RecyclerView.Adapter<VariantsAdapter.VariantVH>() {

        private val items = mutableListOf<LessonVariant>()

        fun submitList(newItems: List<LessonVariant>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VariantVH {
            val binding = ItemLessonVariantBinding.inflate(
                LayoutInflater.from(parent.context), parent, false
            )
            return VariantVH(binding, onVariantClick, onTeacherSiteClick)
        }

        override fun onBindViewHolder(holder: VariantVH, position: Int) {
            holder.bind(items[position])
        }

        override fun getItemCount(): Int = items.size

        class VariantVH(
            private val binding: ItemLessonVariantBinding,
            private val onVariantClick: (LessonVariant) -> Unit,
            private val onTeacherSiteClick: (String) -> Unit
        ) : RecyclerView.ViewHolder(binding.root) {

            fun bind(variant: LessonVariant) {
                binding.cardVariant.setOnClickListener { onVariantClick(variant) }

                val teacher = variant.teacher
                if (!teacher.isNullOrBlank()) {
                    binding.tvVariantTeacher.visibility = View.VISIBLE
                    binding.tvVariantTeacher.text = teacher
                    binding.btnVariantTeacherSite.visibility = View.VISIBLE
                    binding.btnVariantTeacherSite.setOnClickListener { onTeacherSiteClick(teacher) }
                } else {
                    binding.tvVariantTeacher.visibility = View.GONE
                    binding.btnVariantTeacherSite.visibility = View.GONE
                }

                val aud = variant.auditorium
                if (!aud.isNullOrBlank()) {
                    binding.tvVariantAuditorium.visibility = View.VISIBLE
                    binding.tvVariantAuditorium.text = aud
                } else {
                    binding.tvVariantAuditorium.visibility = View.GONE
                }
            }
        }
    }
}
