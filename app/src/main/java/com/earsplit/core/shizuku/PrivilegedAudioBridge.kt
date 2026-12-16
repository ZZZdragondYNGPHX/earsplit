package com.earsplit.core.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import com.earsplit.BuildConfig
import com.earsplit.core.ledger.LedgerEntry
import com.earsplit.core.logging.DevLogStore
import com.earsplit.model.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper

interface BridgeEvents {
    fun snapshots(streams: List<PlaybackStreamSnapshot>)
    fun failure(focusOnly: Boolean, reason: String)
}

interface PrivilegedAudioBridge {
    val tier: BridgeTier
    suspend fun connect(events: BridgeEvents)
    suspend fun connectForRecovery() = connect(object : BridgeEvents {
        override fun snapshots(streams: List<PlaybackStreamSnapshot>) = Unit
        override fun failure(focusOnly: Boolean, reason: String) = Unit
    })
    fun snapshots(): List<PlaybackStreamSnapshot>
    fun tracks(): List<TrackDiagnostic>
    fun diagnosticDump(uids: Set<Int>, sessionIds: Set<Int>): String
    fun configureFocus(enabled: Boolean, approved: Set<Int>): Boolean = false
    fun read(pkg: String, uid: Int, op: String): String
    fun write(pkg: String, uid: Int, op: String, mode: String)
    fun syncRollback(entries: List<LedgerEntry>) {}
    fun disconnect()
}

internal open class ShellFallbackBridge : PrivilegedAudioBridge {
    private val shell = ShellCommands()
    override val tier = BridgeTier.SHELL_FALLBACK
    override suspend fun connect(events: BridgeEvents) = Unit
    override fun snapshots() = shell.audio()
    override fun tracks() = shell.tracks()
    override fun diagnosticDump(uids: Set<Int>, sessionIds: Set<Int>) = shell.diagnosticDump(uids, sessionIds)
    override fun read(pkg: String, uid: Int, op: String) = shell.read(pkg, uid, op)
    override fun write(pkg: String, uid: Int, op: String, mode: String) = shell.write(pkg, uid, op, mode)
    override fun disconnect() = Unit
}

internal class DirectBinderBridge(private val logs: DevLogStore) : ShellFallbackBridge() {
    override val tier = BridgeTier.DIRECT_BINDER
    private val appOps by lazy { AppOpsBinder() }
    private var binder: PlaybackBinder? = null
    private var service: IBinder? = null
    private var death: IBinder.DeathRecipient? = null

    override suspend fun connectForRecovery() {
        tryHiddenApi { logs.write("L2", it, DevLogLevel.WARN) }
    }

    private inline fun <T> viaBinder(action: AppOpsBinder.() -> T, fallback: () -> T): T {
        try {
            return appOps.action()
        } catch (error: Throwable) {
            if (error is UnknownModeException || (error !is Exception && error !is LinkageError)) throw error
            logs.write("L2", "AppOps Binder 不可用，降级至 L3", DevLogLevel.WARN, error)
            return fallback()
        }
    }

    override fun read(pkg: String, uid: Int, op: String) =
        viaBinder({ read(pkg, uid, op) }, { super.read(pkg, uid, op) })

    override fun write(pkg: String, uid: Int, op: String, mode: String) =
        viaBinder({ write(pkg, uid, op, mode) }, { super.write(pkg, uid, op, mode) })

    override suspend fun connect(events: BridgeEvents) {
        connectForRecovery()
        val remote = checkNotNull(SystemServiceHelper.getSystemService("audio"))
        service = remote
        death = IBinder.DeathRecipient { events.failure(false, "audio Binder 断开") }
        remote.linkToDeath(death!!, 0)
        binder = PlaybackBinder(ShizukuBinderWrapper(remote),
            { rows -> events.snapshots(rows.map { it.snapshot() }) },
            { events.failure(false, it.stackTraceToString()) })
        binder!!.register()
    }

    override fun snapshots() = checkNotNull(binder).snapshots().map { it.snapshot() }
    override fun disconnect() {
        try {
            binder?.close()
        } finally {
            death?.let { service?.unlinkToDeath(it, 0) }
        }
    }
}

internal class UserServiceBridge(context: Context, private val logs: DevLogStore) : ShellFallbackBridge() {
    override val tier = BridgeTier.USER_SERVICE
    private val args = Shizuku.UserServiceArgs(ComponentName(context, EarSplitUserService::class.java))
        .processNameSuffix("routing").version(BuildConfig.VERSION_CODE).daemon(false)
    private val bound = CompletableDeferred<IBinder>()
    private lateinit var events: BridgeEvents
    private var service: IEarSplitUserService? = null
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            bound.complete(binder)
        }

        override fun onServiceDisconnected(name: ComponentName) {
            bound.completeExceptionally(IllegalStateException("L1 绑定断开"))
            events.failure(false, "UserService 已断开")
        }
    }
    private val listener = object : IPlaybackSnapshotListener.Stub() {
        override fun onSnapshots(streams: List<PlaybackSnapshotParcel>) =
            events.snapshots(streams.map { it.snapshot() })
        override fun onLog(message: String) = logs.write("L1", message,
            if (message.startsWith("WARN ")) DevLogLevel.WARN else DevLogLevel.INFO)
        override fun onFailure(focusOnly: Boolean, reason: String) = events.failure(focusOnly, reason)
    }

    override suspend fun connect(events: BridgeEvents) {
        this.events = events
        Shizuku.bindUserService(args, connection)
        val binder = withTimeoutOrNull(4000) { bound.await() } ?: error("L1 绑定超时 4 秒")
        service = IEarSplitUserService.Stub.asInterface(binder)
        service!!.open(listener)
    }

    override fun snapshots() = service!!.snapshots().map { it.snapshot() }
    override fun diagnosticDump(uids: Set<Int>, sessionIds: Set<Int>) =
        service!!.diagnosticDump(uids.toIntArray(), sessionIds.toIntArray())
    override fun configureFocus(enabled: Boolean, approved: Set<Int>) =
        service!!.configureFocus(enabled, approved.toIntArray())

    override fun read(pkg: String, uid: Int, op: String): String = service!!.readMode(pkg, uid, op)
    override fun write(pkg: String, uid: Int, op: String, mode: String) =
        service!!.writeMode(pkg, uid, op, mode)

    override fun syncRollback(entries: List<LedgerEntry>) {
        service!!.syncRollback(entries.map {
            AppOpRollbackParcel(it.packageName, it.uid, it.opName, it.originalMode)
        })
    }

    override fun disconnect() {
        try {
            service?.close()
        } finally {
            bound.cancel()
            Shizuku.unbindUserService(args, connection, true)
        }
    }
}
