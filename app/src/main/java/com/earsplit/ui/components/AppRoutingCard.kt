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
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.earsplit.model.ChannelRoute
import com.earsplit.model.EffectHealth
import com.earsplit.model.ManagedAppUiModel
import com.earsplit.ui.theme.EarSplitShapes
import com.earsplit.ui.theme.EarSplitTheme
import kotlin.math.roundToInt

private const val DIRECT_STREAM_HINT =
    "检测到低延迟/硬件直通音频流（AAudio / Direct / Offload），系统音效管线可能无法拦截；静音模式下可启用「强力静音（AppOps）」兜底。"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppRoutingCard(
    app: ManagedAppUiModel,
    onSelectRoute: (ChannelRoute) -> Unit,
    onSetVolume: (volumePercent: Int, commit: Boolean) -> Unit,
    onSetAllowConcurrent: (Boolean) -> Unit,
    onSetForceAppOpsMute: (Boolean) -> Unit,
    onRemovePreApproved: () -> Unit,
    modifier: Modifier = Modifier,
    focusUnavailableHint: String? = null,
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

            // Bottom control area: per-app volume + concurrent playback + conditional force mute
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppVolumeControl(
                    packageName = app.packageName,
                    route = app.route,
                    volumePercent = app.volumePercent,
                    onSetVolume = onSetVolume,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colorScheme.surfaceContainerLowest.copy(alpha = 0.65f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                    ) {
                        Text(
                            text = "允许同时播放",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = colorScheme.onSurface,
                        )
                        if (!focusUnavailableHint.isNullOrBlank()) {
                            Text(
                                text = focusUnavailableHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (app.allowConcurrentPlayback) {
                                    semantic.warningAccent
                                } else {
                                    colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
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
private fun AppVolumeControl(
    packageName: String,
    route: ChannelRoute,
    volumePercent: Int,
    onSetVolume: (volumePercent: Int, commit: Boolean) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = EarSplitTheme.semantic
    val haptic = LocalHapticFeedback.current

    val clampedVolume = volumePercent.coerceIn(0, 100)
    var draggingVolume by remember(packageName) { mutableStateOf<Float?>(null) }
    var pendingCommitVolume by remember(packageName) { mutableStateOf<Int?>(null) }
    var sliderGeneration by remember(packageName) { mutableIntStateOf(0) }
    var lastDispatched by remember(packageName) { mutableIntStateOf(clampedVolume) }

    LaunchedEffect(clampedVolume, pendingCommitVolume) {
        if (pendingCommitVolume == null) {
            if (draggingVolume == null) {
                lastDispatched = clampedVolume
            }
        } else if (clampedVolume == pendingCommitVolume) {
            pendingCommitVolume = null
            if (draggingVolume == null) {
                lastDispatched = clampedVolume
            }
        }
    }

    LaunchedEffect(pendingCommitVolume) {
        if (pendingCommitVolume != null) {
            delay(500)
            pendingCommitVolume = null
            if (draggingVolume == null) {
                lastDispatched = clampedVolume
            }
        }
    }

    val effectiveVolume = pendingCommitVolume ?: clampedVolume
    val displayVolume = draggingVolume?.roundToInt()?.coerceIn(0, 100) ?: effectiveVolume
    val sliderValue = draggingVolume ?: effectiveVolume.toFloat()
    val isMuted = route == ChannelRoute.MUTE
    val isAttenuated = displayVolume < 100

    val accentColor by animateColorAsState(
        targetValue = when (route) {
            ChannelRoute.LEFT -> semantic.leftEarAccent
            ChannelRoute.RIGHT -> semantic.rightEarAccent
            ChannelRoute.NORMAL -> colorScheme.primary
            ChannelRoute.MUTE -> colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "volumeAccent",
    )

    val pillContainerColor by animateColorAsState(
        targetValue = if (isAttenuated) {
            when (route) {
                ChannelRoute.LEFT -> semantic.leftEarContainer
                ChannelRoute.RIGHT -> semantic.rightEarContainer
                ChannelRoute.NORMAL -> colorScheme.primaryContainer
                ChannelRoute.MUTE -> semantic.muteContainer
            }
        } else {
            colorScheme.surfaceContainerHigh
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "volumePillBg",
    )

    val pillContentColor by animateColorAsState(
        targetValue = if (isAttenuated) {
            when (route) {
                ChannelRoute.LEFT -> semantic.onLeftEarContainer
                ChannelRoute.RIGHT -> semantic.onRightEarContainer
                ChannelRoute.NORMAL -> colorScheme.onPrimaryContainer
                ChannelRoute.MUTE -> semantic.onMuteContainer
            }
        } else {
            colorScheme.onSurfaceVariant
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "volumePillFg",
    )

    val volumeIcon = when {
        isMuted || displayVolume == 0 -> Icons.AutoMirrored.Rounded.VolumeOff
        displayVolume < 50 -> Icons.AutoMirrored.Rounded.VolumeDown
        else -> Icons.AutoMirrored.Rounded.VolumeUp
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colorScheme.surfaceContainerLowest.copy(alpha = 0.65f))
            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = volumeIcon,
                    contentDescription = null,
                    tint = if (displayVolume == 0 && !isMuted) {
                        colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    } else {
                        accentColor
                    },
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "音量",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = if (isMuted) colorScheme.onSurfaceVariant else colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (isMuted) {
                    Text(
                        text = "静音中",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }

                val pillModifier = Modifier
                    .clip(CircleShape)
                    .background(pillContainerColor)
                    .then(
                        if (isAttenuated) {
                            Modifier.clickable(
                                role = Role.Button,
                                onClickLabel = "重置音量为 100%",
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                draggingVolume = null
                                sliderGeneration++
                                pendingCommitVolume = if (clampedVolume != 100) 100 else null
                                lastDispatched = 100
                                onSetVolume(100, true)
                            }
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp)

                Row(
                    modifier = pillModifier,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (isAttenuated) "${displayVolume}% · 重置" else "${displayVolume}%",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = pillContentColor,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        key(sliderGeneration) {
            Slider(
                value = sliderValue,
                onValueChange = { raw ->
                    pendingCommitVolume = null
                    draggingVolume = raw
                    val next = raw.roundToInt().coerceIn(0, 100)
                    if (next != lastDispatched) {
                        lastDispatched = next
                        onSetVolume(next, false)
                    }
                },
                onValueChangeFinished = {
                    val finished = draggingVolume ?: return@Slider
                    val finalVol = finished.roundToInt().coerceIn(0, 100)
                    draggingVolume = null
                    pendingCommitVolume = if (finalVol != clampedVolume) finalVol else null
                    lastDispatched = finalVol
                    onSetVolume(finalVol, true)
                },
                valueRange = 0f..100f,
                colors = SliderDefaults.colors(
                    thumbColor = accentColor,
                    activeTrackColor = accentColor,
                    inactiveTrackColor = if (isMuted) {
                        colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)
                    } else {
                        accentColor.copy(alpha = 0.22f)
                    },
                ),
                modifier = Modifier.fillMaxWidth(),
            )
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
