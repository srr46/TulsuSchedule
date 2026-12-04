package ru.tulsu.schedule.ui.adapter

import android.content.Context
import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import ru.tulsu.schedule.R
import ru.tulsu.schedule.data.model.GradeStatus
import ru.tulsu.schedule.data.model.MarkItem
import ru.tulsu.schedule.data.model.ProgressListItem
import ru.tulsu.schedule.data.model.TermGroup
import ru.tulsu.schedule.databinding.ItemProgressAttestationHeaderBinding
import ru.tulsu.schedule.databinding.ItemProgressMarkBinding
import ru.tulsu.schedule.databinding.ItemProgressTermHeaderBinding

class ProgressAdapter(
    private val onTermClick: (termNumber: Int) -> Unit,
    private val onAttestationHeaderClick: (termNumber: Int) -> Unit,
    private val onTeacherSiteClick: (teacherName: String) -> Unit
) : ListAdapter<ProgressListItem, RecyclerView.ViewHolder>(DIFF_CALLBACK) {

    companion object {
        private const val VIEW_TYPE_TERM = 0
        private const val VIEW_TYPE_MARK = 1
        private const val VIEW_TYPE_ATTESTATION_HEADER = 2

        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<ProgressListItem>() {
            override fun areItemsTheSame(oldItem: ProgressListItem, newItem: ProgressListItem): Boolean {
                return oldItem.itemId == newItem.itemId
            }

            override fun areContentsTheSame(oldItem: ProgressListItem, newItem: ProgressListItem): Boolean {
                return oldItem == newItem
            }
        }
    }

    override fun getItemViewType(position: Int): Int {
        return when (getItem(position)) {
            is ProgressListItem.TermHeader -> VIEW_TYPE_TERM
            is ProgressListItem.AttestationHeader -> VIEW_TYPE_ATTESTATION_HEADER
            is ProgressListItem.AttestationRowItem,
            is ProgressListItem.MarkRowItem -> VIEW_TYPE_MARK
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            VIEW_TYPE_TERM -> TermHeaderVH(
                ItemProgressTermHeaderBinding.inflate(inflater, parent, false),
                onTermClick
            )
            VIEW_TYPE_ATTESTATION_HEADER -> AttestationHeaderVH(
                ItemProgressAttestationHeaderBinding.inflate(inflater, parent, false),
                onAttestationHeaderClick
            )
            else -> MarkRowVH(
                ItemProgressMarkBinding.inflate(inflater, parent, false),
                onTeacherSiteClick
            )
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is ProgressListItem.TermHeader -> (holder as TermHeaderVH).bind(item.group)
            is ProgressListItem.AttestationHeader -> (holder as AttestationHeaderVH).bind(item)
            is ProgressListItem.AttestationRowItem -> (holder as MarkRowVH).bind(item.item)
            is ProgressListItem.MarkRowItem -> (holder as MarkRowVH).bind(item.item)
        }
    }

    class TermHeaderVH(
        private val binding: ItemProgressTermHeaderBinding,
        private val onTermClick: (Int) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(group: TermGroup) {
            binding.tvTermTitle.text = group.termLabel

            if (group.passedCount > 0) {
                binding.tvTermPassedPill.visibility = View.VISIBLE
                binding.tvTermPassedPill.text = "✓ ${group.passedCount}"
            } else {
                binding.tvTermPassedPill.visibility = View.GONE
            }

            if (group.failedCount > 0) {
                binding.tvTermFailedPill.visibility = View.VISIBLE
                binding.tvTermFailedPill.text = "✕ ${group.failedCount}"
            } else {
                binding.tvTermFailedPill.visibility = View.GONE
            }

            binding.ivTermExpand.setImageResource(
                if (group.isExpanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more
            )

            binding.cardTermHeader.setOnClickListener {
                onTermClick(group.termNumber)
            }
        }
    }

    class AttestationHeaderVH(
        private val binding: ItemProgressAttestationHeaderBinding,
        private val onAttestationHeaderClick: (Int) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: ProgressListItem.AttestationHeader) {
            binding.tvAttestationCountPill.text = item.count.toString()
            binding.ivAttestationExpand.setImageResource(
                if (item.isExpanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more
            )
            binding.layoutAttestationHeader.setOnClickListener {
                onAttestationHeaderClick(item.termNumber)
            }
        }
    }

    class MarkRowVH(
        private val binding: ItemProgressMarkBinding,
        private val onTeacherSiteClick: (String) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: MarkItem) {
            val ctx = binding.root.context

            binding.tvMarkDiscipline.text = if (item.hasRecredit) {
                "${item.discipline} *"
            } else {
                item.discipline
            }

            val (accentColor, softBgColor) = resolveGradeColors(ctx, item.gradeStatus)
            binding.viewGradeStripe.setBackgroundColor(accentColor)
            binding.cardMark.setCardBackgroundColor(softBgColor)

            if (item.markTitle.isNotBlank()) {
                binding.tvMarkBadge.visibility = View.VISIBLE
                binding.tvMarkBadge.text = item.markTitle
                binding.tvMarkBadge.background.mutate().setTint(accentColor)
            } else {
                binding.tvMarkBadge.visibility = View.VISIBLE
                binding.tvMarkBadge.text = "Нет оценки"
                binding.tvMarkBadge.background.mutate().setTint(
                    ContextCompat.getColor(ctx, R.color.grade_neutral)
                )
            }

            // Points & Teacher
            val hasPoints = item.mark.isNotBlank()
            val hasTeacher = item.teacherMark.isNotBlank()
            binding.layoutMarkMeta.visibility = if (hasPoints || hasTeacher) View.VISIBLE else View.GONE

            if (hasPoints) {
                binding.tvMarkPoints.visibility = View.VISIBLE
                binding.tvMarkPoints.text = "Баллы: ${item.mark}"
                binding.tvMarkPoints.setTextColor(accentColor)
            } else {
                binding.tvMarkPoints.visibility = View.GONE
            }

            if (hasTeacher) {
                binding.tvMarkTeacher.visibility = View.VISIBLE
                binding.tvMarkTeacher.text = item.teacherMark
                binding.btnMarkTeacherSite.visibility = View.VISIBLE
                val openSite = View.OnClickListener { onTeacherSiteClick(item.teacherMark) }
                binding.tvMarkTeacher.setOnClickListener(openSite)
                binding.btnMarkTeacherSite.setOnClickListener(openSite)
            } else {
                binding.tvMarkTeacher.visibility = View.GONE
                binding.btnMarkTeacherSite.visibility = View.GONE
            }

            // Retake notice
            if (item.hasRetake) {
                binding.tvMarkRetake.visibility = View.VISIBLE
                binding.tvMarkRetake.text = item.retake
                val retakeColorRes = if (item.isNotRequired) R.color.grade_neutral else R.color.grade_fail
                binding.tvMarkRetake.backgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(ctx, retakeColorRes)
                )
            } else {
                binding.tvMarkRetake.visibility = View.GONE
            }
        }

        private fun resolveGradeColors(ctx: Context, status: GradeStatus): Pair<Int, Int> {
            return when (status) {
                GradeStatus.EXCELLENT -> Pair(
                    ContextCompat.getColor(ctx, R.color.grade_excellent),
                    ContextCompat.getColor(ctx, R.color.grade_excellent_soft)
                )
                GradeStatus.GOOD -> Pair(
                    ContextCompat.getColor(ctx, R.color.grade_good),
                    ContextCompat.getColor(ctx, R.color.grade_good_soft)
                )
                GradeStatus.PASS -> Pair(
                    ContextCompat.getColor(ctx, R.color.grade_pass),
                    ContextCompat.getColor(ctx, R.color.grade_good_soft)
                )
                GradeStatus.SATISFACTORY -> Pair(
                    ContextCompat.getColor(ctx, R.color.grade_satisfactory),
                    ContextCompat.getColor(ctx, R.color.grade_satisfactory_soft)
                )
                GradeStatus.FAIL -> Pair(
                    ContextCompat.getColor(ctx, R.color.grade_fail),
                    ContextCompat.getColor(ctx, R.color.grade_fail_soft)
                )
                GradeStatus.NEUTRAL -> Pair(
                    ContextCompat.getColor(ctx, R.color.grade_neutral),
                    ContextCompat.getColor(ctx, R.color.surface_card)
                )
            }
        }
    }
}
