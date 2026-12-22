@file:OptIn(UnstableApi::class)

package me.hassandev.phantom.ui.shorts.video

import android.content.Context
import android.net.ConnectivityManager
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.hassandev.phantom.data.sheet.TokenSource

private const val CACHE_BYTES = 200L * 1024 * 1024
private const val SAMPLE_VIDEO = "asset:///sample_short.mp4"

/**
 * The rendered Shorts in Drive, with the last few kept on the phone so replaying, seeking and the
 * next one in line don't wait for the network. One per process: the cache folder allows no second user.
 */
class ShortVideos(
    private val app: Context,
    tokens: TokenSource,
    private val scope: CoroutineScope,
    /** On the made-up sheet, a bundled clip stands in for Drive. */
    private val isSample: suspend () -> Boolean = { false },
    private val http: DriveHttp = DriveHttp(tokens),
) {
    internal val cache: Cache by lazy {
        SimpleCache(File(app.cacheDir, "shorts"), LeastRecentlyUsedCacheEvictor(CACHE_BYTES), StandaloneDatabaseProvider(app))
    }

    private fun source() = CacheDataSource.Factory()
        .setCache(cache)
        .setUpstreamDataSourceFactory(DriveDataSource.Factory(http))
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    /**
     * What to play for [fileId]. Asks Drive first which version it holds, because a Short that's
     * rendered again keeps its ID and the old copy here must not be the one that gets approved.
     * Without a connection, the copy on the phone has to do.
     */
    suspend fun resolve(fileId: String): MediaItem = withContext(Dispatchers.IO) {
        if (isSample()) {
            if (fileId != "sample-drive-file-1") throw DriveException(DriveException.Kind.NotFound, 404)
            return@withContext MediaItem.fromUri(SAMPLE_VIDEO)
        }
        val saved = cache.keys.filter { it.startsWith("$fileId:") }
        val key = try {
            http.file(fileId).let { "${it.id}:${it.md5}" }
        } catch (e: IOException) {
            val gone = e is DriveException && e.kind in setOf(DriveException.Kind.NotFound, DriveException.Kind.NoAccess)
            if (gone) saved.forEach(cache::removeResource)
            if (gone || saved.isEmpty()) throw e
            saved.first()
        }
        (saved - key).forEach(cache::removeResource)
        MediaItem.Builder().setUri(http.mediaUrl(fileId)).setCustomCacheKey(key).build()
    }

    /** Starts with sound, loops, gives way to calls and other players, and stops when headphones come out. Release it. */
    fun newPlayer(): ExoPlayer {
        val sources = DefaultMediaSourceFactory(DefaultDataSource.Factory(app, DataSource.Factory { source().createDataSource() }))
            .setLoadErrorHandlingPolicy(DriveErrorPolicy)
        val audio = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()
        return ExoPlayer.Builder(app, sources)
            .setAudioAttributes(audio, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply { repeatMode = Player.REPEAT_MODE_ONE }
    }

    private class Preload {
        var job: Job? = null
        @Volatile var writer: CacheWriter? = null
        fun cancel() { job?.cancel(); writer?.cancel() }
    }

    private var preload: Preload? = null

    /** Downloads [fileId] ahead of time, unless the connection is a metered one. Replaces an earlier preload. */
    fun preload(fileId: String) {
        cancelPreload()
        if (app.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered) return
        val mine = Preload().also { preload = it }
        mine.job = scope.launch(Dispatchers.IO) {
            // Only a head start: if it fails, the player loads it and shows what's wrong.
            runCatching {
                val writer = download(resolve(fileId)) ?: return@launch
                mine.writer = writer
                if (isActive) writer.cache()
            }
        }
    }

    /** Null for the sample video, which is already on the phone. */
    internal fun download(item: MediaItem): CacheWriter? {
        val video = item.localConfiguration!!
        val key = video.customCacheKey ?: return null
        return CacheWriter(source().createDataSourceForDownloading(), DataSpec.Builder().setUri(video.uri).setKey(key).build(), null, null)
    }

    fun cancelPreload() { preload?.cancel() }

    /** Removes every video from the phone. */
    suspend fun clear() {
        cancelPreload()
        preload?.job?.join()
        withContext(Dispatchers.IO) { cache.keys.toList().forEach(cache::removeResource) }
    }
}

/** Trying again can't help when the file is gone or the user has to sign in, so those show at once. */
private object DriveErrorPolicy : DefaultLoadErrorHandlingPolicy() {
    private fun readResolve(): Any = DriveErrorPolicy

    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val drive = loadErrorInfo.exception.causes().filterIsInstance<DriveException>().firstOrNull()
        return if (drive != null && drive.kind != DriveException.Kind.Busy) C.TIME_UNSET else super.getRetryDelayMsFor(loadErrorInfo)
    }
}

internal fun Throwable.causes(): Sequence<Throwable> = generateSequence(this) { it.cause }.take(10)
