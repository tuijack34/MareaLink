package uy.gero.marealocal

import android.app.PendingIntent
import android.content.ContentUris
import android.content.Intent
import android.provider.MediaStore
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Reproduce en segundo plano (notificación, pantalla bloqueada, auriculares). */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate() {
        super.onCreate()
        BitPerfect.reset(this)
        // salida en coma flotante: un FLAC de 24 bits no se recorta a 16 al decodificarlo
        val renderers = DefaultRenderersFactory(this).setEnableAudioFloatOutput(true)
        val p = ExoPlayer.Builder(this, renderers)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player = p
        p.addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
            override fun onAudioTrackInitialized(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, audioTrackConfig: androidx.media3.exoplayer.audio.AudioSink.AudioTrackConfig) {
                BitPerfect.verify(this@PlaybackService, audioTrackConfig.encoding, audioTrackConfig.sampleRate)
            }
        })
        p.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                prepareOutput(mediaItem)
                Engine.onTrackChanged(reason)
            }
        })
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, p)
            .setSessionActivity(open)
            .setCallback(object : MediaSession.Callback {
                // el controlador no manda la ruta del archivo: la armamos con el id de MediaStore
                override fun onAddMediaItems(s: MediaSession, c: MediaSession.ControllerInfo, items: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
                    Futures.immediateFuture(items.map { resolve(it) }.toMutableList())
            })
            .build()
    }

    private fun prepareOutput(item: MediaItem?) {
        val t = LocalApp.instance.library.track(item?.mediaId) ?: return
        scope.launch {
            val info = LocalApp.instance.library.info(t) ?: return@launch
            BitPerfect.apply(this@PlaybackService, info.sampleRate, info.bits)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        Engine.saveState()
        session?.run { player.release(); release() }
        session = null; player = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        var player: ExoPlayer? = null; private set

        fun resolve(item: MediaItem): MediaItem {
            if (item.localConfiguration != null) return item
            val id = item.mediaId.toLongOrNull() ?: return item
            return item.buildUpon().setUri(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)).build()
        }
    }
}
