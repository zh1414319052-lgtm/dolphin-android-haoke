// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.features.cheats.ui

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.MarginLayoutParams
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.ColorInt
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.slidingpanelayout.widget.SlidingPaneLayout
import androidx.slidingpanelayout.widget.SlidingPaneLayout.PanelSlideListener
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.elevation.ElevationOverlayProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.databinding.ActivityCheatsBinding
import org.dolphinemu.dolphinemu.features.cheats.model.ARCheat
import org.dolphinemu.dolphinemu.features.cheats.model.Cheat
import org.dolphinemu.dolphinemu.features.cheats.model.CheatsViewModel
import org.dolphinemu.dolphinemu.features.cheats.model.GeckoCheat
import org.dolphinemu.dolphinemu.features.cheats.model.GeckoCheat.Companion.downloadCodes
import org.dolphinemu.dolphinemu.features.settings.model.Settings
import org.dolphinemu.dolphinemu.ui.TwoPaneOnBackPressedCallback
import org.dolphinemu.dolphinemu.ui.main.MainPresenter
import org.dolphinemu.dolphinemu.utils.HaokeCheatImporter
import org.dolphinemu.dolphinemu.utils.InsetsHelper
import org.dolphinemu.dolphinemu.utils.ThemeHelper
import org.dolphinemu.dolphinemu.utils.AppLanguage

class CheatsActivity : AppCompatActivity(), PanelSlideListener {
    // Haoke: show the language chosen from the system primary language (see AppLanguage).
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    private val wide: Boolean
        get() = resources.configuration.run { screenWidthDp >= 800 && smallestScreenWidthDp >= 600 }

    private var gameId: String? = null
    private var gameTdbId: String? = null
    private var revision = 0
    private var isWii = false
    private lateinit var viewModel: CheatsViewModel

    private var cheatListLastFocus: View? = null
    private var cheatDetailsLastFocus: View? = null

    private lateinit var binding: ActivityCheatsBinding

    private val requestImportCheatsFile = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            importCheatsFromUri(uri)
        }
    }

    fun launchImportCheatsFromFile() {
        requestImportCheatsFile.launch(arrayOf("text/plain", "application/octet-stream", "*/*"))
    }

    fun showImportCheatsFromClipboardDialog() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val initialText = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()

        val density = resources.displayMetrics.density
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padH = (20 * density).toInt()
            val padTop = (10 * density).toInt()
            setPadding(padH, padTop, padH, (4 * density).toInt())
        }

        val radioGroup = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
        }
        val rbGecko = RadioButton(this).apply {
            id = View.generateViewId()
            setText(R.string.haoke_cheats_type_gecko)
            isChecked = true
        }
        val rbAr = RadioButton(this).apply {
            id = View.generateViewId()
            setText(R.string.haoke_cheats_type_ar)
        }
        radioGroup.addView(rbGecko)
        radioGroup.addView(rbAr)

        val editText = EditText(this).apply {
            setText(initialText)
            setHint(R.string.haoke_cheats_paste_hint)
            minLines = 6
            maxLines = 12
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            textSize = 13f
        }

        container.addView(radioGroup)
        container.addView(editText)

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.haoke_cheats_import_clipboard)
            .setView(container)
            .setPositiveButton(R.string.haoke_cheats_import_confirm) { _, _ ->
                val raw = editText.text?.toString().orEmpty()
                val defaultType = if (rbAr.isChecked) {
                    HaokeCheatImporter.CheatType.ACTION_REPLAY
                } else {
                    HaokeCheatImporter.CheatType.GECKO
                }
                applyImportedCheatText(raw, defaultType)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun importCheatsFromUri(uri: Uri) {
        lifecycleScope.launch {
            val rawText = withContext(Dispatchers.IO) {
                try {
                    contentResolver.openInputStream(uri)?.use { input ->
                        HaokeCheatImporter.decodeBytes(input.readBytes())
                    }
                } catch (_: Throwable) {
                    null
                }
            }
            if (rawText == null) {
                Toast.makeText(this@CheatsActivity, R.string.haoke_cheats_import_read_failed, Toast.LENGTH_SHORT).show()
                return@launch
            }
            applyImportedCheatText(rawText, HaokeCheatImporter.CheatType.GECKO)
        }
    }

    private fun applyImportedCheatText(
        rawText: String,
        defaultType: HaokeCheatImporter.CheatType
    ) {
        val parsed = HaokeCheatImporter.parse(rawText, defaultType)
        if (parsed.cheats.isEmpty()) {
            MaterialAlertDialogBuilder(this)
                .setMessage(R.string.haoke_cheats_import_empty)
                .setPositiveButton(R.string.ok, null)
                .show()
            return
        }

        val arList = ArrayList<ARCheat>()
        val geckoList = ArrayList<GeckoCheat>()
        for (entry in parsed.cheats) {
            when (entry.type) {
                HaokeCheatImporter.CheatType.GECKO -> {
                    val gecko = GeckoCheat()
                    if (gecko.setCheat(entry.name, entry.creator, entry.notes, entry.code) == Cheat.TRY_SET_SUCCESS) {
                        if (entry.enabledByDefault) gecko.setEnabled(true)
                        geckoList.add(gecko)
                    }
                }
                HaokeCheatImporter.CheatType.ACTION_REPLAY -> {
                    val ar = ARCheat()
                    if (ar.setCheat(entry.name, "", "", entry.code) == Cheat.TRY_SET_SUCCESS) {
                        if (entry.enabledByDefault) ar.setEnabled(true)
                        arList.add(ar)
                    }
                }
            }
        }

        val validCount = arList.size + geckoList.size
        val addedCount = viewModel.addImportedCheats(arList, geckoList)
        val gid = gameId
        if (addedCount > 0 && !gid.isNullOrBlank()) {
            viewModel.saveIfNeeded(gid, revision)
        }

        val message = getString(R.string.haoke_cheats_import_summary, validCount, addedCount)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.haoke_cheats_import_result_title)
            .setMessage(message)
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.setTheme(this)
        enableEdgeToEdge()

        super.onCreate(savedInstanceState)

        MainPresenter.skipRescanningLibrary()

        gameId = intent.getStringExtra(ARG_GAME_ID)
        gameTdbId = intent.getStringExtra(ARG_GAMETDB_ID)
        revision = intent.getIntExtra(ARG_REVISION, 0)
        isWii = intent.getBooleanExtra(ARG_IS_WII, true)

        title = getString(R.string.cheats_with_game_id, gameId)

        viewModel = ViewModelProvider(this)[CheatsViewModel::class.java]
        viewModel.load(gameId!!, revision)

        binding = ActivityCheatsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        cheatListLastFocus = binding.cheatList
        cheatDetailsLastFocus = binding.cheatDetails

        val panes = binding.slidingPaneLayout
        panes.addPanelSlideListener(this)
        if (wide) {
            val size = resources.configuration.screenWidthDp
            val listWidth = (size * 0.42f).coerceIn(360f, 520f)
            panes.getChildAt(0).layoutParams = panes.getChildAt(0).layoutParams.apply {
                width = (listWidth * resources.displayMetrics.density).toInt()
            }
            val right = panes.getChildAt(1)
            right.layoutParams = (right.layoutParams as SlidingPaneLayout.LayoutParams).apply {
                width = 0
                weight = 1f
            }
            org.dolphinemu.dolphinemu.utils.HaokeFonts.apply(binding.haokeCheatHint, 500)
        }

        onBackPressedDispatcher.addCallback(
            this,
            TwoPaneOnBackPressedCallback(binding.slidingPaneLayout)
        )

        val backEdit = object : androidx.activity.OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                MaterialAlertDialogBuilder(this@CheatsActivity)
                    .setMessage(R.string.haoke_cheat_discard)
                    .setPositiveButton(R.string.haoke_discard_edit) { _, _ ->
                        binding.cheatDetails.findViewById<View>(R.id.button_cancel)?.performClick()
                    }
                    .setNegativeButton(R.string.haoke_keep_editing, null)
                    .show()
            }
        }
        onBackPressedDispatcher.addCallback(this, backEdit)
        viewModel.isEditing.observe(this) { editing ->
            backEdit.isEnabled = editing
            syncPaneLock()
        }

        viewModel.selectedCheat.observe(this) { selectedCheat: Cheat? ->
            onSelectedCheatChanged(
                selectedCheat
            )
        }
        onSelectedCheatChanged(viewModel.selectedCheat.value)

        viewModel.openDetailsViewEvent.observe(this) { open: Boolean -> openDetailsView(open) }

        setSupportActionBar(binding.toolbarCheats)
        supportActionBar!!.setDisplayHomeAsUpEnabled(true)

        setInsets()

        @ColorInt val color =
            ElevationOverlayProvider(binding.toolbarCheats.context).compositeOverlay(
                MaterialColors.getColor(binding.toolbarCheats, R.attr.colorSurface),
                resources.getDimensionPixelSize(R.dimen.elevated_app_bar).toFloat()
            )
        binding.toolbarCheats.setBackgroundColor(color)
        ThemeHelper.setStatusBarColor(this, color)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        val inflater = menuInflater
        inflater.inflate(R.menu.menu_settings, menu)
        return true
    }

    override fun onStop() {
        super.onStop()
        viewModel.saveIfNeeded(gameId!!, revision)
    }

    override fun onPanelSlide(panel: View, slideOffset: Float) {}
    override fun onPanelOpened(panel: View) {
        val rtl = ViewCompat.getLayoutDirection(panel) == ViewCompat.LAYOUT_DIRECTION_RTL
        cheatDetailsLastFocus!!.requestFocus(if (rtl) View.FOCUS_LEFT else View.FOCUS_RIGHT)
    }

    override fun onPanelClosed(panel: View) {
        val rtl = ViewCompat.getLayoutDirection(panel) == ViewCompat.LAYOUT_DIRECTION_RTL
        cheatListLastFocus!!.requestFocus(if (rtl) View.FOCUS_RIGHT else View.FOCUS_LEFT)
    }

    private fun onSelectedCheatChanged(selectedCheat: Cheat?) {
        val cheatSelected = selectedCheat != null
        if (!cheatSelected && binding.slidingPaneLayout.isOpen) binding.slidingPaneLayout.close()

        binding.haokeCheatHint.visibility = if (wide && !cheatSelected) View.VISIBLE else View.GONE
        syncPaneLock()
    }

    private fun syncPaneLock() {
        binding.slidingPaneLayout.lockMode = when {
            viewModel.isEditing.value == true -> SlidingPaneLayout.LOCK_MODE_LOCKED_OPEN
            viewModel.selectedCheat.value == null -> SlidingPaneLayout.LOCK_MODE_LOCKED_CLOSED
            else -> SlidingPaneLayout.LOCK_MODE_UNLOCKED
        }
    }

    fun canChangeCheat(): Boolean {
        if (viewModel.isEditing.value != true) return true
        Toast.makeText(this, R.string.haoke_cheat_finish, Toast.LENGTH_SHORT).show()
        binding.slidingPaneLayout.open()
        return false
    }

    fun onListViewFocusChange(hasFocus: Boolean) {
        if (hasFocus) {
            cheatListLastFocus = binding.cheatList.findFocus() ?: binding.cheatList
            if (!wide && viewModel.isEditing.value != true) binding.slidingPaneLayout.close()
        }
    }

    fun onDetailsViewFocusChange(hasFocus: Boolean) {
        if (hasFocus) {
            cheatDetailsLastFocus = binding.cheatDetails.findFocus() ?: binding.cheatDetails
            if (!wide) binding.slidingPaneLayout.open()
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressed()
        return true
    }

    private fun openDetailsView(open: Boolean) {
        if (open) binding.slidingPaneLayout.open()
    }

    fun loadGameSpecificSettings(): Settings {
        val settings = Settings()
        settings.loadSettings(gameId!!, revision, isWii)
        return settings
    }

    fun downloadGeckoCodes() {
        val progressDialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.cheats_downloading)
            .setView(R.layout.dialog_indeterminate_progress)
            .setCancelable(false)
            .show()

        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                val codes = downloadCodes(gameTdbId!!)
                withContext(Dispatchers.Main) {
                    progressDialog.dismiss()
                    if (codes == null) {
                        MaterialAlertDialogBuilder(binding.root.context)
                            .setMessage(getString(R.string.cheats_download_failed))
                            .setPositiveButton(R.string.ok, null)
                            .show()
                    } else if (codes.isEmpty()) {
                        MaterialAlertDialogBuilder(binding.root.context)
                            .setMessage(getString(R.string.cheats_download_empty))
                            .setPositiveButton(R.string.ok, null)
                            .show()
                    } else {
                        val cheatsAdded = viewModel.addDownloadedGeckoCodes(codes)
                        val message =
                            getString(R.string.cheats_download_succeeded, codes.size, cheatsAdded)
                        MaterialAlertDialogBuilder(binding.root.context)
                            .setMessage(message)
                            .setPositiveButton(R.string.ok, null)
                            .show()
                    }
                }
            }
        }
    }

    private fun setInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.appbarCheats) { _: View?, windowInsets: WindowInsetsCompat ->
            val barInsets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            val keyboardInsets = windowInsets.getInsets(WindowInsetsCompat.Type.ime())

            InsetsHelper.insetAppBar(barInsets, binding.appbarCheats)
            binding.slidingPaneLayout.setPadding(barInsets.left, 0, barInsets.right, 0)

            // Set keyboard insets if the system supports smooth keyboard animations
            val mlpDetails = binding.cheatDetails.layoutParams as MarginLayoutParams
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                if (keyboardInsets.bottom > 0) {
                    mlpDetails.bottomMargin = keyboardInsets.bottom
                } else {
                    mlpDetails.bottomMargin = barInsets.bottom
                }
            } else {
                if (mlpDetails.bottomMargin == 0) {
                    mlpDetails.bottomMargin = barInsets.bottom
                }
            }
            binding.cheatDetails.layoutParams = mlpDetails

            InsetsHelper.applyNavbarWorkaround(barInsets.bottom, binding.workaroundView)

            windowInsets
        }

        // Update the layout for every frame that the keyboard animates in
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ViewCompat.setWindowInsetsAnimationCallback(
                binding.cheatDetails,
                object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_STOP) {
                    var keyboardInsets = 0
                    var barInsets = 0
                    override fun onProgress(
                        insets: WindowInsetsCompat,
                        runningAnimations: List<WindowInsetsAnimationCompat>
                    ): WindowInsetsCompat {
                        val mlpDetails = binding.cheatDetails.layoutParams as MarginLayoutParams
                        keyboardInsets = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                        barInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
                        mlpDetails.bottomMargin = keyboardInsets.coerceAtLeast(barInsets)
                        binding.cheatDetails.layoutParams = mlpDetails
                        return insets
                    }
                })
        }
    }

    companion object {
        private const val ARG_GAME_ID = "game_id"
        private const val ARG_GAMETDB_ID = "gametdb_id"
        private const val ARG_REVISION = "revision"
        private const val ARG_IS_WII = "is_wii"

        @JvmStatic
        fun launch(
            context: Context,
            gameId: String,
            gameTdbId: String,
            revision: Int,
            isWii: Boolean
        ) {
            val intent = Intent(context, CheatsActivity::class.java)
            intent.putExtra(ARG_GAME_ID, gameId)
            intent.putExtra(ARG_GAMETDB_ID, gameTdbId)
            intent.putExtra(ARG_REVISION, revision)
            intent.putExtra(ARG_IS_WII, isWii)
            context.startActivity(intent)
        }

        @JvmStatic
        fun setOnFocusChangeListenerRecursively(
            view: View,
            listener: View.OnFocusChangeListener?
        ) {
            view.onFocusChangeListener = listener
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    val child = view.getChildAt(i)
                    setOnFocusChangeListenerRecursively(child, listener)
                }
            }
        }
    }
}
