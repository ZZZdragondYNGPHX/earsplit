package com.earsplit.service

import android.net.Uri
import com.earsplit.core.shizuku.PrivilegedAudioBridge
import com.earsplit.model.*

data class ShizukuStatus(val available: Boolean, val granted: Boolean, val version: String?)

interface RoutingPlatform {
    val ownUid: Int
    fun elapsedMs(): Long
    fun isIgnoringBatteryOptimizations(): Boolean
    fun notificationPermissionGranted(): Boolean = true
    fun dumpPermissionGranted(): Boolean = false
    fun grantPersistentDumpPermission(): String
    fun shizuku(): ShizukuStatus
    fun requestPermission()
    fun startForeground()
    fun stopForeground()
    fun bridge(tier: BridgeTier): PrivilegedAudioBridge
    // 仅确认包不存在时返回 null，通信异常向上传递。
    fun packageUid(pkg: String): Int?
    fun resolve(uid: Int, pkg: String? = null): InstalledAppEntry?
    fun installed(includeSystem: Boolean): List<InstalledAppEntry>
    fun export(report: String): Uri
}
