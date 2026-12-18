package com.earsplit.core.audiofx

import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import com.earsplit.core.logging.DevLogStore
import com.earsplit.model.*
import kotlin.math.log10
import kotlin.math.round

const val DEFAULT_VOLUME_PERCENT = 100
const val MUTED_GAIN_DB = -100f

fun volumePercentToGainDb(volumePercent: Int): Float = when (val clamped = volumePercent.coerceIn(0, 100)) {
    0 -> MUTED_GAIN_DB
    100 -> 0f
    else -> (round(40.0 * log10(clamped / 100.0) * 10.0) / 10.0).toFloat().coerceIn(MUTED_GAIN_DB, 0f)
}

fun targetGains(route: ChannelRoute, volumePercent: Int): Pair<Float, Float>? {
    if (route == ChannelRoute.NORMAL && volumePercent >= DEFAULT_VOLUME_PERCENT) return null
    val gain = volumePercentToGainDb(volumePercent)
    return when (route) {
        ChannelRoute.LEFT -> gain to MUTED_GAIN_DB
        ChannelRoute.RIGHT -> MUTED_GAIN_DB to gain
        ChannelRoute.NORMAL -> gain to gain
        ChannelRoute.MUTE -> MUTED_GAIN_DB to MUTED_GAIN_DB
    }
}

interface ChannelEffect {
    fun hasControl(): Boolean
    val enabled: Boolean
    fun apply(left: Float, right: Float, log: Boolean = true)
    fun release()
}

data class EffectRequest(val session: Int, val uid: Int, val left: Float, val right: Float)
enum class EffectStatus { CONTROL_LOST, CONTROL_GAINED, DISABLED, ENABLED }
data class EffectEvent(val session: Int, val generation: Long, val status: EffectStatus)

private class AndroidEffect(
    private val request: EffectRequest, private val logs: DevLogStore, private val notify: (EffectStatus) -> Unit,
) : ChannelEffect {
    private val effect: DynamicsProcessing
    private var priority = 100

    init {
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
            false, 0, false, 0, false, 0, false,
        ).setInputGainByChannelIndex(0, request.left)
            .setInputGainByChannelIndex(1, request.right).build()
        effect = try {
            DynamicsProcessing(priority, request.session, config)
        } catch (error: RuntimeException) {
            priority = 0
            logs.write("DSP", "session=${request.session} prio=100 创建失败，回退 prio=0", DevLogLevel.WARN, error)
            DynamicsProcessing(priority, request.session, config)
        }
        try {
            effect.setControlStatusListener { _, granted ->
                notify(if (granted) EffectStatus.CONTROL_GAINED else EffectStatus.CONTROL_LOST)
            }
            effect.setEnableStatusListener { _, enabled ->
                notify(if (enabled) EffectStatus.ENABLED else EffectStatus.DISABLED)
            }
        } catch (error: Throwable) {
            effect.release()
            throw error
        }
    }

    override fun hasControl() = effect.hasControl()
    override val enabled get() = effect.enabled

    override fun apply(left: Float, right: Float, log: Boolean) {
        effect.setInputGainbyChannel(0, left)
        effect.setInputGainbyChannel(1, right)
        check(effect.setEnabled(true) == AudioEffect.SUCCESS) { "DSP 启用失败" }
        val active = enabled
        val control = hasControl()
        if (log) {
            val actual = try {
                "${effect.getInputGainByChannelIndex(0)}/${effect.getInputGainByChannelIndex(1)}"
            } catch (error: RuntimeException) {
                logs.write("DSP", "session=${request.session} 增益回读失败", DevLogLevel.WARN, error)
                "unknown"
            }
            logs.write("DSP", "挂载 session=${request.session} uid=${request.uid} req=$left/$right " +
                "actual=$actual enabled=$active control=$control prio=$priority")
        }
        if (!control) notify(EffectStatus.CONTROL_LOST)
        else if (!active) notify(EffectStatus.DISABLED)
    }

    override fun release() {
        try {
            effect.setControlStatusListener(null)
            effect.setEnableStatusListener(null)
            if (effect.hasControl()) check(effect.setEnabled(false) == AudioEffect.SUCCESS)
        } finally {
            effect.release()
        }
    }
}

data class EffectTarget(val uid: Int, val gains: Pair<Float, Float>, val playing: Boolean)

// 所有方法均在 RoutingCoordinator 的 Mutex 内调用。系统回调仅投递事件。
class ChannelEffectManager(
    private val logs: DevLogStore,
    private val factory: (EffectRequest, (EffectStatus) -> Unit) -> ChannelEffect =
        { request, notify -> AndroidEffect(request, logs, notify) },
) {
    private class Handle(val uid: Int, val generation: Long, val effect: ChannelEffect) {
        var appliedLeft: Float? = null
        var appliedRight: Float? = null
        var pausedAt: Long? = null
        var preempted = false
        var disabled = false
    }

    private val handles = mutableMapOf<Int, Handle>()
    private val errors = mutableMapOf<Int, String>()
    private val repairAfter = mutableMapOf<Int, Long>()
    private val autoRetryCount = mutableMapOf<Int, Int>()
    private var nextGeneration = 0L

    fun onEvent(event: EffectEvent): Boolean {
        val handle = handles[event.session] ?: return false
        if (handle.generation != event.generation) return false
        when (event.status) {
            EffectStatus.CONTROL_GAINED, EffectStatus.CONTROL_LOST -> {
                val granted = event.status == EffectStatus.CONTROL_GAINED
                handle.preempted = !granted
                if (granted) {
                    handle.appliedLeft = null
                    handle.appliedRight = null
                }
                logs.write("DSP", "session=${event.session} 控制权=$granted",
                    if (granted) DevLogLevel.INFO else DevLogLevel.WARN)
            }
            EffectStatus.DISABLED -> {
                if (handle.pausedAt != null || handle.preempted || handle.disabled) return false
                handle.disabled = true
                logs.write("DSP", "session=${event.session} 活跃效果被禁用 enabled=false", DevLogLevel.WARN)
            }
            EffectStatus.ENABLED -> {
                if (!handle.disabled) return false
                handle.disabled = false
            }
        }
        return true
    }

    fun health(session: Int): EffectHealth {
        val handle = handles[session]
        return when {
            session in errors -> EffectHealth.ERROR
            handle == null -> EffectHealth.IDLE
            handle.preempted -> EffectHealth.PREEMPTED
            handle.pausedAt != null -> EffectHealth.PAUSED_GRACE
            handle.disabled -> EffectHealth.ERROR
            else -> EffectHealth.ACTIVE
        }
    }

    fun error(session: Int) = errors[session] ?: if (handles[session]?.disabled == true) "DSP 已禁用，等待重建" else null

    fun reconcile(
        targets: Map<Int, EffectTarget>, now: Long, retry: Boolean, checkPlaying: Boolean = false,
        quiet: Boolean = false, notify: (EffectEvent) -> Unit,
    ): Long? {
        errors.keys.retainAll(targets.keys)
        autoRetryCount.keys.retainAll(targets.keys)
        repairAfter.keys.retainAll(targets.keys)
        repairAfter.entries.removeAll { now >= it.value }
        val checkAfterAttach = mutableListOf<Int>()
        for ((id, handle) in handles.toMap()) {
            val target = targets[id]
            if (target == null || target.uid != handle.uid) {
                release(id)
            } else if (target.playing) {
                if (!retry && (checkPlaying || handle.pausedAt != null)) checkAfterAttach += id
                handle.pausedAt = null
            } else {
                val start = handle.pausedAt ?: now.also { handle.pausedAt = it }
                if (now - start >= 15000) release(id)
            }
        }
        for ((id, target) in targets) {
            if (id <= 0) continue
            val old = handles[id]
            if (!target.playing && old == null) continue
            if (!retry && old != null && (old.preempted ||
                (old.appliedLeft == target.gains.first && old.appliedRight == target.gains.second))) continue
            if (!retry && old == null && id in errors &&
                (id in repairAfter || (autoRetryCount[id] ?: 0) > 3)) continue
            if (retry && old == null && id in errors) autoRetryCount.remove(id)
            attach(id, target, retry, notify, log = old == null || retry || !quiet)
            if (old == null && id in errors && target.playing) {
                val attempts = (autoRetryCount[id] ?: 0) + 1
                autoRetryCount[id] = attempts
                if (attempts <= 3) repairAfter[id] = now + 3000
            }
        }

        // 同播新效果挂载后再检查原有会话，避免漏掉挂载过程中发生的静默禁用。
        for (id in checkAfterAttach) {
            val handle = handles[id] ?: continue
            try {
                val control = handle.effect.hasControl()
                val enabled = handle.effect.enabled
                if (!control) {
                    handle.preempted = true
                    logs.write("DSP", "同播检查 session=$id control=false，等待系统归还", DevLogLevel.WARN)
                } else if (!enabled || handle.preempted) {
                    handle.preempted = false
                    handle.disabled = true
                    logs.write("DSP", "同播检查 session=$id enabled=$enabled control=$control", DevLogLevel.WARN)
                }
            } catch (error: RuntimeException) {
                handle.disabled = true
                logs.write("DSP", "同播检查失败 session=$id", DevLogLevel.WARN, error)
            }
        }
        var deadline = handles.values.mapNotNull { it.pausedAt }.minOrNull()?.plus(15000)
        for ((id, handle) in handles.toMap()) {
            if (!handle.disabled || handle.preempted || handle.pausedAt != null) continue
            val earliest = repairAfter[id]
            if (earliest != null) {
                deadline = minOf(deadline ?: Long.MAX_VALUE, earliest)
                continue
            }
            repairAfter[id] = now + 3000
            logs.write("DSP", "自动重建 session=$id", DevLogLevel.WARN)
            attach(id, targets.getValue(id), true, notify)
            if (id in errors) {
                val attempts = (autoRetryCount[id] ?: 0) + 1
                autoRetryCount[id] = attempts
                if (attempts <= 3) deadline = minOf(deadline ?: Long.MAX_VALUE, repairAfter.getValue(id))
            }
        }
        for ((id, earliest) in repairAfter) {
            if (id in errors && targets[id]?.playing == true && (autoRetryCount[id] ?: 0) <= 3) {
                deadline = minOf(deadline ?: Long.MAX_VALUE, earliest)
            }
        }
        return deadline?.minus(now)
    }

    private fun attach(
        id: Int, target: EffectTarget, rebuild: Boolean, notify: (EffectEvent) -> Unit, log: Boolean = true,
    ) {
        val (left, right) = target.gains
        try {
            val pausedAt = handles[id]?.pausedAt
            if (rebuild) release(id)
            val handle = handles.getOrPut(id) {
                val generation = ++nextGeneration
                val effect = factory(EffectRequest(id, target.uid, left, right)) {
                    notify(EffectEvent(id, generation, it))
                }
                Handle(target.uid, generation, effect).also { it.pausedAt = pausedAt }
            }
            if (!handle.effect.hasControl()) {
                errors.remove(id)
                autoRetryCount.remove(id)
                handle.preempted = true
                logs.write("DSP", "session=$id 无控制权，等待系统归还", DevLogLevel.WARN)
                return
            }
            handle.effect.apply(left, right, log = log)
            errors.remove(id)
            autoRetryCount.remove(id)
            handle.appliedLeft = left
            handle.appliedRight = right
            handle.disabled = false
        } catch (error: Throwable) {
            release(id)
            errors[id] = error.toString()
            logs.write("DSP", "挂载失败 session=$id", DevLogLevel.ERROR, error)
        }
    }

    private fun release(id: Int) {
        val handle = handles.remove(id) ?: return
        try {
            handle.effect.release()
            logs.write("DSP", "释放 session=$id")
        } catch (error: Throwable) {
            logs.write("DSP", "释放失败 session=$id", DevLogLevel.ERROR, error)
        }
    }
}
