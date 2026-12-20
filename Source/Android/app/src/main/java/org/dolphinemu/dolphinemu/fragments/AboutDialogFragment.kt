// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.fragments

import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.URLSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import org.dolphinemu.dolphinemu.BuildConfig
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.databinding.DialogAboutBinding
import org.dolphinemu.dolphinemu.databinding.DialogAboutTvBinding
import org.dolphinemu.dolphinemu.ui.main.MainActivity
import org.dolphinemu.dolphinemu.utils.HaokeFonts
import org.dolphinemu.dolphinemu.utils.HaokeMotion

class AboutDialogFragment : BottomSheetDialogFragment() {
    private var _bindingMobile: DialogAboutBinding? = null
    private var _bindingTv: DialogAboutTvBinding? = null

    private val bindingMobile get() = _bindingMobile!!
    private val bindingTv get() = _bindingTv!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        if (activity is AppCompatActivity) {
            _bindingMobile = DialogAboutBinding.inflate(layoutInflater)
            return bindingMobile.root
        }
        _bindingTv = DialogAboutTvBinding.inflate(layoutInflater)
        return bindingTv.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val sheetParent = view.parent as View
        if (activity is AppCompatActivity) {
            sheetParent.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        }
        BottomSheetBehavior.from(sheetParent).state =
            BottomSheetBehavior.STATE_EXPANDED

        val wark = resources.getString(R.string.wark)
        // A release may be built from a detached upstream checkout or a source archive.
        // Link the publication branch and identify the upstream base in both layouts.
        val stable = BuildConfig.HAOKE_UPDATE_CHANNEL == "stable"
        val buildBranch = BuildConfig.BRANCH.takeUnless {
            stable || it.isBlank() || it == "HEAD" || it == "master"
        } ?: SOURCE_BRANCH
        val buildRevision = BuildConfig.GIT_HASH.takeIf {
            !stable && it.matches(Regex("[0-9a-fA-F]{40}"))
        }?.take(12) ?: UPSTREAM_BASE
        val branch = getString(R.string.about_branch, buildBranch)
        val revision = getString(R.string.about_revision, buildRevision)
        if (activity is AppCompatActivity) {
            bindingMobile.dolphinLogo.setOnLongClickListener {
                Toast.makeText(requireContext(), wark, Toast.LENGTH_SHORT).show()
                true
            }

            bindingMobile.websiteText.movementMethod = LinkMovementMethod.getInstance()
            bindingMobile.githubText.movementMethod = LinkMovementMethod.getInstance()
            bindingMobile.supportText.movementMethod = LinkMovementMethod.getInstance()
            bindingMobile.haokeText.movementMethod = LinkMovementMethod.getInstance()
            bindSourceNotice(bindingMobile.haokeEditionText)

            bindingMobile.versionText.text = BuildConfig.VERSION_NAME
            bindingMobile.branchText.text = branch
            bindingMobile.revisionText.text = revision

            HaokeFonts.applyTree(bindingMobile.root)
            HaokeFonts.apply(bindingMobile.nameText, 700)
            HaokeFonts.apply(bindingMobile.versionText, 600)
            HaokeMotion.attachHardwarePress(bindingMobile.haokeText)
            HaokeMotion.attachHardwarePress(bindingMobile.haokeCheckUpdatesButton)
            HaokeMotion.attachHardwarePress(bindingMobile.websiteText)
            HaokeMotion.attachHardwarePress(bindingMobile.githubText)
            HaokeMotion.attachHardwarePress(bindingMobile.supportText)

            bindingMobile.haokeCheckUpdatesButton.setOnClickListener {
                val mainActivity = activity as? MainActivity
                dismiss()
                mainActivity?.checkForHaokeUpdates()
            }
        } else {
            bindingTv.dolphinLogo.setOnLongClickListener {
                Toast.makeText(requireContext(), wark, Toast.LENGTH_SHORT).show()
                true
            }

            bindingTv.websiteText.movementMethod = LinkMovementMethod.getInstance()
            bindingTv.githubText.movementMethod = LinkMovementMethod.getInstance()
            bindingTv.supportText.movementMethod = LinkMovementMethod.getInstance()
            bindingTv.haokeText.movementMethod = LinkMovementMethod.getInstance()
            bindSourceNotice(bindingTv.haokeEditionText)

            bindingTv.versionText.text = BuildConfig.VERSION_NAME
            bindingTv.branchText.text = branch
            bindingTv.revisionText.text = revision

            bindingTv.dolphinLogo.setImageDrawable(ContextCompat.getDrawable(requireContext(), R.drawable.ic_dolphin))
        }
    }

    private fun bindSourceNotice(view: TextView) {
        val repo = "https://github.com/zh1414319052-lgtm/dolphin-android-haoke"
        val ref = if (BuildConfig.HAOKE_UPDATE_CHANNEL == "stable")
            BuildConfig.VERSION_NAME else SOURCE_BRANCH
        val notice = SpannableStringBuilder(getText(R.string.about_haoke_edition))
        fun link(label: String, url: String) {
            val start = notice.length
            notice.append(label)
            notice.setSpan(URLSpan(url), start, notice.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        notice.append("\n")
        link(getString(R.string.haoke_edition_source), "$repo/tree/$ref")
        notice.append(" · ")
        link("GPL-2.0-or-later", "$repo/blob/$ref/LICENSES/GPL-2.0-or-later.txt")
        notice.append("\nNoto Sans SC · SIL OFL 1.1")
        view.text = notice
        view.movementMethod = LinkMovementMethod.getInstance()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _bindingMobile = null
        _bindingTv = null
    }

    companion object {
        private const val SOURCE_BRANCH = "haoke-android"
        private const val UPSTREAM_BASE = "Dolphin 2609b · 3a5b3743b18d"
        const val TAG = "AboutDialogFragment"
    }
}
