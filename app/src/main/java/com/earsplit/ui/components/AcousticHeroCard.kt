package com.earsplit.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.earsplit.model.BridgeTier
import com.earsplit.model.ChannelRoute
import com.earsplit.model.EarSplitUiState
import com.earsplit.model.FocusEngineMode
import com.earsplit.model.ManagedAppUiModel
import com.earsplit.ui.theme.EarSplitShapes
import com.earsplit.ui.theme.EarSplitTheme

private enum class HeroActionState {
    OPEN_SHIZUKU,
    REQUEST_SHIZUKU,
    READY_LOCAL_DUMP,
    READY_TO_START,
    RUNNING,
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AcousticHeroCard(
    ui: EarSplitUiState,
    onRequestShizuku: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onStartService: () -> Unit,
    onRestoreAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = EarSplitTheme.semantic

    val leftApps = ui.apps.filter { it.route == ChannelRoute.LEFT }
    val rightApps = ui.apps.filter { it.route == ChannelRoute.RIGHT }
    val mutedApps = ui.apps.filter { it.route == ChannelRoute.MUTE }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = EarSplitShapes.HeroCard,
        color = colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Dual-Ear Capsule Visualizer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EarChannelCapsule(
                    badge = "L",
                    title = "左耳",
                    apps = leftApps,
                    occupiedContainer = semantic.leftEarContainer,
                    occupiedContent = semantic.onLeftEarContainer,
                    accentColor = semantic.leftEarAccent,
                    modifier = Modifier.weight(1f),
                )
                EarChannelCapsule(
                    badge = "R",
                    title = "右耳",
                    apps = rightApps,
                    occupiedContainer = semantic.rightEarContainer,
                    occupiedContent = semantic.onRightEarContainer,
                    accentColor = semantic.rightEarAccent,
                    modifier = Modifier.weight(1f),
                )
            }

            // Telemetry Strip: Shizuku + Bridge Tier + Focus Engine + Muted summary
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val shizukuText = when {
                    !ui.shizukuAvailable -> "Shizuku 未运行"
                    !ui.shizukuGranted -> "Shizuku 未授权"
                    ui.shizukuVersion != null -> "Shizuku v${ui.shizukuVersion}"
                    else -> "Shizuku 已授权"
                }
                TelemetryPill(
                    icon = Icons.Rounded.Shield,
                    text = shizukuText,
                    containerColor = if (ui.shizukuAvailable && ui.shizukuGranted) {
                        semantic.liveContainer
                    } else {
                        colorScheme.surfaceContainerHigh
                    },
                    contentColor = if (ui.shizukuAvailable && ui.shizukuGranted) {
                        semantic.onLiveContainer
                    } else {
                        colorScheme.onSurfaceVariant
                    },
                )

                val tierText = bridgeTierLabel(ui.bridgeTier) + if (ui.forcedBridgeTier != null) " · 锁定" else ""
                TelemetryPill(
                    icon = if (ui.bridgeTier == BridgeTier.LOCAL_DUMP) {
                        Icons.Rounded.Security
                    } else {
                        Icons.Rounded.Hub
                    },
                    text = tierText,
                    containerColor = when (ui.bridgeTier) {
                        BridgeTier.LOCAL_DUMP -> colorScheme.tertiaryContainer
                        BridgeTier.UNAVAILABLE -> colorScheme.surfaceContainerHigh
                        else -> colorScheme.secondaryContainer
                    },
                    contentColor = when (ui.bridgeTier) {
                        BridgeTier.LOCAL_DUMP -> colorScheme.onTertiaryContainer
                        BridgeTier.UNAVAILABLE -> colorScheme.onSurfaceVariant
                        else -> colorScheme.onSecondaryContainer
                    },
                )

                TelemetryPill(
                    icon = Icons.Rounded.Tune,
                    text = focusEngineLabel(ui.focusEngineMode),
                    containerColor = when (ui.focusEngineMode) {
                        FocusEngineMode.EXTERNAL_POLICY -> colorScheme.primaryContainer
                        FocusEngineMode.APPOPS_FALLBACK -> semantic.warningContainer
                        FocusEngineMode.INACTIVE -> colorScheme.surfaceContainerHigh
                    },
                    contentColor = when (ui.focusEngineMode) {
                        FocusEngineMode.EXTERNAL_POLICY -> colorScheme.onPrimaryContainer
                        FocusEngineMode.APPOPS_FALLBACK -> semantic.onWarningContainer
                        FocusEngineMode.INACTIVE -> colorScheme.onSurfaceVariant
                    },
                )

                if (mutedApps.isNotEmpty()) {
                    TelemetryPill(
                        icon = Icons.AutoMirrored.Rounded.VolumeOff,
                        text = "静音 ${mutedApps.size}",
                        containerColor = semantic.muteContainer,
                        contentColor = semantic.onMuteContainer,
                    )
                }
            }

            // Primary Action Area
            val actionState = when {
                ui.serviceRunning -> HeroActionState.RUNNING
                ui.shizukuAvailable && ui.shizukuGranted -> HeroActionState.READY_TO_START
                !ui.shizukuGranted && ui.dumpPermissionGranted -> HeroActionState.READY_LOCAL_DUMP
                !ui.shizukuAvailable -> HeroActionState.OPEN_SHIZUKU
                else -> HeroActionState.REQUEST_SHIZUKU
            }

            AnimatedContent(
                targetState = actionState,
                transitionSpec = {
                    fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) togetherWith
                        fadeOut(spring(stiffness = Spring.StiffnessMedium))
                },
                label = "heroActionTransition",
            ) { state ->
                when (state) {
                    HeroActionState.OPEN_SHIZUKU -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onOpenShizukuApp,
                                enabled = !ui.isBusy,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 15.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "打开 Shizuku",
                                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp),
                                )
                            }
                            Text(
                                text = "请先打开 Shizuku 激活服务，切回 EarSplit 后将自动刷新并可一键授权。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }

                    HeroActionState.REQUEST_SHIZUKU -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onRequestShizuku,
                                enabled = !ui.isBusy,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 15.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "授权 Shizuku",
                                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp),
                                )
                            }
                            Text(
                                text = "Shizuku 已运行，点击授予权限后即可开启双耳分流。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }

                    HeroActionState.READY_LOCAL_DUMP -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(
                                    onClick = onStartService,
                                    enabled = !ui.isBusy,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                                    modifier = Modifier
                                        .weight(1.55f)
                                        .height(54.dp),
                                ) {
                                    if (ui.isBusy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.2.dp,
                                            color = colorScheme.onPrimary,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (ui.isBusy) "正在连接…" else "以持久 DUMP 模式开启",
                                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                FilledTonalButton(
                                    onClick = if (ui.shizukuAvailable) onRequestShizuku else onOpenShizukuApp,
                                    enabled = !ui.isBusy,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(54.dp),
                                ) {
                                    Text(
                                        text = if (ui.shizukuAvailable) "授权 Shizuku" else "打开 Shizuku",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Text(
                                text = "无 Shizuku 应急模式已就绪 · 可直接进行左/右耳及静音分流（完整同播需授权 Shizuku）。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }

                    HeroActionState.READY_TO_START -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onStartService,
                                enabled = !ui.isBusy,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 15.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp),
                            ) {
                                if (ui.isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.2.dp,
                                        color = colorScheme.onPrimary,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (ui.isBusy) "正在连接通道…" else "开启双耳分流",
                                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp),
                                )
                            }
                            Text(
                                text = "开启后自动监听发声应用，支持左耳/右耳/静音独立分流与通知栏快捷恢复。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }

                    HeroActionState.RUNNING -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = onRestoreAll,
                                enabled = !ui.isBusy,
                                shape = CircleShape,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = colorScheme.errorContainer,
                                    contentColor = colorScheme.onErrorContainer,
                                ),
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 15.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp),
                            ) {
                                if (ui.isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.2.dp,
                                        color = colorScheme.onErrorContainer,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.RestartAlt,
                                        contentDescription = null,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "一键恢复全部",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                )
                            }
                            Text(
                                text = "双耳分流运行中 · 点击立即释放全部音效、还原系统焦点权限并停止服务。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EarChannelCapsule(
    badge: String,
    title: String,
    apps: List<ManagedAppUiModel>,
    occupiedContainer: Color,
    occupiedContent: Color,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = EarSplitTheme.semantic
    val hasApps = apps.isNotEmpty()
    val hasPlaying = apps.any { it.isCurrentlyPlaying }

    val bgColor by animateColorAsState(
        targetValue = if (hasApps) occupiedContainer else colorScheme.surfaceContainer,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "earCapsuleBg",
    )
    val fgColor by animateColorAsState(
        targetValue = if (hasApps) occupiedContent else colorScheme.onSurface,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "earCapsuleFg",
    )

    val summaryText = when (apps.size) {
        0 -> "空闲"
        1 -> apps.first().appName
        else -> "${apps.first().appName} +${apps.size - 1}"
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = bgColor,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(
                                if (hasApps) accentColor.copy(alpha = 0.22f)
                                else colorScheme.surfaceContainerHighest,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = if (hasApps) accentColor else colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        color = fgColor,
                    )
                }

                if (hasPlaying) {
                    LivePulseDot(color = semantic.liveDot)
                } else if (hasApps) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Text(
                text = summaryText,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = if (hasApps) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 15.sp,
                ),
                color = if (hasApps) fgColor else colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun LivePulseDot(
    color: Color,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "livePulse")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseAlpha",
    )
    Box(
        modifier = modifier
            .size(8.dp)
            .alpha(alpha)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
private fun TelemetryPill(
    icon: ImageVector,
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(containerColor)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

fun bridgeTierLabel(tier: BridgeTier): String = when (tier) {
    BridgeTier.USER_SERVICE -> "L1 UserService"
    BridgeTier.DIRECT_BINDER -> "L2 DirectBinder"
    BridgeTier.SHELL_FALLBACK -> "L3 Shell"
    BridgeTier.LOCAL_DUMP -> "持久 DUMP"
    BridgeTier.UNAVAILABLE -> "未连接"
}

fun bridgeTierShortBadge(tier: BridgeTier): String? = when (tier) {
    BridgeTier.USER_SERVICE -> "活跃通道 L1"
    BridgeTier.DIRECT_BINDER -> "活跃通道 L2"
    BridgeTier.SHELL_FALLBACK -> "活跃通道 L3"
    BridgeTier.LOCAL_DUMP -> "持久 DUMP"
    BridgeTier.UNAVAILABLE -> null
}

fun focusEngineLabel(mode: FocusEngineMode): String = when (mode) {
    FocusEngineMode.EXTERNAL_POLICY -> "外部焦点策略"
    FocusEngineMode.APPOPS_FALLBACK -> "AppOps 兜底"
    FocusEngineMode.INACTIVE -> "焦点未激活"
}
