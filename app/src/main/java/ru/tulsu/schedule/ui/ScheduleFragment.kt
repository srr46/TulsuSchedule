package ru.tulsu.schedule.ui

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.PopupMenu
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.chip.Chip
import ru.tulsu.schedule.R
import ru.tulsu.schedule.data.repository.ScheduleBundle
import ru.tulsu.schedule.databinding.FragmentScheduleBinding
import ru.tulsu.schedule.ui.adapter.FlatScheduleAdapter
import ru.tulsu.schedule.ui.adapter.SearchSuggestionsAdapter
import ru.tulsu.schedule.ui.dialog.EntityInfoBottomSheet
import ru.tulsu.schedule.ui.dialog.LessonDetailsBottomSheet
import ru.tulsu.schedule.ui.dialog.LessonVariantsBottomSheet
import ru.tulsu.schedule.ui.viewmodel.MainViewModel
import ru.tulsu.schedule.ui.viewmodel.UiState

class ScheduleFragment : Fragment() {

    private var _binding: FragmentScheduleBinding? = null
    private val binding get() = _binding!!

    private val viewModel: MainViewModel by activityViewModels()

    private lateinit var flatAdapter: FlatScheduleAdapter
    private lateinit var suggestionsAdapter: SearchSuggestionsAdapter

    private var currentBundle: ScheduleBundle? = null
    private var lastAutoScrolledQuery: String? = null
    private var pendingAutoScroll: Boolean = false
    private var isProgrammaticSearchUpdate = false

    private val tickerHandler = Handler(Looper.getMainLooper())
    private val minuteTicker = object : Runnable {
        override fun run() {
            viewModel.refreshDayStatesIfNeeded()
            refreshTodayTimeBadges()
            scheduleNextMinuteTick()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentScheduleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupRecyclerViews()
        setupSearch()
        setupControls()
        setupSwipeRefresh()
        observeViewModel()
    }

    override fun onResume() {
        super.onResume()
        if (!isHidden) {
            viewModel.refreshDayStatesIfNeeded()
            refreshTodayTimeBadges()
            scheduleNextMinuteTick()
        }
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) {
            tickerHandler.removeCallbacks(minuteTicker)
        } else {
            viewModel.refreshDayStatesIfNeeded()
            refreshTodayTimeBadges()
            scheduleNextMinuteTick()
        }
    }

    override fun onPause() {
        super.onPause()
        tickerHandler.removeCallbacks(minuteTicker)
    }

    private fun scheduleNextMinuteTick() {
        tickerHandler.removeCallbacks(minuteTicker)
        val nowMs = System.currentTimeMillis()
        val delayMs = 60_000L - (nowMs % 60_000L) + 150L
        tickerHandler.postDelayed(minuteTicker, delayMs)
    }

    private fun refreshTodayTimeBadges() {
        val binding = _binding ?: return
        // Rebind only today's items so alpha (past) and timers update cleanly
        val flatList = flatAdapter.currentList
        if (flatList.isNotEmpty()) {
            val firstToday = flatList.indexOfFirst {
                it is ru.tulsu.schedule.data.model.ScheduleListItem.LessonItem && it.isToday
            }
            if (firstToday != -1) {
                val lastToday = flatList.indexOfLast {
                    it is ru.tulsu.schedule.data.model.ScheduleListItem.LessonItem && it.isToday
                }
                val count = lastToday - firstToday + 1
                if (binding.rvScheduleList.isComputingLayout) {
                    binding.rvScheduleList.post {
                        if (_binding != null) {
                            flatAdapter.notifyItemRangeChanged(firstToday, count)
                        }
                    }
                } else {
                    flatAdapter.notifyItemRangeChanged(firstToday, count)
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        tickerHandler.removeCallbacks(minuteTicker)
        _binding = null
    }

    fun applyQueryFromIntent(query: String) {
        if (_binding != null) {
            setSearchTextSilently(query)
        }
        viewModel.loadSchedule(query)
    }

    private fun setupRecyclerViews() {
        val onEntityClick: (String) -> Unit = { query ->
            setSearchTextSilently(query)
            viewModel.loadSchedule(query)
        }
        val onTeacherSiteClick: (String) -> Unit = { teacherName ->
            (activity as? MainActivity)?.openTeacherPageOnTulsu(teacherName)
        }
        val onLessonClick: (ru.tulsu.schedule.data.model.MergedLesson) -> Unit = { lesson ->
            if (lesson.isMerged) {
                LessonVariantsBottomSheet.newInstance(
                    lesson = lesson,
                    onEntityClick = onEntityClick,
                    onTeacherSiteClick = onTeacherSiteClick
                ).show(parentFragmentManager, "lesson_variants")
            } else {
                LessonDetailsBottomSheet.newInstance(
                    lesson = lesson,
                    onEntityClick = onEntityClick,
                    onTeacherSiteClick = onTeacherSiteClick
                ).show(parentFragmentManager, "lesson_details")
            }
        }

        // High-performance flat list RecyclerView
        flatAdapter = FlatScheduleAdapter(onLessonClick)
        binding.rvScheduleList.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = flatAdapter
            setItemViewCacheSize(24)
            itemAnimator = null
        }
    }

    private fun setupSearch() {
        suggestionsAdapter = SearchSuggestionsAdapter(requireContext()) { item ->
            setSearchTextSilently(item.value)
            binding.editSearch.dismissDropDown()
            hideKeyboard()
            viewModel.loadSchedule(item.value)
        }

        binding.editSearch.setAdapter(suggestionsAdapter)
        binding.editSearch.threshold = 2

        binding.editSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                val text = s?.toString().orEmpty()
                binding.btnClearSearch.visibility = if (text.isNotEmpty()) View.VISIBLE else View.GONE
                if (!isProgrammaticSearchUpdate) {
                    viewModel.onSearchInput(text)
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.editSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val query = binding.editSearch.text.toString().trim()
                if (query.isNotEmpty()) {
                    hideKeyboard()
                    binding.editSearch.dismissDropDown()
                    viewModel.loadSchedule(query)
                }
                true
            } else false
        }

        binding.btnClearSearch.setOnClickListener {
            binding.editSearch.setText("")
            binding.editSearch.requestFocus()
            val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(binding.editSearch, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun setupControls() {
        binding.btnTeacherProfileBanner.setOnClickListener {
            val bundle = currentBundle ?: return@setOnClickListener
            if (bundle.searchField == "PREP") {
                (activity as? MainActivity)?.openTeacherPageOnTulsu(bundle.query)
            }
        }

        binding.fabToday.setOnClickListener {
            scrollToToday(smooth = true)
        }

        binding.btnCloseAnnouncement.setOnClickListener {
            binding.layoutAnnouncement.visibility = View.GONE
        }
    }

    private fun setupSwipeRefresh() {
        binding.swipeRefresh.setColorSchemeColors(
            ContextCompat.getColor(requireContext(), R.color.tulsu_red_accent)
        )
        binding.swipeRefresh.setOnRefreshListener {
            viewModel.refresh()
        }
    }

    private fun observeViewModel() {
        viewModel.uiState.observe(viewLifecycleOwner) { state ->
            when (state) {
                is UiState.Idle -> {
                    binding.layoutLoading.visibility = View.GONE
                    binding.layoutEmpty.visibility = View.VISIBLE
                    binding.tvEmptyMessage.text = getString(R.string.empty_prompt)
                    binding.rvScheduleList.visibility = View.GONE
                    binding.btnTeacherProfileBanner.visibility = View.GONE
                    binding.fabToday.visibility = View.GONE
                    binding.swipeRefresh.isRefreshing = false
                }
                is UiState.Loading -> {
                    binding.layoutLoading.visibility = View.VISIBLE
                    binding.layoutEmpty.visibility = View.GONE
                    binding.rvScheduleList.visibility = View.GONE
                    binding.btnTeacherProfileBanner.visibility = View.GONE
                    binding.tvCacheNotice.visibility = View.GONE
                    binding.fabToday.visibility = View.GONE
                    binding.swipeRefresh.isRefreshing = false
                }
                is UiState.Success -> {
                    binding.layoutLoading.visibility = View.GONE
                    binding.layoutEmpty.visibility = View.GONE
                    binding.swipeRefresh.isRefreshing = false
                    renderScheduleBundle(state.bundle)
                }
                is UiState.Error -> {
                    binding.layoutLoading.visibility = View.GONE
                    binding.layoutEmpty.visibility = View.VISIBLE
                    binding.tvEmptyMessage.text = state.message
                    binding.rvScheduleList.visibility = View.GONE
                    binding.btnTeacherProfileBanner.visibility = View.GONE
                    binding.fabToday.visibility = View.GONE
                    binding.swipeRefresh.isRefreshing = false
                }
            }
        }

        viewModel.flattenedItems.observe(viewLifecycleOwner) { items ->
            flatAdapter.submitList(items) {
                if (_binding == null) return@submitList
                if (pendingAutoScroll && items.isNotEmpty()) {
                    binding.rvScheduleList.post {
                        if (_binding == null) return@post
                        scrollToToday(smooth = false)
                        pendingAutoScroll = false
                    }
                }
                updateTodayFabVisibility()
            }
        }

        viewModel.searchSuggestions.observe(viewLifecycleOwner) { suggestions ->
            suggestionsAdapter.updateData(suggestions)
            if (suggestions.isNotEmpty() && binding.editSearch.hasFocus()) {
                binding.editSearch.showDropDown()
            }
        }

        viewModel.favorites.observe(viewLifecycleOwner) { favs ->
            updateQuickChips(favs, viewModel.recentQueries.value ?: emptyList())
        }

        viewModel.recentQueries.observe(viewLifecycleOwner) { recents ->
            updateQuickChips(viewModel.favorites.value ?: emptyList(), recents)
        }
    }

    private fun renderScheduleBundle(bundle: ScheduleBundle) {
        val isNewQuery = lastAutoScrolledQuery != bundle.query
        currentBundle = bundle

        if (binding.editSearch.text.toString() != bundle.query) {
            setSearchTextSilently(bundle.query)
        }

        // Announcement
        if (!bundle.announcement.isNullOrBlank()) {
            binding.layoutAnnouncement.visibility = View.VISIBLE
            binding.tvAnnouncement.text = bundle.announcement
        } else {
            binding.layoutAnnouncement.visibility = View.GONE
        }

        // Offline notice
        binding.tvCacheNotice.visibility = if (bundle.isFromCache) View.VISIBLE else View.GONE

        // Teacher TulSU profile button (when viewing a teacher's schedule)
        binding.btnTeacherProfileBanner.visibility =
            if (bundle.searchField == "PREP") View.VISIBLE else View.GONE

        // Refresh chip active highlight for newly loaded query
        updateQuickChips(
            viewModel.favorites.value ?: emptyList(),
            viewModel.recentQueries.value ?: emptyList()
        )

        binding.rvScheduleList.visibility = View.VISIBLE
        updateTodayFabVisibility()

        if (isNewQuery) {
            lastAutoScrolledQuery = bundle.query
            pendingAutoScroll = true
            tryScrollImmediatelyIfReady()
        }
    }

    private fun tryScrollImmediatelyIfReady() {
        if (flatAdapter.itemCount > 0) {
            binding.rvScheduleList.post {
                if (_binding == null) return@post
                scrollToToday(smooth = false)
                pendingAutoScroll = false
            }
        }
    }

    private fun updateTodayFabVisibility() {
        val bundle = currentBundle
        val hasBundle = bundle != null && viewModel.uiState.value is UiState.Success
        val hasItems = (bundle?.days?.isNotEmpty() == true) || flatAdapter.itemCount > 0
        if (hasBundle && hasItems) {
            binding.fabToday.visibility = View.VISIBLE
            binding.fabToday.show()
        } else {
            binding.fabToday.visibility = View.GONE
        }
    }

    private fun scrollToToday(smooth: Boolean) {
        val pos = flatAdapter.findTodayPosition()
        if (pos != -1) {
            val lm = binding.rvScheduleList.layoutManager as? LinearLayoutManager
            if (smooth) {
                // Jump closer first if very far away so smooth scroll feels snappy and responsive
                val firstVisible = lm?.findFirstVisibleItemPosition() ?: 0
                if (kotlin.math.abs(firstVisible - pos) > 35) {
                    val jumpPos = if (pos > firstVisible) pos - 15 else pos + 15
                    lm?.scrollToPositionWithOffset(jumpPos.coerceIn(0, flatAdapter.itemCount - 1), 0)
                }
                lm?.scrollToPositionWithOffset(pos, 0)
            } else {
                lm?.scrollToPositionWithOffset(pos, 0)
            }
        }
    }

    private fun updateQuickChips(favorites: List<String>, recents: List<String>) {
        val ctx = requireContext()
        binding.chipGroupQuick.removeAllViews()

        val activeQuery = currentBundle?.query ?: viewModel.currentQuery
        val density = ctx.resources.displayMetrics.density
        val visibleRecents = recents.filter { !favorites.contains(it) }.take(8)

        binding.scrollChips.visibility = if (favorites.isEmpty() && visibleRecents.isEmpty()) {
            View.GONE
        } else {
            View.VISIBLE
        }

        // Favorites first (ordered, highlighted cleanly, 1-tap switch, long-press context menu)
        for (fav in favorites) {
            val isActive = fav == activeQuery
            val chip = Chip(ctx).apply {
                text = "★ $fav"
                textSize = 12.5f
                isCheckable = false
                chipMinHeight = 34f * density
                if (isActive) {
                    chipBackgroundColor = ContextCompat.getColorStateList(ctx, R.color.tulsu_red_primary)
                    setTextColor(ContextCompat.getColor(ctx, R.color.white))
                    chipStrokeWidth = 0f
                } else {
                    chipBackgroundColor = ContextCompat.getColorStateList(ctx, R.color.tonal_container)
                    setTextColor(ContextCompat.getColor(ctx, R.color.tonal_on_container))
                    chipStrokeColor = ContextCompat.getColorStateList(ctx, R.color.today_border)
                    chipStrokeWidth = 1f * density
                }
                setOnClickListener {
                    setSearchTextSilently(fav)
                    viewModel.loadSchedule(fav)
                }
                setOnLongClickListener { v ->
                    showEntityContextMenu(v, fav, isFavorite = true, isInRecents = recents.contains(fav))
                    true
                }
            }
            binding.chipGroupQuick.addView(chip)
        }

        // Recents right after favorites
        for (recent in visibleRecents) {
            val isActive = recent == activeQuery
            val chip = Chip(ctx).apply {
                text = recent
                textSize = 12.5f
                isCheckable = false
                chipMinHeight = 34f * density
                if (isActive) {
                    chipBackgroundColor = ContextCompat.getColorStateList(ctx, R.color.tulsu_red_primary)
                    setTextColor(ContextCompat.getColor(ctx, R.color.white))
                    chipStrokeWidth = 0f
                } else {
                    chipBackgroundColor = ContextCompat.getColorStateList(ctx, R.color.chip_bg)
                    setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                    chipStrokeWidth = 0f
                }
                setOnClickListener {
                    setSearchTextSilently(recent)
                    viewModel.loadSchedule(recent)
                }
                setOnLongClickListener { v ->
                    showEntityContextMenu(v, recent, isFavorite = false, isInRecents = true)
                    true
                }
            }
            binding.chipGroupQuick.addView(chip)
        }
    }

    private fun showEntityContextMenu(anchor: View, query: String, isFavorite: Boolean, isInRecents: Boolean) {
        val ctx = requireContext()
        val popup = PopupMenu(ctx, anchor)
        popup.menu.add(0, 1, 0, "Информация")
        popup.menu.add(
            0,
            2,
            1,
            if (isFavorite) "Убрать из избранного" else "Добавить в избранное"
        )
        if (isInRecents && !isFavorite) {
            popup.menu.add(0, 3, 2, "Удалить из недавних")
        }

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> {
                    EntityInfoBottomSheet.newInstance(query) { selected ->
                        setSearchTextSilently(selected)
                        viewModel.loadSchedule(selected)
                    }.show(parentFragmentManager, "entity_info")
                    true
                }
                2 -> {
                    val added = viewModel.toggleFavoriteFor(query)
                    Toast.makeText(
                        ctx,
                        if (added) "«$query» добавлено в избранное" else "«$query» убрано из избранного",
                        Toast.LENGTH_SHORT
                    ).show()
                    true
                }
                3 -> {
                    viewModel.removeRecentQuery(query)
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    private fun setSearchTextSilently(text: String) {
        isProgrammaticSearchUpdate = true
        binding.editSearch.setText(text, false)
        binding.editSearch.setSelection(text.length)
        binding.btnClearSearch.visibility = if (text.isNotEmpty()) View.VISIBLE else View.GONE
        isProgrammaticSearchUpdate = false
    }

    private fun hideKeyboard() {
        val v = view ?: return
        val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(v.windowToken, 0)
    }
}
