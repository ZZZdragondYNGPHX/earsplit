package com.earsplit.core.ledger

import com.earsplit.core.logging.DevLogStore
import com.earsplit.core.shizuku.PrivilegedAudioBridge
import com.earsplit.core.shizuku.originalMode
import com.earsplit.model.DevLogLevel
import kotlinx.coroutines.CancellationException

data class OpKey(val pkg: String, val uid: Int, val op: String)
internal val LedgerEntry.key get() = OpKey(packageName, uid, opName)

private fun OpKey.invalidReason(currentUid: Int?): String? = when (currentUid) {
    uid -> null
    null -> "应用已卸载，跳过失效记录 $this"
    else -> "UID 已变化，当前 UID=$currentUid，跳过失效记录 $this"
}

// 主进程和死亡回滚共享判定。查询异常必须交给调用方保留账本。
internal fun restoreAppOp(
    key: OpKey, original: String, currentUid: Int?,
    read: () -> String, write: (String) -> Unit, warn: (String) -> Unit,
    onConflict: (OpKey) -> Unit = {},
) {
    key.invalidReason(currentUid)?.let {
        warn(it)
        return
    }
    val before = originalMode(original)
    val current = originalMode(read())
    when (current) {
        before -> Unit
        "ignore" -> write(before)
        else -> {
            warn("保留用户设置 $key original=$before current=$current managed=ignore")
            onConflict(key)
        }
    }
}

internal class AppOpsLedger(
    private val store: LedgerStore,
    private val logs: DevLogStore,
    private val packageUid: (String) -> Int?,
) {
    @Volatile var entries = emptyList<LedgerEntry>()
        private set
    private val applied = mutableSetOf<OpKey>()
    val staleKeys get() = entries.map { it.key }.filterNotTo(mutableSetOf()) { it in applied }
    val staleCount get() = entries.count { it.key !in applied }

    suspend fun load() {
        entries = store.entries()
        // 包管理器可独立确认的失效项无需等待 Shizuku 连接。
        for (entry in entries) {
            try {
                val reason = entry.key.invalidReason(packageUid(entry.packageName)) ?: continue
                forget(entry)
                logs.write("AppOps", reason, DevLogLevel.WARN)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                logs.write("AppOps", "失效检查失败，保留 ${entry.key}", DevLogLevel.ERROR, error)
            }
        }
    }

    private suspend fun forget(entry: LedgerEntry) {
        store.forget(entry)
        entries = entries - entry
    }

    fun sync(bridge: PrivilegedAudioBridge) = bridge.syncRollback(entries)

    suspend fun reconcile(
        bridge: PrivilegedAudioBridge,
        desired: Set<OpKey>,
        onConflict: (OpKey) -> Unit = {},
    ): Map<String, String> {
        val failures = restore(bridge, entries.map { it.key }.toSet() - desired, onConflict).toMutableMap()
        for (key in desired) {
            // 已记账但未确认成功的写入只能先恢复，不能按当前意图盲目重写。
            if (entries.any { it.key == key }) continue
            try {
                check(packageUid(key.pkg) == key.uid) { "应用已卸载或 UID 变化，跳过 $key" }
                val mode = originalMode(bridge.read(key.pkg, key.uid, key.op))
                logs.write("AppOps", "读取 $key original=$mode")
                val record = LedgerEntry(key.pkg, key.uid, key.op, mode, System.currentTimeMillis())
                store.record(record)
                entries = entries + record
                sync(bridge)
                check(packageUid(key.pkg) == key.uid) { "写入前 UID 已变化 $key" }
                bridge.write(key.pkg, key.uid, key.op, "ignore")
                applied += key
                logs.write("AppOps", "已写入 $key ignore")
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                failures[key.pkg] = error.toString()
                logs.write("AppOps", "操作失败 $key，保留已有记录", DevLogLevel.ERROR, error)
            }
        }
        return failures
    }

    suspend fun restore(
        bridge: PrivilegedAudioBridge, keys: Set<OpKey>, onConflict: (OpKey) -> Unit = {},
    ): Map<String, String> {
        val failures = mutableMapOf<String, String>()
        for (entry in entries) {
            val key = entry.key
            if (key !in keys) continue
            applied -= key
            try {
                restoreAppOp(key, entry.originalMode, packageUid(key.pkg),
                    read = { bridge.read(key.pkg, key.uid, key.op) },
                    write = { mode ->
                        sync(bridge)
                        check(packageUid(key.pkg) == key.uid) { "恢复前 UID 已变化 $key" }
                        bridge.write(key.pkg, key.uid, key.op, mode)
                        logs.write("AppOps", "已还原 $key $mode")
                    },
                    warn = { logs.write("AppOps", it, DevLogLevel.WARN) },
                    onConflict = onConflict)
                forget(entry)
                sync(bridge)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                failures[key.pkg] = error.toString()
                logs.write("AppOps", "恢复或同步失败 $key", DevLogLevel.ERROR, error)
            }
        }
        return failures
    }

    fun markStale() = applied.clear()
}
