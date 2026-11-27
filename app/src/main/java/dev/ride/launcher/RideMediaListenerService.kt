package dev.ride.launcher

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.KeyEvent
import java.util.concurrent.CopyOnWriteArraySet

data class NowPlayingState(
    val title: String,
    val artist: String,
    val appLabel: String,
    val isPlaying: Boolean,
    val art: Bitmap?,
    val hasAccess: Boolean
)

object MediaStateHub {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<(NowPlayingState) -> Unit>()

    @Volatile
    var currentState: NowPlayingState = NowPlayingState(
        title = "Nada tocando",
        artist = "Abra YouTube Music ou SoundCloud",
        appLabel = "",
        isPlaying = false,
        art = null,
        hasAccess = false
    )
        private set

    fun addListener(listener: (NowPlayingState) -> Unit) {
        listeners.add(listener)
        listener(currentState)
    }

    fun removeListener(listener: (NowPlayingState) -> Unit) {
        listeners.remove(listener)
    }

    fun isListenerEnabled(context: Context): Boolean {
        val enabled = runCatching {
            Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        }.getOrNull().orEmpty()
        return enabled.contains(context.packageName)
    }

    fun refresh(context: Context) {
        val appCtx = context.applicationContext
        val hasAccess = isListenerEnabled(appCtx)
        if (!hasAccess) {
            publish(
                NowPlayingState(
                    title = "Mídia não conectada",
                    artist = "Toque abaixo para exibir capa e música",
                    appLabel = "",
                    isPlaying = false,
                    art = null,
                    hasAccess = false
                )
            )
            return
        }

        val state = runCatching {
            val mgr = appCtx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val cn = ComponentName(appCtx, RideMediaListenerService::class.java)
            val sessions = mgr.getActiveSessions(cn)
            val controller = pickController(sessions)
            if (controller == null) {
                NowPlayingState(
                    title = "Nada tocando",
                    artist = "YouTube Music / SoundCloud",
                    appLabel = "",
                    isPlaying = false,
                    art = null,
                    hasAccess = true
                )
            } else {
                val meta = controller.metadata
                val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
                val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
                    ?: "Reproduzindo mídia"
                val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
                    ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }
                    ?: ""
                val rawArt = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                    ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                    ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
                val safeArt = rawArt?.takeIf { !it.isRecycled }
                val appLabel = runCatching {
                    val pm = appCtx.packageManager
                    pm.getApplicationInfo(controller.packageName, 0).loadLabel(pm).toString()
                }.getOrDefault("")
                NowPlayingState(title, artist, appLabel, playing, safeArt, true)
            }
        }.getOrElse {
            NowPlayingState(
                title = "Mídia indisponível",
                artist = "Use os botões abaixo para controlar",
                appLabel = "",
                isPlaying = false,
                art = null,
                hasAccess = hasAccess
            )
        }
        publish(state)
    }

    fun sendTransportAction(context: Context, keyCode: Int) {
        val appCtx = context.applicationContext
        var handled = false
        if (isListenerEnabled(appCtx)) {
            handled = runCatching {
                val mgr = appCtx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
                val cn = ComponentName(appCtx, RideMediaListenerService::class.java)
                val controller = pickController(mgr.getActiveSessions(cn)) ?: return@runCatching false
                val controls = controller.transportControls
                when (keyCode) {
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> controls.skipToPrevious()
                    KeyEvent.KEYCODE_MEDIA_NEXT -> controls.skipToNext()
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
                        if (playing) controls.pause() else controls.play()
                    }
                    else -> return@runCatching false
                }
                true
            }.getOrDefault(false)
        }

        if (!handled) {
            val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }

        mainHandler.postDelayed({ refresh(appCtx) }, 260L)
    }

    private fun pickController(sessions: List<MediaController>): MediaController? {
        if (sessions.isEmpty()) return null
        return sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: sessions.firstOrNull()
    }

    private fun publish(state: NowPlayingState) {
        currentState = state
        mainHandler.post {
            for (listener in listeners) {
                listener(state)
            }
        }
    }
}

class RideMediaListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        MediaStateHub.refresh(this)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        MediaStateHub.refresh(this)
    }
}
