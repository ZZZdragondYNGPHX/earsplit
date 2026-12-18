package com.earsplit.model

import com.earsplit.core.audiofx.DEFAULT_VOLUME_PERCENT

enum class ChannelRoute { LEFT, NORMAL, RIGHT, MUTE }
enum class BridgeTier { USER_SERVICE, DIRECT_BINDER, SHELL_FALLBACK, LOCAL_DUMP, UNAVAILABLE }
enum class FocusEngineMode { EXTERNAL_POLICY, APPOPS_FALLBACK, INACTIVE }
enum class EffectHealth { IDLE, ACTIVE, PAUSED_GRACE, PREEMPTED, BYPASSED_DIRECT, ERROR }
enum class DevLogLevel { DEBUG, INFO, WARN, ERROR }

data class DevLogEntry(
    val id: Long, val timestampMs: Long, val formattedTime: String,
    val level: DevLogLevel, val tag: String, val message: String,
)

data class PlaybackStreamSnapshot(
    val piid: Int, val uid: Int, val pid: Int, val sessionId: Int,
    val playerState: Int, val playerType: Int, val usage: Int,
)

data class TrackDiagnostic(val sessionId: Int, val uid: Int, val pid: Int, val flags: Set<String>)

data class ManagedAppUiModel(
    val packageName: String,
    val uid: Int,
    val appName: String,
    val isCurrentlyPlaying: Boolean,
    val isPaused: Boolean,
    val isPreApproved: Boolean,
    val route: ChannelRoute,
    val volumePercent: Int = DEFAULT_VOLUME_PERCENT,
    val allowConcurrentPlayback: Boolean,
    val forceAppOpsMuteOnBypass: Boolean,
    val activeSessionIds: List<Int>,
    val playerTypes: List<String>,
    val trackFlags: Set<String>,
    val isDirectOrOffload: Boolean,
    val effectHealth: EffectHealth,
    val lastError: String?,
) {
    // 兼容按旧参数顺序构造的调用方，Kotlin 位置参数不能跳过中间的默认值。
    constructor(
        packageName: String, uid: Int, appName: String, isCurrentlyPlaying: Boolean, isPaused: Boolean,
        isPreApproved: Boolean, route: ChannelRoute, allowConcurrentPlayback: Boolean,
        forceAppOpsMuteOnBypass: Boolean, activeSessionIds: List<Int>, playerTypes: List<String>,
        trackFlags: Set<String>, isDirectOrOffload: Boolean, effectHealth: EffectHealth, lastError: String?,
    ) : this(packageName, uid, appName, isCurrentlyPlaying, isPaused, isPreApproved, route,
        DEFAULT_VOLUME_PERCENT, allowConcurrentPlayback, forceAppOpsMuteOnBypass, activeSessionIds,
        playerTypes, trackFlags, isDirectOrOffload, effectHealth, lastError)
}

data class InstalledAppEntry(
    val packageName: String, val uid: Int, val appName: String, val isSystemApp: Boolean,
)

data class EarSplitUiState(
    val shizukuAvailable: Boolean = false,
    val shizukuGranted: Boolean = false,
    val shizukuVersion: String? = null,
    val serviceRunning: Boolean = false,
    val bridgeTier: BridgeTier = BridgeTier.UNAVAILABLE,
    val forcedBridgeTier: BridgeTier? = null,
    val focusEngineMode: FocusEngineMode = FocusEngineMode.INACTIVE,
    val preferExternalFocusPolicy: Boolean = true,
    val apps: List<ManagedAppUiModel> = emptyList(),
    val unrecoveredLedgerCount: Int = 0,
    val hasPreemptedEffect: Boolean = false,
    val devLogs: List<DevLogEntry> = emptyList(),
    val statusBannerMessage: String? = null,
    val isBusy: Boolean = false,
    val notificationPermissionGranted: Boolean = true,
    val batteryOptimizationIgnored: Boolean = false,
    val dumpPermissionGranted: Boolean = false,
)
