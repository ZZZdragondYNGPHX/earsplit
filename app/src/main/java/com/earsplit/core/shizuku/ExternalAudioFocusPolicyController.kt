package com.earsplit.core.shizuku

import android.content.AttributionSource
import android.media.AudioAttributes.*
import android.media.AudioFocusInfo
import android.media.AudioManager.*
import android.media.IAudioService
import android.media.audiopolicy.AudioPolicyConfig
import android.media.audiopolicy.IAudioPolicyCallback
import android.os.Build

internal class ExternalAudioFocusPolicyController(
    private val audio: IAudioService,
    private val log: (String) -> Unit,
    private val failed: (Throwable) -> Unit,
) {
    private val policy = ExternalAudioFocusPolicy<AudioFocusInfo>(log, ::dispatch)
    private var registered = false

    private fun AudioFocusInfo.holder() = FocusHolder(clientId, clientUid, attributes.usage, gainRequest, this)

    private fun dispatch(info: AudioFocusInfo, change: Int) = audio.dispatchFocusChange(info, change, callback)

    private val callback: IAudioPolicyCallback = object : IAudioPolicyCallback.Stub() {
        override fun notifyAudioFocusRequest(info: AudioFocusInfo, result: Int) = guarded {
            val decision = policy.request(info.holder())
            audio.setFocusRequestResultFromExtPolicy(info, decision, this)
            log("焦点裁决 uid=${info.clientUid} usage=${info.attributes.usage} result=$decision")
        }
        override fun notifyAudioFocusAbandon(info: AudioFocusInfo) = guarded { policy.remove(info.clientId) }
        override fun notifyUnregistration() = guarded { error("系统注销外部焦点策略") }
        override fun notifyAudioFocusGrant(info: AudioFocusInfo, result: Int) = guarded {
            if (result == AUDIOFOCUS_REQUEST_GRANTED) policy.grant(info.holder())
        }
        override fun notifyAudioFocusLoss(info: AudioFocusInfo, notified: Boolean) = guarded {
            policy.loss(info.clientId, info.lossReceived)
        }
        override fun notifyMixStateUpdate(id: String, state: Int) = Unit
        override fun notifyVolumeAdjust(adjustment: Int) = Unit
    }

    @Synchronized
    private fun guarded(block: () -> Unit) {
        if (!registered) return
        try {
            block()
        } catch (error: Throwable) {
            runCatching { close() }.onFailure { error.addSuppressed(it) }
            failed(error)
        }
    }

    @Synchronized
    fun configure(uids: Set<Int>) {
        policy.approved = uids
        if (registered) return
        val method = IAudioService::class.java.methods.single { it.name == "registerAudioPolicy" }
        val args = mutableListOf<Any?>(AudioPolicyConfig(arrayListOf<Any>()), callback, true, true)
        // Android 10–15 增加测试策略、音量控制、投影参数，16 增加调用方归属。
        method.parameterTypes.drop(4).forEach { type ->
            args += when (type.name) {
                "boolean" -> false
                "android.media.projection.IMediaProjection" -> null
                "android.content.AttributionSource" -> {
                    check(Build.VERSION.SDK_INT >= 31)
                    AttributionSource.Builder(android.os.Process.myUid()).setPackageName("com.android.shell").build()
                }
                else -> error("未知焦点策略参数 ${type.name}")
            }
        }
        check(method.invoke(audio, *args.toTypedArray()) != null) { "系统拒绝外部焦点策略" }
        registered = true
        log("外部焦点策略注册成功，参数数目=${args.size}")
    }

    @Synchronized
    fun close() {
        if (!registered) return
        registered = false
        try {
            policy.close()
        } finally {
            audio.unregisterAudioPolicy(callback)
            log("外部焦点策略已注销")
        }
    }
}

internal data class FocusHolder<T>(
    val id: String, val uid: Int, val usage: Int, val gain: Int, val token: T,
    val preExisting: Boolean = false,
) {
    val priority get() = when (usage) {
        USAGE_VOICE_COMMUNICATION, USAGE_VOICE_COMMUNICATION_SIGNALLING,
        USAGE_NOTIFICATION_RINGTONE, USAGE_ALARM -> true
        else -> false
    }
    val media get() = usage == USAGE_MEDIA || usage == USAGE_GAME || usage == USAGE_UNKNOWN
}

// 回调由控制器串行化。token 在设备上是系统下发的原始 AudioFocusInfo。
internal class ExternalAudioFocusPolicy<T>(
    private val log: (String) -> Unit,
    private val dispatch: (T, Int) -> Int,
) {
    var approved = emptySet<Int>()
    private val owners = linkedMapOf<String, FocusHolder<T>>()
    private val activePriorityHolders = linkedSetOf<String>()
    private data class Suspended<T>(val holder: FocusHolder<T>, val by: String?)
    private val suspendedHolders = linkedMapOf<String, Suspended<T>>()

    fun grant(holder: FocusHolder<T>) {
        if (holder.id in owners || holder.id in suspendedHolders) return
        val previous = holder.copy(preExisting = true)
        log("追踪策略注册前的焦点持有者 uid=${holder.uid}")
        when {
            holder.priority -> request(previous)
            activePriorityHolders.isNotEmpty() && send(previous, AUDIOFOCUS_LOSS_TRANSIENT) ->
                suspendedHolders[holder.id] = Suspended(previous, null)
            else -> owners[holder.id] = previous
        }
    }

    fun loss(id: String, change: Int) {
        // 忽略已挂起持有者的瞬时丢失回声，永久丢失或退出才移除。
        if (id in suspendedHolders &&
            (change == AUDIOFOCUS_LOSS_TRANSIENT || change == AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)) return
        remove(id)
    }

    private fun send(holder: FocusHolder<T>, change: Int): Boolean {
        val reason = try {
            val result = dispatch(holder.token, change)
            if (result == AUDIOFOCUS_REQUEST_GRANTED) return true
            "result=$result"
        } catch (failure: Exception) {
            failure.toString()
        }
        val hint = if (holder.preExisting) "，请重启此前播放的应用或降级至 AppOps" else ""
        log("WARN 焦点派发失败 uid=${holder.uid} client=${holder.id} change=$change $reason$hint")
        return false
    }

    fun request(req: FocusHolder<T>): Int {
        if (!req.priority && activePriorityHolders.any { it != req.id }) return AUDIOFOCUS_REQUEST_FAILED
        val change = when {
            req.priority -> AUDIOFOCUS_LOSS_TRANSIENT
            req.gain == AUDIOFOCUS_GAIN -> AUDIOFOCUS_LOSS
            req.gain == AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK -> AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
            else -> AUDIOFOCUS_LOSS_TRANSIENT
        }
        val candidates = owners.values.toList() + if (change == AUDIOFOCUS_LOSS)
            suspendedHolders.values.map { it.holder } else emptyList()
        for (holder in candidates) {
            if (holder.id == req.id) continue
            if (req.media && holder.media && (req.uid in approved || holder.uid in approved)) continue
            if (!send(holder, change)) continue
            owners.remove(holder.id)
            if (change == AUDIOFOCUS_LOSS) {
                suspendedHolders.remove(holder.id)
            } else {
                // 媒体要等所有高优先级请求退出，普通瞬时请求则按打断者逐层恢复。
                val blocker = if (req.priority && !holder.priority) null else req.id
                suspendedHolders[holder.id] = Suspended(holder, blocker)
            }
        }
        suspendedHolders.remove(req.id)
        owners[req.id] = req
        activePriorityHolders -= req.id
        if (req.priority) activePriorityHolders += req.id
        return AUDIOFOCUS_REQUEST_GRANTED
    }

    fun remove(id: String) {
        owners.remove(id)
        suspendedHolders.remove(id)
        activePriorityHolders -= id
        resume()
    }

    private fun resume() {
        for ((id, suspended) in suspendedHolders.toMap()) {
            val holder = suspended.holder
            if (activePriorityHolders.isNotEmpty() &&
                (!holder.priority || activePriorityHolders.last() != id)) continue
            val blocker = suspended.by
            if (blocker != null && (blocker in owners || blocker in suspendedHolders)) continue
            if (send(holder, AUDIOFOCUS_GAIN)) {
                suspendedHolders.remove(id)
                owners[id] = holder
            }
        }
    }

    fun close() {
        if (activePriorityHolders.isEmpty()) {
            suspendedHolders.values.forEach { send(it.holder, AUDIOFOCUS_GAIN) }
        }
        suspendedHolders.clear()
        activePriorityHolders.clear()
        owners.clear()
    }
}
