package com.panclone.app.player

import android.content.Context
import android.content.Intent
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.panclone.app.R

/**
 * Media3 后台播放服务。
 *
 * 音频焦点手动管理：其他应用/通知/铃声抢焦点时暂停，焦点归还后自动恢复。
 * willPauseWhenDucked=true 让"通知铃声(MAY_DUCK)"这类也真正暂停，而不是只压低音量。
 */
class AudioPlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var audioManager: AudioManager
    private var focusRequest: AudioFocusRequest? = null

    /** 是否因焦点丢失而暂停（区别于用户手动暂停）：仅此种情况在焦点归还时自动续播。 */
    @Volatile private var pausedByFocusLoss = false

    private val focusListener = object : AudioManager.OnAudioFocusChangeListener {
        override fun onAudioFocusChange(focusChange: Int) {
            val player = session?.player ?: return
            when (focusChange) {
                AudioManager.AUDIOFOCUS_GAIN -> {
                    // 焦点归还：只在之前是被打断暂停时才恢复，不覆盖用户主动暂停。
                    if (pausedByFocusLoss && player.mediaItemCount > 0) {
                        pausedByFocusLoss = false
                        player.play()
                    }
                }
                AudioManager.AUDIOFOCUS_LOSS,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    if (player.isPlaying) {
                        pausedByFocusLoss = true
                        player.pause()
                    }
                }
            }
        }
    }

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
        // handleAudioFocus=false：焦点由本类手动管理，避免与 AudioFocusRequest 双重处理。
        val player = ExoPlayer.Builder(this).build().apply {
            setWakeMode(C.WAKE_MODE_NETWORK)
            repeatMode = androidx.media3.common.Player.REPEAT_MODE_OFF
            setAudioAttributes(
                androidx.media3.common.AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                false,
            )
        }
        session = MediaSession.Builder(this, player).build()
        val provider = DefaultMediaNotificationProvider.Builder(this).build().apply {
            setSmallIcon(R.drawable.ic_notification)
        }
        setMediaNotificationProvider(provider)

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(focusListener)
            .build()
        focusRequest = req
        audioManager.requestAudioFocus(req)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        focusRequest?.let { runCatching { audioManager.abandonAudioFocusRequest(it) } }
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}
