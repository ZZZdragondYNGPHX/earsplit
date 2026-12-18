package com.earsplit.service

import android.net.Uri
import com.earsplit.core.audiofx.*
import com.earsplit.core.ledger.*
import com.earsplit.core.logging.DevLogStore
import com.earsplit.core.monitor.*
import com.earsplit.core.shizuku.*
import com.earsplit.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class RoutingCoordinator(
    private val scope: CoroutineScope,
    private val platform: RoutingPlatform,
    private val store: LedgerStore,
    private val logs: DevLogStore,
    private val effects: ChannelEffectManager = ChannelEffectManager(logs),
    private val dumpDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : EarSplitActions {
    private val mutex = Mutex()
    private val state = MutableStateFlow(EarSplitUiState())
    override val uiState = combine(state, logs.logs) { ui, entries -> ui.copy(devLogs = entries) }
        .stateIn(scope, SharingStarted.Eagerly, state.value)

    private val ledger = AppOpsLedger(store, logs, platform::packageUid)
    private val shizukuTiers = listOf(BridgeTier.USER_SERVICE, BridgeTier.DIRECT_BINDER, BridgeTier.SHELL_FALLBACK)
    private val approved = linkedMapOf<String, PreApprovedAppRecord>()
    private val intents = linkedMapOf<String, PreApprovedAppRecord>()
    private var loaded = false
    private var startPending = false
    private var current: PrivilegedAudioBridge? = null
    private var policyFailed = false
    private var configured: Set<Int>? = null
    private val pollingTiers = setOf(BridgeTier.LOCAL_DUMP, BridgeTier.SHELL_FALLBACK)
    private var hintRefresh: Job? = null
    private var poll: Job? = null
    private var pollIntervalMs = 0L
    private var effectTimer: Job? = null
    private var capture: Job? = null
    @Volatile private var diagnosticDump: String? = null
    private var reconnect: Job? = null
    @Volatile private var streams = emptyList<PlaybackStreamSnapshot>()
    @Volatile private var tracks = emptyList<TrackDiagnostic>()
    private var opErrors = emptyMap<String, String>()
    private var resetRoutes = false

    init { refreshNow() }

    private fun event(busy: Boolean = false, block: suspend () -> Unit) {
        scope.launch {
            mutex.withLock {
                try {
                    if (busy) state.value = state.value.copy(isBusy = true, statusBannerMessage = null)
                    if (!loaded) {
                        ledger.load()
                        store.approvals().forEach { approved[it.packageName] = it }
                        loaded = true
                    }
                    block()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    logs.write("协调器", "操作失败", DevLogLevel.ERROR, error)
                    state.value = state.value.copy(statusBannerMessage = error.message ?: error.toString())
                } finally {
                    val n = ledger.staleCount
                    state.value = state.value.copy(isBusy = capture?.isActive == true, unrecoveredLedgerCount = n,
                        statusBannerMessage = if (n > 0 && !state.value.serviceRunning && state.value.statusBannerMessage == null)
                            "检测到上次异常退出，有 ${n} 项系统音频权限未还原，建议立即一键恢复。"
                        else state.value.statusBannerMessage)
                }
            }
        }
    }

    private fun batteryOptimizationIgnored(): Boolean? = try {
        platform.isIgnoringBatteryOptimizations()
    } catch (error: RuntimeException) {
        logs.write("电量", "读取电池优化状态失败", DevLogLevel.WARN, error)
        null
    }

    private fun detect(): Boolean {
        val status = platform.shizuku()
        logs.write("Shizuku", "检测 $status")
        state.value = state.value.copy(shizukuAvailable = status.available,
            shizukuGranted = status.granted, shizukuVersion = status.version,
            notificationPermissionGranted = platform.notificationPermissionGranted(),
            batteryOptimizationIgnored = batteryOptimizationIgnored() == true,
            dumpPermissionGranted = platform.dumpPermissionGranted())
        return status.granted && status.available
    }

    override fun requestShizukuPermission() = event {
        logs.write("Shizuku", "请求授权")
        if (!detect()) platform.requestPermission()
    }

    override fun grantPersistentDumpPermission() = event(true) {
        check(detect()) { "请先启动并授权 Shizuku" }
        var output = ""
        val failure = try {
            if (!state.value.dumpPermissionGranted) output = platform.grantPersistentDumpPermission()
            null
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            error
        }
        detect()
        val message = if (failure == null && state.value.dumpPermissionGranted) {
            "已授予持久 DUMP 权限（重启后仍保留）".also { logs.write("DUMP", it) }
        } else {
            logs.write("DUMP", "pm grant 核验结果=${state.value.dumpPermissionGranted} 输出=$output",
                DevLogLevel.WARN, failure)
            "系统限制未授予持久 DUMP 权限，请保持 Shizuku 运行（详情见开发者日志）"
        }
        state.value = state.value.copy(statusBannerMessage = message)
    }

    private val shizukuReady get() = state.value.shizukuAvailable && state.value.shizukuGranted
    private val useLocalDump get() = with(state.value) {
        dumpPermissionGranted && (!shizukuReady || forcedBridgeTier == BridgeTier.LOCAL_DUMP)
    }

    // 生命周期切回与 Shizuku 状态变更调用，不强制重建健康 DSP，避免音频咔哒或短暂漏音。
    fun syncEnvironment() = refresh(forceRebuild = false, busy = false)

    override fun refreshNow() = refresh(forceRebuild = true, busy = true)

    private fun refresh(forceRebuild: Boolean, busy: Boolean) = event(busy) {
        val shizuku = detect()
        val b = current
        if (!shizuku && !state.value.dumpPermissionGranted && state.value.serviceRunning) {
            stop()
        } else if (b != null && (b.tier == BridgeTier.LOCAL_DUMP) != useLocalDump) {
            connect()
        } else if (b != null) {
            try {
                updateStreams(b.snapshots(), retry = forceRebuild)
            } catch (error: Throwable) {
                failed(b, false, error.stackTraceToString())
            }
        } else render()
    }

    override fun startServiceAndConnect() = event(true) {
        check(detect() || state.value.dumpPermissionGranted) { "请先启动并授权 Shizuku" }
        if (!state.value.serviceRunning && !startPending) {
            platform.startForeground()
            startPending = true
        }
    }

    // 仅由已执行 startForeground 的服务调用。
    fun foregroundStarted() = event(true) {
        if (state.value.serviceRunning) return@event
        if (!startPending) {
            // 用户可能在系统调度 onStartCommand 前就点击了恢复。
            platform.stopForeground()
            return@event
        }
        startPending = false
        state.value = state.value.copy(serviceRunning = true)
        try {
            check(detect() || state.value.dumpPermissionGranted) { "请先启动并授权 Shizuku" }
            resetRoutes = false
            approved.forEach { (pkg, record) -> intents.putIfAbsent(pkg, record) }
            if (!useLocalDump) {
                recover()
                check(ledger.entries.isEmpty()) { "请先恢复残留账本" }
            }
            connect()
        } catch (failure: Throwable) {
            stop()
            throw failure
        }
    }

    fun foregroundDestroyed() = event { if (state.value.serviceRunning) stop() }

    private fun listener(bridge: PrivilegedAudioBridge) = object : BridgeEvents {
        override fun snapshots(streams: List<PlaybackStreamSnapshot>) = event {
            if (current === bridge) updateStreams(streams)
        }
        override fun failure(focusOnly: Boolean, reason: String) = event {
            if (current === bridge) failed(bridge, focusOnly, reason)
        }
    }

    private suspend fun failed(bridge: PrivilegedAudioBridge, focusOnly: Boolean, reason: String) {
        logs.write("通道", "${bridge.tier} 故障 $reason", DevLogLevel.WARN)
        if (focusOnly) {
            policyFailed = true
            configured = null
            reconcile()
        } else {
            detect()
            connect(shizukuTiers.indexOf(bridge.tier) + 1)
        }
    }

    private fun disconnect() {
        capture?.cancel()
        capture = null
        poll?.cancel()
        cancelHintRefresh()
        pollIntervalMs = 0L
        val previous = current
        current = null
        configured = null
        policyFailed = false
        runCatching { previous?.disconnect() }
            .onFailure { logs.write("通道", "注销失败", DevLogLevel.WARN, it) }
        state.value = state.value.copy(bridgeTier = BridgeTier.UNAVAILABLE,
            focusEngineMode = FocusEngineMode.INACTIVE)
    }

    private suspend fun connect(first: Int = 0) {
        val local = useLocalDump
        val wasLocal = current?.tier == BridgeTier.LOCAL_DUMP
        val forced = state.value.forcedBridgeTier?.takeIf { it in shizukuTiers }
        // 调试切到本地前先还原。Shizuku 已离线时保留账本，升级时再恢复。
        if (local && !wasLocal && shizukuReady && current != null) recover()
        disconnect()
        if (wasLocal && !local) recover(ledger.staleKeys)
        val levels = buildList {
            if (!local && shizukuReady) {
                addAll(shizukuTiers.drop(first).filter { forced == null || it == forced })
            }
            if (local || (wasLocal && state.value.dumpPermissionGranted && forced == null)) add(BridgeTier.LOCAL_DUMP)
        }
        for (tier in levels) {
            try {
                logs.write("通道", "尝试 $tier")
                val bridge = platform.bridge(tier)
                current = bridge
                bridge.connect(listener(bridge))
                if (tier != BridgeTier.LOCAL_DUMP) ledger.sync(bridge)
                val initial = bridge.snapshots()
                state.value = state.value.copy(bridgeTier = tier)
                logs.write("通道", "已连接 $tier")
                if (tier == BridgeTier.LOCAL_DUMP) {
                    ledger.markStale()
                    opErrors = emptyMap()
                    if (!shizukuReady) {
                        logs.write("通道", "Shizuku 未运行，已切换至持久 DUMP 应急模式（仅支持左右耳/静音，多应用同播需 Shizuku 或播放器内置开关）")
                    }
                }
                // 只切换播放信息来源时保留同一会话的 DSP，避免短暂恢复双声道。
                updateStreams(initial, retry = !wasLocal && tier != BridgeTier.LOCAL_DUMP)
                return
            } catch (error: Throwable) {
                logs.write("通道", "$tier 连接失败", DevLogLevel.WARN, error)
                disconnect()
            }
        }
        stop()
        error("音频通道不可用，请查看开发者日志")
    }

    private fun schedulePoll(bridge: PrivilegedAudioBridge) {
        val tag = if (bridge.tier == BridgeTier.LOCAL_DUMP) "DUMP" else "L3"
        val interval = if (streams.any { it.playerState == STARTED }) 2000L else 5000L
        if (pollIntervalMs != interval) {
            logs.write(tag, "播放流轮询间隔 ${interval}ms，活跃=${interval == 2000L}")
            pollIntervalMs = interval
        }
        poll?.cancel()
        poll = scope.launch {
            delay(interval)
            event { if (current === bridge) pollOnce(bridge) }
        }
    }

    private fun cancelHintRefresh() {
        hintRefresh?.cancel()
        hintRefresh = null
    }

    fun playbackHintChanged() = event {
        val bridge = current?.takeIf { it.tier in pollingTiers } ?: return@event
        hintRefresh?.cancel()
        hintRefresh = scope.launch {
            delay(80)
            val pending = coroutineContext.job
            event {
                if (current === bridge && hintRefresh === pending) {
                    hintRefresh = null
                    pollOnce(bridge)
                }
            }
        }
    }

    private suspend fun pollOnce(bridge: PrivilegedAudioBridge) {
        try {
            val next = bridge.snapshots()
            if (next != streams) {
                updateStreams(next)
                return
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            val tag = if (bridge.tier == BridgeTier.LOCAL_DUMP) "DUMP" else "L3"
            logs.write(tag, "读取播放流失败", DevLogLevel.WARN, error)
            if (bridge.tier == BridgeTier.LOCAL_DUMP && !platform.dumpPermissionGranted()) {
                refreshNow()
                return
            }
        }
        schedulePoll(bridge)
    }

    private fun media() = streams.filter {
        it.uid != platform.ownUid && it.playerState in setOf(STARTED, PAUSED) &&
            it.usage in setOf(0, 1, 12, 14)
    }

    private fun logStreamChanges(before: List<PlaybackStreamSnapshot>, after: List<PlaybackStreamSnapshot>) {
        fun PlaybackStreamSnapshot.key() = Triple(piid, uid, sessionId)
        val old = before.associateBy { it.key() }
        val next = after.associateBy { it.key() }
        val changes = (old.keys + next.keys).mapNotNull { key ->
            val previous = old[key]
            val stream = next[key]
            if (previous?.playerState == stream?.playerState) return@mapNotNull null
            val item = stream ?: checkNotNull(previous)
            val name = state.value.apps.firstOrNull { it.uid == item.uid }?.appName
                ?: platform.resolve(item.uid)?.appName ?: "UID"
            val status = when (stream?.playerState) {
                STARTED -> "STARTED"
                PAUSED -> "PAUSED"
                else -> "REMOVED"
            }
            "$name(${item.uid}) sid=${item.sessionId} $status"
        }
        if (changes.isNotEmpty()) logs.write("播放流", changes.joinToString("，"))
    }

    private suspend fun updateStreams(
        next: List<PlaybackStreamSnapshot>, retry: Boolean = false, deviceChanged: Boolean = false,
    ) {
        val before = media()
        val previouslyPlaying = grouped().values.flatten().filter { it.playerState == STARTED }
            .map { it.uid to it.sessionId }.toSet()
        streams = next
        val active = media()
        val changed = before != active
        if (changed) logStreamChanges(before, active)
        if (changed) tracks = tracks.filter { t -> active.any { it.matches(t) } }
        val bridge = current
        if (bridge != null && bridge.tier in pollingTiers)
            schedulePoll(bridge)
        val needsTracks = active.any { stream ->
            if (stream.sessionId <= 0 || stream.playerType == AAUDIO) return@any true
            if (stream.playerState != STARTED) return@any false
            deviceChanged || (bridge?.tier in shizukuTiers && intents.values.any {
                it.uid == stream.uid && it.forceAppOpsMute && it.defaultRoute == ChannelRoute.MUTE
            })
        }
        if ((changed || retry) && needsTracks) diagnose()
        reconcile(retry, previouslyPlaying)
        if (deviceChanged) captureDiagnostics()
    }

    private fun diagnose() {
        try {
            val active = media()
            tracks = checkNotNull(current).tracks().filter { t -> active.any { it.matches(t) } }
            logs.write("AudioFlinger", "匹配音轨数=${tracks.size}")
        } catch (error: Throwable) {
            logs.write("AudioFlinger", "诊断失败", DevLogLevel.WARN, error)
            state.value = state.value.copy(statusBannerMessage = "音轨诊断失败，请查看日志")
        }
    }

    override fun runAudioFlingerDiagnostics() = event(true) {
        check(current != null) { "请先开启分流" }
        diagnose()
        reconcile()
        captureDiagnostics()
    }

    // dumpsys 可能耗时数秒，不占用播放回调和 DSP 自愈共用的锁。
    private fun captureDiagnostics() {
        val bridge = current ?: return
        val groups = grouped()
        val sessions = groups.values.flatten().map { it.sessionId }.filter { it > 0 }.toSet()
        capture?.cancel()
        capture = scope.launch {
            val result = try {
                Result.success(withContext(dumpDispatcher) { bridge.diagnosticDump(groups.keys, sessions) })
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Result.failure(error)
            }
            mutex.withLock {
                ensureActive()
                if (current !== bridge) return@withLock
                result.onSuccess { dump ->
                    diagnosticDump = dump.ifBlank { "未找到匹配的音频会话" }
                    logs.write("AudioFlinger", "原文诊断摘要已更新 ${dump.toByteArray().size} B")
                }.onFailure { error ->
                    logs.write("AudioFlinger", "原文诊断失败", DevLogLevel.WARN, error)
                    state.value = state.value.copy(statusBannerMessage = "原文诊断失败，请查看日志")
                }
                capture = null
                state.value = state.value.copy(isBusy = false)
            }
        }
    }

    private fun grouped(): Map<Int, List<PlaybackStreamSnapshot>> = media().map { stream ->
        if (stream.sessionId > 0) stream else {
            val sid = tracks.filter { stream.matches(it) && it.sessionId > 0 }
                .map { it.sessionId }.distinct().singleOrNull()
            if (sid == null) stream else stream.copy(sessionId = sid)
        }
    }.groupBy { it.uid }

    private val ManagedAppUiModel.managed get() =
        route != ChannelRoute.NORMAL || volumePercent < DEFAULT_VOLUME_PERCENT || isPreApproved

    private fun preferences(pkg: String, uid: Int) = (intents[pkg] ?: approved[pkg])?.takeIf { it.uid == uid }

    private fun rows(groups: Map<Int, List<PlaybackStreamSnapshot>>): List<ManagedAppUiModel> {
        val apps = linkedMapOf<String, InstalledAppEntry>()
        (approved + intents).values.forEach { record ->
            platform.resolve(record.uid, record.packageName)?.let { apps[it.packageName] = it }
        }
        groups.keys.filter { uid -> apps.values.none { it.uid == uid } }.forEach { uid ->
            platform.resolve(uid)?.let { apps[it.packageName] = it }
        }
        return apps.values.map { app ->
            val pkg = app.packageName
            val prefs = preferences(pkg, app.uid)
            val playing = groups[app.uid].orEmpty()
            val active = playing.any { it.playerState == STARTED }
            val ids = playing.map { it.sessionId }.filter { it > 0 }.distinct()
            val flags = tracks.filter { t -> playing.any { it.matches(t) } }.flatMap { it.flags }.toSet()
            val bypass = flags.any { it in setOf("DIRECT", "MMAP", "OFFLOAD") } ||
                playing.any { it.playerType == AAUDIO || it.sessionId <= 0 }
            val routing = prefs?.takeUnless { resetRoutes && pkg !in intents }
            val route = routing?.defaultRoute ?: ChannelRoute.NORMAL
            val volume = routing?.volumePercent ?: DEFAULT_VOLUME_PERCENT
            val health = ids.map(effects::health)
            ManagedAppUiModel(pkg, app.uid, app.appName, active, !active && playing.isNotEmpty(),
                approved[pkg]?.uid == app.uid, route, volume, prefs?.allowConcurrent == true, prefs?.forceAppOpsMute == true,
                ids, playing.map { playerName(it.playerType) }.distinct(), flags, bypass,
                when {
                    EffectHealth.PREEMPTED in health -> EffectHealth.PREEMPTED
                    EffectHealth.ERROR in health -> EffectHealth.ERROR
                    bypass && (route != ChannelRoute.NORMAL || volume < DEFAULT_VOLUME_PERCENT) -> EffectHealth.BYPASSED_DIRECT
                    EffectHealth.ACTIVE in health -> EffectHealth.ACTIVE
                    EffectHealth.PAUSED_GRACE in health -> EffectHealth.PAUSED_GRACE
                    else -> EffectHealth.IDLE
                }, opErrors[pkg] ?: ids.firstNotNullOfOrNull(effects::error))
        }.sortedWith(compareByDescending<ManagedAppUiModel> { it.managed }
            .thenBy { it.appName.lowercase() }.thenBy { it.packageName })
    }

    private fun render(groups: Map<Int, List<PlaybackStreamSnapshot>> = grouped()) {
        val apps = rows(groups)
        state.value = state.value.copy(apps = apps,
            hasPreemptedEffect = apps.any { it.effectHealth == EffectHealth.PREEMPTED })
    }

    private suspend fun reconcile(
        retry: Boolean = false, previouslyPlaying: Set<Pair<Int, Int>>? = null, quiet: Boolean = false,
    ) {
        val bridge = current ?: return render()
        val groups = grouped()
        val apps = rows(groups)
        val targets = mutableMapOf<Int, EffectTarget>()
        for (app in apps) {
            val gains = targetGains(app.route, app.volumePercent) ?: continue
            app.activeSessionIds.forEach { id ->
                val active = groups[app.uid].orEmpty().any { it.sessionId == id && it.playerState == STARTED }
                targets[id] = EffectTarget(app.uid, gains, active)
            }
        }
        val started = previouslyPlaying != null && apps.any { app ->
            app.managed && groups[app.uid].orEmpty().any {
                it.playerState == STARTED && (it.uid to it.sessionId) !in previouslyPlaying
            }
        }
        val wait = effects.reconcile(targets, platform.elapsedMs(), retry, checkPlaying = started, quiet = quiet) { callback ->
            event { if (effects.onEvent(callback)) reconcile() }
        }
        effectTimer?.cancel()
        effectTimer = wait?.let { scope.launch { delay(it); event { if (current === bridge) reconcile() } } }

        // 拖动音量不改变焦点或 AppOps，避免在预览期间触发账本写入。
        if (quiet || bridge.tier == BridgeTier.LOCAL_DUMP) return render(groups)
        val uids = apps.filter { it.allowConcurrentPlayback }.map { it.uid }.toSet()
        val external = configureFocus(bridge, uids)
        val desired = buildSet {
            for (app in apps) {
                if (!external && app.allowConcurrentPlayback) add(OpKey(app.packageName, app.uid, FOCUS))
                if (app.route == ChannelRoute.MUTE && app.forceAppOpsMuteOnBypass && app.isDirectOrOffload)
                    add(OpKey(app.packageName, app.uid, PLAY))
            }
        }
        opErrors = ledger.reconcile(bridge, desired, onConflict = ::clearPermissionIntent)
        render(groups)
    }

    private fun configureFocus(bridge: PrivilegedAudioBridge, approved: Set<Int>): Boolean {
        val enabled = state.value.preferExternalFocusPolicy && !policyFailed &&
            bridge.tier == BridgeTier.USER_SERVICE && approved.isNotEmpty()
        val wanted = if (enabled) approved else emptySet()
        if (configured != wanted) {
            val external = try {
                bridge.configureFocus(enabled, wanted) && enabled
            } catch (error: Throwable) {
                logs.write("焦点", "外部策略失败，切换 AppOps", DevLogLevel.WARN, error)
                false
            }
            if (enabled && !external) policyFailed = true
            configured = if (external) wanted else emptySet()
            val mode = if (external) FocusEngineMode.EXTERNAL_POLICY else FocusEngineMode.APPOPS_FALLBACK
            logs.write("焦点", "模式=$mode 同播=$approved")
            state.value = state.value.copy(focusEngineMode = mode)
        }
        return state.value.focusEngineMode == FocusEngineMode.EXTERNAL_POLICY
    }

    private fun change(pkg: String, uid: Int, edit: (PreApprovedAppRecord) -> PreApprovedAppRecord) = event {
        check(platform.resolve(uid, pkg) != null) { "应用 UID 已变化" }
        val before = preferences(pkg, uid)
        val record = edit(before ?: PreApprovedAppRecord(pkg, uid, ChannelRoute.NORMAL, false, false))
        approved[pkg]?.takeIf { it.uid == uid }?.let { preset ->
            // 并发切换路由或权限时，未提交的滑块预览只保留在内存中。
            saveApproved(approved + (pkg to record.copy(volumePercent = preset.volumePercent)))
        }
        intents[pkg] = record
        if (current?.tier in shizukuTiers && record.forceAppOpsMute && record.defaultRoute == ChannelRoute.MUTE &&
            media().any { it.uid == uid && it.playerState == STARTED }) diagnose()
        reconcile(retry = record == before)
    }

    private suspend fun saveApproved(next: Map<String, PreApprovedAppRecord>) {
        store.saveApprovals(next.values)
        approved.clear()
        approved.putAll(next)
    }

    override fun setAppRoute(packageName: String, uid: Int, route: ChannelRoute) =
        change(packageName, uid) { it.copy(defaultRoute = route) }

    override fun setAppVolume(packageName: String, uid: Int, volumePercent: Int, commit: Boolean) = event {
        val app = checkNotNull(platform.resolve(uid, packageName)) { "应用 UID 已变化" }
        val clamped = volumePercent.coerceIn(0, 100)
        val before = preferences(packageName, uid)
        val record = before?.copy(volumePercent = clamped)
            ?: PreApprovedAppRecord(packageName, uid, ChannelRoute.NORMAL, false, false, clamped)
        if (commit) {
            approved[packageName]?.takeIf { it.uid == uid }?.let { preset ->
                saveApproved(approved + (packageName to preset.copy(volumePercent = clamped)))
            }
        }
        intents[packageName] = record
        if (commit) logs.write("音量", "${app.appName}($uid) 音量=${clamped}% (${volumePercentToGainDb(clamped)}dB)")
        reconcile(retry = false, quiet = !commit)
    }

    override fun setAllowConcurrent(packageName: String, uid: Int, allow: Boolean) =
        change(packageName, uid) { it.copy(allowConcurrent = allow) }

    override fun setForceAppOpsMute(packageName: String, uid: Int, enable: Boolean) =
        change(packageName, uid) { it.copy(forceAppOpsMute = enable) }

    override fun addPreApprovedApp(app: InstalledAppEntry, defaultRoute: ChannelRoute, allowConcurrent: Boolean) = event {
        check(platform.resolve(app.uid, app.packageName) != null) { "应用已卸载" }
        val record = PreApprovedAppRecord(app.packageName, app.uid, defaultRoute, allowConcurrent, false)
        saveApproved(approved + (app.packageName to record))
        intents[app.packageName] = record
        reconcile()
    }

    override fun removePreApprovedApp(packageName: String) = event {
        saveApproved(approved - packageName)
        intents.remove(packageName)
        reconcile()
    }

    override fun setForcedBridgeTier(tier: BridgeTier?) = event(true) {
        state.value = state.value.copy(forcedBridgeTier = tier?.takeUnless { it == BridgeTier.UNAVAILABLE })
        if (state.value.serviceRunning) {
            detect()
            connect()
        }
    }

    override fun setPreferExternalFocusPolicy(prefer: Boolean) = event(true) {
        state.value = state.value.copy(preferExternalFocusPolicy = prefer)
        policyFailed = false
        configured = null
        reconcile()
    }

    fun devicesChanged(detail: String) = event {
        logs.write("设备", detail)
        reconnect?.cancel()
        val bridge = current ?: return@event
        reconnect = scope.launch {
            delay(300)
            event refresh@{
                if (current !== bridge) return@refresh
                tracks = emptyList()
                val next = try {
                    bridge.snapshots()
                } catch (error: Exception) {
                    failed(bridge, false, error.stackTraceToString())
                    return@refresh
                }
                updateStreams(next, retry = true, deviceChanged = true)
            }
        }
    }

    private fun clearPermissionIntent(key: OpKey) {
        val record = intents[key.pkg]?.takeIf { it.uid == key.uid } ?: return
        intents[key.pkg] = when (key.op) {
            FOCUS -> record.copy(allowConcurrent = false)
            PLAY -> record.copy(forceAppOpsMute = false)
            else -> return
        }
    }

    private suspend fun recover(keys: Set<OpKey> = ledger.entries.map { it.key }.toSet()) {
        if (keys.isEmpty() || !detect()) return
        for (tier in shizukuTiers) {
            if (ledger.entries.none { it.key in keys }) break
            val existing = current?.takeIf { it.tier == tier }
            var temporary: PrivilegedAudioBridge? = null
            try {
                logs.write("AppOps", "尝试通过 $tier 恢复账本")
                val bridge = existing ?: platform.bridge(tier).also {
                    temporary = it
                    it.connectForRecovery()
                }
                opErrors = ledger.restore(bridge, keys, ::clearPermissionIntent)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                logs.write("AppOps", "$tier 恢复通道失败", DevLogLevel.WARN, error)
            } finally {
                runCatching { temporary?.disconnect() }
                    .onFailure { logs.write("AppOps", "$tier 恢复通道关闭失败", DevLogLevel.WARN, it) }
            }
        }
        current?.let { bridge ->
            runCatching { ledger.sync(bridge) }
                .onFailure { logs.write("AppOps", "回滚表同步失败", DevLogLevel.WARN, it) }
        }
    }

    override fun recoverStaleLedgerOnly() = event(true) {
        val stale = ledger.staleKeys
        if (stale.isEmpty()) return@event
        check(current?.tier != BridgeTier.LOCAL_DUMP) { "请先激活 Shizuku 并退出持久 DUMP 模式，再恢复账本" }
        stale.forEach(::clearPermissionIntent)
        recover(stale)
        render()
        current?.let { bridge ->
            if (stale.any { it.op == FOCUS }) {
                configureFocus(bridge, state.value.apps.filter { it.allowConcurrentPlayback }.map { it.uid }.toSet())
            }
        }
    }

    private suspend fun stop() {
        val running = state.value.serviceRunning || startPending
        startPending = false
        effectTimer?.cancel()
        reconnect?.cancel()
        cancelHintRefresh()
        poll?.cancel()
        effects.reconcile(emptyMap(), platform.elapsedMs(), false) {}
        intents.clear()
        streams = emptyList()
        tracks = emptyList()
        resetRoutes = true
        try {
            if (current?.tier == BridgeTier.LOCAL_DUMP) disconnect()
            runCatching { current?.configureFocus(false, emptySet()) }
                .onFailure { logs.write("焦点", "注销失败", DevLogLevel.WARN, it) }
            recover()
        } finally {
            ledger.markStale()
            disconnect()
            state.value = state.value.copy(serviceRunning = false)
            if (running) platform.stopForeground()
            logs.write("服务", "已停止，剩余账本=${ledger.entries.size}")
            render()
        }
    }

    override fun restoreAllAndStop() = event(true) { stop() }
    override fun clearDevLogs() = event {
        capture?.cancel()
        capture = null
        diagnosticDump = null
        logs.clear()
    }

    override fun buildDiagnosticReport(): String {
        return logs.buildDiagnosticReport(state.value, ledger.entries, media(), tracks, batteryOptimizationIgnored(), diagnosticDump)
    }

    override fun exportDiagnosticReportFile(): Uri? = try {
        platform.export(buildDiagnosticReport())
    } catch (error: Exception) {
        logs.write("日志", "导出失败", DevLogLevel.ERROR, error)
        null
    }

    override suspend fun loadInstalledApps(includeSystem: Boolean) =
        withContext(Dispatchers.IO) { platform.installed(includeSystem) }
}
