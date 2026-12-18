package com.earsplit.ui.components

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.earsplit.model.BridgeTier
import com.earsplit.model.DevLogEntry
import com.earsplit.model.DevLogLevel
import com.earsplit.model.EarSplitUiState
import com.earsplit.service.EarSplitActions
import com.earsplit.ui.theme.EarSplitShapes
import com.earsplit.ui.theme.EarSplitTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val REPORT_EXPORT_HINT =
    "排障报告包含设备型号/系统指纹、已托管应用包名与名称、活跃音轨及运行日志，仅在本地生成，请按需复制或分享。"

private const val COPY_SUCCESS_MESSAGE = "已复制完整排障报告，可直接粘贴发送"
private const val COPY_FAILURE_MESSAGE = "报告内容较大，剪贴板复制失败，请使用「导出分享 (.txt)」发送"
private const val CLIPBOARD_MAX_CHARS = 80_000
private const val CLIPBOARD_HEAD_MAX_CHARS = 12_000
private const val CLIPBOARD_TRUNCATION_NOTICE =
    "\n\n[日志过长已自动截断，请点击「导出分享 (.txt)」获取完整报告]\n\n"

private enum class LogFilter(val label: String) {
    ALL("全部"),
    INFO_PLUS("INFO+"),
    WARN_PLUS("WARN+"),
}

private data class TierChoice(val label: String, val tier: BridgeTier?)

private val TierChoices = listOf(
    TierChoice("自动", null),
    TierChoice("L1", BridgeTier.USER_SERVICE),
    TierChoice("L2", BridgeTier.DIRECT_BINDER),
    TierChoice("L3", BridgeTier.SHELL_FALLBACK),
    TierChoice("DUMP", BridgeTier.LOCAL_DUMP),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevLogsSheet(
    ui: EarSplitUiState,
    actions: EarSplitActions,
    onDismiss: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = EarSplitTheme.semantic
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var logFilter by rememberSaveable { mutableStateOf(LogFilter.ALL) }
    var showDebugControls by rememberSaveable { mutableStateOf(true) }
    var showStreamsOverview by rememberSaveable { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }

    val filteredLogs = remember(ui.devLogs, logFilter) {
        val base = when (logFilter) {
            LogFilter.ALL -> ui.devLogs
            LogFilter.INFO_PLUS -> ui.devLogs.filter { it.level.ordinal >= DevLogLevel.INFO.ordinal }
            LogFilter.WARN_PLUS -> ui.devLogs.filter { it.level.ordinal >= DevLogLevel.WARN.ordinal }
        }
        base.asReversed()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = EarSplitShapes.SheetTop,
        containerColor = colorScheme.surface,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .navigationBarsPadding(),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "开发者日志与诊断",
                            style = MaterialTheme.typography.titleLarge,
                            color = colorScheme.onSurface,
                        )
                        Text(
                            text = "${bridgeTierLabel(ui.bridgeTier)} · ${focusEngineLabel(ui.focusEngineMode)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭",
                            tint = colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Collapsible Debug Control Card
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = EarSplitShapes.InnerCard,
                        color = colorScheme.surfaceContainerLow,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showDebugControls = !showDebugControls }
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "实测调试控制",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colorScheme.onSurface,
                                )
                                Icon(
                                    imageVector = if (showDebugControls) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            AnimatedVisibility(
                                visible = showDebugControls,
                                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    // Forced bridge tier selector
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "强制通道",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colorScheme.onSurfaceVariant,
                                        )
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(CircleShape)
                                                .background(colorScheme.surfaceContainerHigh)
                                                .padding(3.dp),
                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            TierChoices.forEach { choice ->
                                                val selected = ui.forcedBridgeTier == choice.tier
                                                val enabled = choice.tier != BridgeTier.LOCAL_DUMP || ui.dumpPermissionGranted
                                                Box(
                                                    modifier = Modifier
                                                        .weight(if (choice.tier == BridgeTier.LOCAL_DUMP) 1.18f else 1f)
                                                        .clip(CircleShape)
                                                        .background(
                                                            if (selected) colorScheme.primaryContainer
                                                            else Color.Transparent,
                                                        )
                                                        .clickable(enabled = enabled) {
                                                            actions.setForcedBridgeTier(choice.tier)
                                                        }
                                                        .padding(vertical = 6.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(
                                                        text = choice.label,
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                        ),
                                                        color = when {
                                                            selected -> colorScheme.onPrimaryContainer
                                                            !enabled -> colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                                            else -> colorScheme.onSurfaceVariant
                                                        },
                                                        maxLines = 1,
                                                        softWrap = false,
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Prefer External Focus Policy switch
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "优先使用外部焦点策略 (AudioPolicy)",
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                            color = colorScheme.onSurface,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Switch(
                                            checked = ui.preferExternalFocusPolicy,
                                            onCheckedChange = actions::setPreferExternalFocusPolicy,
                                            modifier = Modifier.scale(0.84f),
                                        )
                                    }

                                    // AudioFlinger diag + Clear logs
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        FilledTonalButton(
                                            onClick = actions::runAudioFlingerDiagnostics,
                                            enabled = !ui.isBusy,
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                            modifier = Modifier.weight(1.35f),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.GraphicEq,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = "抓取 AudioFlinger 诊断",
                                                style = MaterialTheme.typography.labelMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = actions::clearDevLogs,
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                            modifier = Modifier.weight(0.75f),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteSweep,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = "清空日志",
                                                style = MaterialTheme.typography.labelMedium,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Collapsible Active Streams & Effect Health Overview
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = EarSplitShapes.InnerCard,
                        color = colorScheme.surfaceContainerLow,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showStreamsOverview = !showStreamsOverview }
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "活跃流与音效状态速览 (${ui.apps.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colorScheme.onSurface,
                                )
                                Icon(
                                    imageVector = if (showStreamsOverview) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            AnimatedVisibility(
                                visible = showStreamsOverview,
                                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(),
                            ) {
                                if (ui.apps.isEmpty()) {
                                    Text(
                                        text = "当前暂无托管应用或活跃播放流",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        ui.apps.forEach { app ->
                                            val sessions = if (app.activeSessionIds.isEmpty()) "-" else app.activeSessionIds.joinToString(",")
                                            val players = if (app.playerTypes.isEmpty()) "-" else app.playerTypes.joinToString(",")
                                            val flags = if (app.trackFlags.isEmpty()) "-" else app.trackFlags.joinToString("|")
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(colorScheme.surfaceContainer)
                                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Text(
                                                        text = "${app.appName} (${channelRouteLabel(app.route)} · ${app.volumePercent}%)",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(
                                                        text = app.effectHealth.name,
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontFamily = FontFamily.Monospace,
                                                            fontWeight = FontWeight.Bold,
                                                        ),
                                                        color = colorScheme.primary,
                                                    )
                                                }
                                                Text(
                                                    text = "sid=[$sessions] type=[$players] flags=[$flags]",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontFamily = FontFamily.Monospace,
                                                        fontSize = 10.5.sp,
                                                    ),
                                                    color = colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Log Level Filter Bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            LogFilter.entries.forEach { filter ->
                                val selected = logFilter == filter
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(
                                            if (selected) colorScheme.secondaryContainer
                                            else colorScheme.surfaceContainerHigh,
                                        )
                                        .clickable { logFilter = filter }
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                ) {
                                    Text(
                                        text = filter.label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        color = if (selected) {
                                            colorScheme.onSecondaryContainer
                                        } else {
                                            colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "${filteredLogs.size} 条 · 最新在上",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                            if (filteredLogs.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        scope.launch { listState.animateScrollToItem(0) }
                                    },
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.VerticalAlignTop,
                                        contentDescription = "回到最新日志",
                                        tint = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Live Log Terminal Surface
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        shape = EarSplitShapes.InnerCard,
                        color = semantic.terminalBackground,
                    ) {
                        if (filteredLogs.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "暂无符合条件的运行日志",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = semantic.terminalMuted,
                                )
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                items(filteredLogs, key = { it.id }) { entry ->
                                    TerminalLogRow(entry = entry)
                                }
                            }
                        }
                    }
                }

                // Pinned Bottom Export Action Bar
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = colorScheme.surfaceContainerLow,
                    tonalElevation = 2.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = REPORT_EXPORT_HINT,
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    scope.launch {
                                        val clipboardText = withContext(Dispatchers.Default) {
                                            truncateReportForClipboard(actions.buildDiagnosticReport())
                                        }
                                        val message = try {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            clipboard.setPrimaryClip(ClipData.newPlainText("EarSplit 排障报告", clipboardText))
                                            COPY_SUCCESS_MESSAGE
                                        } catch (_: Throwable) {
                                            COPY_FAILURE_MESSAGE
                                        }
                                        snackbarHostState.currentSnackbarData?.dismiss()
                                        snackbarHostState.showSnackbar(message)
                                    }
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "复制完整报告",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            Button(
                                onClick = {
                                    if (isExporting) return@Button
                                    isExporting = true
                                    scope.launch {
                                        try {
                                            val uri = withContext(Dispatchers.IO) {
                                                actions.exportDiagnosticReportFile()
                                            }
                                            if (uri == null) {
                                                snackbarHostState.currentSnackbarData?.dismiss()
                                                snackbarHostState.showSnackbar("导出报告失败，请先尝试复制完整报告")
                                                return@launch
                                            }
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                putExtra(Intent.EXTRA_SUBJECT, "EarSplit 排障报告")
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(shareIntent, "分享 EarSplit 排障报告"))
                                        } catch (_: ActivityNotFoundException) {
                                            snackbarHostState.currentSnackbarData?.dismiss()
                                            snackbarHostState.showSnackbar("未找到可用于分享的应用，请使用复制报告")
                                        } finally {
                                            isExporting = false
                                        }
                                    }
                                },
                                enabled = !isExporting,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.IosShare,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "导出分享 (.txt)",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 16.dp, end = 16.dp, bottom = 112.dp),
            )
        }
    }
}

@Composable
private fun TerminalLogRow(entry: DevLogEntry) {
    val semantic = EarSplitTheme.semantic
    val levelColor = when (entry.level) {
        DevLogLevel.DEBUG -> semantic.logDebug
        DevLogLevel.INFO -> semantic.logInfo
        DevLogLevel.WARN -> semantic.logWarn
        DevLogLevel.ERROR -> semantic.logError
    }
    val levelLetter = entry.level.name.first().toString()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(semantic.terminalSurface)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(levelColor.copy(alpha = 0.2f))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    text = levelLetter,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 10.sp,
                    ),
                    color = levelColor,
                )
            }
            Text(
                text = entry.tag,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                ),
                color = levelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = entry.formattedTime,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                ),
                color = semantic.terminalMuted,
            )
        }
        Text(
            text = entry.message,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
            ),
            color = semantic.terminalText,
        )
    }
}

private fun truncateReportForClipboard(report: String): String {
    if (report.length <= CLIPBOARD_MAX_CHARS) return report
    val available = CLIPBOARD_MAX_CHARS - CLIPBOARD_TRUNCATION_NOTICE.length
    val maxHead = minOf(CLIPBOARD_HEAD_MAX_CHARS, available / 4)
    val rawHead = report.substring(0, maxHead)
    val headBreak = rawHead.lastIndexOf('\n')
    val head = if (headBreak > maxHead / 2) rawHead.substring(0, headBreak) else rawHead

    val maxTail = available - head.length
    val rawTailStart = (report.length - maxTail).coerceAtLeast(head.length)
    val tailBreak = report.indexOf('\n', rawTailStart)
    val tail = if (tailBreak in rawTailStart until report.length - 1) {
        report.substring(tailBreak + 1)
    } else {
        report.substring(rawTailStart)
    }

    return head + CLIPBOARD_TRUNCATION_NOTICE + tail
}
