// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.fragments

import android.graphics.BitmapFactory
import android.os.Bundle
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.dolphinemu.dolphinemu.NativeLibrary
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.activities.EmulationActivity
import org.dolphinemu.dolphinemu.databinding.FragmentSaveloadStateBinding
import org.dolphinemu.dolphinemu.databinding.ItemSavestateCardBinding
import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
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

        val spanCount = if (resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_LANDSCAPE
        ) 3 else 2
        slotAdapter = SlotCardAdapter()
        binding.gridStateSlots.apply {
            layoutManager = GridLayoutManager(requireContext(), spanCount)
            adapter = slotAdapter
        }

        // 读取模式下如果存在退出自动存档，提供一键读取入口
        val act = activity as? EmulationActivity
        val gameId = act?.getCurrentGameIdOrFallback().orEmpty()
        val userDir = DirectoryInitialization.getUserDirectory().orEmpty()
        if (!isSave && HaokeLibraryStore.hasAutoSave(userDir, gameId)) {
            binding.rowLoadAutosave.visibility = View.VISIBLE
            binding.rowLoadAutosave.setOnClickListener {
                val autoFile = HaokeLibraryStore.getAutoSaveFile(userDir, gameId)
                if (autoFile.isFile) {
                    NativeLibrary.LoadStateAs(autoFile.absolutePath)
                    Toast.makeText(
                        requireContext(),
                        R.string.haoke_state_autosave_loaded,
                        Toast.LENGTH_SHORT
                    ).show()
                }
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
        val action =
            (if (saveOrLoad == SaveOrLoad.SAVE) saveActionsMap else loadActionsMap)[slotIndex]

        if (saveOrLoad == SaveOrLoad.SAVE) {
            act.captureSavestateThumbnail(slotIndex) {
                if (_binding != null) {
                    slotAdapter.markSavedNow(slotIndex)
                }
            }
        }
        act.handleMenuAction(action)
        if (saveOrLoad == SaveOrLoad.SAVE) {
            slotAdapter.markSavedNow(slotIndex)
        }
    }

    private inner class SlotCardAdapter : RecyclerView.Adapter<SlotCardAdapter.SlotVH>() {
        private val justSavedSlots = HashSet<Int>()
        private val dateFormat = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())

        fun markSavedNow(slotIndex: Int) {
            justSavedSlots.add(slotIndex)
            notifyItemChanged(slotIndex)
        }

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
            val savedNow = justSavedSlots.contains(position)

            if (savedNow) {
                b.textSlotTime.text = getString(R.string.haoke_state_saved_just_now)
            } else if (creationTime != 0L) {
                val relative = DateUtils.getRelativeTimeSpanString(creationTime)
                val exact = dateFormat.format(Date(creationTime))
                b.textSlotTime.text = "$exact · $relative"
            } else {
                b.textSlotTime.text = getString(R.string.haoke_state_slot_empty_label)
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

            if ((creationTime != 0L || savedNow) && thumbFile != null && thumbFile.isFile && thumbFile.length() > 0L) {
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
                    if (creationTime != 0L || savedNow) {
                        R.string.haoke_state_slot_saved_no_thumb
                    } else {
                        R.string.haoke_state_slot_empty_label
                    }
                )
            }

            b.root.setOnClickListener { onSlotClicked(position) }
        }

        inner class SlotVH(val binding: ItemSavestateCardBinding) :
            RecyclerView.ViewHolder(binding.root)
    }

    companion object {
        private const val KEY_SAVEORLOAD = "saveorload"

        private val saveActionsMap = intArrayOf(
            EmulationActivity.MENU_ACTION_SAVE_SLOT1,
            EmulationActivity.MENU_ACTION_SAVE_SLOT2,
            EmulationActivity.MENU_ACTION_SAVE_SLOT3,
            EmulationActivity.MENU_ACTION_SAVE_SLOT4,
            EmulationActivity.MENU_ACTION_SAVE_SLOT5,
            EmulationActivity.MENU_ACTION_SAVE_SLOT6
        )

        private val loadActionsMap = intArrayOf(
            EmulationActivity.MENU_ACTION_LOAD_SLOT1,
            EmulationActivity.MENU_ACTION_LOAD_SLOT2,
            EmulationActivity.MENU_ACTION_LOAD_SLOT3,
            EmulationActivity.MENU_ACTION_LOAD_SLOT4,
            EmulationActivity.MENU_ACTION_LOAD_SLOT5,
            EmulationActivity.MENU_ACTION_LOAD_SLOT6
        )

        fun newInstance(saveOrLoad: SaveOrLoad): SaveLoadStateFragment {
            val fragment = SaveLoadStateFragment()
            val arguments = Bundle()
            arguments.putSerializable(KEY_SAVEORLOAD, saveOrLoad)
            fragment.arguments = arguments
            return fragment
        }
    }
}
