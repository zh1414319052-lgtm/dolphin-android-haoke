// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.ui.main

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.PopupMenu
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.preference.PreferenceManager
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout.OnRefreshListener
import androidx.viewpager.widget.ViewPager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.dolphinemu.dolphinemu.BuildConfig
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.adapters.PlatformPagerAdapter
import org.dolphinemu.dolphinemu.databinding.ActivityMainBinding
import org.dolphinemu.dolphinemu.features.settings.model.IntSetting
import org.dolphinemu.dolphinemu.features.settings.model.NativeConfig
import org.dolphinemu.dolphinemu.features.settings.ui.MenuTag
import org.dolphinemu.dolphinemu.features.settings.ui.SettingsActivity
import org.dolphinemu.dolphinemu.fragments.GridOptionDialogFragment
import org.dolphinemu.dolphinemu.services.GameFileCacheManager
import org.dolphinemu.dolphinemu.ui.platform.PlatformGamesView
import org.dolphinemu.dolphinemu.ui.platform.PlatformTab
import org.dolphinemu.dolphinemu.updates.HaokeUpdateController
import org.dolphinemu.dolphinemu.utils.AfterDirectoryInitializationRunner
import org.dolphinemu.dolphinemu.utils.AppLanguage
import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
import org.dolphinemu.dolphinemu.utils.HaokeFonts
import org.dolphinemu.dolphinemu.utils.HaokeLibraryStore
import org.dolphinemu.dolphinemu.utils.HaokeMotion
import org.dolphinemu.dolphinemu.utils.InsetsHelper
import org.dolphinemu.dolphinemu.utils.PermissionsHandler
import org.dolphinemu.dolphinemu.utils.StartupHandler
import org.dolphinemu.dolphinemu.utils.ThemeHelper
import org.dolphinemu.dolphinemu.utils.WiiUtils

class MainActivity : AppCompatActivity(), MainView, OnRefreshListener, ThemeProvider {
    // Haoke: show the language chosen from the system primary language (see AppLanguage).
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override var themeId = 0

    private val presenter = MainPresenter(this, this)

    private lateinit var binding: ActivityMainBinding
    private var updateController: HaokeUpdateController? = null

    private var gridViewMode = false
    private var hasAutoSwitchedToNonEmptyTab = false
    private var fullVersionString: String = BuildConfig.VERSION_NAME
    private var currentSearchQuery: String = ""
    private var currentLibraryFilter: HaokeLibraryStore.LibraryFilter = HaokeLibraryStore.LibraryFilter.ALL

    fun isGridViewMode(): Boolean = gridViewMode

    fun getCurrentSearchQuery(): String = currentSearchQuery

    fun getCurrentLibraryFilter(): HaokeLibraryStore.LibraryFilter = currentLibraryFilter

    fun notifyLibraryMetadataUpdated() {
        forEachPlatformGamesView { view ->
            view.setLibraryFilter(currentSearchQuery, currentLibraryFilter)
            view.refetchMetadata()
        }
    }

    fun checkForHaokeUpdates() {
        updateController?.checkManually()
    }

    fun isHaokeUpdatePageSafe(): Boolean {
        if (!DirectoryInitialization.areDolphinDirectoriesReady()) return false
        for (fragment in supportFragmentManager.fragments) {
            if (fragment is androidx.fragment.app.DialogFragment && fragment.isAdded) {
                return false
            }
        }
        return true
    }

    /** Opens the "add a game folder" flow (dock and empty-library guide). */
    fun launchAddGames() {
        AfterDirectoryInitializationRunner().runWithLifecycle(this) {
            presenter.launchFileListActivity()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { !DirectoryInitialization.areDolphinDirectoriesReady() }

        ThemeHelper.setTheme(this)
        enableEdgeToEdge()

        super.onCreate(savedInstanceState)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        gridViewMode = PreferenceManager.getDefaultSharedPreferences(applicationContext)
            .getBoolean(PREF_GRID_VIEW_MODE, false)

        applyFontsAndMotion()
        setInsets()
        bindHeaderAndDock()
        // 目录尚未初始化前不能访问 NativeConfig/IntSetting，待 AfterDirectoryInitializationRunner 就绪后同步上次平台
        updatePlatformRailSelection(0)
        updateDockViewModeUi()
        updateController = HaokeUpdateController(this)

        presenter.onCreate()

        if (savedInstanceState == null) {
            StartupHandler.HandleInit(this)
            AfterDirectoryInitializationRunner().runWithLifecycle(this) {
                ThemeHelper.setCorrectTheme(this)
            }
        }
        if (!DirectoryInitialization.isWaitingForWriteAccess(this)) {
            AfterDirectoryInitializationRunner()
                .runWithLifecycle(this) { setPlatformTabsAndStartGameFileCacheService() }
        }
    }

    private fun applyFontsAndMotion() {
        HaokeFonts.applyTree(binding.root)
        HaokeFonts.apply(binding.textConsoleTitle, 700)
        HaokeFonts.apply(binding.textConsoleVersion, 600)

        HaokeMotion.attachHardwarePress(binding.buttonConsoleSettings, 0.92f)
        HaokeMotion.attachHardwarePress(binding.buttonConsoleMore, 0.92f)
        HaokeMotion.attachHardwarePress(binding.buttonAddDirectory, 0.94f)
        HaokeMotion.attachHardwarePress(binding.dockOpenFile, 0.94f)
        HaokeMotion.attachHardwarePress(binding.dockRefresh, 0.94f)
        HaokeMotion.attachHardwarePress(binding.dockViewMode, 0.94f)
        HaokeMotion.attachHardwarePress(binding.chipFilterAll, 0.94f)
        HaokeMotion.attachHardwarePress(binding.chipFilterFavorites, 0.94f)
        HaokeMotion.attachHardwarePress(binding.chipFilterRecent, 0.94f)
        HaokeMotion.attachHardwarePress(binding.buttonConsoleSearch, 0.94f)
    }

    private fun bindHeaderAndDock() {
        binding.textConsoleTitle.setText(R.string.app_name)
        binding.textConsoleVersion.setOnLongClickListener {
            Toast.makeText(this, fullVersionString, Toast.LENGTH_SHORT).show()
            true
        }

        binding.buttonConsoleSettings.setOnClickListener {
            presenter.handleOptionSelection(R.id.menu_settings, this)
        }

        binding.buttonConsoleMore.setOnClickListener { anchor ->
            showOverflowMenu(anchor)
        }

        binding.tabConsoleGamecube.setOnClickListener { selectPlatformTab(0) }
        binding.tabConsoleWii.setOnClickListener { selectPlatformTab(1) }
        binding.tabConsoleWiiware.setOnClickListener { selectPlatformTab(2) }

        binding.chipFilterAll.setOnClickListener { selectLibraryFilter(HaokeLibraryStore.LibraryFilter.ALL) }
        binding.chipFilterFavorites.setOnClickListener { selectLibraryFilter(HaokeLibraryStore.LibraryFilter.FAVORITES) }
        binding.chipFilterRecent.setOnClickListener { selectLibraryFilter(HaokeLibraryStore.LibraryFilter.RECENT) }
        binding.buttonConsoleSearch.setOnClickListener { toggleSearchBar() }
        binding.buttonSearchClear.setOnClickListener {
            if (binding.editConsoleSearch.text.isNotEmpty()) {
                binding.editConsoleSearch.setText("")
            } else {
                hideSearchBar()
            }
        }
        binding.editConsoleSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString().orEmpty()
                if (query != currentSearchQuery) {
                    currentSearchQuery = query
                    forEachPlatformGamesView { view ->
                        view.setLibraryFilter(currentSearchQuery, currentLibraryFilter)
                    }
                }
            }
        })
        updateFilterStripUi()

        binding.buttonAddDirectory.setOnClickListener { launchAddGames() }
        binding.dockOpenFile.setOnClickListener {
            presenter.handleOptionSelection(R.id.menu_open_file, this)
        }
        binding.dockRefresh.setOnClickListener {
            if (!HaokeMotion.isReducedMotion(this)) {
                binding.dockRefreshIcon.animate().cancel()
                binding.dockRefreshIcon.rotation = 0f
                binding.dockRefreshIcon.animate()
                    .rotation(360f)
                    .setDuration(420L)
                    .setInterpolator(HaokeMotion.EASE_OUT_CUBIC)
                    .start()
            }
            presenter.handleOptionSelection(R.id.menu_refresh, this)
        }
        binding.dockViewMode.setOnClickListener { toggleViewMode() }
        binding.dockViewMode.setOnLongClickListener {
            showGridOptions()
            true
        }
    }

    private fun showOverflowMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menuInflater.inflate(R.menu.menu_game_grid, popup.menu)
        // 已直接显示在顶栏或底栏的高频入口不再重复，仅保留次级与工具项 + 网格选项
        popup.menu.removeItem(R.id.menu_settings)
        popup.menu.removeItem(R.id.menu_refresh)
        popup.menu.removeItem(R.id.menu_open_file)

        if (DirectoryInitialization.areDolphinDirectoriesReady() && WiiUtils.isSystemMenuInstalled()) {
            val resId = if (WiiUtils.isSystemMenuvWii()) {
                R.string.grid_menu_load_vwii_system_menu_installed
            } else {
                R.string.grid_menu_load_wii_system_menu_installed
            }
            popup.menu.findItem(R.id.menu_load_wii_system_menu)?.title =
                getString(resId, WiiUtils.getSystemMenuVersion())
        }

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.menu_check_haoke_updates -> {
                    checkForHaokeUpdates()
                    true
                }
                R.id.menu_haoke_theme_mode -> {
                    showThemeModeDialog()
                    true
                }
                else -> presenter.handleOptionSelection(item.itemId, this)
            }
        }
        popup.show()
    }

    private fun selectLibraryFilter(filter: HaokeLibraryStore.LibraryFilter) {
        if (currentLibraryFilter == filter) return
        currentLibraryFilter = filter
        updateFilterStripUi()
        forEachPlatformGamesView { view ->
            view.setLibraryFilter(currentSearchQuery, currentLibraryFilter)
        }
    }

    private fun updateFilterStripUi() {
        val inkColor = ContextCompat.getColor(this, R.color.haoke_console_ink)
        val white = android.graphics.Color.WHITE
        val chips = listOf(
            Pair(binding.chipFilterAll, HaokeLibraryStore.LibraryFilter.ALL),
            Pair(binding.chipFilterFavorites, HaokeLibraryStore.LibraryFilter.FAVORITES),
            Pair(binding.chipFilterRecent, HaokeLibraryStore.LibraryFilter.RECENT)
        )
        for ((chip, filter) in chips) {
            val selected = currentLibraryFilter == filter
            chip.setBackgroundResource(
                if (selected) R.drawable.bg_console_chip_selected else R.drawable.bg_console_chip_normal
            )
            chip.setTextColor(if (selected) white else inkColor)
            chip.typeface = HaokeFonts.typeface(this, if (selected) 700 else 500)
        }
        val searchActive = binding.haokeSearchBarContainer.visibility == View.VISIBLE ||
            currentSearchQuery.isNotBlank()
        binding.buttonConsoleSearch.setBackgroundResource(
            if (searchActive) R.drawable.bg_console_chip_selected else R.drawable.bg_console_chip_normal
        )
        binding.iconConsoleSearch.setColorFilter(if (searchActive) white else inkColor)
        binding.labelConsoleSearch.setTextColor(if (searchActive) white else inkColor)
        binding.labelConsoleSearch.typeface = HaokeFonts.typeface(this, if (searchActive) 700 else 500)
    }

    private fun toggleSearchBar() {
        if (binding.haokeSearchBarContainer.visibility == View.VISIBLE) {
            hideSearchBar()
        } else {
            binding.haokeSearchBarContainer.visibility = View.VISIBLE
            binding.editConsoleSearch.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(binding.editConsoleSearch, InputMethodManager.SHOW_IMPLICIT)
            updateFilterStripUi()
        }
    }

    private fun hideSearchBar() {
        binding.editConsoleSearch.setText("")
        binding.haokeSearchBarContainer.visibility = View.GONE
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(binding.editConsoleSearch.windowToken, 0)
        updateFilterStripUi()
    }

    private fun showThemeModeDialog() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(applicationContext)
        val currentMode = prefs.getInt(
            ThemeHelper.CURRENT_THEME_MODE,
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        )
        val options = arrayOf(
            getString(R.string.haoke_theme_mode_system),
            getString(R.string.haoke_theme_mode_light),
            getString(R.string.haoke_theme_mode_dark)
        )
        val modeValues = intArrayOf(
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            AppCompatDelegate.MODE_NIGHT_NO,
            AppCompatDelegate.MODE_NIGHT_YES
        )
        val checkedIndex = modeValues.indexOf(currentMode).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.haoke_theme_mode_title)
            .setSingleChoiceItems(options, checkedIndex) { dialog, which ->
                val selectedMode = modeValues[which]
                if (DirectoryInitialization.areDolphinDirectoriesReady()) {
                    IntSetting.MAIN_INTERFACE_THEME_MODE.setInt(
                        NativeConfig.LAYER_BASE,
                        selectedMode
                    )
                    NativeConfig.save(NativeConfig.LAYER_BASE)
                }
                ThemeHelper.saveThemeMode(this, selectedMode)
                dialog.dismiss()
                recreate()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun selectPlatformTab(position: Int) {
        if (binding.pagerPlatforms.adapter != null) {
            binding.pagerPlatforms.setCurrentItem(position, !HaokeMotion.isReducedMotion(this))
        }
        updatePlatformRailSelection(position)
    }

    private fun updatePlatformRailSelection(selectedPos: Int) {
        val tabs = listOf(
            binding.tabConsoleGamecube,
            binding.tabConsoleWii,
            binding.tabConsoleWiiware
        )
        val labels = listOf(
            binding.labelTabGamecube,
            binding.labelTabWii,
            binding.labelTabWiiware
        )
        val inkColor = ContextCompat.getColor(this, R.color.haoke_console_ink)
        val mutedColor = ContextCompat.getColor(this, R.color.haoke_console_muted)

        for (i in tabs.indices) {
            val selected = i == selectedPos
            tabs[i].setBackgroundResource(if (selected) R.drawable.bg_console_rail_tab_selected else 0)
            labels[i].setTextColor(if (selected) inkColor else mutedColor)
            labels[i].typeface = HaokeFonts.typeface(this, if (selected) 700 else 500)
            labels[i].textSize = if (selected) 13f else 12.5f
        }
        binding.iconTabWiiware.setColorFilter(if (selectedPos == 2) inkColor else mutedColor)
    }

    private fun toggleViewMode() {
        gridViewMode = !gridViewMode
        PreferenceManager.getDefaultSharedPreferences(applicationContext)
            .edit()
            .putBoolean(PREF_GRID_VIEW_MODE, gridViewMode)
            .apply()
        updateDockViewModeUi()
        forEachPlatformGamesView { view -> view.setGridMode(gridViewMode) }
    }

    private fun updateDockViewModeUi() {
        val inkColor = ContextCompat.getColor(this, R.color.haoke_console_ink)
        val indigoColor = ContextCompat.getColor(this, R.color.haoke_console_gc_indigo)
        val softColor = ContextCompat.getColor(this, R.color.haoke_console_gc_soft)

        if (gridViewMode) {
            binding.dockViewModePill.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 13f * resources.displayMetrics.density
                setColor(softColor)
            }
            binding.dockViewModeIcon.setImageResource(R.drawable.ic_console_shelf)
            binding.dockViewModeIcon.setColorFilter(indigoColor)
            binding.dockViewModeLabel.setText(R.string.haoke_dock_shelf)
            binding.dockViewModeLabel.setTextColor(indigoColor)
            binding.dockViewModeLabel.typeface = HaokeFonts.typeface(this, 700)
        } else {
            binding.dockViewModePill.background = null
            binding.dockViewModeIcon.setImageResource(R.drawable.ic_console_grid)
            binding.dockViewModeIcon.setColorFilter(inkColor)
            binding.dockViewModeLabel.setText(R.string.haoke_dock_grid)
            binding.dockViewModeLabel.setTextColor(inkColor)
            binding.dockViewModeLabel.typeface = HaokeFonts.typeface(this, 500)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        StartupHandler.handleFrontendIntent(this, intent)
    }

    override fun onResume() {
        ThemeHelper.setCorrectTheme(this)

        super.onResume()
        if (DirectoryInitialization.shouldStart(this)) {
            DirectoryInitialization.start(this)
            AfterDirectoryInitializationRunner()
                .runWithLifecycle(this) { setPlatformTabsAndStartGameFileCacheService() }
        }

        presenter.onResume()
        updateController?.onResume()
        // 从游戏返回时刷新最近游玩、自动存档徽章和筛选列表
        if (DirectoryInitialization.areDolphinDirectoriesReady()) {
            forEachPlatformGamesView { view ->
                view.setLibraryFilter(currentSearchQuery, currentLibraryFilter)
            }
        }
    }

    override fun onPause() {
        updateController?.onPause()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        updateController?.onWindowFocusChanged(hasFocus)
    }

    override fun onDestroy() {
        updateController?.close()
        updateController = null
        super.onDestroy()
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) {
            MainPresenter.skipRescanningLibrary()
        } else if (DirectoryInitialization.areDolphinDirectoriesReady()) {
            NativeConfig.save(NativeConfig.LAYER_BASE)
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean = false

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        presenter.handleOptionSelection(item.itemId, this)

    override fun setVersionString(version: String) {
        fullVersionString = version
        val shortPlate = version.substringBefore("-").ifBlank { version }
        binding.textConsoleVersion.text = shortPlate
    }

    override fun launchSettingsActivity(menuTag: MenuTag?) {
        SettingsActivity.launch(this, menuTag)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PermissionsHandler.REQUEST_CODE_WRITE_PERMISSION) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_DENIED) {
                PermissionsHandler.setWritePermissionDenied()
            }

            DirectoryInitialization.start(this)
            AfterDirectoryInitializationRunner()
                .runWithLifecycle(this) { setPlatformTabsAndStartGameFileCacheService() }
        }
    }

    override fun onRefresh() {
        setRefreshing(true)
        GameFileCacheManager.startRescan()
    }

    override fun setRefreshing(refreshing: Boolean) =
        forEachPlatformGamesView { view: PlatformGamesView -> view.setRefreshing(refreshing) }

    override fun showGames() {
        forEachPlatformGamesView { obj: PlatformGamesView -> obj.showGames() }
        updatePlatformTabCountsAndAutoSwitch()
    }

    private fun updatePlatformTabCountsAndAutoSwitch() {
        val counts = intArrayOf(
            GameFileCacheManager.getGameFilesForPlatformTab(PlatformTab.GAMECUBE).size,
            GameFileCacheManager.getGameFilesForPlatformTab(PlatformTab.WII).size,
            GameFileCacheManager.getGameFilesForPlatformTab(PlatformTab.WIIWARE).size
        )
        val baseTitles = arrayOf(
            getString(R.string.haoke_tab_gamecube),
            getString(R.string.haoke_tab_wii),
            getString(R.string.haoke_tab_wiiware)
        )
        val labels = arrayOf(
            binding.labelTabGamecube,
            binding.labelTabWii,
            binding.labelTabWiiware
        )
        for (i in counts.indices) {
            labels[i].text = if (counts[i] > 0) "${baseTitles[i]} (${counts[i]})" else baseTitles[i]
        }

        // 若当前停留的平台标签页无游戏，而其他平台（如仅添加 Wii ISO 时）已有扫描到的游戏，自动切换到有游戏的标签页
        val adapter = binding.pagerPlatforms.adapter ?: return
        val currentIdx = binding.pagerPlatforms.currentItem.coerceIn(0, counts.lastIndex)
        if (!hasAutoSwitchedToNonEmptyTab && counts[currentIdx] == 0) {
            val firstNonEmpty = counts.indexOfFirst { it > 0 }
            if (firstNonEmpty in 0 until adapter.count) {
                hasAutoSwitchedToNonEmptyTab = true
                binding.pagerPlatforms.setCurrentItem(firstNonEmpty, false)
                updatePlatformRailSelection(firstNonEmpty)
            }
        }
    }

    override fun reloadGrid() {
        forEachPlatformGamesView { obj: PlatformGamesView -> obj.refetchMetadata() }
    }

    override fun showGridOptions() =
        GridOptionDialogFragment().show(supportFragmentManager, "gridOptions")

    private fun forEachPlatformGamesView(action: (PlatformGamesView) -> Unit) {
        for (platformTab in PlatformTab.values()) {
            val fragment = getPlatformGamesView(platformTab)
            if (fragment != null) {
                action(fragment)
            }
        }
    }

    private fun getPlatformGamesView(platformTab: PlatformTab): PlatformGamesView? {
        val fragmentTag =
            "android:switcher:" + binding.pagerPlatforms.id + ":" + platformTab.toInt()
        return supportFragmentManager.findFragmentByTag(fragmentTag) as PlatformGamesView?
    }

    private fun setPlatformTabsAndStartGameFileCacheService() {
        val platformPagerAdapter = PlatformPagerAdapter(supportFragmentManager, this)
        binding.pagerPlatforms.adapter = platformPagerAdapter
        binding.pagerPlatforms.offscreenPageLimit = platformPagerAdapter.count
        binding.pagerPlatforms.clearOnPageChangeListeners()
        binding.pagerPlatforms.addOnPageChangeListener(object : ViewPager.SimpleOnPageChangeListener() {
            override fun onPageSelected(position: Int) {
                updatePlatformRailSelection(position)
                IntSetting.MAIN_LAST_PLATFORM_TAB.setInt(NativeConfig.LAYER_BASE, position)
            }
        })

        val initialTab = IntSetting.MAIN_LAST_PLATFORM_TAB.int.coerceIn(0, platformPagerAdapter.count - 1)
        binding.pagerPlatforms.setCurrentItem(initialTab, false)
        updatePlatformRailSelection(initialTab)

        showGames()
        GameFileCacheManager.startLoad()
        updateController?.onDirectoriesReady()
    }

    override fun setTheme(themeId: Int) {
        super.setTheme(themeId)
        this.themeId = themeId
    }

    private fun setInsets() {
        val headerPadH = (16 * resources.displayMetrics.density).toInt()
        val headerPadTop = (6 * resources.displayMetrics.density).toInt()
        val headerPadBottom = (6 * resources.displayMetrics.density).toInt()
        val dockPadH = (6 * resources.displayMetrics.density).toInt()
        val dockPadTop = (6 * resources.displayMetrics.density).toInt()
        val dockPadBottom = (6 * resources.displayMetrics.density).toInt()

        ViewCompat.setOnApplyWindowInsetsListener(binding.coordinatorMain) { _, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())

            binding.appbarMain.setPadding(
                headerPadH + insets.left,
                headerPadTop + insets.top,
                headerPadH + insets.right,
                headerPadBottom
            )

            binding.pagerPlatforms.setPadding(insets.left, 0, insets.right, 0)

            // 底部工具底座连续覆盖底部系统手势安全区，消除异色色带
            binding.haokeBottomDock.setPadding(
                dockPadH + insets.left,
                dockPadTop,
                dockPadH + insets.right,
                dockPadBottom + insets.bottom
            )

            InsetsHelper.applyNavbarWorkaround(0, binding.workaroundView)
            windowInsets
        }
    }

    companion object {
        private const val PREF_GRID_VIEW_MODE = "haoke_scheme_c_grid_mode"
    }
}
