package com.earsplit.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.earsplit.model.ChannelRoute
import com.earsplit.ui.theme.EarSplitTheme

private data class RouteSegmentSpec(
    val route: ChannelRoute,
    val label: String,
    val icon: ImageVector,
)

private val RouteSegments = listOf(
    RouteSegmentSpec(ChannelRoute.LEFT, "左耳", Icons.AutoMirrored.Rounded.KeyboardArrowLeft),
    RouteSegmentSpec(ChannelRoute.NORMAL, "正常", Icons.Rounded.Headphones),
    RouteSegmentSpec(ChannelRoute.RIGHT, "右耳", Icons.AutoMirrored.Rounded.KeyboardArrowRight),
    RouteSegmentSpec(ChannelRoute.MUTE, "静音", Icons.AutoMirrored.Rounded.VolumeOff),
)

@Composable
fun RouteSegmentedBar(
    selected: ChannelRoute,
    onSelect: (ChannelRoute) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
) {
    val semantic = EarSplitTheme.semantic
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val outerRadius = if (compact) 18.dp else 22.dp
    val barHeight = if (compact) 42.dp else 46.dp

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(outerRadius))
            .background(colorScheme.surfaceContainerHigh)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RouteSegments.forEachIndexed { index, spec ->
            val isSelected = spec.route == selected
            val isFirst = index == 0
            val isLast = index == RouteSegments.lastIndex

            val selectedBg: Color
            val selectedFg: Color
            when (spec.route) {
                ChannelRoute.LEFT -> {
                    selectedBg = semantic.leftEarContainer
                    selectedFg = semantic.onLeftEarContainer
                }
                ChannelRoute.NORMAL -> {
                    selectedBg = colorScheme.primaryContainer
                    selectedFg = colorScheme.onPrimaryContainer
                }
                ChannelRoute.RIGHT -> {
                    selectedBg = semantic.rightEarContainer
                    selectedFg = semantic.onRightEarContainer
                }
                ChannelRoute.MUTE -> {
                    selectedBg = semantic.muteContainer
                    selectedFg = semantic.onMuteContainer
                }
            }

            val containerColor by animateColorAsState(
                targetValue = if (isSelected) selectedBg else colorScheme.surfaceContainerLowest.copy(alpha = 0.55f),
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "segmentBg",
            )
            val contentColor by animateColorAsState(
                targetValue = if (isSelected) selectedFg else colorScheme.onSurfaceVariant,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "segmentFg",
            )

            // MD3E signature connected-button morphology: selected pill morphs to full rounded corners,
            // unselected inner edges stay tighter for clear group cohesion.
            val startRadius by animateDpAsState(
                targetValue = when {
                    isSelected -> outerRadius - 2.dp
                    isFirst -> outerRadius - 3.dp
                    else -> 8.dp
                },
                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                label = "segStartCorner",
            )
            val endRadius by animateDpAsState(
                targetValue = when {
                    isSelected -> outerRadius - 2.dp
                    isLast -> outerRadius - 3.dp
                    else -> 8.dp
                },
                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                label = "segEndCorner",
            )

            val shape = RoundedCornerShape(
                topStart = startRadius,
                bottomStart = startRadius,
                topEnd = endRadius,
                bottomEnd = endRadius,
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(barHeight)
                    .clip(shape)
                    .background(containerColor)
                    .clickable(
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(spec.route)
                        },
                    )
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = spec.icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(if (compact) 14.dp else 15.dp),
                )
                Spacer(Modifier.width(2.dp))
                Text(
                    text = spec.label,
                    color = contentColor,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = if (compact) 11.5.sp else 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    ),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                )
            }
        }
    }
}

fun channelRouteLabel(route: ChannelRoute): String = when (route) {
    ChannelRoute.LEFT -> "左耳"
    ChannelRoute.NORMAL -> "正常"
    ChannelRoute.RIGHT -> "右耳"
    ChannelRoute.MUTE -> "静音"
}
