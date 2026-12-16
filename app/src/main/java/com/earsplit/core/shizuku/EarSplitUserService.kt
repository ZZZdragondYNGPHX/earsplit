package com.earsplit.core.shizuku

import android.os.IBinder
import android.os.ServiceManager
import android.util.Log
import com.earsplit.core.ledger.OpKey
import com.earsplit.core.ledger.restoreAppOp
import kotlin.system.exitProcess

class EarSplitUserService : IEarSplitUserService.Stub() {
    private val shell = ShellCommands(local = true)
    private var listener: IPlaybackSnapshotListener? = null
    private var playback: PlaybackBinder? = null
    private var policy: ExternalAudioFocusPolicyController? = null
    private var rollback = emptyList<AppOpRollbackParcel>()
    private val death = IBinder.DeathRecipient { destroy() }

    private fun log(message: String) {
        runCatching { listener?.onLog(message.take(32000)) }
            .onFailure { Log.w("EarSplit", message, it) }
    }

    private fun failure(focus: Boolean, error: Throwable) {
        val trace = error.stackTraceToString().take(32000)
        runCatching { listener?.onFailure(focus, trace) }.onFailure { Log.e("EarSplit", trace, it) }
    }

    @Synchronized
    override fun open(client: IPlaybackSnapshotListener) {
        check(listener == null)
        listener = client
        client.asBinder().linkToDeath(death, 0)
        tryHiddenApi(::log)
        try {
            val binder = PlaybackBinder(ServiceManager.getService("audio"),
                { client.onSnapshots(it) }, { failure(false, it) })
            playback = binder
            binder.register()
            log("L1 已注册播放回调，进程 uid=${android.os.Process.myUid()}")
        } catch (error: Throwable) {
            log(error.stackTraceToString())
            throw IllegalStateException(error.toString())
        }
    }

    override fun snapshots() = try {
        checkNotNull(playback).snapshots()
    } catch (error: Throwable) {
        log(error.stackTraceToString())
        throw IllegalStateException(error.toString())
    }

    @Synchronized
    override fun configureFocus(enabled: Boolean, approvedUids: IntArray): Boolean {
        try {
            if (!enabled) {
                policy?.close()
                policy = null
                return false
            }
            val controller = policy ?: ExternalAudioFocusPolicyController(
                checkNotNull(playback).audio, ::log, { failure(true, it) })
            policy = controller
            controller.configure(approvedUids.toSet())
            return true
        } catch (error: Throwable) {
            log("外部焦点策略失败\n${error.stackTraceToString()}")
            runCatching { policy?.close() }.onFailure { log(it.stackTraceToString()) }
            policy = null
            return false
        }
    }

    @Synchronized
    override fun syncRollback(entries: List<AppOpRollbackParcel>) {
        rollback = entries.toList()
    }

    override fun diagnosticDump(uids: IntArray, sessionIds: IntArray) =
        shell.diagnosticDump(uids.toSet(), sessionIds.toSet())

    override fun readMode(pkg: String, uid: Int, op: String) = shell.read(pkg, uid, op)

    @Synchronized
    override fun writeMode(pkg: String, uid: Int, op: String, mode: String) {
        check(rollback.any { it.packageName == pkg && it.uid == uid && it.opName == op })
        shell.write(pkg, uid, op, mode)
    }

    @Synchronized
    override fun close() {
        runCatching { playback?.close() }.onFailure { log(it.stackTraceToString()) }
        runCatching { policy?.close() }.onFailure { log(it.stackTraceToString()) }
        listener?.asBinder()?.unlinkToDeath(death, 0)
        listener = null
        playback = null
        policy = null
        rollback = emptyList()
    }

    @Synchronized
    override fun destroy() {
        try {
            rollback.forEach {
                runCatching {
                    val key = OpKey(it.packageName, it.uid, it.opName)
                    restoreAppOp(key, it.originalMode, shell.packageUid(key.pkg, key.uid),
                        read = { shell.read(key.pkg, key.uid, key.op) },
                        write = { mode ->
                            shell.write(key.pkg, key.uid, key.op, mode)
                            Log.i("EarSplit", "主进程退出，已回滚 $key")
                        },
                        warn = { message -> Log.w("EarSplit", message) })
                }.onFailure { error -> Log.e("EarSplit", "回滚失败 $it", error) }
            }
            close()
        } finally {
            exitProcess(0)
        }
    }
}
