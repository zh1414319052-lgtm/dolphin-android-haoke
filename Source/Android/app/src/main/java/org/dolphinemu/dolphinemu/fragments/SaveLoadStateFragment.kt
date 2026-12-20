// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.fragments

import android.graphics.BitmapFactory
import android.os.Bundle
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.dolphinemu.dolphinemu.NativeLibrary
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.activities.EmulationActivity
import org.dolphinemu.dolphinemu.databinding.FragmentSaveloadStateBinding
import org.dolphinemu.dolphinemu.databinding.ItemSavestateCardBinding
import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
import org.dolphinemu.dolphinemu.utils.HaokeDisplay
import org.dolphinemu.dolphinemu.utils.HaokeFonts
import org.dolphinemu.dolphinemu.utils.HaokeLibraryStore
import org.dolphinemu.dolphinemu.utils.HaokeMotion
import org.dolphinemu.dolphinemu.utils.SerializableHelper.serializable
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SaveLoadStateFragment : Fragment() {
    enum class SaveOrLoad { SAVE, LOAD }

    private var saveOrLoad: SaveOrLoad? = null

    private var _binding: FragmentSaveloadStateBinding? = null
    private val binding get() = _binding!!

    private lateinit var slotAdapter: SlotCardAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        saveOrLoad = requireArguments().serializable(KEY_SAVEORLOAD) as SaveOrLoad?
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSaveloadStateBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val isSave = saveOrLoad == SaveOrLoad.SAVE
        binding.textSavestateWallTitle.setText(
            if (isSave) R.string.emulation_savestate else R.string.emulation_loadstate
        )

        val density = resources.displayMetrics.density
        val config = resources.configuration
        val tablet = config.smallestScreenWidthDp >= 600

        slotAdapter = SlotCardAdapter()
        binding.gridStateSlots.apply {
            // Choose the span before RecyclerView measures the rows, including its first layout.
            // A change made after layout leaves the old row count until the next scroll.
            layoutManager = object : GridLayoutManager(requireContext(), 2) {
                override fun onLayoutChildren(recycler: RecyclerView.Recycler, state: RecyclerView.State) {
                    val available = width - paddingLeft - paddingRight
                    if (available > 0) {
                        val columns = HaokeDisplay.slotColumns(available, density, config.fontScale, tablet)
                        if (spanCount != columns) spanCount = columns
                    }
                    super.onLayoutChildren(recycler, state)
                }
            }
            adapter = slotAdapter
        }

        // 读取模式下如果存在退出自动存档，提供一键读取入口
        val act = activity as? EmulationActivity
        val gameId = act?.getCurrentGameIdOrFallback().orEmpty()
        val userDir = DirectoryInitialization.getUserDirectory().orEmpty()
        if (!isSave && HaokeLibraryStore.hasAutoSave(userDir, gameId)) {
            binding.rowLoadAutosave.visibility = View.VISIBLE
            binding.rowLoadAutosave.setOnClickListener {
                act?.requestState(-1, save = false)
            }
            HaokeMotion.attachHardwarePress(binding.rowLoadAutosave, 0.96f)
        } else {
            binding.rowLoadAutosave.visibility = View.GONE
        }

        HaokeFonts.applyTree(binding.root)
        HaokeFonts.apply(binding.textSavestateWallTitle, 700)
        HaokeFonts.apply(binding.textLoadAutosave, 700)
        binding.gridStateSlots.requestFocus()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun onSlotClicked(slotIndex: Int) {
        val act = activity as? EmulationActivity ?: return
        act.requestState(slotIndex, save = saveOrLoad == SaveOrLoad.SAVE) {
            if (_binding != null) slotAdapter.notifyItemChanged(slotIndex)
        }
    }

    private inner class SlotCardAdapter : RecyclerView.Adapter<SlotCardAdapter.SlotVH>() {
        private val dateFormat = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SlotVH {
            val itemBinding = ItemSavestateCardBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
            HaokeFonts.applyTree(itemBinding.root)
            HaokeFonts.apply(itemBinding.textSlotNumber, 700)
            HaokeFonts.apply(itemBinding.textSlotTime, 600)
            HaokeMotion.attachHardwarePress(itemBinding.root, 0.95f)
            return SlotVH(itemBinding)
        }

        override fun getItemCount(): Int = 6

        override fun onBindViewHolder(holder: SlotVH, position: Int) {
            val b = holder.binding
            b.textSlotNumber.text = getString(R.string.haoke_state_slot_number, position + 1)

            val creationTime = NativeLibrary.GetUnixTimeOfStateSlot(position)
            if (creationTime != 0L) {
                val relative = if (System.currentTimeMillis() - creationTime in 0L..59_999L)
                    getString(R.string.haoke_state_saved_just_now)
                else DateUtils.getRelativeTimeSpanString(creationTime)
                val exact = dateFormat.format(Date(creationTime))
                holder.setTime(exact, "$exact · $relative")
            } else {
                holder.setTime(getString(R.string.haoke_state_slot_empty_label))
            }

            // 加载缩略图（若存在）
            val act = activity as? EmulationActivity
            val gameId = act?.getCurrentGameIdOrFallback().orEmpty()
            val userDir = DirectoryInitialization.getUserDirectory().orEmpty()
            val thumbFile: File? = if (userDir.isNotBlank() && gameId.isNotBlank()) {
                HaokeLibraryStore.getSavestateThumbFile(userDir, gameId, position)
            } else {
                null
            }

            if ((creationTime != 0L) && thumbFile != null && thumbFile.isFile && thumbFile.length() > 0L) {
                val bmp = BitmapFactory.decodeFile(thumbFile.absolutePath)
                if (bmp != null) {
                    b.imageSlotThumb.setImageBitmap(bmp)
                    b.imageSlotThumb.visibility = View.VISIBLE
                    b.textSlotEmptyBadge.visibility = View.GONE
                } else {
                    b.imageSlotThumb.setImageDrawable(null)
                    b.imageSlotThumb.visibility = View.GONE
                    b.textSlotEmptyBadge.visibility = View.VISIBLE
                    b.textSlotEmptyBadge.setText(R.string.haoke_state_slot_saved_no_thumb)
                }
            } else {
                b.imageSlotThumb.setImageDrawable(null)
                b.imageSlotThumb.visibility = View.GONE
                b.textSlotEmptyBadge.visibility = View.VISIBLE
                b.textSlotEmptyBadge.setText(
                    if (creationTime != 0L) {
                        R.string.haoke_state_slot_saved_no_thumb
                    } else {
                        R.string.haoke_state_slot_empty_label
                    }
                )
            }

            b.root.setOnClickListener { onSlotClicked(position) }
        }

        inner class SlotVH(val binding: ItemSavestateCardBinding) :
            RecyclerView.ViewHolder(binding.root) {
            private var shortTime = ""
            private var fullTime = ""

            init {
                binding.textSlotTime.addOnLayoutChangeListener { _, l, _, r, _, oldL, _, oldR, _ ->
                    if (r - l != oldR - oldL) updateTime()
                }
            }

            fun setTime(exact: String, full: String = exact) {
                shortTime = exact
                fullTime = full
                binding.textSlotTime.contentDescription = full
                updateTime()
            }

            private fun updateTime() = with(binding.textSlotTime) {
                // Prefer a complete date to truncating a relative time in a narrow split.
                val available = width - compoundPaddingLeft - compoundPaddingRight
                val label = if (paint.measureText(fullTime) <= available) fullTime else shortTime
                if (text.toString() != label) text = label
            }
        }
    }

    companion object {
        private const val KEY_SAVEORLOAD = "saveorload"

        fun newInstance(saveOrLoad: SaveOrLoad): SaveLoadStateFragment {
            val fragment = SaveLoadStateFragment()
            val arguments = Bundle()
            arguments.putSerializable(KEY_SAVEORLOAD, saveOrLoad)
            fragment.arguments = arguments
            return fragment
        }
    }
}
