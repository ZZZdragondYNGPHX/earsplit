package com.earsplit.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AppSettingsAlt
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.earsplit.model.EarSplitUiState
import com.earsplit.ui.theme.EarSplitShapes
import com.earsplit.ui.theme.EarSplitTheme

@Composable
fun PermissionGuideCard(
    ui: EarSplitUiState,
    onRequestShizuku: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onGrantPersistentDump: () -> Unit,
    onOpenSoundSettings: () -> Unit,
    onOpenAppDetailsSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = EarSplitTheme.semantic

    val isEnvironmentReady =
        (ui.shizukuGranted || ui.dumpPermissionGranted) &&
            ui.batteryOptimizationIgnored &&
            ui.notificationPermissionGranted

    val completedCount = listOf(
        ui.shizukuGranted,
        ui.batteryOptimizationIgnored,
        ui.notificationPermissionGranted,
        ui.dumpPermissionGranted,
    ).count { it }

    var expanded by rememberSaveable { mutableStateOf(!isEnvironmentReady) }
    var lastReadyState by rememberSaveable { mutableStateOf(isEnvironmentReady) }

    LaunchedEffect(isEnvironmentReady) {
        if (isEnvironmentReady != lastReadyState) {
            expanded = !isEnvironmentReady
            lastReadyState = isEnvironmentReady
        }
    }

    val cardContainerColor by animateColorAsState(
        targetValue = if (!expanded && isEnvironmentReady) {
            semantic.liveContainer
        } else {
            colorScheme.surfaceContainerLow
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "permissionGuideBg",
    )

    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "permissionGuideChevron",
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = EarSplitShapes.AppCard,
        color = cardContainerColor,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = if (!expanded && isEnvironmentReady) 12.dp else 14.dp),
        ) {
            // Header / Collapsed Ready Capsule
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { expanded = !expanded }
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!expanded && isEnvironmentReady) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(semantic.liveDot.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = semantic.liveDot,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Text(
                            text = "运行环境已就绪 · 点击展开检查项",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = semantic.onLiveContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isEnvironmentReady) semantic.liveContainer
                                    else colorScheme.primaryContainer,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isEnvironmentReady) {
                                    Icons.Rounded.VerifiedUser
                                } else {
                                    Icons.Rounded.Shield
                                },
                                contentDescription = null,
                                tint = if (isEnvironmentReady) {
                                    semantic.liveDot
                                } else {
                                    colorScheme.onPrimaryContainer
                                },
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = "权限与运行准备",
                                style = MaterialTheme.typography.titleMedium,
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (isEnvironmentReady) {
                                    "核心运行环境已就绪"
                                } else {
                                    "按需点亮以下权限以获得稳定零延迟体验"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (isEnvironmentReady) semantic.liveContainer
                                else colorScheme.surfaceContainerHigh,
                            )
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = if (isEnvironmentReady) "已就绪" else "$completedCount/4",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (isEnvironmentReady) {
                                semantic.onLiveContainer
                            } else {
                                colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                        )
                    }
                }

                Spacer(Modifier.width(6.dp))

                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "折叠权限引导" else "展开权限引导",
                    tint = if (!expanded && isEnvironmentReady) {
                        semantic.onLiveContainer
                    } else {
                        colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { rotationZ = chevronRotation },
                )
            }

            // Expandable Checklist & System Manual Shortcuts
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(
                    animationSpec = spring(
                        dampingRatio = 0.78f,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ) + fadeIn(),
                exit = shrinkVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMedium),
                ) + fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // 1. Shizuku Authorization
                    PermissionChecklistRow(
                        icon = if (ui.shizukuAvailable && !ui.shizukuGranted) {
                            Icons.Rounded.Bolt
                        } else {
                            Icons.Rounded.Shield
                        },
                        iconContainerColor = when {
                            ui.shizukuGranted -> semantic.liveContainer
                            ui.shizukuAvailable -> colorScheme.primaryContainer
                            else -> colorScheme.surfaceContainerHighest
                        },
                        iconTint = when {
                            ui.shizukuGranted -> semantic.liveDot
                            ui.shizukuAvailable -> colorScheme.onPrimaryContainer
                            else -> colorScheme.onSurfaceVariant
                        },
                        title = "Shizuku 授权",
                        subtitle = "核心权限 · 支持多应用同播与零延迟监听",
                        trailing = {
                            when {
                                ui.shizukuGranted -> {
                                    val versionSuffix = ui.shizukuVersion
                                        ?.takeIf { it.isNotBlank() }
                                        ?.let { " v$it" }
                                        .orEmpty()
                                    ReadyStatusPill(text = "已授权$versionSuffix")
                                }
                                ui.shizukuAvailable -> {
                                    CompactPrimaryPillButton(
                                        text = "一键授权",
                                        enabled = !ui.isBusy,
                                        onClick = onRequestShizuku,
                                    )
                                }
                                else -> {
                                    CompactTonalPillButton(
                                        text = "打开 Shizuku",
                                        onClick = onOpenShizukuApp,
                                    )
                                }
                            }
                        },
                    )

                    // 2. Ignore Battery Optimization
                    PermissionChecklistRow(
                        icon = Icons.Rounded.BatterySaver,
                        iconContainerColor = if (ui.batteryOptimizationIgnored) {
                            semantic.liveContainer
                        } else {
                            semantic.warningContainer
                        },
                        iconTint = if (ui.batteryOptimizationIgnored) {
                            semantic.liveDot
                        } else {
                            semantic.onWarningContainer
                        },
                        title = "忽略电池优化",
                        subtitle = "强烈推荐 · 防止 OriginOS 后台冻结延迟",
                        trailing = {
                            if (ui.batteryOptimizationIgnored) {
                                ReadyStatusPill(text = "已允许")
                            } else {
                                CompactTonalPillButton(
                                    text = "一键开启",
                                    highlighted = true,
                                    onClick = onRequestBatteryOptimization,
                                )
                            }
                        },
                    )

                    // 3. Notification Permission
                    PermissionChecklistRow(
                        icon = Icons.Rounded.NotificationsActive,
                        iconContainerColor = if (ui.notificationPermissionGranted) {
                            semantic.liveContainer
                        } else {
                            colorScheme.secondaryContainer
                        },
                        iconTint = if (ui.notificationPermissionGranted) {
                            semantic.liveDot
                        } else {
                            colorScheme.onSecondaryContainer
                        },
                        title = "通知权限",
                        subtitle = "推荐 · 在通知栏显示状态与一键恢复",
                        trailing = {
                            if (ui.notificationPermissionGranted) {
                                ReadyStatusPill(text = "已开启")
                            } else {
                                CompactTonalPillButton(
                                    text = "一键开启",
                                    highlighted = true,
                                    onClick = onRequestNotificationPermission,
                                )
                            }
                        },
                    )

                    // 4. Persistent DUMP Permission
                    PermissionChecklistRow(
                        icon = Icons.Rounded.Security,
                        iconContainerColor = when {
                            ui.dumpPermissionGranted -> semantic.liveContainer
                            ui.shizukuGranted -> colorScheme.tertiaryContainer
                            else -> colorScheme.surfaceContainerHighest
                        },
                        iconTint = when {
                            ui.dumpPermissionGranted -> semantic.liveDot
                            ui.shizukuGranted -> colorScheme.onTertiaryContainer
                            else -> colorScheme.onSurfaceVariant
                        },
                        title = "持久 DUMP 权限",
                        subtitle = "可选应急 · 重启保留，无 Shizuku 也可分声道",
                        trailing = {
                            when {
                                ui.dumpPermissionGranted -> {
                                    ReadyStatusPill(text = "已持久化")
                                }
                                ui.shizukuGranted -> {
                                    CompactTonalPillButton(
                                        text = "一键持久化",
                                        enabled = !ui.isBusy,
                                        highlighted = true,
                                        onClick = onGrantPersistentDump,
                                    )
                                }
                                else -> {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(colorScheme.surfaceContainerHigh)
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            text = "需先授权 Shizuku",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        },
                    )

                    // Bottom System Manual Shortcuts
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "系统手动项（一键直达）",
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 2.dp),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SystemShortcutPill(
                                icon = Icons.Rounded.GraphicEq,
                                label = "声音设置",
                                caption = "关闭 DeepX / 空间音频",
                                onClick = onOpenSoundSettings,
                                modifier = Modifier.weight(1f),
                            )
                            SystemShortcutPill(
                                icon = Icons.Rounded.AppSettingsAlt,
                                label = "应用详情",
                                caption = "开启自启动 / 后台高耗电",
                                onClick = onOpenAppDetailsSettings,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionChecklistRow(
    icon: ImageVector,
    iconContainerColor: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    trailing: @Composable () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colorScheme.surfaceContainer)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(iconContainerColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(19.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                ),
                color = colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        trailing()
    }
}

@Composable
private fun ReadyStatusPill(text: String) {
    val semantic = EarSplitTheme.semantic
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(semantic.liveContainer)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = semantic.liveDot,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = semantic.onLiveContainer,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun CompactPrimaryPillButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp),
        modifier = Modifier.heightIn(min = 34.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun CompactTonalPillButton(
    text: String,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        colors = if (highlighted) {
            ButtonDefaults.filledTonalButtonColors(
                containerColor = colorScheme.primaryContainer,
                contentColor = colorScheme.onPrimaryContainer,
            )
        } else {
            ButtonDefaults.filledTonalButtonColors(
                containerColor = colorScheme.secondaryContainer,
                contentColor = colorScheme.onSecondaryContainer,
            )
        },
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        modifier = Modifier.heightIn(min = 34.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun SystemShortcutPill(
    icon: ImageVector,
    label: String,
    caption: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FilledTonalButton(
            onClick = onClick,
            shape = CircleShape,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = colorScheme.surfaceContainerHigh,
                contentColor = colorScheme.onSurface,
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = caption,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
            color = colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
