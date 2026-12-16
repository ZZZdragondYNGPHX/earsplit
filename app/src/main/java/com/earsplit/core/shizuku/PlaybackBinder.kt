package com.earsplit.core.shizuku

import android.media.AudioPlaybackConfiguration
import android.media.IAudioService
import android.media.IPlaybackConfigDispatcher
import android.os.IBinder
import org.lsposed.hiddenapibypass.HiddenApiBypass

internal fun tryHiddenApi(log: (String) -> Unit) {
    try {
        check(HiddenApiBypass.addHiddenApiExemptions("Landroid/media/", "Landroid/os/ServiceManager;",
            "Landroid/app/AppOpsManager", "Lcom/android/internal/app/IAppOpsService"))
    } catch (error: Throwable) {
        log("隐藏 API 豁免失败，尝试系统默认访问\n${error.stackTraceToString()}")
    }
}

internal class PlaybackBinder(
    binder: IBinder,
    private val push: (List<PlaybackSnapshotParcel>) -> Unit,
    private val failed: (Throwable) -> Unit,
) {
    val audio: IAudioService = IAudioService.Stub.asInterface(binder)
    private val dispatcher = object : IPlaybackConfigDispatcher.Stub() {
        override fun dispatchPlaybackConfigChange(configs: List<AudioPlaybackConfiguration>, flush: Boolean) {
            try {
                push(convert(configs))
            } catch (error: Throwable) {
                failed(error)
            }
        }
    }

    private val getters = AudioPlaybackConfiguration::class.java.methods.associateBy { it.name }
    private fun convert(configs: List<AudioPlaybackConfiguration>) = configs.map { config ->
        fun int(name: String) = getters.getValue(name).invoke(config) as Int
        val uid = int("getClientUid")
        check(uid >= 0) { "播放配置已被系统脱敏" }
        PlaybackSnapshotParcel(int("getPlayerInterfaceId"), uid, int("getClientPid"),
            getters["getSessionId"]?.invoke(config) as? Int ?: -1,
            int("getPlayerState"), int("getPlayerType"), config.audioAttributes.usage)
    }

    fun register() = audio.registerPlaybackCallback(dispatcher)
    fun snapshots() = convert(audio.activePlaybackConfigurations)
    fun close() = audio.unregisterPlaybackCallback(dispatcher)
}
