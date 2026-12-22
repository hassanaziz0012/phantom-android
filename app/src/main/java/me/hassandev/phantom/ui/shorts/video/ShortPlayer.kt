@file:OptIn(UnstableApi::class)

package me.hassandev.phantom.ui.shorts.video

import androidx.annotation.OptIn
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlayer
import java.io.IOException

/** Why a Short can't be watched. */
enum class VideoProblem { NotUploaded, Gone, NoAccess, SignIn, Offline, Busy, CantPlay, Damaged, Other }

fun videoProblem(error: Throwable): VideoProblem {
    val causes = error.causes().toList()
    causes.filterIsInstance<DriveException>().firstOrNull()?.let {
        return when (it.kind) {
            DriveException.Kind.SignIn -> VideoProblem.SignIn
            DriveException.Kind.NotFound -> VideoProblem.Gone
            DriveException.Kind.NoAccess -> VideoProblem.NoAccess
            DriveException.Kind.Busy -> VideoProblem.Busy
            DriveException.Kind.BadRange -> VideoProblem.Damaged
            DriveException.Kind.Other -> VideoProblem.Other
        }
    }
    val code = causes.filterIsInstance<PlaybackException>().firstOrNull()?.errorCode ?: 0
    return when {
        code / 1000 == 4 || code / 1000 == 5 -> VideoProblem.CantPlay
        code / 1000 == 3 -> VideoProblem.Damaged
        causes.any { it is IOException } -> VideoProblem.Offline
        else -> VideoProblem.Other
    }
}

/**
 * One Short at a time. Holds a real player only between [start] and [stop], so the decoder is free
 * while the app is in the background; the position survives. Main thread only.
 */
@Stable
class ShortPlayer(private val videos: ShortVideos) {
    var player by mutableStateOf<ExoPlayer?>(null)
        private set
    var problem by mutableStateOf<VideoProblem?>(null)
        private set
    var loading by mutableStateOf(true)
        private set
    /** True while it plays or is about to. */
    var playing by mutableStateOf(false)
        private set
    /** Goes up when the user asks to try again. */
    var attempt by mutableIntStateOf(0)
        private set

    private var current: Long? = null
    private var resumeAt = 0L
    private var wantsPlay = true
    private var next: String? = null

    val position: Long get() = player?.takeIf { it.mediaItemCount > 0 }?.currentPosition ?: resumeAt
    val duration: Long get() = player?.duration?.takeIf { it > 0 } ?: 0

    fun start() {
        if (player != null) return
        player = videos.newPlayer().also { it.addListener(Listener(it)) }
    }

    fun stop() {
        val p = player ?: return
        if (p.mediaItemCount > 0) resumeAt = p.currentPosition
        player = null
        playing = false
        p.release()
        videos.cancelPreload()
    }

    /** Shows [clipId]'s video, from the start and playing if it's another one than before. [next] is fetched once this one is in. */
    suspend fun load(clipId: Long, fileId: String?, next: String?) {
        val p = player ?: return
        if (current != clipId) {
            current = clipId
            resumeAt = 0
            wantsPlay = true
        }
        this.next = next
        videos.cancelPreload()
        p.stop()
        p.clearMediaItems()
        playing = false
        problem = if (fileId == null) VideoProblem.NotUploaded else null
        loading = fileId != null
        if (fileId == null) return
        val item = try {
            videos.resolve(fileId)
        } catch (e: IOException) {
            fail(e)
            return
        }
        if (player !== p) return
        p.setMediaItem(item, resumeAt)
        p.playWhenReady = wantsPlay
        p.prepare()
    }

    private fun fail(e: Throwable) {
        problem = videoProblem(e)
        loading = false
    }

    fun retry() {
        wantsPlay = true
        attempt++
    }

    fun pause() {
        wantsPlay = false
        player?.pause()
    }

    fun play() {
        wantsPlay = true
        player?.let(Util::handlePlayButtonAction)
    }

    fun toggle() = if (playing) pause() else play()

    fun seekTo(ms: Long) { player?.seekTo(ms) }

    private inner class Listener(private val p: ExoPlayer) : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (this@ShortPlayer.player !== p || p.mediaItemCount == 0) return
            playing = !Util.shouldShowPlayButton(p)
            if (p.playbackState != Player.STATE_IDLE) loading = p.playbackState == Player.STATE_BUFFERING
        }

        override fun onPlayerError(error: PlaybackException) {
            // Try again from here, not from the start.
            resumeAt = p.currentPosition
            fail(error)
        }

        override fun onIsLoadingChanged(isLoading: Boolean) {
            if (isLoading || p.playbackState != Player.STATE_READY) return
            next?.let(videos::preload)
            next = null
        }
    }
}
