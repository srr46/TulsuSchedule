package ru.tulsu.schedule.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import ru.tulsu.schedule.R
import ru.tulsu.schedule.data.repository.ScheduleBundle
import ru.tulsu.schedule.databinding.ActivityMainBinding
import ru.tulsu.schedule.ui.dialog.CalendarBottomSheet
import ru.tulsu.schedule.ui.viewmodel.MainViewModel
import ru.tulsu.schedule.ui.viewmodel.UiState

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: MainViewModel by viewModels()

    private lateinit var scheduleFragment: ScheduleFragment
    private lateinit var progressFragment: ProgressFragment

    private var activeTabId: Int = R.id.nav_schedule
    private var currentBundle: ScheduleBundle? = null

    companion object {
        private const val TAG_SCHEDULE = "tab_schedule"
        private const val TAG_PROGRESS = "tab_progress"
        private const val KEY_ACTIVE_TAB = "active_tab"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Apply saved theme BEFORE super.onCreate() so Xiaomi MIUI/HyperOS uses the exact mode
        val savedTheme = ThemeHelper.getSavedTheme(this)
        ThemeHelper.applyTheme(this, savedTheme)
        delegate.localNightMode = ThemeHelper.toNightMode(savedTheme)

        super.onCreate(savedInstanceState)

        // Prevent Xiaomi MIUI / HyperOS Force Dark from inverting our Light theme
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.decorView.isForceDarkAllowed = false
        }

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val isLight = savedTheme == "light"
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = isLight
        }

        setupWindowInsets()

        activeTabId = savedInstanceState?.getInt(KEY_ACTIVE_TAB, R.id.nav_schedule) ?: R.id.nav_schedule

        setupFragments()
        setupToolbarActions()
        setupBottomNav()
        setupBackNavigation()
        observeViewModel()

        handleIntent(intent)
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // If on Progress tab, return to Schedule tab first
                if (activeTabId == R.id.nav_progress) {
                    binding.bottomNav.selectedItemId = R.id.nav_schedule
                    switchTab(R.id.nav_schedule)
                    return
                }
                // On Schedule tab: go to previous schedule if any; otherwise close the app
                if (!viewModel.navigateBackInSchedule()) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_ACTIVE_TAB, activeTabId)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun setupWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.appBarLayout) { view, insets ->
            val topInset = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            view.updatePadding(top = topInset)
            insets
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomNav) { view, insets ->
            val bottomInset = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            view.updatePadding(bottom = bottomInset)
            insets
        }
    }

    private fun setupFragments() {
        val existingSchedule = supportFragmentManager.findFragmentByTag(TAG_SCHEDULE) as? ScheduleFragment
        val existingProgress = supportFragmentManager.findFragmentByTag(TAG_PROGRESS) as? ProgressFragment

        scheduleFragment = existingSchedule ?: ScheduleFragment()
        progressFragment = existingProgress ?: ProgressFragment()

        val tx = supportFragmentManager.beginTransaction()
        if (existingSchedule == null) {
            tx.add(R.id.fragmentContainer, scheduleFragment, TAG_SCHEDULE)
        }
        if (existingProgress == null) {
            tx.add(R.id.fragmentContainer, progressFragment, TAG_PROGRESS)
        }
        if (activeTabId == R.id.nav_progress) {
            tx.hide(scheduleFragment).show(progressFragment)
        } else {
            tx.hide(progressFragment).show(scheduleFragment)
        }
        tx.commitNow()
        updateToolbarForTab(activeTabId)
    }

    private fun setupToolbarActions() {
        binding.btnFavorite.setOnClickListener {
            val added = viewModel.toggleFavorite()
            if (!viewModel.currentQuery.isNullOrBlank()) {
                Toast.makeText(
                    this,
                    if (added) "Добавлено в избранное" else "Убрано из избранного",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        binding.btnFavorite.setOnLongClickListener {
            val q = viewModel.currentQuery
            if (!q.isNullOrBlank()) {
                ru.tulsu.schedule.ui.dialog.EntityInfoBottomSheet.newInstance(q) { selected ->
                    scheduleFragment.applyQueryFromIntent(selected)
                }.show(supportFragmentManager, "entity_info")
                true
            } else false
        }

        binding.btnCalendar.setOnClickListener {
            val bundle = currentBundle ?: return@setOnClickListener
            CalendarBottomSheet.newInstance(bundle.query, bundle.calendarEvents)
                .show(supportFragmentManager, "calendar_sheet")
        }

        binding.btnThemeToggle.setOnClickListener {
            val newTheme = viewModel.toggleTheme()
            ThemeHelper.saveThemeSync(this, newTheme)
            ThemeHelper.applyTheme(this, newTheme)
            delegate.localNightMode = ThemeHelper.toNightMode(newTheme)
            recreate()
        }

        binding.btnRefresh.setOnClickListener {
            if (activeTabId == R.id.nav_progress) {
                progressFragment.refresh()
            } else {
                viewModel.refresh()
            }
        }
    }

    private fun setupBottomNav() {
        binding.bottomNav.selectedItemId = activeTabId
        binding.bottomNav.setOnItemSelectedListener { item ->
            switchTab(item.itemId)
            true
        }
    }

    private fun switchTab(tabId: Int) {
        if (activeTabId == tabId) return
        activeTabId = tabId

        val tx = supportFragmentManager.beginTransaction()
        if (tabId == R.id.nav_progress) {
            tx.hide(scheduleFragment).show(progressFragment)
        } else {
            tx.hide(progressFragment).show(scheduleFragment)
        }
        tx.commit()
        updateToolbarForTab(tabId)
    }

    private fun updateToolbarForTab(tabId: Int) {
        val isSchedule = tabId == R.id.nav_schedule
        binding.toolbar.title = if (isSchedule) "ТулГУ • Расписание" else "ТулГУ • Успеваемость"
        binding.btnFavorite.visibility = if (isSchedule) View.VISIBLE else View.GONE
        binding.btnCalendar.visibility = if (isSchedule && currentBundle?.calendarEvents?.isNotEmpty() == true) {
            View.VISIBLE
        } else {
            View.GONE
        }
    }

    private fun observeViewModel() {
        viewModel.uiState.observe(this) { state ->
            if (state is UiState.Success) {
                currentBundle = state.bundle
                updateToolbarForTab(activeTabId)
            }
        }

        viewModel.isFavorite.observe(this) { isFav ->
            binding.btnFavorite.setImageResource(
                if (isFav) R.drawable.ic_star else R.drawable.ic_star_border
            )
            binding.btnFavorite.setColorFilter(
                if (isFav) ContextCompat.getColor(this, R.color.gold)
                else ContextCompat.getColor(this, R.color.white)
            )
        }

        viewModel.themeMode.observe(this) { theme ->
            // In dark theme show sun icon (tap to switch to light); in light theme show moon icon
            binding.btnThemeToggle.setImageResource(
                if (theme == "light") R.drawable.ic_dark_mode else R.drawable.ic_light_mode
            )
        }
    }

    private fun handleIntent(intent: Intent?) {
        val data: Uri = intent?.data ?: return
        if (data.host?.contains("tulsu.ru") != true) return

        val path = data.path.orEmpty()
        if (path.startsWith("/progress")) {
            val affair = data.getQueryParameter("affair")
            val group = data.getQueryParameter("group")
            binding.bottomNav.selectedItemId = R.id.nav_progress
            switchTab(R.id.nav_progress)
            progressFragment.loadFromIntent(affair, group)
        } else {
            val query = data.getQueryParameter("search")
                ?: data.getQueryParameter("group")
                ?: data.getQueryParameter("teacher")
                ?: data.getQueryParameter("aud")
            if (!query.isNullOrBlank()) {
                binding.bottomNav.selectedItemId = R.id.nav_schedule
                switchTab(R.id.nav_schedule)
                scheduleFragment.applyQueryFromIntent(query)
            }
        }
    }

    fun openTeacherPageOnTulsu(teacherName: String) {
        Toast.makeText(this, getString(R.string.opening_teacher_page), Toast.LENGTH_SHORT).show()
        viewModel.resolveTeacherUrl(teacherName) { url ->
            try {
                val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                startActivity(browserIntent)
            } catch (_: Exception) {
                Toast.makeText(this, "Не удалось открыть браузер", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
