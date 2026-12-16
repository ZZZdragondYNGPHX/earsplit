package com.earsplit

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.earsplit.core.ledger.FocusLedgerStore
import com.earsplit.core.logging.DevLogStore
import com.earsplit.core.shizuku.*
import com.earsplit.model.*
import com.earsplit.service.*
import kotlinx.coroutines.*
import rikka.shizuku.Shizuku
import java.io.File

class EarSplitApplication : Application() {
    internal lateinit var coordinator: RoutingCoordinator
        private set
    val actions: EarSplitActions get() = coordinator

    override fun onCreate() {
        super.onCreate()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
        val logs = DevLogStore(filesDir, scope)
        coordinator = RoutingCoordinator(scope, AndroidPlatform(this, logs), FocusLedgerStore(this), logs)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) = coordinator.syncEnvironment()
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        Shizuku.addBinderReceivedListenerSticky { coordinator.syncEnvironment() }
        Shizuku.addBinderDeadListener { coordinator.syncEnvironment() }
        Shizuku.addRequestPermissionResultListener { code, result ->
            logs.write("Shizuku", "授权响应 code=$code result=$result")
            coordinator.syncEnvironment()
        }
    }
}

private class AndroidPlatform(private val context: Context, private val logs: DevLogStore) : RoutingPlatform {
    private val manager = context.packageManager
    override val ownUid = Process.myUid()
    override fun elapsedMs() = SystemClock.elapsedRealtime()
    override fun isIgnoringBatteryOptimizations() =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    override fun notificationPermissionGranted() = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    override fun dumpPermissionGranted() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.DUMP) == PackageManager.PERMISSION_GRANTED

    override fun grantPersistentDumpPermission() = ShellCommands().grantDump(context.packageName, ownUid)

    override fun shizuku(): ShizukuStatus = try {
        if (!Shizuku.pingBinder()) ShizukuStatus(false, false, null)
        else ShizukuStatus(true, Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED,
            "${Shizuku.getVersion()}.${Shizuku.getServerPatchVersion()}")
    } catch (error: Throwable) {
        logs.write("Shizuku", "状态读取失败", DevLogLevel.WARN, error)
        ShizukuStatus(false, false, null)
    }

    override fun requestPermission() {
        check(Shizuku.pingBinder()) { "请先启动 Shizuku" }
        Shizuku.requestPermission(1)
    }

    private val service get() = Intent(context, EarSplitForegroundService::class.java)
    override fun startForeground() {
        context.startForegroundService(service)
    }
    override fun stopForeground() {
        context.stopService(service)
    }

    override fun bridge(tier: BridgeTier): PrivilegedAudioBridge = when (tier) {
        BridgeTier.USER_SERVICE -> UserServiceBridge(context, logs)
        BridgeTier.DIRECT_BINDER -> DirectBinderBridge(logs)
        BridgeTier.SHELL_FALLBACK -> ShellFallbackBridge()
        BridgeTier.LOCAL_DUMP -> LocalDumpBridge(logs, ::dumpPermissionGranted)
        BridgeTier.UNAVAILABLE -> error("无可用通道")
    }

    private fun ApplicationInfo.entry() = InstalledAppEntry(packageName, uid, loadLabel(manager).toString(),
        flags and ApplicationInfo.FLAG_SYSTEM != 0)

    override fun packageUid(pkg: String): Int? = try {
        manager.getPackageUid(pkg, 0)
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    override fun resolve(uid: Int, pkg: String?): InstalledAppEntry? {
        if (uid == ownUid) return null
        val name = pkg ?: manager.getPackagesForUid(uid)?.firstOrNull() ?: return null
        return try {
            manager.getApplicationInfo(name, 0).takeIf { it.uid == uid }?.entry()
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    override fun installed(includeSystem: Boolean) = manager.getInstalledApplications(0)
        .filter { it.uid != ownUid && (includeSystem || it.flags and ApplicationInfo.FLAG_SYSTEM == 0) }
        .map { it.entry() }.sortedBy { it.appName.lowercase() }

    override fun export(report: String): android.net.Uri {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(dir, "earsplit-report-${System.currentTimeMillis()}.txt")
        file.writeText(report)
        return FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }
}
