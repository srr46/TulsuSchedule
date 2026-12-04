package ru.tulsu.schedule.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.tulsu.schedule.data.model.DictionaryItem
import ru.tulsu.schedule.data.model.EntityDetailInfo
import ru.tulsu.schedule.data.model.GroupInfo
import ru.tulsu.schedule.data.model.MergedLesson
import ru.tulsu.schedule.data.model.ProgressListItem
import ru.tulsu.schedule.data.model.ScheduleListItem
import ru.tulsu.schedule.data.repository.ProgressBundle
import ru.tulsu.schedule.data.repository.ScheduleBundle
import ru.tulsu.schedule.data.repository.ScheduleRepository

sealed class UiState {
    object Idle : UiState()
    object Loading : UiState()
    data class Success(val bundle: ScheduleBundle) : UiState()
    data class Error(val message: String) : UiState()
}

sealed class ProgressUiState {
    object Idle : ProgressUiState()
    object Loading : ProgressUiState()
    data class Success(val bundle: ProgressBundle) : ProgressUiState()
    data class Error(val message: String) : ProgressUiState()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ScheduleRepository(application)

    // --- Schedule State ---
    private val _uiState = MutableLiveData<UiState>(UiState.Idle)
    val uiState: LiveData<UiState> = _uiState

    private val _flattenedItems = MutableLiveData<List<ScheduleListItem>>(emptyList())
    val flattenedItems: LiveData<List<ScheduleListItem>> = _flattenedItems

    private val _searchSuggestions = MutableLiveData<List<DictionaryItem>>()
    val searchSuggestions: LiveData<List<DictionaryItem>> = _searchSuggestions

    private val _isFavorite = MutableLiveData(false)
    val isFavorite: LiveData<Boolean> = _isFavorite

    private val _themeMode = MutableLiveData(repository.themeMode)
    val themeMode: LiveData<String> = _themeMode

    private val _favorites = MutableLiveData<List<String>>(repository.getFavorites())
    val favorites: LiveData<List<String>> = _favorites

    private val _recentQueries = MutableLiveData(repository.getRecentQueries())
    val recentQueries: LiveData<List<String>> = _recentQueries

    // --- Progress State ---
    private val _progressState = MutableLiveData<ProgressUiState>(ProgressUiState.Idle)
    val progressState: LiveData<ProgressUiState> = _progressState

    private val _progressFlatItems = MutableLiveData<List<ProgressListItem>>(emptyList())
    val progressFlatItems: LiveData<List<ProgressListItem>> = _progressFlatItems

    private val expandedTerms = mutableSetOf<Int>()
    private val expandedAttestationTerms = mutableSetOf<Int>()
    private var currentProgressBundle: ProgressBundle? = null

    var currentQuery: String? = null
        private set

    val currentSearchField: String?
        get() = currentBundle?.searchField

    private val scheduleHistoryStack = ArrayDeque<String>()

    private var currentBundle: ScheduleBundle? = null
    private var searchJob: Job? = null
    private var loadScheduleJob: Job? = null

    val savedAffair: String? get() = repository.savedAffair
    val savedProgressGroup: String? get() = repository.savedProgressGroup

    init {
        val saved = repository.savedQuery
        if (!saved.isNullOrBlank()) {
            loadSchedule(saved)
        }
        val affair = repository.savedAffair
        val pGroup = repository.savedProgressGroup
        if (!affair.isNullOrBlank() && !pGroup.isNullOrBlank()) {
            loadProgress(affair, pGroup)
        }
    }

    fun loadSchedule(
        query: String,
        forceRefresh: Boolean = false,
        addToHistory: Boolean = true
    ) {
        val clean = query.trim()
        if (clean.isEmpty()) return

        val prev = currentQuery
        if (addToHistory && !prev.isNullOrBlank() && prev != clean) {
            if (scheduleHistoryStack.lastOrNull() != prev) {
                scheduleHistoryStack.addLast(prev)
                if (scheduleHistoryStack.size > 30) {
                    scheduleHistoryStack.removeFirst()
                }
            }
        }

        loadScheduleJob?.cancel()
        currentQuery = clean
        repository.savedQuery = clean
        _isFavorite.value = repository.isFavorite(clean)
        _uiState.value = UiState.Loading

        loadScheduleJob = viewModelScope.launch {
            val result = repository.loadSchedule(clean, forceRefresh)
            if (result.isSuccess) {
                val bundle = result.getOrThrow()
                currentBundle = bundle
                rebuildScheduleViews(bundle)
                _uiState.value = UiState.Success(bundle)
                _recentQueries.value = repository.getRecentQueries()
            } else {
                val errorMsg = result.exceptionOrNull()?.message ?: "Не удалось загрузить расписание"
                _uiState.value = UiState.Error(errorMsg)
            }
        }
    }

    /**
     * Navigates back to the previously opened schedule in this session.
     * Returns true if a previous schedule was loaded, false if history is empty.
     */
    fun navigateBackInSchedule(): Boolean {
        if (scheduleHistoryStack.isEmpty()) return false
        val previous = scheduleHistoryStack.removeLast()
        loadSchedule(previous, forceRefresh = false, addToHistory = false)
        return true
    }

    private suspend fun rebuildScheduleViews(bundle: ScheduleBundle) {
        val flat = withContext(Dispatchers.Default) {
            val daysList = bundle.days

            val flatItems = ArrayList<ScheduleListItem>(daysList.size * 4)
            for (day in daysList) {
                flatItems.add(ScheduleListItem.DayHeader(day))
                val lastIdx = day.lessons.lastIndex
                day.lessons.forEachIndexed { idx, lesson ->
                    flatItems.add(
                        ScheduleListItem.LessonItem(
                            lesson = lesson,
                            isToday = day.isToday,
                            isPast = day.isPast,
                            searchField = bundle.searchField,
                            isLastInDay = idx == lastIdx
                        )
                    )
                }
            }
            flatItems
        }
        _flattenedItems.value = flat
    }

    fun refresh() {
        currentQuery?.let { loadSchedule(it, forceRefresh = true) }
    }

    fun toggleFavorite(): Boolean {
        val q = currentQuery ?: return false
        val newFav = repository.toggleFavorite(q)
        _isFavorite.value = newFav
        _favorites.value = repository.getFavorites()
        return newFav
    }

    fun toggleFavoriteFor(query: String): Boolean {
        val newFav = repository.toggleFavorite(query)
        if (query == currentQuery) {
            _isFavorite.value = newFav
        }
        _favorites.value = repository.getFavorites()
        return newFav
    }

    fun isFavorite(query: String): Boolean = repository.isFavorite(query)

    fun loadEntityInfo(query: String, onResult: (Result<EntityDetailInfo>) -> Unit) {
        viewModelScope.launch {
            val res = repository.loadEntityInfo(query)
            onResult(res)
        }
    }

    fun removeRecentQuery(query: String) {
        repository.removeRecentQuery(query)
        _recentQueries.value = repository.getRecentQueries()
    }

    fun clearRecentQueries() {
        repository.clearRecentQueries()
        _recentQueries.value = emptyList()
    }

    fun toggleTheme(): String {
        val newTheme = if (_themeMode.value == "light") "dark" else "light"
        repository.themeMode = newTheme
        _themeMode.value = newTheme
        return newTheme
    }

    fun onSearchInput(term: String) {
        searchJob?.cancel()
        if (term.length < 2) {
            _searchSuggestions.value = emptyList()
            return
        }

        searchJob = viewModelScope.launch {
            delay(280)
            val result = repository.search(term)
            if (result.isSuccess) {
                _searchSuggestions.value = result.getOrThrow()
            }
        }
    }

    suspend fun loadAllGroupsForLesson(lesson: MergedLesson): List<GroupInfo> {
        return repository.loadAllGroupsForLesson(lesson)
    }

    fun refreshDayStatesIfNeeded() {
        val bundle = currentBundle ?: return
        val cal = java.util.Calendar.getInstance()
        val todayStr = String.format(
            java.util.Locale.US,
            "%02d.%02d.%04d",
            cal.get(java.util.Calendar.DAY_OF_MONTH),
            cal.get(java.util.Calendar.MONTH) + 1,
            cal.get(java.util.Calendar.YEAR)
        )
        val alreadyMatches = bundle.days.firstOrNull { it.isToday }?.dateStr == todayStr
        if (alreadyMatches) return
        val hasTodayInDays = bundle.days.any { it.dateStr == todayStr }
        val hadAnyToday = bundle.days.any { it.isToday }
        if (!hasTodayInDays && !hadAnyToday) return

        val dateFormat = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.forLanguageTag("ru"))
        val startOfToday = cal.apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val endOfToday = startOfToday + 86_400_000L

        val updatedDays = bundle.days.map { day ->
            val parsedTime = try {
                dateFormat.parse(day.dateStr)?.time
            } catch (_: Exception) {
                null
            }
            if (parsedTime != null) {
                day.copy(
                    isToday = parsedTime in startOfToday until endOfToday,
                    isPast = parsedTime < startOfToday
                )
            } else {
                day
            }
        }
        val updatedBundle = bundle.copy(days = updatedDays)
        currentBundle = updatedBundle
        viewModelScope.launch {
            rebuildScheduleViews(updatedBundle)
        }
    }

    fun resolveTeacherUrl(teacherName: String, onResolved: (String) -> Unit) {
        viewModelScope.launch {
            val url = repository.resolveTeacherPageUrl(teacherName)
            onResolved(url)
        }
    }

    // --- Academic Progress ---

    fun loadProgress(affair: String, group: String, forceRefresh: Boolean = false) {
        _progressState.value = ProgressUiState.Loading
        viewModelScope.launch {
            val result = repository.loadProgress(affair, group, forceRefresh)
            if (result.isSuccess) {
                val bundle = result.getOrThrow()
                currentProgressBundle = bundle
                expandedTerms.clear()
                bundle.terms.filter { it.isExpanded }.forEach { expandedTerms.add(it.termNumber) }
                expandedAttestationTerms.clear()
                bundle.terms.filter { it.isAttestationsExpanded }.forEach { expandedAttestationTerms.add(it.termNumber) }
                // If no term has marks yet, expand the latest term so the user sees upcoming disciplines
                if (expandedTerms.isEmpty() && bundle.terms.isNotEmpty()) {
                    val firstTerm = bundle.terms.first()
                    expandedTerms.add(firstTerm.termNumber)
                    if (firstTerm.attestationItems.isNotEmpty() && firstTerm.regularItems.isEmpty()) {
                        expandedAttestationTerms.add(firstTerm.termNumber)
                    }
                }
                rebuildProgressList(bundle)
                _progressState.value = ProgressUiState.Success(bundle)
            } else {
                val msg = result.exceptionOrNull()?.message ?: "Не удалось загрузить успеваемость"
                _progressState.value = ProgressUiState.Error(msg)
            }
        }
    }

    fun refreshProgress() {
        val affair = currentProgressBundle?.affair ?: repository.savedAffair ?: return
        val group = currentProgressBundle?.group ?: repository.savedProgressGroup ?: return
        loadProgress(affair, group, forceRefresh = true)
    }

    fun toggleTermExpanded(termNumber: Int) {
        if (expandedTerms.contains(termNumber)) {
            expandedTerms.remove(termNumber)
        } else {
            expandedTerms.add(termNumber)
        }
        currentProgressBundle?.let { rebuildProgressList(it) }
    }

    fun toggleTermAttestationsExpanded(termNumber: Int) {
        if (expandedAttestationTerms.contains(termNumber)) {
            expandedAttestationTerms.remove(termNumber)
        } else {
            expandedAttestationTerms.add(termNumber)
        }
        currentProgressBundle?.let { rebuildProgressList(it) }
    }

    private fun rebuildProgressList(bundle: ProgressBundle) {
        val list = ArrayList<ProgressListItem>()
        for (term in bundle.terms) {
            val expanded = expandedTerms.contains(term.termNumber)
            val attestationsExpanded = expandedAttestationTerms.contains(term.termNumber)
            list.add(
                ProgressListItem.TermHeader(
                    term.copy(
                        isExpanded = expanded,
                        isAttestationsExpanded = attestationsExpanded
                    )
                )
            )
            if (expanded) {
                term.regularItems.forEachIndexed { idx, mark ->
                    list.add(ProgressListItem.MarkRowItem(term.termNumber, idx, mark))
                }
                if (term.attestationItems.isNotEmpty()) {
                    list.add(
                        ProgressListItem.AttestationHeader(
                            termNumber = term.termNumber,
                            count = term.attestationItems.size,
                            isExpanded = attestationsExpanded
                        )
                    )
                    if (attestationsExpanded) {
                        val lastAttIdx = term.attestationItems.lastIndex
                        term.attestationItems.forEachIndexed { idx, mark ->
                            list.add(
                                ProgressListItem.AttestationRowItem(
                                    termNumber = term.termNumber,
                                    index = idx,
                                    item = mark,
                                    isLast = idx == lastAttIdx
                                )
                            )
                        }
                    }
                }
            }
        }
        _progressFlatItems.value = list
    }
}
