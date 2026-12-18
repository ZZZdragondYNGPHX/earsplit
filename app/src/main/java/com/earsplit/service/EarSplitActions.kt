package com.earsplit.service

import android.net.Uri
import com.earsplit.model.*
import kotlinx.coroutines.flow.StateFlow

interface EarSplitActions {
    val uiState: StateFlow<EarSplitUiState>
    fun requestShizukuPermission()
    fun grantPersistentDumpPermission()
    fun refreshNow()
    fun startServiceAndConnect()
    fun setAppRoute(packageName: String, uid: Int, route: ChannelRoute)
    fun setAppVolume(packageName: String, uid: Int, volumePercent: Int, commit: Boolean = true)
    fun setAllowConcurrent(packageName: String, uid: Int, allow: Boolean)
    fun setForceAppOpsMute(packageName: String, uid: Int, enable: Boolean)
    fun addPreApprovedApp(
        app: InstalledAppEntry,
        defaultRoute: ChannelRoute = ChannelRoute.MUTE,
        allowConcurrent: Boolean = true,
    )
    fun removePreApprovedApp(packageName: String)
    fun restoreAllAndStop()
    fun recoverStaleLedgerOnly()
    fun setForcedBridgeTier(tier: BridgeTier?)
    fun setPreferExternalFocusPolicy(prefer: Boolean)
    fun runAudioFlingerDiagnostics()
    fun clearDevLogs()
    fun buildDiagnosticReport(): String
    fun exportDiagnosticReportFile(): Uri?
    suspend fun loadInstalledApps(includeSystem: Boolean = false): List<InstalledAppEntry>
}
