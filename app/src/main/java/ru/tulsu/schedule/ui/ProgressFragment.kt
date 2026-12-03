package ru.tulsu.schedule.ui

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.LinearLayoutManager
import ru.tulsu.schedule.R
import ru.tulsu.schedule.data.model.GradeStatus
import ru.tulsu.schedule.data.repository.ProgressBundle
import ru.tulsu.schedule.databinding.FragmentProgressBinding
import ru.tulsu.schedule.ui.adapter.ProgressAdapter
import ru.tulsu.schedule.ui.viewmodel.MainViewModel
import ru.tulsu.schedule.ui.viewmodel.ProgressUiState

class ProgressFragment : Fragment() {

    private var _binding: FragmentProgressBinding? = null
    private val binding get() = _binding!!

    private val viewModel: MainViewModel by activityViewModels()
    private lateinit var progressAdapter: ProgressAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProgressBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupRecyclerView()
        setupInputs()
        setupSwipeRefresh()
        observeViewModel()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    fun loadFromIntent(affair: String?, group: String?) {
        if (_binding != null) {
            if (!affair.isNullOrBlank()) binding.editAffair.setText(affair)
            if (!group.isNullOrBlank()) binding.editProgressGroup.setText(group)
        }
        if (!affair.isNullOrBlank() && !group.isNullOrBlank()) {
            viewModel.loadProgress(affair, group)
        }
    }

    /** Refreshes progress from the current input fields or last saved query. */
    fun refresh() {
        if (_binding != null) {
            val affair = binding.editAffair.text.toString().trim()
            val group = binding.editProgressGroup.text.toString().trim()
            if (affair.isNotEmpty() && group.isNotEmpty()) {
                hideKeyboard()
                viewModel.loadProgress(affair, group, forceRefresh = true)
                return
            }
        }
        viewModel.refreshProgress()
    }

    private fun setupRecyclerView() {
        progressAdapter = ProgressAdapter(
            onTermClick = { termNumber ->
                viewModel.toggleTermExpanded(termNumber)
            },
            onTeacherSiteClick = { teacherName ->
                (activity as? MainActivity)?.openTeacherPageOnTulsu(teacherName)
            }
        )

        binding.rvProgressList.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = progressAdapter
            setItemViewCacheSize(24)
            itemAnimator = null
        }
    }

    private fun setupInputs() {
        val savedAffair = viewModel.savedAffair
        val savedGroup = viewModel.savedProgressGroup ?: viewModel.currentQuery
        if (!savedAffair.isNullOrBlank()) {
            binding.editAffair.setText(savedAffair)
        }
        if (!savedGroup.isNullOrBlank()) {
            binding.editProgressGroup.setText(savedGroup)
        }

        val triggerSearch = {
            val affair = binding.editAffair.text.toString().trim()
            val group = binding.editProgressGroup.text.toString().trim()
            hideKeyboard()
            viewModel.loadProgress(affair, group)
        }

        binding.btnSearchProgress.setOnClickListener { triggerSearch() }
        binding.editProgressGroup.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                triggerSearch()
                true
            } else false
        }
    }

    private fun setupSwipeRefresh() {
        binding.swipeRefreshProgress.setColorSchemeColors(
            ContextCompat.getColor(requireContext(), R.color.tulsu_red_accent)
        )
        binding.swipeRefreshProgress.setOnRefreshListener {
            val affair = binding.editAffair.text.toString().trim()
            val group = binding.editProgressGroup.text.toString().trim()
            if (affair.isNotEmpty() && group.isNotEmpty()) {
                viewModel.loadProgress(affair, group, forceRefresh = true)
            } else {
                viewModel.refreshProgress()
                binding.swipeRefreshProgress.isRefreshing = false
            }
        }
    }

    private fun observeViewModel() {
        viewModel.progressState.observe(viewLifecycleOwner) { state ->
            when (state) {
                is ProgressUiState.Idle -> {
                    binding.layoutProgressLoading.visibility = View.GONE
                    binding.layoutProgressEmpty.visibility = View.VISIBLE
                    binding.tvProgressEmptyMessage.text = getString(R.string.progress_empty_prompt)
                    binding.rvProgressList.visibility = View.GONE
                    binding.layoutProgressSummary.visibility = View.GONE
                    binding.tvProgressCacheNotice.visibility = View.GONE
                    binding.tvRecreditFootnote.visibility = View.GONE
                    binding.swipeRefreshProgress.isRefreshing = false
                }
                is ProgressUiState.Loading -> {
                    binding.layoutProgressLoading.visibility = View.VISIBLE
                    binding.layoutProgressEmpty.visibility = View.GONE
                    binding.rvProgressList.visibility = View.GONE
                    binding.layoutProgressSummary.visibility = View.GONE
                    binding.tvProgressCacheNotice.visibility = View.GONE
                    binding.tvRecreditFootnote.visibility = View.GONE
                    binding.swipeRefreshProgress.isRefreshing = false
                }
                is ProgressUiState.Success -> {
                    binding.layoutProgressLoading.visibility = View.GONE
                    binding.layoutProgressEmpty.visibility = View.GONE
                    binding.rvProgressList.visibility = View.VISIBLE
                    binding.swipeRefreshProgress.isRefreshing = false
                    renderBundle(state.bundle)
                }
                is ProgressUiState.Error -> {
                    binding.layoutProgressLoading.visibility = View.GONE
                    binding.layoutProgressEmpty.visibility = View.VISIBLE
                    binding.tvProgressEmptyMessage.text = state.message
                    binding.rvProgressList.visibility = View.GONE
                    binding.layoutProgressSummary.visibility = View.GONE
                    binding.tvProgressCacheNotice.visibility = View.GONE
                    binding.tvRecreditFootnote.visibility = View.GONE
                    binding.swipeRefreshProgress.isRefreshing = false
                }
            }
        }

        viewModel.progressFlatItems.observe(viewLifecycleOwner) { items ->
            progressAdapter.submitList(items)
        }
    }

    private fun renderBundle(bundle: ProgressBundle) {
        if (binding.editAffair.text.toString() != bundle.affair) {
            binding.editAffair.setText(bundle.affair)
        }
        if (binding.editProgressGroup.text.toString() != bundle.group) {
            binding.editProgressGroup.setText(bundle.group)
        }

        binding.tvProgressCacheNotice.visibility = if (bundle.isFromCache) View.VISIBLE else View.GONE
        binding.tvRecreditFootnote.visibility = if (bundle.hasAnyRecredit) View.VISIBLE else View.GONE

        val passed = bundle.rawMarks.count {
            it.gradeStatus == GradeStatus.EXCELLENT ||
                it.gradeStatus == GradeStatus.GOOD ||
                it.gradeStatus == GradeStatus.PASS ||
                it.gradeStatus == GradeStatus.SATISFACTORY
        }
        val failed = bundle.rawMarks.count { it.gradeStatus == GradeStatus.FAIL }
        val retakes = bundle.rawMarks.count { it.hasRetake }

        binding.layoutProgressSummary.visibility = View.VISIBLE
        binding.tvSummaryPassed.text = "Сдано: $passed"
        binding.tvSummaryFailed.text = "Долги: $failed"
        binding.tvSummaryRetakes.text = "Направл.: $retakes"
        binding.tvSummaryFailed.visibility = if (failed > 0) View.VISIBLE else View.GONE
        binding.tvSummaryRetakes.visibility = if (retakes > 0) View.VISIBLE else View.GONE
    }

    private fun hideKeyboard() {
        val v = view ?: return
        val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(v.windowToken, 0)
    }
}
