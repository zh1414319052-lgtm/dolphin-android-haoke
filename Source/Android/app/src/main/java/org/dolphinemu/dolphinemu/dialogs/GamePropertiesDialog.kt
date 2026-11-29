// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.dialogs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.text.format.Formatter
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import coil.request.ImageRequest
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.dolphinemu.dolphinemu.DolphinApplication
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.activities.ConvertActivity
import org.dolphinemu.dolphinemu.databinding.DialogGamePropertiesSheetBinding
import org.dolphinemu.dolphinemu.features.cheats.ui.CheatsActivity
import org.dolphinemu.dolphinemu.features.riivolution.ui.RiivolutionBootActivity
import org.dolphinemu.dolphinemu.features.settings.model.Settings
import org.dolphinemu.dolphinemu.features.settings.model.StringSetting
import org.dolphinemu.dolphinemu.features.settings.ui.MenuTag
import org.dolphinemu.dolphinemu.features.settings.ui.SettingsActivity
import org.dolphinemu.dolphinemu.model.GameFile
import org.dolphinemu.dolphinemu.services.GameFileCacheManager
import org.dolphinemu.dolphinemu.ui.main.MainActivity
import org.dolphinemu.dolphinemu.ui.main.MainPresenter
import org.dolphinemu.dolphinemu.ui.platform.Platform
import org.dolphinemu.dolphinemu.utils.CoilUtils
import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
import org.dolphinemu.dolphinemu.utils.HaokeFonts
import org.dolphinemu.dolphinemu.utils.HaokeLibraryStore
import org.dolphinemu.dolphinemu.utils.HaokeMotion
import org.dolphinemu.dolphinemu.utils.Log
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

/**
 * 方案 C 2.5D 硬件风格游戏属性底部弹层。
 * 100% 保留原有 GamePropertiesDialog 公开入口与全部真实功能（详情、游戏设置、金手指、
 * 转换、Riivolution、设为默认镜像、系统更新、清除设置）。
 */
class GamePropertiesDialog : BottomSheetDialogFragment() {

    private var _binding: DialogGamePropertiesSheetBinding? = null
    private val binding get() = _binding!!

    private var activePath: String = ""
    private var activeGameId: String = ""
    private var activeGameFile: GameFile? = null

    private val pickCoverLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            saveCustomCoverFromUri(uri)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogGamePropertiesSheetBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val parent = view.parent as? View
        if (parent != null) {
            parent.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            BottomSheetBehavior.from(parent).state = BottomSheetBehavior.STATE_EXPANDED
        }

        val args = requireArguments()
        val path = args.getString(ARG_PATH)!!
        val gameId = args.getString(ARG_GAME_ID)!!
        val gameTdbId = args.getString(ARG_GAMETDB_ID)!!
        val revision = args.getInt(ARG_REVISION)
        val discNumber = args.getInt(ARG_DISC_NUMBER)
        val platform = args.getInt(ARG_PLATFORM)
        val shouldAllowConversion = args.getBoolean(ARG_SHOULD_ALLOW_CONVERSION)

        val isDisc = platform == Platform.GAMECUBE.toInt() ||
            platform == Platform.TRIFORCE.toInt() ||
            platform == Platform.WII.toInt()
        val isWii = platform == Platform.WII.toInt() || platform == Platform.WIIWARE.toInt()

        val gameFile = GameFileCacheManager.addOrGet(path)
        activePath = path
        activeGameId = gameId
        activeGameFile = gameFile
        val title = gameFile.getTitle(GameFileCacheManager.getTitleDatabase())
        val company = gameFile.getCompany().ifBlank { "Dolphin" }
        val revText = getString(R.string.haoke_revision_short, revision)

        binding.propsGameTitle.text = title
        binding.propsGameSubtitle.text = "$company · $gameId · $revText"
        binding.propsStatFormat.text = gameFile.getFileFormatName().ifBlank { "ISO" }
        binding.propsStatSize.text = Formatter.formatShortFileSize(requireContext(), gameFile.getFileSize())
        binding.propsStatPlaytime.text = getString(R.string.haoke_shelf_unplayed)

        val coverReq = ImageRequest.Builder(requireContext())
            .data(gameFile)
            .error(R.drawable.ic_dolphin_console_badge)
            .target(binding.propsGameCover)
            .build()
        CoilUtils.imageLoader.enqueue(coverReq)

        viewLifecycleOwner.lifecycleScope.launch {
            val ms = try {
                gameFile.getTimePlayedMs()
            } catch (_: Throwable) {
                0L
            }
            if (_binding == null) return@launch
            if (ms > 0L) {
                val minutes = (ms / 60_000L).toInt()
                binding.propsStatPlaytime.text = if (minutes < 60) {
                    getString(R.string.haoke_playtime_minutes, minutes.coerceAtLeast(1))
                } else {
                    getString(R.string.haoke_playtime_hours, ms / 3_600_000.0)
                }
            }
        }

        binding.propsBtnClose.setOnClickListener { dismiss() }
        HaokeMotion.attachHardwarePress(binding.propsBtnClose, 0.92f)

        val userDir = DirectoryInitialization.getUserDirectory().orEmpty()
        val isFav = HaokeLibraryStore.isFavorite(requireContext(), gameId, path)
        val primaryActions = mutableListOf(
            Pair(R.string.properties_details) {
                val fm = requireActivity().supportFragmentManager
                dismiss()
                GameDetailsDialog.newInstance(path).show(fm, "game_details")
            },
            Pair(R.string.properties_edit_game_settings) {
                val ctx = requireContext()
                dismiss()
                SettingsActivity.launch(ctx, MenuTag.SETTINGS, gameId, revision, isWii)
            },
            Pair(R.string.properties_edit_cheats) {
                val ctx = requireContext()
                dismiss()
                CheatsActivity.launch(ctx, gameId, gameTdbId, revision, isWii)
            },
            Pair(if (isFav) R.string.haoke_props_unfavorite else R.string.haoke_props_favorite) {
                val nowFav = HaokeLibraryStore.toggleFavorite(requireContext(), gameId, path)
                Toast.makeText(
                    requireContext(),
                    if (nowFav) R.string.haoke_favorite_added else R.string.haoke_favorite_removed,
                    Toast.LENGTH_SHORT
                ).show()
                (activity as? MainActivity)?.notifyLibraryMetadataUpdated()
                dismiss()
            },
            Pair(R.string.haoke_props_pick_cover) {
                pickCoverLauncher.launch("image/*")
            }
        )
        if (HaokeLibraryStore.hasCustomCover(userDir, gameId, path)) {
            primaryActions.add(Pair(R.string.haoke_props_reset_cover) {
                HaokeLibraryStore.deleteCustomCover(userDir, gameId, path)
                CoilUtils.invalidateCoverCache()
                (activity as? MainActivity)?.notifyLibraryMetadataUpdated()
                Toast.makeText(requireContext(), R.string.haoke_cover_reset_done, Toast.LENGTH_SHORT).show()
                dismiss()
            })
        }
        populateActionGroup(binding.propsGroupPrimary, primaryActions)

        val secondaryActions = mutableListOf<Pair<Int, () -> Unit>>()
        if (shouldAllowConversion) {
            secondaryActions.add(Pair(R.string.properties_convert) {
                val ctx = requireContext()
                dismiss()
                ConvertActivity.launch(ctx, path)
            })
        }
        if (isDisc) {
            secondaryActions.add(Pair(R.string.properties_start_with_riivolution) {
                val ctx = requireContext()
                dismiss()
                RiivolutionBootActivity.launch(ctx, path, gameId, revision, discNumber)
            })
            secondaryActions.add(Pair(R.string.properties_set_default_iso) {
                Settings().use { settings ->
                    settings.loadSettings()
                    StringSetting.MAIN_DEFAULT_ISO.setString(settings, path)
                    settings.saveSettings()
                }
                dismiss()
            })
        }
        if (isDisc && isWii) {
            secondaryActions.add(Pair(R.string.properties_system_update) {
                val act = requireActivity()
                dismiss()
                MainPresenter.launchDiscUpdate(path, act)
            })
        }

        if (secondaryActions.isEmpty()) {
            binding.propsGroupSecondary.visibility = View.GONE
        } else {
            binding.propsGroupSecondary.visibility = View.VISIBLE
            populateActionGroup(binding.propsGroupSecondary, secondaryActions)
        }

        binding.propsActionClear.setOnClickListener {
            clearGameSettingsWithConfirmation(gameId)
        }
        HaokeMotion.attachHardwarePress(binding.propsActionClear, 0.96f)
        HaokeFonts.applyTree(binding.propsSheetRoot)
        HaokeFonts.apply(binding.propsGameTitle, 700)
        HaokeFonts.apply(binding.propsActionClear, 600)
    }

    private fun saveCustomCoverFromUri(uri: Uri) {
        val ctx = context ?: return
        val userDir = DirectoryInitialization.getUserDirectory()
        if (userDir.isNullOrBlank()) {
            Toast.makeText(ctx, R.string.haoke_cover_save_failed, Toast.LENGTH_SHORT).show()
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                try {
                    val decoded = ctx.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    } ?: return@withContext false

                    val maxDim = 720
                    val scaled = if (decoded.width > maxDim || decoded.height > maxDim) {
                        val ratio = maxDim.toFloat() / max(decoded.width, decoded.height).toFloat()
                        val w = (decoded.width * ratio).toInt().coerceAtLeast(1)
                        val h = (decoded.height * ratio).toInt().coerceAtLeast(1)
                        val bmp = Bitmap.createScaledBitmap(decoded, w, h, true)
                        if (bmp !== decoded) decoded.recycle()
                        bmp
                    } else {
                        decoded
                    }

                    val target = HaokeLibraryStore.getCustomCoverFile(userDir, activeGameId, activePath)
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { fos ->
                        scaled.compress(Bitmap.CompressFormat.PNG, 92, fos)
                    }
                    scaled.recycle()
                    true
                } catch (e: Throwable) {
                    Log.error("Failed to save custom cover: ${e.message}")
                    false
                }
            }
            if (!isAdded) return@launch
            if (saved) {
                CoilUtils.invalidateCoverCache()
                activeGameFile?.let { gf ->
                    val req = ImageRequest.Builder(requireContext())
                        .data(gf)
                        .error(R.drawable.ic_dolphin_console_badge)
                        .target(binding.propsGameCover)
                        .build()
                    CoilUtils.imageLoader.enqueue(req)
                }
                (activity as? MainActivity)?.notifyLibraryMetadataUpdated()
                Toast.makeText(requireContext(), R.string.haoke_cover_saved, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(requireContext(), R.string.haoke_cover_save_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun populateActionGroup(
        container: LinearLayout,
        items: List<Pair<Int, () -> Unit>>
    ) {
        container.removeAllViews()
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val inkColor = ContextCompat.getColor(ctx, R.color.haoke_console_ink)
        val dividerColor = ContextCompat.getColor(ctx, R.color.haoke_console_recess_bottom)

        items.forEachIndexed { index, (titleRes, action) ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = (44 * density).toInt()
                setPadding(
                    (16 * density).toInt(),
                    (8 * density).toInt(),
                    (14 * density).toInt(),
                    (8 * density).toInt()
                )
                isClickable = true
                isFocusable = true
                val attrs = intArrayOf(android.R.attr.selectableItemBackground)
                val ta = ctx.obtainStyledAttributes(attrs)
                background = ta.getDrawable(0)
                ta.recycle()
                setOnClickListener { action() }
            }

            val label = TextView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setText(titleRes)
                setTextColor(inkColor)
                textSize = 15f
                typeface = HaokeFonts.typeface(ctx, 500)
            }

            val chevron = ImageView(ctx).apply {
                val size = (18 * density).toInt()
                layoutParams = LinearLayout.LayoutParams(size, size)
                setImageResource(R.drawable.ic_console_chevron)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }

            row.addView(label)
            row.addView(chevron)
            container.addView(row)

            if (index < items.lastIndex) {
                val divider = View(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (1 * density).toInt().coerceAtLeast(1)
                    ).apply {
                        marginStart = (16 * density).toInt()
                        marginEnd = (16 * density).toInt()
                    }
                    setBackgroundColor(dividerColor)
                }
                container.addView(divider)
            }
        }
    }

    private fun clearGameSettingsWithConfirmation(gameId: String) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.properties_clear_game_settings)
            .setMessage(R.string.properties_clear_game_settings_confirmation)
            .setPositiveButton(R.string.yes) { _, _ ->
                clearGameSettings(gameId)
                dismiss()
            }
            .setNegativeButton(R.string.no, null)
            .show()
    }

    private fun clearGameSettings(gameId: String) {
        val context: Context = DolphinApplication.getAppContext()
        val gameSettingsPath =
            DirectoryInitialization.getUserDirectory() + "/GameSettings/$gameId.ini"
        val gameProfilesPath = DirectoryInitialization.getUserDirectory() + "/Config/Profiles/"
        val gameSettingsFile = File(gameSettingsPath)
        val gameProfilesDirectory = File(gameProfilesPath)
        val hadGameProfiles = recursivelyDeleteGameProfiles(gameProfilesDirectory, gameId)

        if (gameSettingsFile.exists() || hadGameProfiles) {
            if (gameSettingsFile.delete() || hadGameProfiles) {
                Toast.makeText(
                    context,
                    context.resources.getString(R.string.properties_clear_success, gameId),
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                Toast.makeText(
                    context,
                    context.resources.getString(R.string.properties_clear_failure, gameId),
                    Toast.LENGTH_SHORT
                ).show()
            }
        } else {
            Toast.makeText(context, R.string.properties_clear_missing, Toast.LENGTH_SHORT).show()
        }
    }

    private fun recursivelyDeleteGameProfiles(file: File, gameId: String): Boolean {
        var hadGameProfiles = false
        if (file.isDirectory) {
            val files = file.listFiles() ?: return false
            for (child in files) {
                if (child.name.startsWith(gameId) && child.isFile) {
                    if (!child.delete()) {
                        Log.error("[GamePropertiesDialog] Failed to delete ${child.absolutePath}")
                    }
                    hadGameProfiles = true
                }
                hadGameProfiles = hadGameProfiles or recursivelyDeleteGameProfiles(child, gameId)
            }
        }
        return hadGameProfiles
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "GamePropertiesDialog"
        private const val ARG_PATH = "path"
        private const val ARG_GAME_ID = "game_id"
        private const val ARG_GAMETDB_ID = "gametdb_id"
        const val ARG_REVISION = "revision"
        const val ARG_DISC_NUMBER = "disc_number"
        const val ARG_PLATFORM = "platform"
        const val ARG_SHOULD_ALLOW_CONVERSION = "should_allow_conversion"

        @JvmStatic
        fun newInstance(gameFile: GameFile?): GamePropertiesDialog {
            val fragment = GamePropertiesDialog()
            val nonNullGameFile = gameFile!!

            val arguments = Bundle()
            arguments.putString(ARG_PATH, nonNullGameFile.getPath())
            arguments.putString(ARG_GAME_ID, nonNullGameFile.getGameId())
            arguments.putString(ARG_GAMETDB_ID, nonNullGameFile.getGameTdbId())
            arguments.putInt(ARG_REVISION, nonNullGameFile.getRevision())
            arguments.putInt(ARG_DISC_NUMBER, nonNullGameFile.getDiscNumber())
            arguments.putInt(ARG_PLATFORM, nonNullGameFile.getPlatform())
            arguments.putBoolean(
                ARG_SHOULD_ALLOW_CONVERSION, nonNullGameFile.shouldAllowConversion()
            )
            fragment.arguments = arguments
            return fragment
        }
    }
}
