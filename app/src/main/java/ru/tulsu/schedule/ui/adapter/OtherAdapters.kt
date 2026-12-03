package ru.tulsu.schedule.ui.adapter

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Filter
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import ru.tulsu.schedule.R
import ru.tulsu.schedule.data.model.CalendarEvent
import ru.tulsu.schedule.data.model.DictionaryItem
import ru.tulsu.schedule.databinding.ItemCalendarEventBinding
import ru.tulsu.schedule.databinding.ItemSearchSuggestionBinding

class SearchSuggestionsAdapter(
    context: Context,
    private val onItemClick: (DictionaryItem) -> Unit
) : ArrayAdapter<DictionaryItem>(context, 0) {

    private val items = mutableListOf<DictionaryItem>()

    fun updateData(newItems: List<DictionaryItem>) {
        items.clear()
        items.addAll(newItems)
        clear()
        addAll(newItems)
        notifyDataSetChanged()
    }

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val binding = if (convertView == null) {
            ItemSearchSuggestionBinding.inflate(
                LayoutInflater.from(parent.context), parent, false
            )
        } else {
            ItemSearchSuggestionBinding.bind(convertView)
        }

        val item = getItem(position)
        if (item != null) {
            binding.tvSuggestionValue.text = item.value
            binding.tvSuggestionType.text = item.getTypeDisplayName()

            val badgeColor = when {
                item.isGroup -> ContextCompat.getColor(context, R.color.tulsu_red_accent)
                item.isTeacher -> ContextCompat.getColor(context, R.color.lesson_lecture_bg)
                item.isAuditorium -> ContextCompat.getColor(context, R.color.lesson_lab_bg)
                else -> ContextCompat.getColor(context, R.color.lesson_practice_bg)
            }
            binding.tvSuggestionType.background.mutate().setTint(badgeColor)

            binding.root.setOnClickListener {
                onItemClick(item)
            }
        }

        return binding.root
    }

    override fun getFilter(): Filter {
        return object : Filter() {
            override fun performFiltering(constraint: CharSequence?): FilterResults {
                val results = FilterResults()
                results.values = items
                results.count = items.size
                return results
            }

            override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
                notifyDataSetChanged()
            }
        }
    }
}

class CalendarEventsAdapter : RecyclerView.Adapter<CalendarEventsAdapter.CalendarViewHolder>() {

    private val events = mutableListOf<CalendarEvent>()

    fun submitList(newEvents: List<CalendarEvent>) {
        events.clear()
        events.addAll(newEvents)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CalendarViewHolder {
        val binding = ItemCalendarEventBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return CalendarViewHolder(binding)
    }

    override fun onBindViewHolder(holder: CalendarViewHolder, position: Int) {
        holder.bind(events[position])
    }

    override fun getItemCount(): Int = events.size

    class CalendarViewHolder(
        private val binding: ItemCalendarEventBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(event: CalendarEvent) {
            val ctx = binding.root.context
            binding.tvEventDateRange.text = "${event.beginDate} — ${event.endDate}"
            binding.tvEventTitle.text = event.title.replaceFirstChar { it.uppercase() }

            if (event.isSessionOrControl) {
                binding.viewEventAccent.setBackgroundColor(ContextCompat.getColor(ctx, R.color.lesson_session_bg))
                binding.cardCalendarEvent.setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.grade_fail_soft))
            } else {
                binding.viewEventAccent.setBackgroundColor(ContextCompat.getColor(ctx, R.color.lesson_lecture_bg))
                binding.cardCalendarEvent.setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.surface_elevated))
            }
        }
    }
}
