package com.earsplit.service

import android.app.*
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import com.earsplit.EarSplitApplication
import com.earsplit.MainActivity
import com.earsplit.model.ChannelRoute
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class EarSplitForegroundService : Service() {
    companion object {
        const val ACTION_RESTORE_ALL = "com.earsplit.ACTION_RESTORE_ALL"
        private const val CHANNEL = "routing"
        private const val ID = 11
    }

    private val coordinator get() = (application as EarSplitApplication).coordinator
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val notifications get() = getSystemService(NotificationManager::class.java)
    private val audio get() = getSystemService(AudioManager::class.java)
    private val playback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) =
            coordinator.playbackHintChanged()
    }
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) =
            coordinator.devicesChanged("连接输出设备 type=${addedDevices.filter { it.isSink }.map { it.type }}")
        override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) =
            coordinator.devicesChanged("断开输出设备 type=${removedDevices.filter { it.isSink }.map { it.type }}")
    }

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "双耳分流", NotificationManager.IMPORTANCE_LOW))
        audio.registerAudioDeviceCallback(devices, null)
        audio.registerAudioPlaybackCallback(playback, null)
    }

    private fun notification(summary: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val restore = PendingIntent.getService(this, 1,
            Intent(this, javaClass).setAction(ACTION_RESTORE_ALL), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setContentTitle("EarSplit 双耳分流运行中")
            .setContentText(summary)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, "一键恢复全部", restore).build())
            .build()
    }

    private var observing = false
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_RESTORE_ALL) {
            coordinator.restoreAllAndStop()
            if (!observing) stopSelf(startId)
            return START_NOT_STICKY
        }
        startForeground(ID, notification("正在连接音频服务"))
        coordinator.foregroundStarted()
        if (!observing) {
            observing = true
            scope.launch {
                coordinator.uiState.map { ui ->
                    val active = ui.apps.filter { it.isCurrentlyPlaying }
                    fun count(route: ChannelRoute) = active.count { it.route == route }
                    "左耳 ${count(ChannelRoute.LEFT)} · 右耳 ${count(ChannelRoute.RIGHT)} · 静音 ${count(ChannelRoute.MUTE)}"
                }.distinctUntilChanged().collect { notifications.notify(ID, notification(it)) }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        audio.unregisterAudioPlaybackCallback(playback)
        audio.unregisterAudioDeviceCallback(devices)
        coordinator.foregroundDestroyed()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?) = null
}
