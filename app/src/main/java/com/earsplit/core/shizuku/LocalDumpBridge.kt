package com.earsplit.core.shizuku

import android.os.ParcelFileDescriptor
import android.os.ServiceManager
import com.earsplit.core.logging.DevLogStore
import com.earsplit.core.monitor.DumpsysAudioParser
import com.earsplit.model.BridgeTier
import com.earsplit.model.DevLogLevel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

internal class LocalDumpBridge(
    private val logs: DevLogStore,
    private val permissionGranted: () -> Boolean,
) : PrivilegedAudioBridge {
    override val tier = BridgeTier.LOCAL_DUMP

    override suspend fun connect(events: BridgeEvents) {
        check(permissionGranted()) { "未授予持久 DUMP 权限" }
        tryHiddenApi { logs.write("DUMP", it, DevLogLevel.WARN) }
    }

    private fun dump(name: String): String {
        check(permissionGranted()) { "未授予持久 DUMP 权限" }
        val now = System.nanoTime()
        val blockedUntil = backoffUntil[name]
        if (blockedUntil != null && now < blockedUntil) {
            throw TimeoutException("$name dump 处于超时退避期，请稍后重试")
        }
        val deadline = now + TimeUnit.SECONDS.toNanos(3)
        fun remaining() = (deadline - System.nanoTime()).coerceAtLeast(0)
        val (readEnd, writeEnd) = ParcelFileDescriptor.createPipe()
        // 同步 dump 可能填满管道。先并发排空，写入返回后关闭写端再等 EOF。
        return readEnd.use {
            writeEnd.use {
                val reader = try {
                    workers.submit<String> {
                        ParcelFileDescriptor.AutoCloseInputStream(readEnd).bufferedReader().use { it.readText() }
                    }
                } catch (error: RejectedExecutionException) {
                    throw IllegalStateException("$name dump 线程繁忙，请稍后重试", error)
                }
                try {
                    val writer = try {
                        workers.submit {
                            val binder = checkNotNull(ServiceManager.getService(name)) { "无法访问 $name" }
                            binder.dump(writeEnd.fileDescriptor, emptyArray())
                        }
                    } catch (error: RejectedExecutionException) {
                        throw IllegalStateException("$name dump 线程繁忙，请稍后重试", error)
                    }
                    try {
                        writer.get(remaining(), TimeUnit.NANOSECONDS)
                    } finally {
                        writer.cancel(true)
                        writeEnd.close()
                    }
                    val text = reader.get(remaining(), TimeUnit.NANOSECONDS)
                    if (text.trimStart().startsWith("Permission Denial", ignoreCase = true)) {
                        throw SecurityException(text.take(500))
                    }
                    check(text.isNotBlank()) { "$name dump 为空" }
                    backoffUntil.remove(name)
                    text
                } catch (error: ExecutionException) {
                    throw error.cause ?: error
                } catch (error: TimeoutException) {
                    val cooldownSeconds = if (name == "media.audio_flinger") 10L else 5L
                    backoffUntil[name] = System.nanoTime() + TimeUnit.SECONDS.toNanos(cooldownSeconds)
                    throw TimeoutException("$name dump 超时 3000ms").apply { initCause(error) }
                } finally {
                    reader.cancel(true)
                }
            }
        }
    }

    private fun flinger(): String = try {
        dump("media.audio_flinger")
    } catch (error: Exception) {
        logs.write("DUMP", "AudioFlinger 不可用，仅使用 audio 播放信息", DevLogLevel.WARN, error)
        ""
    }

    override fun snapshots() = DumpsysAudioParser.parseAudio(dump("audio"))
    override fun tracks() = DumpsysAudioParser.parseAudioFlinger(flinger())
    override fun diagnosticDump(uids: Set<Int>, sessionIds: Set<Int>): String {
        if (uids.isEmpty() && sessionIds.isEmpty()) return ""
        return DumpsysAudioParser.diagnosticDump(dump("audio"), flinger(), uids, sessionIds)
    }

    private fun unsupported(): Nothing =
        throw UnsupportedOperationException("持久 DUMP 模式不支持修改 AppOps，请激活 Shizuku")

    override fun read(pkg: String, uid: Int, op: String) = unsupported()
    override fun write(pkg: String, uid: Int, op: String, mode: String) = unsupported()
    override fun disconnect() = Unit

    private companion object {
        // Binder 调用可能不响应中断。限制并发并配超时退避，避免故障期间耗尽工作线程。
        val backoffUntil = ConcurrentHashMap<String, Long>()
        val workers = ThreadPoolExecutor(0, 4, 30, TimeUnit.SECONDS, SynchronousQueue()) { task ->
            Thread(task, "EarSplit-dump").apply { isDaemon = true }
        }
    }
}
