package com.earsplit.core.logging

import android.os.Build
import com.earsplit.BuildConfig
import com.earsplit.core.ledger.LedgerEntry
import com.earsplit.model.*
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlinx.coroutines.channels.Channel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class DevLogStore(filesDir: File? = null, scope: CoroutineScope? = null) {
    private val buffer = ArrayDeque<DevLogEntry>(400)
    private val state = MutableStateFlow<List<DevLogEntry>>(emptyList())
    val logs = state.asStateFlow()
    private val format = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss.SSS").withZone(ZoneId.systemDefault())
    private var sequence = 0L
    private val dirty = Channel<Unit>(Channel.CONFLATED)
    @Volatile private var cleared = false

    init {
        if (filesDir != null) {
            val file = File(filesDir, "logs/earsplit-latest.log")
            requireNotNull(scope).launch(Dispatchers.IO) {
                var previous: List<String>? = null
                val temp = File(file.parentFile, "${file.name}.tmp")
                for (signal in dirty) {
                    delay(200)
                    try {
                        file.parentFile!!.mkdirs()
                        if (cleared) previous = emptyList()
                        if (previous == null) {
                            val tail = ArrayDeque<String>()
                            if (file.exists()) file.forEachLine {
                                if (tail.size == 200) tail.removeFirst()
                                tail.addLast(it)
                            }
                            previous = tail.toList()
                        }
                        val entries = logs.value
                        temp.bufferedWriter().use { writer ->
                            previous.takeLast(400 - entries.size).forEach { writer.appendLine(it) }
                            entries.forEach { writer.appendLine(it.line()) }
                        }
                        Files.move(temp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
                    } catch (error: Exception) {
                        android.util.Log.e("EarSplit", "日志写入失败", error)
                    }
                }
            }
        }
    }

    @Synchronized
    fun write(tag: String, message: String, level: DevLogLevel = DevLogLevel.INFO, error: Throwable? = null) {
        val now = System.currentTimeMillis()
        val detail = if (error == null) message else "$message\n${error.stackTraceToString()}"
        if (buffer.size == 400) buffer.removeFirst()
        buffer.addLast(DevLogEntry(++sequence, now, format.format(Instant.ofEpochMilli(now)), level, tag, detail))
        state.value = buffer.toList()
        dirty.trySend(Unit)
    }

    @Synchronized
    fun clear() {
        cleared = true
        buffer.clear()
        state.value = emptyList()
        dirty.trySend(Unit)
    }

    private fun DevLogEntry.line() = "$formattedTime ${level.name.first()}/$tag $message"

    fun buildDiagnosticReport(
        ui: EarSplitUiState, ledger: List<LedgerEntry>, streams: List<PlaybackStreamSnapshot>,
        tracks: List<TrackDiagnostic>, batteryOptimizationIgnored: Boolean?, diagnosticDump: String?,
    ) = buildString {
        appendLine("EarSplit ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine("Brand=${Build.BRAND} Model=${Build.MODEL} Hardware=${Build.HARDWARE} Board=${Build.BOARD}")
        appendLine("Android Release=${Build.VERSION.RELEASE} SDK_INT=${Build.VERSION.SDK_INT} Security Patch=${Build.VERSION.SECURITY_PATCH}")
        appendLine("Build Fingerprint=${Build.FINGERPRINT}")
        appendLine("BatteryOptimizationIgnored=${batteryOptimizationIgnored ?: "unknown"}")
        appendLine("Shizuku=${ui.shizukuVersion} available=${ui.shizukuAvailable} granted=${ui.shizukuGranted}")
        appendLine("Bridge=${ui.bridgeTier} forced=${ui.forcedBridgeTier} Focus=${ui.focusEngineMode} running=${ui.serviceRunning}")
        appendLine("AppOps 账本总数=${ledger.size} 残留=${ui.unrecoveredLedgerCount}")
        ledger.forEach { appendLine(it) }
        appendLine("托管应用与音效")
        ui.apps.forEach { appendLine(it) }
        appendLine("播放流与 AudioFlinger")
        streams.forEach { appendLine(it) }
        tracks.forEach { appendLine(it) }
        appendLine("AudioFlinger / Audio 原文诊断摘要")
        appendLine(diagnosticDump ?: "尚未抓取")
        appendLine("开发者日志")
        logs.value.forEach { appendLine(it.line()) }
    }
}
