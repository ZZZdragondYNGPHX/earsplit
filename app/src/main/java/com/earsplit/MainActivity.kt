package com.earsplit

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.earsplit.service.EarSplitActions
import com.earsplit.ui.EarSplitScreen
import com.earsplit.ui.theme.EarSplitTheme

class MainActivity : ComponentActivity() {
    private val actions: EarSplitActions
        get() = (application as EarSplitApplication).actions

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val startServiceNotificationLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
            ) { granted ->
                if (!granted) {
                    Toast.makeText(
                        this,
                        "通知权限未开启，运行中请在应用内点击「一键恢复全部」",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                actions.refreshNow()
                // 即使拒绝通知权限也不阻塞前台分流服务启动
                actions.startServiceAndConnect()
            }

            val standaloneNotificationLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
            ) { _ ->
                actions.refreshNow()
            }

            val startServiceWithNotificationCheck: () -> Unit = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    markNotificationPermissionRequested()
                    runCatching {
                        startServiceNotificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }.onFailure {
                        actions.startServiceAndConnect()
                    }
                } else {
                    actions.startServiceAndConnect()
                }
            }

            val requestNotificationPermission: () -> Unit = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val alreadyGranted = ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (alreadyGranted) {
                        actions.refreshNow()
                    } else if (
                        hasRequestedNotificationPermission() &&
                        !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
                    ) {
                        openNotificationSettings()
                    } else {
                        markNotificationPermissionRequested()
                        runCatching {
                            standaloneNotificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }.onFailure {
                            openNotificationSettings()
                        }
                    }
                } else {
                    openNotificationSettings()
                }
            }

            EarSplitTheme {
                EarSplitScreen(
                    actions = actions,
                    onStartService = startServiceWithNotificationCheck,
                    onRequestNotificationPermission = requestNotificationPermission,
                    onRequestBatteryOptimization = ::requestBatteryOptimization,
                    onOpenShizukuApp = ::openShizukuApp,
                    onOpenSoundSettings = ::openSoundSettings,
                    onOpenAppDetailsSettings = ::openAppDetailsSettings,
                )
            }
        }
    }

    private fun hasRequestedNotificationPermission(): Boolean =
        getSharedPreferences(UI_PREFS_NAME, MODE_PRIVATE)
            .getBoolean(KEY_NOTIFICATION_PERMISSION_REQUESTED, false)

    private fun markNotificationPermissionRequested() {
        getSharedPreferences(UI_PREFS_NAME, MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_NOTIFICATION_PERMISSION_REQUESTED, true)
            .apply()
    }

    private fun openNotificationSettings() {
        startFirstAvailableActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            },
            appDetailsSettingsIntent(),
            Intent(Settings.ACTION_SETTINGS),
        )
    }

    @SuppressLint("BatteryLife")
    private fun requestBatteryOptimization() {
        startFirstAvailableActivity(
            Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName"),
            ),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            appDetailsSettingsIntent(),
            Intent(Settings.ACTION_SETTINGS),
        )
    }

    private fun openShizukuApp() {
        val launchIntent = runCatching {
            packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
        }.getOrNull()
        val launched = launchIntent != null && runCatching {
            startActivity(launchIntent)
            true
        }.getOrDefault(false)

        if (!launched) {
            Toast.makeText(
                this,
                SHIZUKU_NOT_INSTALLED_MESSAGE,
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    private fun openSoundSettings() {
        startFirstAvailableActivity(
            Intent(Settings.ACTION_SOUND_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
    }

    private fun openAppDetailsSettings() {
        startFirstAvailableActivity(
            appDetailsSettingsIntent(),
            Intent(Settings.ACTION_SETTINGS),
        )
    }

    private fun appDetailsSettingsIntent(): Intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:$packageName"),
    )

    private fun startFirstAvailableActivity(vararg intents: Intent): Boolean {
        for (intent in intents) {
            val launched = runCatching {
                startActivity(intent)
                true
            }.getOrDefault(false)
            if (launched) return true
        }
        return false
    }

    private companion object {
        const val UI_PREFS_NAME = "earsplit_ui_prefs"
        const val KEY_NOTIFICATION_PERMISSION_REQUESTED = "notification_permission_requested"
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        const val SHIZUKU_NOT_INSTALLED_MESSAGE = "未检测到 Shizuku，请先安装最新版 Shizuku (v13.6.0+)"
    }
}
