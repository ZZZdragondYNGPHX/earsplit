package com.earsplit.core.shizuku

import com.earsplit.core.ledger.*
import com.earsplit.core.monitor.DumpsysAudioParser
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuRemoteProcess
import java.util.concurrent.TimeoutException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private val modes = setOf("allow", "ignore", "deny", "default", "foreground")
internal class UnknownModeException(value: String) : IllegalStateException("AppOps 模式无法识别：${value.take(300)}")

internal fun originalMode(mode: String) =
    mode.trim().lowercase().takeIf { it in modes } ?: throw UnknownModeException(mode)

internal fun parseMode(output: String, op: String): String {
    // Uid mode 是共享 UID 的覆盖值，不能当作包级原值。
    fun value(label: String) = Regex("""(?im)^[ \t]*(?:$label):[ \t]*([^;\r\n]*)""")
        .find(output)?.groupValues?.get(1)
    return originalMode(value("$op|android:${op.lowercase()}") ?: value("Default mode")
        ?: throw UnknownModeException(output))
}

internal fun parsePackageUid(output: String, pkg: String): Int? {
    val row = Regex("""package:(\S+)\s+uid:(\d+)""")
    return output.lineSequence().filter(String::isNotBlank).map {
        val (name, uid) = checkNotNull(row.matchEntire(it.trim())) { "无法识别包 UID：$it" }.destructured
        name to uid.toInt()
    }.filter { it.first == pkg }.map { it.second }.toList().let {
        check(it.size <= 1) { "包 UID 不唯一：$pkg" }
        it.singleOrNull()
    }
}

internal class ShellCommands(private val local: Boolean = false) {
    private fun start(args: Array<String>): Process {
        if (local) return ProcessBuilder(*args).start()
        // 13.1.5 的私有 Java 方法，不依赖 Android 非 SDK 接口。
        val method = Shizuku::class.java.getDeclaredMethod("newProcess",
            Array<String>::class.java, Array<String>::class.java, String::class.java)
        method.isAccessible = true
        return method.invoke(null, args, null, null) as Process
    }

    private fun execute(vararg command: String) = collect(start(arrayOf(*command)), command.joinToString(" "))

    internal fun collect(process: Process, command: String, timeoutMs: Long = 3000): String {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        fun remaining() = (deadline - System.nanoTime()).coerceAtLeast(0)
        fun drain(read: () -> String) = FutureTask(read).also {
            thread(isDaemon = true, name = "EarSplit-shell") { it.run() }
        }
        var stdout: FutureTask<String>? = null
        var stderr: FutureTask<String>? = null
        try {
            stdout = drain { process.inputStream.bufferedReader().use { it.readText() } }
            stderr = drain { process.errorStream.bufferedReader().use { it.readText() } }
            val exited = if (process is ShizukuRemoteProcess)
                process.waitForTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            else process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!exited) throw TimeoutException()
            val result = stdout.get(remaining(), TimeUnit.NANOSECONDS)
            val error = stderr.get(remaining(), TimeUnit.NANOSECONDS)
            check(process.exitValue() == 0 && !result.startsWith("Error") &&
                !result.contains("Permission Denial") && error.isBlank()) {
                "$command 失败 $error ${result.take(300)}"
            }
            return result
        } catch (error: TimeoutException) {
            // ShizukuRemoteProcess 仅覆写 destroy() 通知远端终止；先调 destroy() 再强杀本地回退并取消读取线程。
            runCatching { process.destroy() }
            if (process !is ShizukuRemoteProcess) runCatching { process.destroyForcibly() }
            stdout?.cancel(true)
            stderr?.cancel(true)
            throw TimeoutException("$command 超时 ${timeoutMs}ms").apply { initCause(error) }
        } finally {
            runCatching { process.destroy() }
            runCatching { process.inputStream.close() }
            runCatching { process.errorStream.close() }
            runCatching { process.outputStream.close() }
        }
    }

    fun grantDump(pkg: String, uid: Int): String {
        require(uid >= 0 && pkg.matches(Regex("""[A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z][A-Za-z0-9_]*)+"""))) {
            "DUMP 授权目标无效"
        }
        return execute("pm", "grant", "--user", (uid / 100000).toString(), pkg, "android.permission.DUMP")
    }

    fun audio() = DumpsysAudioParser.parseAudio(execute("dumpsys", "audio"))
    fun tracks() = DumpsysAudioParser.parseAudioFlinger(execute("dumpsys", "media.audio_flinger"))

    fun diagnosticDump(uids: Set<Int>, sessionIds: Set<Int>): String {
        if (uids.isEmpty() && sessionIds.isEmpty()) return ""
        return DumpsysAudioParser.diagnosticDump(
            execute("dumpsys", "audio"), execute("dumpsys", "media.audio_flinger"), uids, sessionIds,
        )
    }

    private fun args(pkg: String, uid: Int, op: String): Array<String> {
        require(pkg.matches(Regex("[a-zA-Z0-9_.]+")) && uid >= 0 && op in setOf(FOCUS, PLAY))
        return arrayOf("--user", (uid / 100000).toString(), pkg, op)
    }

    fun packageUid(pkg: String, uid: Int): Int? {
        require(pkg.matches(Regex("[a-zA-Z0-9_.]+")) && uid >= 0)
        return parsePackageUid(execute("cmd", "package", "list", "packages", "-U",
            "--user", (uid / 100000).toString(), pkg), pkg)
    }

    fun read(pkg: String, uid: Int, op: String) =
        parseMode(execute("cmd", "appops", "get", *args(pkg, uid, op)), op)

    fun write(pkg: String, uid: Int, op: String, mode: String) {
        require(mode in modes)
        check(packageUid(pkg, uid) == uid) { "写入前 UID 已变化或包不存在：$pkg uid=$uid" }
        val result = execute("cmd", "appops", "set", *args(pkg, uid, op), mode)
        check(result.isBlank()) { "AppOps 写入返回 $result" }
    }
}
