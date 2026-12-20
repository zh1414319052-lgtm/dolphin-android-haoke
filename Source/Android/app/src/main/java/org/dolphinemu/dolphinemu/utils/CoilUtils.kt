// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import android.net.Uri
import android.view.View
import android.widget.ImageView
import coil.ImageLoader
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.imageLoader
import coil.key.Keyer
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.request.Options
import coil.request.SuccessResult
import org.dolphinemu.dolphinemu.DolphinApplication
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.adapters.GameAdapter.GameViewHolder
import org.dolphinemu.dolphinemu.features.settings.model.BooleanSetting
import org.dolphinemu.dolphinemu.model.GameFile
import java.io.File
import java.io.FileNotFoundException

class GameCoverFetcher(
    private val game: GameFile,
    private val options: Options
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val customCoverUri = CoilUtils.findCustomCover(game)
        val app = DolphinApplication.getAppContext()
        val source: Any = when {
            customCoverUri != null -> customCoverUri
            BooleanSetting.MAIN_USE_GAME_COVERS.boolean &&
                game.getGameTdbId().matches(GAME_ID) ->
                CoverHelper.buildGameTDBUrl(game, CoverHelper.getRegion(game))
            else -> throw FileNotFoundException("No cover for this entry")
        }
        // An error drawable is not a cover. Let each caller render its own title/badge.
        // The nested load must also be cancellable when a holder is rebound or recycled.
        val request = ImageRequest.Builder(app).data(source).size(640, 896).build()
        val image = app.imageLoader.execute(request) as? SuccessResult
            ?: throw FileNotFoundException("Cover unavailable")
        return DrawableResult(
            drawable = image.drawable,
            isSampled = image.isSampled,
            dataSource = image.dataSource
        )
    }

    private companion object {
        val GAME_ID = Regex("[A-Za-z0-9]{4,6}")
    }

    class Factory : Fetcher.Factory<GameFile> {
        override fun create(data: GameFile, options: Options, imageLoader: ImageLoader): Fetcher =
            GameCoverFetcher(data, options)
    }
}

class GameCoverKeyer : Keyer<GameFile> {
    override fun key(data: GameFile, options: Options): String {
        val stamp = CoilUtils.getHaokeCustomCoverStamp(data)
        val online = BooleanSetting.MAIN_USE_GAME_COVERS.boolean
        return "$online|${data.getGameId()}|${data.getPath()}|$stamp"
    }
}

object CoilUtils {
    val imageLoader = ImageLoader.Builder(DolphinApplication.getAppContext())
        .components {
            add(GameCoverKeyer())
            add(GameCoverFetcher.Factory())
        }
        .memoryCache {
            MemoryCache.Builder(DolphinApplication.getAppContext())
                .maxSizePercent(0.20)
                .build()
        }
        .build()

    fun getHaokeCustomCoverStamp(gameFile: GameFile): Long {
        if (!DirectoryInitialization.areDolphinDirectoriesReady()) return 0L
        val userDir = DirectoryInitialization.getUserDirectory() ?: return 0L
        val file = HaokeLibraryStore.getCustomCoverFile(userDir, gameFile.getGameId(), gameFile.getPath())
        return if (file.isFile) file.lastModified() else 0L
    }

    fun invalidateCoverCache() {
        imageLoader.memoryCache?.clear()
        DolphinApplication.getAppContext().imageLoader.memoryCache?.clear()
    }

    fun loadGameCover(
        gameViewHolder: GameViewHolder?,
        imageView: ImageView,
        gameFile: GameFile
    ) {
        imageView.scaleType = ImageView.ScaleType.FIT_CENTER
        val imageRequest = ImageRequest.Builder(imageView.context)
            .data(gameFile)
            .error(R.drawable.no_banner)
            .target(imageView)
            .listener(
                onSuccess = { _, _ -> disableInnerTitle(gameViewHolder) },
                onError = { _, _ -> enableInnerTitle(gameViewHolder) }
            )
            .build()
        imageLoader.enqueue(imageRequest)
    }

    private fun enableInnerTitle(gameViewHolder: GameViewHolder?) {
        if (gameViewHolder != null && !BooleanSetting.MAIN_SHOW_GAME_TITLES.boolean) {
            gameViewHolder.binding.textGameTitleInner.visibility = View.VISIBLE
        }
    }

    private fun disableInnerTitle(gameViewHolder: GameViewHolder?) {
        if (gameViewHolder != null && !BooleanSetting.MAIN_SHOW_GAME_TITLES.boolean) {
            gameViewHolder.binding.textGameTitleInner.visibility = View.GONE
        }
    }

    fun findCustomCover(gameFile: GameFile): Uri? {
        if (DirectoryInitialization.areDolphinDirectoriesReady()) {
            val userDir = DirectoryInitialization.getUserDirectory()
            if (!userDir.isNullOrBlank()) {
                val haokeCover = HaokeLibraryStore.getCustomCoverFile(
                    userDir,
                    gameFile.getGameId(),
                    gameFile.getPath()
                )
                if (haokeCover.isFile && haokeCover.length() > 0L) {
                    return Uri.fromFile(haokeCover)
                }
            }
        }

        val customCoverPath = gameFile.customCoverPath
        var customCoverUri: Uri? = null
        var customCoverExists = false
        if (ContentHandler.isContentUri(customCoverPath)) {
            try {
                customCoverUri = ContentHandler.unmangle(customCoverPath)
                customCoverExists = true
            } catch (ignored: FileNotFoundException) {
            } catch (ignored: SecurityException) {
                // Let customCoverExists remain false
            }
        } else {
            customCoverUri = Uri.parse(customCoverPath)
            customCoverExists = File(customCoverPath).exists()
        }

        return if (customCoverExists) {
            customCoverUri
        } else {
            null
        }
    }
}
