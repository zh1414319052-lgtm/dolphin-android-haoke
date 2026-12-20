// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.features.cheats.model

import org.dolphinemu.dolphinemu.features.cheats.ui.CheatItem
import org.dolphinemu.dolphinemu.R
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import org.dolphinemu.dolphinemu.features.cheats.model.ARCheat.Companion.loadCodes
import org.dolphinemu.dolphinemu.features.cheats.model.ARCheat.Companion.saveCodes
import kotlin.collections.ArrayList

class CheatsViewModel : ViewModel() {
    private var loaded = false

    // Both the adapter and its notifications use one ordering. Never cache
    // adapter offsets across inserts or rely on Gecko's content-based equals().
    var rows: List<CheatItem> = emptyList()
        private set

    private fun rebuildRows() {
        rows = buildList {
            add(CheatItem(CheatItem.TYPE_HEADER, R.string.cheats_header_graphics_mod))
            graphicsMods.forEach { add(CheatItem(it)) }
            add(CheatItem(CheatItem.TYPE_HEADER, R.string.cheats_header_patch))
            patchCheats.forEach { add(CheatItem(it)) }
            add(CheatItem(CheatItem.TYPE_ACTION, R.string.cheats_add_patch))
            add(CheatItem(CheatItem.TYPE_HEADER, R.string.cheats_header_ar))
            aRCheats.forEach { add(CheatItem(it)) }
            add(CheatItem(CheatItem.TYPE_ACTION, R.string.cheats_add_ar))
            add(CheatItem(CheatItem.TYPE_HEADER, R.string.cheats_header_gecko))
            geckoCheats.forEach { add(CheatItem(it)) }
            add(CheatItem(CheatItem.TYPE_ACTION, R.string.cheats_add_gecko))
            add(CheatItem(CheatItem.TYPE_ACTION, R.string.cheats_download_gecko))
        }
    }

    private fun selectedPosition(): Int {
        val selected = selectedCheat.value ?: return -1
        return rows.indexOfFirst { it.cheat === selected }
    }

    // Dolphin persists enabled entries by name within a code family.
    fun isDuplicateName(item: Cheat, name: String, code: String): Boolean {
        val finalName = (if (code.startsWith('$')) code.substringBefore('\n').drop(1) else name).trim()
        return rows.any {
            val other = it.cheat
            other != null && other !== item && other.javaClass == item.javaClass &&
                other.getName().trim() == finalName
        }
    }

    private val _selectedCheat = MutableLiveData<Cheat?>(null)
    val selectedCheat: LiveData<Cheat?> get() = _selectedCheat
    private val _isAdding = MutableLiveData(false)
    val isAdding: LiveData<Boolean> get() = _isAdding
    private val _isEditing = MutableLiveData(false)
    val isEditing: LiveData<Boolean> get() = _isEditing

    private val _cheatAddedEvent = MutableLiveData<Int?>(null)
    val cheatAddedEvent: LiveData<Int?> get() = _cheatAddedEvent
    private val _cheatChangedEvent = MutableLiveData<Int?>(null)
    val cheatChangedEvent: LiveData<Int?> get() = _cheatChangedEvent
    private val _cheatDeletedEvent = MutableLiveData<Int?>(null)
    val cheatDeletedEvent: LiveData<Int?> get() = _cheatDeletedEvent
    private val _geckoCheatsDownloadedEvent = MutableLiveData<Int?>(null)
    val geckoCheatsDownloadedEvent: LiveData<Int?> get() = _geckoCheatsDownloadedEvent
    private val _cheatsBatchUpdatedEvent = MutableLiveData<Boolean>(false)
    val cheatsBatchUpdatedEvent: LiveData<Boolean> get() = _cheatsBatchUpdatedEvent
    private val _openDetailsViewEvent = MutableLiveData(false)
    val openDetailsViewEvent: LiveData<Boolean> get() = _openDetailsViewEvent

    private var graphicsModGroup: GraphicsModGroup? = null
    var graphicsMods: ArrayList<GraphicsMod> = ArrayList()
    var patchCheats: ArrayList<PatchCheat> = ArrayList()
    var aRCheats: ArrayList<ARCheat> = ArrayList()
    var geckoCheats: ArrayList<GeckoCheat> = ArrayList()

    private var graphicsModsNeedSaving = false
    private var patchCheatsNeedSaving = false
    private var aRCheatsNeedSaving = false
    private var geckoCheatsNeedSaving = false

    fun load(gameID: String, revision: Int) {
        if (loaded) return

        graphicsModGroup = GraphicsModGroup.load(gameID)
        graphicsMods.addAll(graphicsModGroup!!.mods)
        patchCheats.addAll(PatchCheat.loadCodes(gameID, revision))
        aRCheats.addAll(loadCodes(gameID, revision))
        geckoCheats.addAll(GeckoCheat.loadCodes(gameID, revision))

        for (mod in graphicsMods) {
            mod.setChangedCallback { graphicsModsNeedSaving = true }
        }
        for (cheat in patchCheats) {
            cheat.setChangedCallback { patchCheatsNeedSaving = true }
        }
        for (cheat in aRCheats) {
            cheat.setChangedCallback { aRCheatsNeedSaving = true }
        }
        for (cheat in geckoCheats) {
            cheat.setChangedCallback { geckoCheatsNeedSaving = true }
        }

        rebuildRows()
        loaded = true
    }

    fun saveIfNeeded(gameID: String, revision: Int) {
        if (graphicsModsNeedSaving) {
            graphicsModGroup!!.save()
            graphicsModsNeedSaving = false
        }

        if (patchCheatsNeedSaving) {
            PatchCheat.saveCodes(gameID, revision, patchCheats.toTypedArray())
            patchCheatsNeedSaving = false
        }

        if (aRCheatsNeedSaving) {
            saveCodes(gameID, revision, aRCheats.toTypedArray())
            aRCheatsNeedSaving = false
        }

        if (geckoCheatsNeedSaving) {
            GeckoCheat.saveCodes(gameID, revision, geckoCheats.toTypedArray())
            geckoCheatsNeedSaving = false
        }
    }

    fun setSelectedCheat(cheat: Cheat?) {
        if (isEditing.value!!) setIsEditing(false)

        _selectedCheat.value = cheat
    }

    fun startAddingCheat(cheat: Cheat) {
        _selectedCheat.value = cheat

        _isAdding.value = true
        _isEditing.value = true
    }

    fun finishAddingCheat() {
        check(isAdding.value!!)

        _isAdding.value = false
        _isEditing.value = false

        when (val cheat = selectedCheat.value) {
            is PatchCheat -> {
                patchCheats.add(cheat)
                cheat.setChangedCallback(Runnable { patchCheatsNeedSaving = true })
                patchCheatsNeedSaving = true
            }
            is ARCheat -> {
                aRCheats.add(cheat)
                cheat.setChangedCallback(Runnable { aRCheatsNeedSaving = true })
                aRCheatsNeedSaving = true
            }
            is GeckoCheat -> {
                geckoCheats.add(cheat)
                cheat.setChangedCallback(Runnable { geckoCheatsNeedSaving = true })
                geckoCheatsNeedSaving = true
            }
            else -> throw UnsupportedOperationException()
        }

        notifyCheatAdded()
    }

    fun setIsEditing(isEditing: Boolean) {
        _isEditing.value = isEditing
        if (isAdding.value!! && !isEditing) {
            _isAdding.value = false
            setSelectedCheat(null)
        }
    }

    private fun notifyCheatAdded() {
        rebuildRows()
        _cheatAddedEvent.value = selectedPosition().takeIf { it >= 0 }
        _cheatAddedEvent.value = null
    }

    /**
     * Notifies that an edit has been made to the contents of the currently selected cheat.
     */
    fun notifySelectedCheatChanged() {
        selectedPosition().takeIf { it >= 0 }?.let(::notifyCheatChanged)
    }

    /**
     * Notifies that an edit has been made to the contents of the cheat at the given position.
     */
    private fun notifyCheatChanged(position: Int) {
        _cheatChangedEvent.value = position
        _cheatChangedEvent.value = null
    }

    fun deleteSelectedCheat() {
        val cheat = selectedCheat.value ?: return
        val position = selectedPosition()
        if (position < 0 || !cheat.getUserDefined()) return
        when (cheat) {
            is PatchCheat -> patchCheatsNeedSaving = patchCheats.removeAll { it === cheat } || patchCheatsNeedSaving
            is ARCheat -> aRCheatsNeedSaving = aRCheats.removeAll { it === cheat } || aRCheatsNeedSaving
            is GeckoCheat -> geckoCheatsNeedSaving = geckoCheats.removeAll { it === cheat } || geckoCheatsNeedSaving
            else -> return
        }
        rebuildRows()
        setSelectedCheat(null)
        notifyCheatDeleted(position)
    }

    /**
     * Notifies that the cheat at the given position has been deleted.
     */
    private fun notifyCheatDeleted(position: Int) {
        _cheatDeletedEvent.value = position
        _cheatDeletedEvent.value = null
    }

    fun addDownloadedGeckoCodes(cheats: Array<GeckoCheat>): Int {
        val names = geckoCheats.map { it.getName().trim() }.toMutableSet()
        var cheatsAdded = 0

        for (cheat in cheats) {
            if (!geckoCheats.contains(cheat) && names.add(cheat.getName().trim())) {
                cheat.setChangedCallback { geckoCheatsNeedSaving = true }
                geckoCheats.add(cheat)
                cheatsAdded++
            }
        }

        if (cheatsAdded != 0) {
            rebuildRows()
            geckoCheatsNeedSaving = true
            _geckoCheatsDownloadedEvent.value = cheatsAdded
            _geckoCheatsDownloadedEvent.value = null
        }

        return cheatsAdded
    }

    fun addImportedCheats(newArCheats: List<ARCheat>, newGeckoCheats: List<GeckoCheat>): Int {
        var added = 0
        fun <T : Cheat> merge(target: MutableList<T>, incoming: List<T>, dirty: () -> Unit) {
            val names = target.map { it.getName().trim() }.toMutableSet()
            val seen = target.map { it.getName().trim() to it.getCode().trim() }.toMutableSet()
            for (item in incoming) {
                val base = item.getName().trim()
                val code = item.getCode().trim()
                var name = base
                var suffix = 2
                while (name in names && (name to code) !in seen) name = "$base (${suffix++})"
                if ((name to code) in seen) continue
                if (name != base) {
                    val enabled = item.getEnabled()
                    if (item.setCheat(name, item.getCreator(), item.getNotes(), item.getCode())
                        != Cheat.TRY_SET_SUCCESS) continue
                    item.setEnabled(enabled)
                }
                names.add(name)
                seen.add(name to code)
                item.setChangedCallback { dirty() }
                target.add(item)
                dirty()
                added++
            }
        }
        merge(aRCheats, newArCheats) { aRCheatsNeedSaving = true }
        merge(geckoCheats, newGeckoCheats) { geckoCheatsNeedSaving = true }

        if (added > 0) {
            rebuildRows()
            _cheatsBatchUpdatedEvent.value = true
            _cheatsBatchUpdatedEvent.value = false
        }
        return added
    }

    fun openDetailsView() {
        _openDetailsViewEvent.value = true
        _openDetailsViewEvent.value = false
    }
}
