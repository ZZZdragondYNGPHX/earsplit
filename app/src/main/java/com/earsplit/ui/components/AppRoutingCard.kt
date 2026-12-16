package com.earsplit.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.earsplit.model.ChannelRoute
import com.earsplit.model.EffectHealth
import com.earsplit.model.ManagedAppUiModel
import com.earsplit.ui.theme.EarSplitShapes
import com.earsplit.ui.theme.EarSplitTheme

private const val DIRECT_STREAM_HINT =
    "检测到低延迟/硬件直通音频流（AAudio / Direct / Offload），系统音效管线可能无法拦截；静音模式下可启用「强力静音（AppOps）」兜底。"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppRoutingCard(
    app: ManagedAppUiModel,
    onSelectRoute: (ChannelRoute) -> Unit,
    onSetAllowConcurrent: (Boolean) -> Unit,
    onSetForceAppOpsMute: (Boolean) -> Unit,
    onRemovePreApproved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = EarSplitTheme.semantic

    val cardColor by animateColorAsState(
        targetValue = if (app.isCurrentlyPlaying) {
            colorScheme.surfaceContainer
        } else {
            colorScheme.surfaceContainerLow
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "appCardContainer",
    )

    val canRemove = app.isPreApproved && !app.isCurrentlyPlaying && !app.isPaused
    val showForceAppOpsMute =
        app.route == ChannelRoute.MUTE && (app.isDirectOrOffload || app.forceAppOpsMuteOnBypass)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = EarSplitShapes.AppCard,
        color = cardColor,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // App identity row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIconAvatar(
                    packageName = app.packageName,
                    appName = app.appName,
                    size = 44.dp,
                    cornerRadius = 14.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = app.appName,
                        style = MaterialTheme.typography.titleMedium,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        when {
                            app.isCurrentlyPlaying -> {
                                StatusPill(
                                    text = "播放中",
                                    containerColor = semantic.liveContainer,
                                    contentColor = semantic.onLiveContainer,
                                    leadingDotColor = semantic.liveDot,
                                )
                            }
                            app.isPaused -> {
                                StatusPill(
                                    text = "已暂停",
                                    containerColor = colorScheme.surfaceContainerHigh,
                                    contentColor = colorScheme.onSurfaceVariant,
                                )
                            }
                            app.isPreApproved -> {
                                StatusPill(
                                    text = "预设",
                                    containerColor = colorScheme.secondaryContainer,
                                    contentColor = colorScheme.onSecondaryContainer,
                                )
                            }
                        }

                        if (app.isDirectOrOffload) {
                            StatusPill(
                                text = "直通流",
                                containerColor = semantic.warningContainer,
                                contentColor = semantic.onWarningContainer,
                            )
                        }

                        if (app.effectHealth == EffectHealth.PREEMPTED) {
                            StatusPill(
                                text = "被抢权",
                                containerColor = colorScheme.errorContainer,
                                contentColor = colorScheme.onErrorContainer,
                            )
                        } else if (app.effectHealth == EffectHealth.ERROR) {
                            StatusPill(
                                text = "音效异常",
                                containerColor = colorScheme.errorContainer,
                                contentColor = colorScheme.onErrorContainer,
                            )
                        }
                    }
                }

                if (canRemove) {
                    IconButton(
                        onClick = onRemovePreApproved,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "移除预设应用",
                            tint = colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            // 4-state MD3E connected segmented selector
            RouteSegmentedBar(
                selected = app.route,
                onSelect = onSelectRoute,
            )

            // Bottom control area: concurrent playback + conditional force mute
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colorScheme.surfaceContainerLowest.copy(alpha = 0.65f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "允许同时播放",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = colorScheme.onSurface,
                    )
                    Switch(
                        checked = app.allowConcurrentPlayback,
                        onCheckedChange = onSetAllowConcurrent,
                        modifier = Modifier.scale(0.86f),
                    )
                }

                AnimatedVisibility(
                    visible = showForceAppOpsMute,
                    enter = expandVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                    exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(semantic.warningContainer.copy(alpha = 0.55f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "强力静音 (AppOps)",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = semantic.onWarningContainer,
                            )
                            Text(
                                text = "直通流兜底静音",
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.onWarningContainer.copy(alpha = 0.82f),
                            )
                        }
                        Switch(
                            checked = app.forceAppOpsMuteOnBypass,
                            onCheckedChange = onSetForceAppOpsMute,
                            modifier = Modifier.scale(0.86f),
                        )
                    }
                }
            }

            // Direct/Offload warning notice
            if (app.isDirectOrOffload) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(semantic.warningContainer.copy(alpha = 0.45f))
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = semantic.warningAccent,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(16.dp),
                    )
                    Text(
                        text = DIRECT_STREAM_HINT,
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.onWarningContainer,
                    )
                }
            }

            // Last error note
            if (!app.lastError.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colorScheme.errorContainer.copy(alpha = 0.7f))
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = colorScheme.onErrorContainer,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = app.lastError,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onErrorContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    leadingDotColor: Color? = null,
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(containerColor)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (leadingDotColor != null) {
            LivePulseDot(color = leadingDotColor)
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = contentColor,
            maxLines = 1,
        )
    }
}
