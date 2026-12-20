// SPDX-License-Identifier: GPL-2.0-or-later
package org.dolphinemu.dolphinemu.dialogs

import android.app.Dialog
import android.content.DialogInterface
import android.net.Uri
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.*
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.activities.UserDataActivity
import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
import org.dolphinemu.dolphinemu.utils.HaokeBackupHelper
import org.dolphinemu.dolphinemu.utils.HaokeBackupHelper.Options
import org.dolphinemu.dolphinemu.utils.HaokeBackupHelper.Source
import java.io.File
import java.io.IOException

/** Preview and commit use the exact same private snapshot, even for one-shot SAF providers. */
class HaokeRestoreDialog : DialogFragment() {
    @Volatile private var archive: File? = null
    private var review: Job? = null
    private var scan: Job? = null
    private var options = Options()

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        options = Options()
        val context = requireContext()
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.haoke_compact_backup_import_confirm_title)
            .setView(ScrollView(context).apply { addView(content) })
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.haoke_restore_go, null).create()
        val info = TextView(context).apply { setText(R.string.haoke_restore_scan) }
        content.addView(info)
        val user = File(DirectoryInitialization.getUserDirectory())
        val uri = Uri.parse(requireArguments().getString("source"))
        dialog.setOnShowListener {
            val confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            confirm.isEnabled = false
            scan = lifecycleScope.launch {
                try {
                    val job = coroutineContext.job
                    val index = withContext(Dispatchers.IO) {
                        val input = context.contentResolver.openInputStream(uri) ?: throw IOException()
                        val file = HaokeBackupHelper.cacheArchive(context.cacheDir, input) { !job.isActive }
                        archive = file
                        try {
                            HaokeBackupHelper.inspect(file, verify = true) { !job.isActive }
                        } finally {
                            if (!job.isActive) file.delete()
                        }
                    }
                    fun showOptions(source: Source) {
                        options = options.copy(source = source)
                        dialog.setTitle(getString(R.string.haoke_restore_choose,
                            if (source == Source.WINDOWS) "Windows" else "Android"))
                        content.removeAllViews()
                        content.addView(TextView(context).apply {
                            text = getString(R.string.haoke_restore_tip) +
                                if (index.source == Source.UNKNOWN && source == Source.WINDOWS)
                                    "\n" + getString(R.string.haoke_restore_hint_old) else ""
                        })
                        fun update() {
                            confirm.isEnabled = false
                            review?.cancel()
                            val current = options
                            review = lifecycleScope.launch {
                                try {
                                    val plan = withContext(Dispatchers.IO) { index.plan(user, current) }
                                    info.text = if (plan.paths.isEmpty()) getString(R.string.haoke_restore_none)
                                        else getString(R.string.haoke_restore_preview, plan.paths.size,
                                            plan.conflicts, plan.skipped) + "\n" +
                                            plan.paths.asSequence().filter { (k, _) ->
                                                HaokeBackupHelper.slot(k, source)?.thumb == false
                                            }.take(5).joinToString("\n") { (k, v) ->
                                                k.substringAfterLast('/') + " → " + v.substringAfterLast('/')
                                            }
                                    confirm.isEnabled = plan.paths.isNotEmpty()
                                } catch (e: CancellationException) { throw e }
                                catch (_: Exception) { info.setText(R.string.haoke_restore_failed) }
                            }
                        }
                        fun check(label: Int, initial: Boolean, change: (Boolean) -> Unit) {
                            val button = MaterialCheckBox(context)
                            button.setText(label)
                            button.isChecked = initial
                            button.setOnCheckedChangeListener { _, checked -> change(checked); update() }
                            content.addView(button)
                        }
                        check(R.string.haoke_restore_quick, true) { options = options.copy(quick = it) }
                        check(R.string.haoke_restore_auto, true) { options = options.copy(auto = it) }
                        check(R.string.haoke_restore_covers, false) { options = options.copy(covers = it) }
                        check(R.string.haoke_restore_settings, false) { options = options.copy(settings = it) }
                        check(R.string.haoke_restore_overwrite, false) { options = options.copy(overwrite = it) }
                        content.addView(info)
                        confirm.setOnClickListener {
                            val input = archive ?: return@setOnClickListener
                            (requireActivity() as UserDataActivity).startCompactRestore(input, options)
                            archive = null
                            dismiss()
                        }
                        update()
                    }
                    if (index.source != Source.UNKNOWN) {
                        showOptions(index.source)
                    } else {
                        info.setText(R.string.haoke_restore_origin)
                        for (source in listOf(Source.ANDROID, Source.WINDOWS)) {
                            content.addView(com.google.android.material.button.MaterialButton(context).apply {
                                setText(if (source == Source.ANDROID) R.string.haoke_restore_android else R.string.haoke_restore_win)
                                setOnClickListener { showOptions(source) }
                            })
                        }
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) {
                    info.setText(R.string.user_data_import_invalid_file)
                }
            }
        }
        return dialog
    }

    override fun onDismiss(dialog: DialogInterface) {
        scan?.cancel()
        review?.cancel()
        archive?.delete()
        archive = null
        super.onDismiss(dialog)
    }
}
