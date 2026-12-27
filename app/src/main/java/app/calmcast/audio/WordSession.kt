@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package app.calmcast.audio

import android.os.Looper
import androidx.media3.common.*
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.StateFlow

/** Expose the actual adjacent items to session clients. Live speech has no seekable clock. */
internal class WordSession(
    private val speech: StateFlow<Narration>,
    private val reader: CollocationPlaybackController,
) : SimpleBasePlayer(Looper.getMainLooper()) {
    fun refresh() = invalidateState()

    override fun getState(): State {
        val n = speech.value
        val first = (n.index - 1).coerceAtLeast(0)
        val playlist =
            n.list.subList(first, (first + 3).coerceAtMost(n.list.size)).mapIndexed { offset, word ->
                val progress = "${first + offset + 1} of ${n.list.size}"
                val stage = if (n.training == PracticeMode.Guided || n.training == PracticeMode.Continuous)
                    "Round ${n.round + 1}" else word.category
                val meta =
                    MediaMetadata.Builder()
                        .setTitle(word.phrase)
                        .setArtist("$progress · $stage")
                        .setIsPlayable(true)
                        .setIsBrowsable(false)
                        .build()
                MediaItemData.Builder(word.id)
                    .setMediaItem(
                        MediaItem.Builder().setMediaId(word.id).setMediaMetadata(meta).build()
                    )
                    .setMediaMetadata(meta)
                    .setIsSeekable(false)
                    .build()
            }
        val commands =
            Player.Commands.Builder()
                .addAll(
                    Player.COMMAND_PLAY_PAUSE,
                    Player.COMMAND_STOP,
                    Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                    Player.COMMAND_GET_METADATA,
                    Player.COMMAND_GET_TIMELINE,
                )
        if (n.index > 0)
            commands.addAll(
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            )
        if (n.index < n.list.lastIndex)
            commands.addAll(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        return State.Builder()
            .setAvailableCommands(commands.build())
            .setPlaylist(playlist)
            .setCurrentMediaItemIndex(if (playlist.isEmpty()) C.INDEX_UNSET else n.index - first)
            .setContentPositionMs(0L)
            .setPlaybackState(
                when {
                    playlist.isEmpty() -> Player.STATE_IDLE
                    n.phase == Phase.Preparing -> Player.STATE_BUFFERING
                    else -> Player.STATE_READY
                }
            )
            .setPlayWhenReady(n.active, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady != speech.value.active) reader.toggle()
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(
        mediaItemIndex: Int,
        positionMs: Long,
        seekCommand: Int,
    ): ListenableFuture<*> {
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> reader.skip(1)
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> reader.skip(-1)
            else ->
                return Futures.immediateFailedFuture<Void>(
                    UnsupportedOperationException("Live narration supports previous and next only")
                )
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        reader.pause()
        return Futures.immediateVoidFuture()
    }
}
