package com.panclone.app.player

import android.content.Intent
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.panclone.app.R

/**
 * Media3 原生后台播放服务。
 *
 * 音频焦点交给 ExoPlayer 自动管理（handleAudioFocus=true）：
 * 每次 play() 自动请求焦点、pause()/stop() 自动释放；
 * 第三方 App/通知/铃声抢焦点 → 自动暂停，焦点归还 → 自动恢复。
 * 这样焦点请求跟随播放状态，进程重建或焦点被顶掉后也能重新拿到，不会失效。
 */
class AudioPlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    companion object {
        const val ACTION_STOP_SERVICE = "com.panclone.app.action.STOP_AUDIO_SERVICE"
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SERVICE) {
            session?.player?.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this).build().apply {
            setWakeMode(C.WAKE_MODE_NETWORK)
            repeatMode = androidx.media3.common.Player.REPEAT_MODE_OFF
            // handleAudioFocus=true：焦点完全交给 Media3，自动请求/释放/打断恢复。
            setAudioAttributes(
                androidx.media3.common.AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true,
            )
        }
        session = MediaSession.Builder(this, player).build()
        val provider = DefaultMediaNotificationProvider.Builder(this).build().apply {
            setSmallIcon(R.drawable.ic_notification)
        }
        setMediaNotificationProvider(provider)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}
