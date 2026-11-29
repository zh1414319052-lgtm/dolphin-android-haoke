// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HaokeLibraryStoreTest {

    private data class FakeGame(val id: String, val title: String, val company: String)

    @Test
    fun filterAndSortSupportsAllFavoritesRecentAndSearch() {
        val games = listOf(
            FakeGame("SOUJ01", "塞尔达传说：天空之剑", "Nintendo"),
            FakeGame("RMGE01", "超级马里奥银河", "Nintendo"),
            FakeGame("GALE01", "任天堂明星大乱斗 DX", "HAL Laboratory")
        )
        val favorites = setOf("RMGE01")
        val recents = mapOf("GALE01" to 2000L, "SOUJ01" to 5000L)

        val favOnly = HaokeLibraryStore.filterAndSortItems(
            items = games,
            query = "",
            filter = HaokeLibraryStore.LibraryFilter.FAVORITES,
            keyExtractor = { it.id },
            searchableTextExtractor = { "${it.title} ${it.id} ${it.company}" },
            favoriteKeys = favorites,
            recentTimestamps = recents
        )
        assertEquals(listOf("RMGE01"), favOnly.map { it.id })

        val recentSorted = HaokeLibraryStore.filterAndSortItems(
            items = games,
            query = "",
            filter = HaokeLibraryStore.LibraryFilter.RECENT,
            keyExtractor = { it.id },
            searchableTextExtractor = { "${it.title} ${it.id} ${it.company}" },
            favoriteKeys = favorites,
            recentTimestamps = recents
        )
        assertEquals(listOf("SOUJ01", "GALE01"), recentSorted.map { it.id })

        val searchById = HaokeLibraryStore.filterAndSortItems(
            items = games,
            query = "souj",
            filter = HaokeLibraryStore.LibraryFilter.ALL,
            keyExtractor = { it.id },
            searchableTextExtractor = { "${it.title} ${it.id} ${it.company}" },
            favoriteKeys = favorites,
            recentTimestamps = recents
        )
        assertEquals(listOf("SOUJ01"), searchById.map { it.id })
    }

    @Test
    fun sanitizesFileTokensSafely() {
        assertEquals("SOUJ01", HaokeLibraryStore.sanitizeFileToken("SOUJ01"))
        val safe = HaokeLibraryStore.sanitizeFileToken("../bad/game:name?test")
        assertTrue(!safe.contains("/") && !safe.contains("\\") && !safe.contains(":"))
    }
}
