// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.adapters

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import coil.request.Disposable
import coil.request.ImageRequest
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.databinding.ItemShelfGameBinding
import org.dolphinemu.dolphinemu.model.GameFile
import org.dolphinemu.dolphinemu.services.GameFileCacheManager
import org.dolphinemu.dolphinemu.ui.platform.Platform
import org.dolphinemu.dolphinemu.utils.CoilUtils
import org.dolphinemu.dolphinemu.utils.HaokeFonts
import org.dolphinemu.dolphinemu.utils.HaokeMotion

/**
 * 方案 C 经典主机收藏台横向实体光盘盒适配器。
 * 居中聚焦主盒、两侧自然露出邻盒，封面离线缺失时自动回退为精致 2.5D 靛紫标题盒面。
 */
class ShelfGameAdapter(
    private val onGameClick: (position: Int, gameFile: GameFile) -> Unit,
    private val onGameLongClick: (gameFile: GameFile) -> Unit,
) : RecyclerView.Adapter<ShelfGameAdapter.ShelfViewHolder>() {

    private var games: List<GameFile> = emptyList()

    @SuppressLint("NotifyDataSetChanged")
    fun swapDataSet(newGames: List<GameFile>) {
        games = newGames
        notifyDataSetChanged()
    }

    fun getItem(position: Int): GameFile? = games.getOrNull(position)

    override fun getItemCount(): Int = games.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ShelfViewHolder {
        val binding = ItemShelfGameBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        HaokeFonts.apply(binding.shelfCaseSpineLabel, 700)
        HaokeFonts.apply(binding.textShelfFallbackTitle, 700)
        HaokeFonts.apply(binding.textShelfFallbackId, 500)
        HaokeMotion.attachHardwarePress(binding.shelfCaseFrame, 0.97f)
        return ShelfViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ShelfViewHolder, position: Int) {
        val game = games[position]
        val context = holder.itemView.context
        val title = game.getTitle(GameFileCacheManager.getTitleDatabase())

        // 按真实平台定制顶部光盘盒脊样式
        when (Platform.fromInt(game.getPlatform())) {
            Platform.GAMECUBE, Platform.TRIFORCE -> {
                holder.binding.shelfCaseSpineLabel.text = "GameCube"
                holder.binding.shelfCaseSpineBar.setBackgroundColor(
                    ContextCompat.getColor(context, R.color.haoke_console_gc_indigo)
                )
            }
            Platform.WII -> {
                holder.binding.shelfCaseSpineLabel.text = "Wii"
                holder.binding.shelfCaseSpineBar.setBackgroundColor(
                    ContextCompat.getColor(context, R.color.haoke_console_wii_cyan)
                )
            }
            else -> {
                holder.binding.shelfCaseSpineLabel.text = "WiiWare"
                holder.binding.shelfCaseSpineBar.setBackgroundColor(
                    ContextCompat.getColor(context, R.color.haoke_console_wii_cyan)
                )
            }
        }

        holder.binding.textShelfFallbackTitle.text = title
        val id = game.getGameId()
        holder.binding.textShelfFallbackId.text = id
        holder.binding.textShelfFallbackId.visibility =
            if (id.isBlank() || id.startsWith("ID-")) View.GONE else View.VISIBLE
        holder.binding.shelfCoverFallback.visibility = View.VISIBLE
        holder.binding.imageShelfCover.setImageDrawable(null)

        holder.cover?.dispose()
        val request = ImageRequest.Builder(context)
            .data(game)
            .target(
                onSuccess = { drawable ->
                    holder.binding.imageShelfCover.setImageDrawable(drawable)
                    holder.binding.shelfCoverFallback.visibility = View.GONE
                },
                onError = {
                    holder.binding.imageShelfCover.setImageDrawable(null)
                    holder.binding.shelfCoverFallback.visibility = View.VISIBLE
                }
            )
            .build()
        holder.cover = CoilUtils.imageLoader.enqueue(request)

        holder.binding.shelfCaseFrame.setOnClickListener {
            val adapterPos = holder.bindingAdapterPosition
            if (adapterPos != RecyclerView.NO_POSITION) {
                onGameClick(adapterPos, game)
            }
        }
        holder.binding.shelfCaseFrame.setOnLongClickListener {
            onGameLongClick(game)
            true
        }
    }

    override fun onViewRecycled(holder: ShelfViewHolder) {
        holder.cover?.dispose()
        holder.cover = null
        super.onViewRecycled(holder)
    }

    class ShelfViewHolder(val binding: ItemShelfGameBinding) :
        RecyclerView.ViewHolder(binding.root) {
        var cover: Disposable? = null
    }
}
