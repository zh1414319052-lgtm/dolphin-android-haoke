// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.features.cheats.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.databinding.ListItemCheatBinding
import org.dolphinemu.dolphinemu.databinding.ListItemHeaderBinding
import org.dolphinemu.dolphinemu.databinding.ListItemSubmenuBinding
import org.dolphinemu.dolphinemu.features.cheats.model.CheatsViewModel
import org.dolphinemu.dolphinemu.features.cheats.ui.CheatsActivity.Companion.setOnFocusChangeListenerRecursively

class CheatsAdapter(
    private val activity: CheatsActivity,
    private val viewModel: CheatsViewModel
) : RecyclerView.Adapter<CheatItemViewHolder>() {
    private val rowIds = java.util.IdentityHashMap<org.dolphinemu.dolphinemu.features.cheats.model.Cheat, Long>()
    private var nextRowId = 1L

    override fun getItemId(position: Int): Long {
        val row = viewModel.rows[position]
        val item = row.cheat ?: return -2L - row.string
        return rowIds.getOrPut(item) { nextRowId++ }
    }

    init {
        setHasStableIds(true)
        viewModel.cheatAddedEvent.observe(activity) { position: Int? ->
            position?.let { notifyItemInserted(it) }
        }

        viewModel.cheatChangedEvent.observe(activity) { position: Int? ->
            position?.let { notifyItemChanged(it) }
        }

        viewModel.cheatDeletedEvent.observe(activity) { position: Int? ->
            position?.let {
                val live = viewModel.rows.mapNotNull { row -> row.cheat }
                rowIds.keys.removeAll { key -> live.none { item -> item === key } }
                notifyItemRemoved(it)
            }
        }

        viewModel.geckoCheatsDownloadedEvent.observe(activity) { cheatsAdded: Int? ->
            cheatsAdded?.let {
                val positionEnd = itemCount - 2 // Skip "Add Gecko Code" and "Download Gecko Codes"
                val positionStart = positionEnd - it
                notifyItemRangeInserted(positionStart, it)
            }
        }

        viewModel.cheatsBatchUpdatedEvent.observe(activity) { updated: Boolean ->
            if (updated) {
                notifyDataSetChanged()
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CheatItemViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            CheatItem.TYPE_CHEAT -> {
                val listItemCheatBinding = ListItemCheatBinding.inflate(inflater, parent, false)
                addViewListeners(listItemCheatBinding.getRoot())
                CheatViewHolder(listItemCheatBinding)
            }
            CheatItem.TYPE_HEADER -> {
                val listItemHeaderBinding = ListItemHeaderBinding.inflate(inflater, parent, false)
                addViewListeners(listItemHeaderBinding.root)
                HeaderViewHolder(listItemHeaderBinding)
            }
            CheatItem.TYPE_ACTION -> {
                val listItemSubmenuBinding = ListItemSubmenuBinding.inflate(inflater, parent, false)
                addViewListeners(listItemSubmenuBinding.root)
                ActionViewHolder(listItemSubmenuBinding)
            }
            else -> throw UnsupportedOperationException()
        }
    }

    override fun onBindViewHolder(holder: CheatItemViewHolder, position: Int) {
        holder.bind(activity, getItemAt(position), position)
    }

    override fun getItemCount(): Int = viewModel.rows.size

    override fun getItemViewType(position: Int): Int {
        return getItemAt(position).type
    }

    private fun addViewListeners(view: View) {
        setOnFocusChangeListenerRecursively(view) { _: View?, hasFocus: Boolean ->
            activity.onListViewFocusChange(
                hasFocus
            )
        }
    }

    private fun getItemAt(position: Int) = viewModel.rows[position]
}
