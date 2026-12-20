// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.features.cheats.ui

import android.view.View
import android.widget.CompoundButton
import androidx.lifecycle.ViewModelProvider
import org.dolphinemu.dolphinemu.databinding.ListItemCheatBinding
import org.dolphinemu.dolphinemu.features.cheats.model.Cheat
import org.dolphinemu.dolphinemu.features.cheats.model.CheatsViewModel

class CheatViewHolder(private val binding: ListItemCheatBinding) :
    CheatItemViewHolder(binding.getRoot()),
    View.OnClickListener,
    CompoundButton.OnCheckedChangeListener {
    private lateinit var viewModel: CheatsViewModel
    private lateinit var host: CheatsActivity
    private lateinit var cheat: Cheat

    override fun bind(activity: CheatsActivity, item: CheatItem, position: Int) {
        host = activity
        binding.cheatSwitch.setOnCheckedChangeListener(null)
        viewModel = ViewModelProvider(activity)[CheatsViewModel::class.java]
        cheat = item.cheat!!
        binding.textName.text = cheat.getName()
        binding.cheatSwitch.isChecked = cheat.getEnabled()
        binding.root.setOnClickListener(this)
        binding.cheatSwitch.setOnCheckedChangeListener(this)
    }

    override fun onClick(root: View) {
        if (viewModel.rows.getOrNull(bindingAdapterPosition)?.cheat !== cheat) return
        if (!host.canChangeCheat()) return
        viewModel.setSelectedCheat(cheat)
        viewModel.openDetailsView()
    }

    override fun onCheckedChanged(buttonView: CompoundButton, isChecked: Boolean) {
        if (viewModel.rows.getOrNull(bindingAdapterPosition)?.cheat === cheat) cheat.setEnabled(isChecked)
    }
}
