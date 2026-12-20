// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.ui.platform

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout.OnRefreshListener
import com.google.android.material.color.MaterialColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.activities.EmulationActivity
import org.dolphinemu.dolphinemu.adapters.GameAdapter
import org.dolphinemu.dolphinemu.adapters.ShelfGameAdapter
import org.dolphinemu.dolphinemu.databinding.FragmentGridBinding
import org.dolphinemu.dolphinemu.dialogs.GamePropertiesDialog
import org.dolphinemu.dolphinemu.layout.AutofitGridLayoutManager
import org.dolphinemu.dolphinemu.model.GameFile
import org.dolphinemu.dolphinemu.services.GameFileCacheManager
import org.dolphinemu.dolphinemu.ui.main.MainActivity
import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
import org.dolphinemu.dolphinemu.utils.HaokeFonts
import org.dolphinemu.dolphinemu.utils.HaokeLibraryStore
import org.dolphinemu.dolphinemu.utils.HaokeMotion
import android.widget.Toast
import kotlin.math.abs

class PlatformGamesFragment : Fragment(), PlatformGamesView {
    private var swipeRefresh: SwipeRefreshLayout? = null
    private var onRefreshListener: OnRefreshListener? = null

    private var _binding: FragmentGridBinding? = null
    private val binding: FragmentGridBinding get() = _binding!!

    private lateinit var gridAdapter: GameAdapter
    private lateinit var shelfAdapter: ShelfGameAdapter
    private val snapHelper = PagerSnapHelper()

    private var allPlatformGames: List<GameFile> = emptyList()
    private var currentGames: List<GameFile> = emptyList()
    private var focusedIndex: Int = 0
    private var isGridMode: Boolean = false
    private var searchQuery: String = ""
    private var libraryFilter: HaokeLibraryStore.LibraryFilter = HaokeLibraryStore.LibraryFilter.ALL
    private var playtimeJob: Job? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentGridBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val mainActivity = activity as? MainActivity
        isGridMode = mainActivity?.isGridViewMode() ?: false
        searchQuery = mainActivity?.getCurrentSearchQuery().orEmpty()
        libraryFilter = mainActivity?.getCurrentLibraryFilter() ?: HaokeLibraryStore.LibraryFilter.ALL
        swipeRefresh = binding.swipeRefresh

        HaokeFonts.applyTree(binding.root)
        HaokeFonts.apply(binding.textShelfGameTitle, 700)
        HaokeFonts.apply(binding.textShelfFormat, 700)
        HaokeFonts.apply(binding.textShelfSize, 700)
        HaokeFonts.apply(binding.textShelfPlaytime, 700)
        HaokeFonts.apply(binding.labelShelfLaunch, 600)
        HaokeFonts.apply(binding.buttonShelfProperties, 600)
        HaokeFonts.apply(binding.buttonShelfContinue, 700)
        HaokeFonts.apply(binding.emptyStateTitle, 700)
        HaokeFonts.apply(binding.emptyStateActionLabel, 600)

        HaokeMotion.attachHardwarePress(binding.buttonShelfLaunch)
        HaokeMotion.attachHardwarePress(binding.buttonShelfProperties)
        HaokeMotion.attachHardwarePress(binding.buttonShelfFavorite, 0.88f)
        HaokeMotion.attachHardwarePress(binding.buttonShelfContinue, 0.96f)
        HaokeMotion.attachHardwarePress(binding.emptyStateAction)

        val limit = resources.getDimensionPixelSize(R.dimen.haoke_library_content_limit)
        if (limit > 0) {
            // Keep empty-state and portrait detail panels centered even in very wide windows.
            val empty = binding.emptyStateCard
            val info = binding.shelfInfoCard
            val portrait = resources.configuration.orientation ==
                android.content.res.Configuration.ORIENTATION_PORTRAIT
            val density = resources.displayMetrics.density
            val gap = (56 * density).toInt()
            binding.textShelfGameTitle.maxLines = 2
            binding.textShelfRegion.textSize = 13f
            binding.textShelfCounter.textSize = 13f
            val details = binding.shelfInfoCard
            details.setPadding((20 * density).toInt(), (16 * density).toInt(),
                (20 * density).toInt(), (18 * density).toInt())
            val shelf = binding.shelfCarousel.parent as android.widget.LinearLayout
            if (portrait) {
                shelf.gravity = android.view.Gravity.CENTER
            } else {
                (shelf.layoutParams as android.widget.LinearLayout.LayoutParams).weight = 0.54f
                (details.layoutParams as android.widget.LinearLayout.LayoutParams).weight = 0.46f
                val spacing = (12 * density).toInt()
                for (index in 1 until details.childCount) {
                    val child = details.getChildAt(index)
                    val layout = child.layoutParams as android.widget.LinearLayout.LayoutParams
                    if (layout.topMargin > 0) layout.topMargin = spacing
                    if (layout.bottomMargin > 0) layout.bottomMargin = spacing
                }
            }
            view.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                val width = (v.width - gap).coerceIn(1, limit)
                if (empty.layoutParams.width != width)
                    empty.layoutParams = empty.layoutParams.apply { this.width = width }
                if (portrait && info.layoutParams.width != width)
                    info.layoutParams = info.layoutParams.apply { this.width = width }
            }
        }
        setupGridRecycler()
        setupShelfCarousel()

        binding.swipeRefresh.apply {
            setProgressBackgroundColorSchemeColor(
                MaterialColors.getColor(swipeRefresh!!, R.attr.colorPrimary)
            )
            setColorSchemeColors(MaterialColors.getColor(swipeRefresh!!, R.attr.colorOnPrimary))
            setOnRefreshListener(onRefreshListener)
        }

        binding.emptyStateAction.setOnClickListener {
            (activity as? MainActivity)?.launchAddGames()
        }

        binding.buttonShelfLaunch.setOnClickListener {
            currentGames.getOrNull(focusedIndex)?.let { launchGame(it) }
        }

        binding.buttonShelfContinue.setOnClickListener {
            currentGames.getOrNull(focusedIndex)?.let { launchGameWithAutoSave(it) }
        }

        binding.buttonShelfFavorite.setOnClickListener {
            currentGames.getOrNull(focusedIndex)?.let { game ->
                val nowFav = HaokeLibraryStore.toggleFavorite(
                    requireContext(),
                    game.getGameId(),
                    game.getPath()
                )
                Toast.makeText(
                    requireContext(),
                    if (nowFav) R.string.haoke_favorite_added else R.string.haoke_favorite_removed,
                    Toast.LENGTH_SHORT
                ).show()
                (activity as? MainActivity)?.notifyLibraryMetadataUpdated() ?: applyFilterAndBind()
            }
        }

        binding.buttonShelfProperties.setOnClickListener {
            currentGames.getOrNull(focusedIndex)?.let { openProperties(it) }
        }

        setRefreshing(GameFileCacheManager.isLoadingOrRescanning())
        showGames()
    }

    private fun setupGridRecycler() {
        gridAdapter = GameAdapter()
        gridAdapter.stateRestorationPolicy =
            RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY

        val column = resources.getDimensionPixelSize(R.dimen.haoke_game_column)
        binding.gridGames.apply {
            adapter = gridAdapter
            layoutManager = AutofitGridLayoutManager(
                requireContext(),
                column
            )
        }
    }

    private fun setupShelfCarousel() {
        shelfAdapter = ShelfGameAdapter(
            onGameClick = { position, gameFile ->
                if (position == focusedIndex) {
                    launchGame(gameFile)
                } else {
                    binding.shelfCarousel.smoothScrollToPosition(position)
                }
            },
            onGameLongClick = { gameFile -> openProperties(gameFile) }
        )

        val layoutManager = LinearLayoutManager(requireContext(), RecyclerView.HORIZONTAL, false)
        binding.shelfCarousel.apply {
            adapter = shelfAdapter
            this.layoutManager = layoutManager
            snapHelper.attachToRecyclerView(this)
            addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                if (v.width > 0) {
                    val caseWidthPx = resources.getDimensionPixelSize(R.dimen.haoke_shelf_item_width)
                    val sidePad = ((v.width - caseWidthPx) / 2).coerceAtLeast(16)
                    if (v.paddingLeft != sidePad) {
                        v.setPadding(sidePad, 0, sidePad, 0)
                        if (currentGames.isNotEmpty()) {
                            (layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(
                                focusedIndex.coerceIn(0, currentGames.lastIndex),
                                0
                            )
                        }
                        v.post {
                            if (_binding?.shelfCarousel === v) {
                                if (currentGames.isNotEmpty() && scrollState == RecyclerView.SCROLL_STATE_IDLE)
                                    centerCarouselOnFocused()
                                applyCarouselTransforms()
                            }
                        }
                    }
                }
            }
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    applyCarouselTransforms()
                    syncFocusedFromSnap()
                }

                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                        applyCarouselTransforms()
                        syncFocusedFromSnap()
                    }
                }
            })
        }
    }

    private fun applyCarouselTransforms() {
        if (_binding == null) return
        val rv = binding.shelfCarousel
        if (rv.width <= 0) return
        val centerX = rv.width / 2f
        val reduced = HaokeMotion.isReducedMotion(rv.context)
        for (i in 0 until rv.childCount) {
            val child = rv.getChildAt(i)
            val childCenter = (child.left + child.right) / 2f
            val distanceFraction = (abs(centerX - childCenter) / (rv.width * 0.55f)).coerceIn(0f, 1f)
            if (reduced) {
                child.scaleX = if (distanceFraction < 0.35f) 1f else 0.9f
                child.scaleY = child.scaleX
                child.alpha = if (distanceFraction < 0.35f) 1f else 0.8f
            } else {
                val scale = 1f - 0.14f * distanceFraction
                child.scaleX = scale
                child.scaleY = scale
                child.alpha = 1f - 0.24f * distanceFraction
                child.translationZ = (1f - distanceFraction) * 12f
            }
        }
    }

    private fun syncFocusedFromSnap() {
        if (_binding == null || currentGames.isEmpty()) return
        val lm = binding.shelfCarousel.layoutManager ?: return
        val snapView = snapHelper.findSnapView(lm) ?: return
        val pos = lm.getPosition(snapView)
        if (pos != RecyclerView.NO_POSITION && pos in currentGames.indices && pos != focusedIndex) {
            focusedIndex = pos
            bindFocusedGameCard(currentGames[pos])
            renderIndicatorDots()
        }
    }

    private fun launchGame(gameFile: GameFile) {
        HaokeLibraryStore.recordLastPlayed(requireContext(), gameFile.getGameId(), gameFile.getPath())
        val paths = GameFileCacheManager.findSecondDiscAndGetPaths(gameFile)
        EmulationActivity.launch(requireActivity(), paths, false)
    }

    private fun launchGameWithAutoSave(gameFile: GameFile) {
        val userDir = DirectoryInitialization.getUserDirectory()
        if (userDir.isNullOrBlank()) {
            launchGame(gameFile)
            return
        }
        val autoSaveFile = HaokeLibraryStore.getAutoSaveFile(userDir, gameFile.getGameId())
        if (!autoSaveFile.isFile) {
            launchGame(gameFile)
            return
        }
        HaokeLibraryStore.recordLastPlayed(requireContext(), gameFile.getGameId(), gameFile.getPath())
        val paths = GameFileCacheManager.findSecondDiscAndGetPaths(gameFile)
        EmulationActivity.launchWithSavestate(requireActivity(), paths, autoSaveFile.absolutePath)
    }

    private fun openProperties(gameFile: GameFile) {
        val fragment = GamePropertiesDialog.newInstance(gameFile)
        requireActivity().supportFragmentManager.beginTransaction()
            .add(fragment, GamePropertiesDialog.TAG)
            .commit()
    }

    private fun bindFocusedGameCard(game: GameFile) {
        if (_binding == null) return
        val ctx = requireContext()
        binding.textShelfGameTitle.text = game.getTitle(GameFileCacheManager.getTitleDatabase())

        val isFav = HaokeLibraryStore.isFavorite(ctx, game.getGameId(), game.getPath())
        binding.buttonShelfFavorite.setImageResource(
            if (isFav) R.drawable.ic_console_star_filled else R.drawable.ic_console_star_outline
        )
        binding.buttonShelfFavorite.setColorFilter(
            if (isFav) 0xFFF5A623.toInt() else ContextCompat.getColor(ctx, R.color.haoke_console_muted)
        )

        val userDir = if (DirectoryInitialization.areDolphinDirectoriesReady()) {
            DirectoryInitialization.getUserDirectory()
        } else {
            null
        }
        val hasAutoSave = !userDir.isNullOrBlank() && HaokeLibraryStore.hasAutoSave(userDir, game.getGameId())
        binding.buttonShelfContinue.visibility = if (hasAutoSave) View.VISIBLE else View.GONE

        binding.textShelfRegion.text = resolveRegionLabel(game)

        val formatName = game.getFileFormatName().ifBlank { "ISO" }
        binding.textShelfFormat.text = formatName
        binding.textShelfSize.text = Formatter.formatShortFileSize(ctx, game.getFileSize())

        val company = game.getCompany().ifBlank { "Dolphin" }
        val gameId = game.getGameId()
        val discSuffix = if (GameFileCacheManager.findSecondDisc(game) != null) {
            " · " + getString(R.string.disc_number, game.getDiscNumber() + 1)
        } else {
            ""
        }
        binding.textShelfMeta.text = "$company · $gameId$discSuffix"

        // 异步读取真实游玩时长，隔离切卡后的迟到结果
        playtimeJob?.cancel()
        binding.textShelfPlaytime.text = getString(R.string.haoke_shelf_unplayed)
        val expectedKey = game.getPath()
        playtimeJob = viewLifecycleOwner.lifecycleScope.launch {
            val ms = try {
                game.getTimePlayedMs()
            } catch (_: Throwable) {
                0L
            }
            if (_binding == null) return@launch
            if (currentGames.getOrNull(focusedIndex)?.getPath() != expectedKey) return@launch
            binding.textShelfPlaytime.text = formatPlaytime(ms)
        }
    }

    private fun resolveRegionLabel(game: GameFile): String {
        return when (game.getRegion()) {
            GameFile.REGION_NTSC_J -> getString(R.string.haoke_region_jp)
            GameFile.REGION_NTSC_U -> getString(R.string.haoke_region_us)
            GameFile.REGION_PAL -> getString(R.string.haoke_region_eu)
            GameFile.REGION_NTSC_K -> getString(R.string.haoke_region_kr)
            else -> when (game.getGameId().getOrNull(3)?.uppercaseChar()) {
                'J' -> getString(R.string.haoke_region_jp)
                'E' -> getString(R.string.haoke_region_us)
                'P', 'D', 'F', 'I', 'S', 'H', 'X', 'Y', 'Z' -> getString(R.string.haoke_region_eu)
                'K' -> getString(R.string.haoke_region_kr)
                else -> getString(R.string.haoke_region_unknown)
            }
        }
    }

    private fun formatPlaytime(ms: Long): String {
        if (ms <= 0L) return getString(R.string.haoke_shelf_unplayed)
        val minutes = (ms / 60_000L).toInt()
        return if (minutes < 60) {
            getString(R.string.haoke_playtime_minutes, minutes.coerceAtLeast(1))
        } else {
            val hours = ms / 3_600_000.0
            getString(R.string.haoke_playtime_hours, hours)
        }
    }

    private fun renderIndicatorDots() {
        if (_binding == null) return
        val total = currentGames.size
        val container = binding.shelfDotsContainer
        container.removeAllViews()
        if (total <= 1) {
            binding.shelfIndicatorRow.visibility = View.INVISIBLE
            return
        }
        binding.shelfIndicatorRow.visibility = View.VISIBLE

        val density = resources.displayMetrics.density
        val visibleDots = total.coerceAtMost(5)
        val activeDot = if (total <= 5) {
            focusedIndex
        } else {
            ((focusedIndex.toFloat() / (total - 1)) * (visibleDots - 1)).toInt()
                .coerceIn(0, visibleDots - 1)
        }

        val activeColor = ContextCompat.getColor(requireContext(), R.color.haoke_console_wii_cyan)
        val inactiveColor = ContextCompat.getColor(requireContext(), R.color.haoke_console_border_dark)

        for (i in 0 until visibleDots) {
            val dot = View(requireContext())
            val isActive = i == activeDot
            val sizePx = ((if (isActive) 8 else 6) * density).toInt()
            val marginPx = (4 * density).toInt()
            val lp = LinearLayout.LayoutParams(sizePx, sizePx)
            lp.setMargins(marginPx, 0, marginPx, 0)
            dot.layoutParams = lp
            dot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (isActive) activeColor else inactiveColor)
            }
            container.addView(dot)
        }

        if (total > 5) {
            binding.textShelfCounter.visibility = View.VISIBLE
            binding.textShelfCounter.text = "${focusedIndex + 1} / $total"
        } else {
            binding.textShelfCounter.visibility = View.GONE
        }
    }

    override fun onDestroyView() {
        playtimeJob?.cancel()
        super.onDestroyView()
        _binding = null
    }

    override fun showGames() {
        if (_binding == null) return
        val platformTab = requireArguments().getSerializable(ARG_PLATFORM_TAB) as PlatformTab
        allPlatformGames = GameFileCacheManager.getGameFilesForPlatformTab(platformTab)
        applyFilterAndBind()
    }

    override fun setLibraryFilter(query: String, filter: HaokeLibraryStore.LibraryFilter) {
        searchQuery = query
        libraryFilter = filter
        if (_binding != null) {
            applyFilterAndBind()
        }
    }

    private fun applyFilterAndBind() {
        if (_binding == null) return
        val ctx = requireContext()
        val favKeys = HaokeLibraryStore.getFavoriteKeys(ctx)
        val recentMap = HashMap<String, Long>(allPlatformGames.size)
        for (game in allPlatformGames) {
            val key = HaokeLibraryStore.normalizeGameKey(game.getGameId(), game.getPath())
            val ts = HaokeLibraryStore.getLastPlayedMs(ctx, game.getGameId(), game.getPath())
            if (ts > 0L) recentMap[key] = ts
        }
        val titleDb = GameFileCacheManager.getTitleDatabase()
        currentGames = HaokeLibraryStore.filterAndSortItems(
            items = allPlatformGames,
            query = searchQuery,
            filter = libraryFilter,
            keyExtractor = { g -> HaokeLibraryStore.normalizeGameKey(g.getGameId(), g.getPath()) },
            searchableTextExtractor = { g ->
                "${g.getTitle(titleDb)} ${g.getGameId()} ${g.getCompany()}"
            },
            favoriteKeys = favKeys,
            recentTimestamps = recentMap
        )

        gridAdapter.swapDataSet(currentGames)
        shelfAdapter.swapDataSet(currentGames)

        if (currentGames.isNotEmpty()) {
            focusedIndex = focusedIndex.coerceIn(0, currentGames.lastIndex)
            bindFocusedGameCard(currentGames[focusedIndex])
            renderIndicatorDots()
            binding.shelfCarousel.post {
                centerCarouselOnFocused()
            }
        }
        updateVisibleMode()
    }

    private fun centerCarouselOnFocused() {
        if (_binding == null || currentGames.isEmpty()) return
        val rv = binding.shelfCarousel
        if (rv.width > 0) {
            val caseWidthPx = resources.getDimensionPixelSize(R.dimen.haoke_shelf_item_width)
            val sidePad = ((rv.width - caseWidthPx) / 2).coerceAtLeast(16)
            if (rv.paddingLeft != sidePad) {
                rv.setPadding(sidePad, 0, sidePad, 0)
            }
        }
        val target = focusedIndex.coerceIn(0, currentGames.lastIndex)
        (rv.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(target, 0)
        rv.post { applyCarouselTransforms() }
    }

    override fun setGridMode(gridMode: Boolean) {
        if (isGridMode == gridMode) return
        isGridMode = gridMode
        if (_binding == null) return
        if (currentGames.isNotEmpty()) {
            if (isGridMode) {
                HaokeMotion.crossFadeSwitch(binding.swipeRefresh, binding.shelfContainer)
            } else {
                HaokeMotion.crossFadeSwitch(binding.shelfContainer, binding.swipeRefresh)
                binding.shelfCarousel.post { centerCarouselOnFocused() }
            }
        } else {
            updateVisibleMode()
        }
    }

    private fun updateVisibleMode() {
        if (_binding == null) return
        val tabEmpty = currentGames.isEmpty()
        val libraryEmpty = GameFileCacheManager.getGameFiles().value.isNullOrEmpty()
        val loading = GameFileCacheManager.isLoadingOrRescanning()
        val isFiltered = searchQuery.isNotBlank() || libraryFilter != HaokeLibraryStore.LibraryFilter.ALL
        val showEmpty = tabEmpty && !loading

        binding.emptyState.visibility = if (showEmpty) View.VISIBLE else View.GONE
        if (showEmpty) {
            binding.shelfContainer.visibility = View.GONE
            binding.swipeRefresh.visibility = View.GONE
            val showOnboarding = libraryEmpty && !isFiltered
            binding.emptyStateIcon.visibility = if (showOnboarding) View.VISIBLE else View.GONE
            binding.emptyStateBody.visibility = if (showOnboarding) View.VISIBLE else View.GONE
            binding.emptyStateAction.visibility = if (showOnboarding) View.VISIBLE else View.GONE
            val titleRes = when {
                showOnboarding -> R.string.game_list_empty_title
                searchQuery.isNotBlank() -> R.string.haoke_empty_search_result
                libraryFilter == HaokeLibraryStore.LibraryFilter.FAVORITES -> R.string.haoke_empty_favorites
                libraryFilter == HaokeLibraryStore.LibraryFilter.RECENT -> R.string.haoke_empty_recent
                else -> R.string.game_list_empty_tab
            }
            binding.emptyStateTitle.setText(titleRes)
            binding.emptyStateTitle.textSize = if (showOnboarding) 21f else 16f
            binding.emptyStateTitle.setTextColor(
                ContextCompat.getColor(
                    requireContext(),
                    if (showOnboarding) R.color.haoke_console_ink else R.color.haoke_console_muted
                )
            )
            return
        }

        if (tabEmpty) {
            binding.shelfContainer.visibility = View.GONE
            binding.swipeRefresh.visibility = View.GONE
            return
        }

        if (isGridMode) {
            binding.swipeRefresh.visibility = View.VISIBLE
            binding.shelfContainer.visibility = View.GONE
        } else {
            binding.shelfContainer.visibility = View.VISIBLE
            binding.swipeRefresh.visibility = View.GONE
            binding.shelfCarousel.post { centerCarouselOnFocused() }
        }
    }

    override fun refetchMetadata() {
        if (_binding == null) return
        gridAdapter.refetchMetadata()
        shelfAdapter.notifyDataSetChanged()
        currentGames.getOrNull(focusedIndex)?.let { bindFocusedGameCard(it) }
    }

    fun setOnRefreshListener(listener: OnRefreshListener?) {
        onRefreshListener = listener
        swipeRefresh?.setOnRefreshListener(listener)
    }

    override fun setRefreshing(refreshing: Boolean) {
        if (_binding == null) return
        binding.swipeRefresh.isRefreshing = refreshing
        updateVisibleMode()
    }

    companion object {
        private const val ARG_PLATFORM_TAB = "platform_tab"

        @JvmStatic
        fun newInstance(platformTab: PlatformTab?): PlatformGamesFragment {
            val fragment = PlatformGamesFragment()
            val args = Bundle()
            args.putSerializable(ARG_PLATFORM_TAB, platformTab)
            fragment.arguments = args
            return fragment
        }
    }
}
