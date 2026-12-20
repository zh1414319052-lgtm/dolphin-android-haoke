// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.adapters

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.View
import android.view.View.OnLongClickListener
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.RecyclerView
import coil.request.Disposable
import coil.request.ImageRequest
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.activities.EmulationActivity
import org.dolphinemu.dolphinemu.adapters.GameAdapter.GameViewHolder
import org.dolphinemu.dolphinemu.databinding.CardGameBinding
import org.dolphinemu.dolphinemu.dialogs.GamePropertiesDialog
import org.dolphinemu.dolphinemu.features.settings.model.BooleanSetting
import org.dolphinemu.dolphinemu.model.GameFile
import org.dolphinemu.dolphinemu.services.GameFileCacheManager
import org.dolphinemu.dolphinemu.ui.platform.Platform
import org.dolphinemu.dolphinemu.utils.CoilUtils
import org.dolphinemu.dolphinemu.utils.HaokeFonts
import org.dolphinemu.dolphinemu.utils.HaokeLibraryStore
import org.dolphinemu.dolphinemu.utils.HaokeMotion
import java.util.ArrayList

class GameAdapter : RecyclerView.Adapter<GameViewHolder>(),
    View.OnClickListener, OnLongClickListener {
    private var mGameFiles: List<GameFile> = ArrayList()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): GameViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val binding = CardGameBinding.inflate(inflater, parent, false)
        HaokeFonts.apply(binding.textCardPlatformSpine, 700)
        HaokeFonts.apply(binding.textGameTitle, 600)
        HaokeFonts.apply(binding.textGameTitleInner, 700)
        HaokeFonts.apply(binding.textGameCaption, 500)
        HaokeMotion.attachHardwarePress(binding.root, 0.96f)
        binding.root.apply {
            setOnClickListener(this@GameAdapter)
            setOnLongClickListener(this@GameAdapter)
        }
        return GameViewHolder(binding)
    }

    override fun onBindViewHolder(holder: GameViewHolder, position: Int) {
        val context = holder.itemView.context
        val gameFile = mGameFiles[position]
        val title = gameFile.getTitle(GameFileCacheManager.getTitleDatabase())

        holder.binding.textCardPlatformSpine.text = when (Platform.fromInt(gameFile.getPlatform())) {
            Platform.GAMECUBE, Platform.TRIFORCE -> "GC"
            Platform.WII -> "Wii"
            else -> "WiiWare"
        }

        val showTitles = BooleanSetting.MAIN_SHOW_GAME_TITLES.boolean
        holder.binding.textGameTitle.text = title
        holder.binding.textGameTitleInner.text = title
        holder.binding.textGameTitle.visibility = if (showTitles) View.VISIBLE else View.GONE
        holder.binding.textGameCaption.visibility = if (showTitles) View.VISIBLE else View.GONE
        holder.binding.textGameTitleInner.visibility = View.VISIBLE
        holder.binding.imageGameScreen.setImageDrawable(null)

        holder.cover?.dispose()
        val request = ImageRequest.Builder(context)
            .data(gameFile)
            .target(
                onSuccess = { drawable ->
                    holder.binding.imageGameScreen.setImageDrawable(drawable)
                    holder.binding.textGameTitleInner.visibility = View.GONE
                },
                onError = {
                    holder.binding.imageGameScreen.setImageDrawable(null)
                    holder.binding.textGameTitleInner.visibility = View.VISIBLE
                }
            )
            .build()
        holder.cover = CoilUtils.imageLoader.enqueue(request)

        val animateIn = AnimationUtils.loadAnimation(context, R.anim.anim_card_game_in)
        animateIn.fillAfter = true
        val animateOut = AnimationUtils.loadAnimation(context, R.anim.anim_card_game_out)
        animateOut.fillAfter = true

        holder.binding.textGameCaption.text = if (GameFileCacheManager.findSecondDisc(gameFile) != null) {
            context.getString(R.string.disc_number, gameFile.getDiscNumber() + 1)
        } else {
            gameFile.getFileFormatName().ifBlank { gameFile.getCompany() }
        }
        holder.binding.badgeGameFavorite.visibility =
            if (HaokeLibraryStore.isFavorite(context, gameFile.getGameId(), gameFile.getPath())) {
                View.VISIBLE
            } else {
                View.GONE
            }
        holder.gameFile = gameFile
        holder.binding.root.onFocusChangeListener =
            View.OnFocusChangeListener { _: View?, hasFocus: Boolean ->
                holder.binding.cardGameArt.startAnimation(if (hasFocus) animateIn else animateOut)
            }
    }

    override fun onViewRecycled(holder: GameViewHolder) {
        holder.cover?.dispose()
        holder.cover = null
        super.onViewRecycled(holder)
    }

    class GameViewHolder(var binding: CardGameBinding) : RecyclerView.ViewHolder(binding.root) {
        var cover: Disposable? = null
        var gameFile: GameFile? = null

        init {
            binding.root.tag = this
        }
    }

    override fun getItemCount(): Int = mGameFiles.size

    override fun setHasStableIds(hasStableIds: Boolean) {
        super.setHasStableIds(false)
    }

    @SuppressLint("NotifyDataSetChanged")
    fun swapDataSet(gameFiles: List<GameFile>) {
        mGameFiles = gameFiles
        notifyDataSetChanged()
    }

    fun refetchMetadata() {
        notifyItemRangeChanged(0, itemCount)
    }

    override fun onClick(view: View) {
        val holder = view.tag as GameViewHolder
        val game = holder.gameFile ?: return
        HaokeLibraryStore.recordLastPlayed(view.context, game.getGameId(), game.getPath())
        val paths = GameFileCacheManager.findSecondDiscAndGetPaths(game)
        EmulationActivity.launch(view.context as FragmentActivity, paths, false)
    }

    override fun onLongClick(view: View): Boolean {
        val holder = view.tag as GameViewHolder
        val fragment = GamePropertiesDialog.newInstance(holder.gameFile)
        (view.context as FragmentActivity).supportFragmentManager.beginTransaction()
            .add(fragment, GamePropertiesDialog.TAG).commit()
        return true
    }
}
