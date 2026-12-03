package ru.tulsu.schedule.ui.dialog

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import ru.tulsu.schedule.data.model.CalendarEvent
import ru.tulsu.schedule.databinding.DialogCalendarBottomSheetBinding
import ru.tulsu.schedule.ui.adapter.CalendarEventsAdapter

class CalendarBottomSheet : BottomSheetDialogFragment() {

    private var _binding: DialogCalendarBottomSheetBinding? = null
    private val binding get() = _binding!!

    private var events: List<CalendarEvent> = emptyList()
    private var queryTitle: String = ""

    companion object {
        fun newInstance(queryTitle: String, events: List<CalendarEvent>): CalendarBottomSheet {
            val sheet = CalendarBottomSheet()
            sheet.queryTitle = queryTitle
            sheet.events = events
            return sheet
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogCalendarBottomSheetBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.tvCalendarSubtitle.text = "Учебный график для: $queryTitle"

        if (events.isEmpty()) {
            binding.tvCalendarEmpty.visibility = View.VISIBLE
            binding.rvCalendarEvents.visibility = View.GONE
        } else {
            binding.tvCalendarEmpty.visibility = View.GONE
            binding.rvCalendarEvents.visibility = View.VISIBLE

            val adapter = CalendarEventsAdapter()
            binding.rvCalendarEvents.layoutManager = LinearLayoutManager(requireContext())
            binding.rvCalendarEvents.adapter = adapter
            adapter.submitList(events)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
