package com.earsplit.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.earsplit.model.BridgeTier
import com.earsplit.model.DevLogLevel
import com.earsplit.model.EarSplitUiState
import com.earsplit.service.EarSplitActions
import com.earsplit.ui.components.AcousticHeroCard
import com.earsplit.ui.components.AddAppSheet
import com.earsplit.ui.components.AppRoutingCard
import com.earsplit.ui.components.DevLogsSheet
import com.earsplit.ui.components.PermissionGuideCard
import com.earsplit.ui.components.bridgeTierShortBadge
import com.earsplit.ui.theme.EarSplitShapes
import com.earsplit.ui.theme.EarSplitTheme
import kotlinx.coroutines.launch

private const val PREEMPTED_EFFECT_BANNER =
    "音效控制权已被系统音效或其他均衡器抢占，请在系统设置中关闭 DeepX / 空间音频 / 全息音频后重试。"

private const val CHANNEL_MECHANISM_NOTE =
    "物理单侧静音与独立衰减模式：左/右耳仅静音另一侧声道（非单声道混音）；单应用音量通过 DSP 衰减实现（0%–100%），100% 且「正常」时不挂载音效；「静音」会同时静音双侧声道。"

private const val FOCUS_POLICY_NOTE =
    "外部焦点策略生效时，已批准应用可同时发声且不打断音乐（来电/闹钟保持正常打断）；若降级为 AppOps 模式且某播放器拒播，请先关闭该应用的焦点屏蔽并先启动它。"

private const val ORIGIN_OS_TIP =
    "OriginOS 建议：关闭系统设置中的 DeepX / 空间音频 / 全息音频，并将 EarSplit 与 Shizuku 锁定后台且允许后台高耗电。"

@Composable
fun EarSplitScreen(
    actions: EarSplitActions,
    onStartService: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onOpenSoundSettings: () -> Unit,
    onOpenAppDetailsSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui by actions.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showAddAppSheet by rememberSaveable { mutableStateOf(false) }
    var showDevLogsSheet by rememberSaveable { mutableStateOf(false) }

    val hasWarnOrErrorLogs = remember(ui.devLogs) {
        ui.devLogs.any { it.level == DevLogLevel.WARN || it.level == DevLogLevel.ERROR }
    }
    val existingPreApprovedPackages = remember(ui.apps) {
        ui.apps.filter { it.isPreApproved }.map { it.packageName }.toSet()
    }

    val staleLedgerMessage = remember(ui.unrecoveredLedgerCount) {
        "检测到上次异常退出，有 ${ui.unrecoveredLedgerCount} 项系统音频权限未还原，建议立即一键恢复。"
    }
    val showGeneralStatusBanner =
        !ui.statusBannerMessage.isNullOrBlank() &&
            !(ui.unrecoveredLedgerCount > 0 && ui.statusBannerMessage == staleLedgerMessage)
    val focusUnavailableHint = when {
        ui.bridgeTier != BridgeTier.LOCAL_DUMP -> null
        ui.forcedBridgeTier == BridgeTier.LOCAL_DUMP && ui.shizukuAvailable && ui.shizukuGranted ->
            "当前已强制使用 DUMP 模式，请先切回自动通道以启用同播"
        else -> "需启动并授权 Shizuku 才能生效（当前为 DUMP 应急模式）"
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Expressive Top App Bar
            item(key = "top_bar") {
                ExpressiveTopHeader(
                    ui = ui,
                    hasWarnOrErrorLogs = hasWarnOrErrorLogs,
                    onRefresh = {
                        actions.refreshNow()
                        scope.launch {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            snackbarHostState.showSnackbar("正在刷新音轨并重新同步音效…")
                        }
                    },
                    onOpenDevLogs = { showDevLogsSheet = true },
                )
            }

            // Acoustic Hero Card
            item(key = "hero_card") {
                AcousticHeroCard(
                    ui = ui,
                    onRequestShizuku = actions::requestShizukuPermission,
                    onOpenShizukuApp = onOpenShizukuApp,
                    onStartService = onStartService,
                    onRestoreAll = actions::restoreAllAndStop,
                )
            }

            // Conditional Alert Banners + Permission & Readiness Guide Card
            item(key = "permission_and_alerts") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AnimatedVisibility(
                        visible = ui.unrecoveredLedgerCount > 0,
                        enter = expandVertically(spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                        exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(),
                    ) {
                        Box(modifier = Modifier.padding(bottom = 10.dp)) {
                            AlertBannerCard(
                                icon = Icons.Rounded.Restore,
                                text = staleLedgerMessage,
                                containerColor = EarSplitTheme.semantic.warningContainer,
                                contentColor = EarSplitTheme.semantic.onWarningContainer,
                                actionLabel = "立即恢复",
                                onAction = actions::recoverStaleLedgerOnly,
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = ui.hasPreemptedEffect,
                        enter = expandVertically(spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                        exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(),
                    ) {
                        Box(modifier = Modifier.padding(bottom = 10.dp)) {
                            AlertBannerCard(
                                icon = Icons.Rounded.WarningAmber,
                                text = PREEMPTED_EFFECT_BANNER,
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = showGeneralStatusBanner,
                        enter = expandVertically(spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                        exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(),
                    ) {
                        Box(modifier = Modifier.padding(bottom = 10.dp)) {
                            AlertBannerCard(
                                icon = Icons.Rounded.Info,
                                text = ui.statusBannerMessage.orEmpty(),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    PermissionGuideCard(
                        ui = ui,
                        onRequestShizuku = actions::requestShizukuPermission,
                        onOpenShizukuApp = onOpenShizukuApp,
                        onRequestBatteryOptimization = onRequestBatteryOptimization,
                        onRequestNotificationPermission = onRequestNotificationPermission,
                        onGrantPersistentDump = actions::grantPersistentDumpPermission,
                        onOpenSoundSettings = onOpenSoundSettings,
                        onOpenAppDetailsSettings = onOpenAppDetailsSettings,
                    )
                }
            }

            // Audio Routing Section Header
            item(key = "section_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "音频控制",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = ui.apps.size.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = { showAddAppSheet = true },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "添加应用",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            // Managed App List or Empty State
            if (ui.apps.isEmpty()) {
                item(key = "empty_state") {
                    EmptyAudioStateCard(onAddAppClick = { showAddAppSheet = true })
                }
            } else {
                items(ui.apps, key = { it.packageName }) { app ->
                    AppRoutingCard(
                        app = app,
                        onSelectRoute = { route -> actions.setAppRoute(app.packageName, app.uid, route) },
                        onSetVolume = { volume, commit -> actions.setAppVolume(app.packageName, app.uid, volume, commit) },
                        onSetAllowConcurrent = { allow -> actions.setAllowConcurrent(app.packageName, app.uid, allow) },
                        onSetForceAppOpsMute = { enable -> actions.setForceAppOpsMute(app.packageName, app.uid, enable) },
                        onRemovePreApproved = { actions.removePreApprovedApp(app.packageName) },
                        focusUnavailableHint = focusUnavailableHint,
                        modifier = Modifier.animateItem(),
                    )
                }
            }

            // Bottom Transparent Guide / Footnote Card
            item(key = "acoustic_guide") {
                AcousticGuideCard()
            }
        }
    }

    if (showAddAppSheet) {
        AddAppSheet(
            existingPreApprovedPackages = existingPreApprovedPackages,
            loadInstalledApps = actions::loadInstalledApps,
            onAddApp = { app, route, allowConcurrent ->
                actions.addPreApprovedApp(app, route, allowConcurrent)
            },
            onDismiss = { showAddAppSheet = false },
        )
    }

    if (showDevLogsSheet) {
        DevLogsSheet(
            ui = ui,
            actions = actions,
            onDismiss = { showDevLogsSheet = false },
        )
    }
}

@Composable
private fun ExpressiveTopHeader(
    ui: EarSplitUiState,
    hasWarnOrErrorLogs: Boolean,
    onRefresh: () -> Unit,
    onOpenDevLogs: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val subtitleText = bridgeTierShortBadge(ui.bridgeTier) ?: "双耳分流器"
    val isLiveChannel = ui.serviceRunning && bridgeTierShortBadge(ui.bridgeTier) != null

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "EarSplit",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colorScheme.onSurface,
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (isLiveChannel) EarSplitTheme.semantic.liveContainer
                            else colorScheme.surfaceContainerHigh,
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isLiveChannel) EarSplitTheme.semantic.onLiveContainer
                        else colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(
                onClick = onRefresh,
                enabled = !ui.isBusy,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = colorScheme.surfaceContainerHigh,
                    contentColor = colorScheme.onSurface,
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "刷新状态",
                    modifier = Modifier.size(20.dp),
                )
            }

            BadgedBox(
                badge = {
                    if (hasWarnOrErrorLogs) {
                        Badge(
                            containerColor = EarSplitTheme.semantic.warningAccent,
                            modifier = Modifier.size(9.dp),
                        )
                    }
                },
            ) {
                FilledTonalIconButton(
                    onClick = onOpenDevLogs,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = colorScheme.surfaceContainerHigh,
                        contentColor = colorScheme.onSurface,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = "开发者日志与诊断",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AlertBannerCard(
    icon: ImageVector,
    text: String,
    containerColor: Color,
    contentColor: Color,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = EarSplitShapes.BannerCard,
        color = containerColor,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(20.dp),
                )
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = contentColor,
                    modifier = Modifier.weight(1f),
                )
            }

            if (actionLabel != null && onAction != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Surface(
                        onClick = onAction,
                        shape = CircleShape,
                        color = contentColor.copy(alpha = 0.14f),
                    ) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = contentColor,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyAudioStateCard(
    onAddAppClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = EarSplitShapes.AppCard,
        color = colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Headphones,
                    contentDescription = null,
                    tint = colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(28.dp),
                )
            }
            Text(
                text = "暂无活跃发声或预设应用",
                style = MaterialTheme.typography.titleMedium,
                color = colorScheme.onSurface,
            )
            Text(
                text = "开启分流后播放音乐或视频即可自动出现；也可以先手动预添加常用应用，提前设为静音或单耳并批准同播。",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
            FilledTonalButton(
                onClick = onAddAppClick,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "添加应用",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun AcousticGuideCard() {
    val colorScheme = MaterialTheme.colorScheme
    var expanded by rememberSaveable { mutableStateOf(true) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = EarSplitShapes.InnerCard,
        color = colorScheme.surfaceContainerLow.copy(alpha = 0.72f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { expanded = !expanded }
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "声道机制与使用提示",
                        style = MaterialTheme.typography.labelLarge,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GuideBullet(label = "声道", body = CHANNEL_MECHANISM_NOTE)
                    GuideBullet(label = "焦点", body = FOCUS_POLICY_NOTE)
                    GuideBullet(label = "适配", body = ORIGIN_OS_TIP)
                }
            }
        }
    }
}

@Composable
private fun GuideBullet(
    label: String,
    body: String,
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 1.dp)
                .clip(CircleShape)
                .background(colorScheme.surfaceContainerHigh)
                .padding(horizontal = 7.dp, vertical = 2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}
