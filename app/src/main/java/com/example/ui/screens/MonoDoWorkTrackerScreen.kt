package com.example.ui.screens

import android.graphics.Color as AndroidColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FocusSessionEntity
import com.example.data.model.WorkAnalyticsCalculator
import com.example.data.model.WorkBreakdownItem
import com.example.data.model.WorkStreamEntity
import com.example.data.model.WorkTimeframe
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MonoDoThemeTokens
import com.example.ui.util.HapticFeedbackHelper
import com.example.ui.util.LocalDayUtils
import com.example.ui.viewmodel.TaskViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun parseWorkColor(hex: String, fallback: Color): Color {
    return try {
        Color(AndroidColor.parseColor(hex))
    } catch (_: Exception) {
        fallback
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MonoDoWorkTrackerScreen(
    viewModel: TaskViewModel,
    modifier: Modifier = Modifier
) {
    val colors = MonoDoThemeTokens.colors
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current

    val pomodoroState by viewModel.pomodoroState.collectAsState()
    val workStreams by viewModel.allWorkStreams.collectAsState()
    val focusSessions by viewModel.focusSessions.collectAsState()

    var selectedTimeframe by remember { mutableStateOf(WorkTimeframe.TODAY) }
    var showAddWorkDialog by remember { mutableStateOf(false) }
    var editingWorkStream by remember { mutableStateOf<WorkStreamEntity?>(null) }
    var pendingSwitchWork by remember { mutableStateOf<WorkStreamEntity?>(null) }
    var showCustomMinutesDialog by remember { mutableStateOf(false) }

    val todayEpochDay = LocalDayUtils.toLocalEpochDay()
    val todayMinutesByWork = remember(focusSessions, todayEpochDay) {
        WorkAnalyticsCalculator.computeTodayMinutesByWork(focusSessions, todayEpochDay)
    }
    val analyticsSummary = remember(workStreams, focusSessions, selectedTimeframe, todayEpochDay) {
        WorkAnalyticsCalculator.computeSummary(workStreams, focusSessions, selectedTimeframe, todayEpochDay)
    }

    val activeWork = remember(workStreams, pomodoroState.activeWorkId) {
        pomodoroState.activeWorkId?.let { id -> workStreams.firstOrNull { it.id == id } }
    }
    val activeWorkColor = remember(activeWork, colors.accent) {
        activeWork?.let { parseWorkColor(it.colorHex, colors.accent) } ?: colors.accent
    }
    val activeWorkTodayMins = activeWork?.let { todayMinutesByWork[it.id] ?: 0 } ?: 0

    // For Work mode: count-up progress (0 -> 1). For unlogged break cue: remaining progress.
    val rawProgress = if (pomodoroState.isBreak) {
        if (pomodoroState.totalSeconds > 0) {
            (pomodoroState.secondsRemaining.toFloat() / pomodoroState.totalSeconds.toFloat()).coerceIn(0f, 1f)
        } else 0f
    } else {
        pomodoroState.elapsedProgress
    }
    val animatedProgress by animateFloatAsState(targetValue = rawProgress, label = "workRingProgress")

    val primaryClockText = if (pomodoroState.isBreak) {
        WorkAnalyticsCalculator.formatClock(pomodoroState.secondsRemaining)
    } else {
        WorkAnalyticsCalculator.formatClock(pomodoroState.elapsedSeconds)
    }
    val targetCapText = WorkAnalyticsCalculator.formatClock(pomodoroState.totalSeconds)
    val isIdle = !pomodoroState.isRunning && pomodoroState.elapsedSeconds == 0

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .testTag("work_tracker_screen")
    ) {
        // ==================== 1. WORK STREAMS SELECTOR ====================
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "WORK STREAMS",
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondaryInk,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                    .clickable {
                        HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                        showAddWorkDialog = true
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("add_work_stream_button"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Add Work Stream",
                    tint = colors.primaryInk,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Add Work",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.primaryInk,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (workStreams.isEmpty()) {
            // Clean zero-dummy-data prompt
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                    .clickable {
                        HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                        showAddWorkDialog = true
                    }
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("empty_work_streams_card"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Create your first work stream",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.primaryInk,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Track Research, Scripting, Editing or any custom work separately.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.secondaryInk,
                        lineHeight = 16.sp
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(colors.accent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Create Work",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(end = 4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(workStreams, key = { it.id }) { stream ->
                    val isSelected = activeWork?.id == stream.id
                    val dotColor = parseWorkColor(stream.colorHex, colors.accent)
                    val todayMins = todayMinutesByWork[stream.id] ?: 0
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) colors.primaryInk else colors.surface)
                            .border(
                                width = 1.dp,
                                color = if (isSelected) colors.primaryInk else colors.border,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .combinedClickable(
                                onClick = {
                                    HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                                    if (!isSelected) {
                                        if (!pomodoroState.isBreak && (pomodoroState.isRunning || pomodoroState.elapsedSeconds > 0)) {
                                            pendingSwitchWork = stream
                                        } else {
                                            viewModel.selectWorkStream(stream)
                                        }
                                    }
                                },
                                onLongClick = {
                                    HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                                    editingWorkStream = stream
                                }
                            )
                            .padding(horizontal = 13.dp, vertical = 10.dp)
                            .testTag("work_stream_chip_${stream.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stream.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSelected) colors.canvas else colors.primaryInk,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (todayMins > 0) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = WorkAnalyticsCalculator.formatDuration(todayMins),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = if (isSelected) colors.canvas.copy(alpha = 0.72f) else colors.secondaryInk,
                                fontSize = 10.5.sp
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // ==================== 2. LIVE COUNT-UP STOPWATCH STAGE ====================
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surface)
                .border(1.dp, colors.border, RoundedCornerShape(20.dp))
                .padding(horizontal = 18.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Card Header: Active Work + Edit button + Today Total
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (pomodoroState.isBreak) colors.success else activeWorkColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            pomodoroState.isBreak -> "Break • Not Counted"
                            activeWork != null -> activeWork.name
                            else -> "General Work"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.primaryInk,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (activeWork != null && !pomodoroState.isBreak) {
                        Spacer(modifier = Modifier.width(4.dp))
                        IconButton(
                            onClick = { editingWorkStream = activeWork },
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("edit_active_work_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Edit Work Stream",
                                tint = colors.mutedInk,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.tileBg)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = if (pomodoroState.isBreak) {
                            "UNLOGGED"
                        } else {
                            "TODAY ${WorkAnalyticsCalculator.formatDuration(activeWorkTodayMins)}"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = if (pomodoroState.isBreak) colors.success else colors.secondaryInk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Radial Progress Ring with Count-Up Stopwatch Readout
            Box(
                modifier = Modifier.size(214.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 9.dp.toPx()
                    drawCircle(
                        color = colors.border,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                    if (animatedProgress > 0.001f) {
                        drawArc(
                            color = if (pomodoroState.isBreak) colors.success else colors.accent,
                            startAngle = -90f,
                            sweepAngle = animatedProgress * 360f,
                            useCenter = false,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = when {
                            pomodoroState.isBreak && pomodoroState.isRunning -> "RESTING"
                            pomodoroState.isBreak -> "BREAK PAUSED"
                            pomodoroState.isRunning -> "TRACKING"
                            pomodoroState.elapsedSeconds > 0 -> "PAUSED"
                            else -> "READY"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            pomodoroState.isBreak -> colors.success
                            pomodoroState.isRunning -> colors.accent
                            else -> colors.mutedInk
                        },
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        fontSize = 10.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = primaryClockText,
                        style = MaterialTheme.typography.displayMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily
                        ),
                        fontWeight = FontWeight.Bold,
                        color = colors.primaryInk,
                        letterSpacing = (-1.5).sp,
                        modifier = Modifier.testTag("work_timer_display")
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (pomodoroState.isBreak) {
                            "not added to work"
                        } else {
                            "/ $targetCapText block"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = colors.secondaryInk,
                        fontSize = 11.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Block Target Selector (25m / 50m / Custom) when idle in Work mode
            if (!pomodoroState.isBreak) {
                val isCustomPreset = pomodoroState.focusMinutes != 25 && pomodoroState.focusMinutes != 50
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.tileBg)
                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    listOf(25 to "25m", 50 to "50m").forEach { (mins, label) ->
                        val selected = pomodoroState.focusMinutes == mins
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (selected) colors.surface else Color.Transparent)
                                .border(
                                    width = if (selected) 1.dp else 0.dp,
                                    color = if (selected) colors.border else Color.Transparent,
                                    shape = RoundedCornerShape(7.dp)
                                )
                                .clickable(enabled = !pomodoroState.isRunning) {
                                    HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                                    viewModel.setWorkBlockMinutes(mins)
                                }
                                .padding(horizontal = 16.dp, vertical = 7.dp)
                                .testTag("work_block_${mins}m")
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = when {
                                    pomodoroState.isRunning && !selected -> colors.mutedInk
                                    selected -> colors.primaryInk
                                    else -> colors.secondaryInk
                                },
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (isCustomPreset) colors.surface else Color.Transparent)
                            .border(
                                width = if (isCustomPreset) 1.dp else 0.dp,
                                color = if (isCustomPreset) colors.border else Color.Transparent,
                                shape = RoundedCornerShape(7.dp)
                            )
                            .clickable(enabled = !pomodoroState.isRunning) {
                                HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                                showCustomMinutesDialog = true
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                            .testTag("work_block_custom")
                    ) {
                        Text(
                            text = if (isCustomPreset) "${pomodoroState.focusMinutes}m" else "Custom",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = when {
                                pomodoroState.isRunning && !isCustomPreset -> colors.mutedInk
                                isCustomPreset -> colors.primaryInk
                                else -> colors.secondaryInk
                            },
                            fontWeight = if (isCustomPreset) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))
            }

            // Primary Controls Row
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = {
                        HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                        if (workStreams.isEmpty() && !pomodoroState.isRunning && !pomodoroState.isBreak) {
                            showAddWorkDialog = true
                        } else {
                            viewModel.togglePomodoro()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = when {
                            pomodoroState.isRunning -> colors.primaryInk
                            pomodoroState.isBreak -> colors.success
                            else -> colors.accent
                        },
                        contentColor = if (pomodoroState.isRunning) colors.canvas else Color.White
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("pomodoro_toggle_button")
                ) {
                    Icon(
                        imageVector = if (pomodoroState.isRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (pomodoroState.isRunning) "Pause" else "Start",
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            pomodoroState.isRunning -> "Pause"
                            pomodoroState.isBreak -> "Resume Break"
                            pomodoroState.elapsedSeconds > 0 -> "Resume"
                            workStreams.isEmpty() -> "Add Work to Start"
                            else -> "Start ${pomodoroState.focusMinutes}m"
                        },
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                // Early Finish & Log button (when >= 1m elapsed in Work mode)
                if (!pomodoroState.isBreak && pomodoroState.elapsedSeconds >= 60) {
                    val minsLogged = pomodoroState.elapsedSeconds / 60
                    Button(
                        onClick = {
                            HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                            viewModel.finishAndLogWorkBlockEarly()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.surface,
                            contentColor = colors.primaryInk
                        ),
                        border = BorderStroke(1.dp, colors.border),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("work_save_early_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Save progress",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Save ${minsLogged}m",
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                } else if (pomodoroState.isBreak) {
                    Button(
                        onClick = {
                            HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                            viewModel.exitUnloggedBreak()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.surface,
                            contentColor = colors.primaryInk
                        ),
                        border = BorderStroke(1.dp, colors.border),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("work_end_break_button")
                    ) {
                        Text(
                            text = "Back to Work",
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                if (!isIdle || pomodoroState.isBreak) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.canvas)
                            .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                            .clickable {
                                HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                                viewModel.resetPomodoro()
                            }
                            .testTag("pomodoro_reset_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Reset Timer",
                            tint = colors.secondaryInk,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Block Completed Strip (+25m logged + Start Next + Optional 5m Unlogged Break)
            AnimatedVisibility(
                visible = pomodoroState.lastCompletedBlockMinutes != null && !pomodoroState.isRunning && !pomodoroState.isBreak,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                val mins = pomodoroState.lastCompletedBlockMinutes ?: 0
                val completedWork = pomodoroState.lastCompletedWorkName ?: "Work"
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.successSoft)
                        .border(1.dp, colors.successBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = colors.success,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "+${mins}m logged to $completedWork",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.primaryInk,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss",
                            tint = colors.secondaryInk,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { viewModel.dismissLastCompletedBanner() }
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                                .clickable {
                                    HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                                    viewModel.startUnloggedBreak(5)
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                .testTag("start_unlogged_break_button")
                        ) {
                            Text(
                                text = "5m Break (Not Counted)",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.secondaryInk,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // ==================== 3. WORK BREAKDOWN (TODAY / 7 DAYS / ALL TIME) ====================
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "WORK BREAKDOWN",
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondaryInk,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            // Compact monochrome timeframe segmented bar
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.border, RoundedCornerShape(9.dp))
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                WorkTimeframe.entries.forEach { frame ->
                    val isSel = selectedTimeframe == frame
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (isSel) colors.primaryInk else Color.Transparent)
                            .clickable {
                                HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                                selectedTimeframe = frame
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("work_timeframe_${frame.name.lowercase()}")
                    ) {
                        Text(
                            text = frame.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) colors.canvas else colors.secondaryInk,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // KPI Summary Strip + Ranked Per-Work Progress Rows
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .border(1.dp, colors.border, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = WorkAnalyticsCalculator.formatDuration(analyticsSummary.totalMinutes),
                        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = colors.primaryInk,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.testTag("work_total_duration")
                    )
                    Text(
                        text = "${selectedTimeframe.label.uppercase(Locale.getDefault())} WORKED",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.secondaryInk,
                        fontSize = 10.sp,
                        letterSpacing = 0.7.sp
                    )
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(34.dp)
                        .background(colors.border)
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 16.dp)
                ) {
                    Text(
                        text = "${analyticsSummary.totalBlocks}",
                        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = colors.primaryInk,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (analyticsSummary.totalBlocks == 1) "BLOCK LOGGED" else "BLOCKS LOGGED",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.secondaryInk,
                        fontSize = 10.sp,
                        letterSpacing = 0.7.sp
                    )
                }
            }

            if (analyticsSummary.items.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = colors.border, thickness = 1.dp)
                Spacer(modifier = Modifier.height(14.dp))

                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    analyticsSummary.items.forEach { item ->
                        WorkBreakdownRow(item = item)
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = colors.border, thickness = 1.dp)
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.Timer,
                        contentDescription = null,
                        tint = colors.mutedInk,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "No work blocks logged for ${selectedTimeframe.label.lowercase(Locale.getDefault())} yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.secondaryInk
                    )
                }
            }
        }

        // ==================== 4. RECENT WORK BLOCKS ====================
        val recentSessions = remember(analyticsSummary.filteredSessions) {
            analyticsSummary.filteredSessions.take(8)
        }
        if (recentSessions.isNotEmpty()) {
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = "RECENT BLOCKS",
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondaryInk,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Spacer(modifier = Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.border, RoundedCornerShape(16.dp))
            ) {
                val streamMap = remember(workStreams) { workStreams.associateBy { it.id } }
                val timeFmt = remember(selectedTimeframe) {
                    if (selectedTimeframe == WorkTimeframe.TODAY) {
                        SimpleDateFormat("h:mm a", Locale.getDefault())
                    } else {
                        SimpleDateFormat("MMM d • h:mm a", Locale.getDefault())
                    }
                }
                recentSessions.forEachIndexed { idx, session ->
                    val linked = session.workStreamId?.let { streamMap[it] }
                    val dotColor = linked?.let { parseWorkColor(it.colorHex, colors.accent) } ?: colors.mutedInk
                    val title = linked?.name
                        ?: session.workStreamName.takeIf { it.isNotBlank() }
                        ?: session.taskTitle.takeIf { it.isNotBlank() }
                        ?: "General Work"

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.primaryInk,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = timeFmt.format(Date(session.completedAt)),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.mutedInk,
                                fontSize = 10.5.sp
                            )
                        }
                        Text(
                            text = "+${WorkAnalyticsCalculator.formatDuration(session.durationMinutes)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = colors.primaryInk,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(
                            onClick = {
                                HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                                viewModel.deleteFocusSession(session)
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete work log",
                                tint = colors.mutedInk,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                    if (idx < recentSessions.lastIndex) {
                        HorizontalDivider(color = colors.border, thickness = 1.dp)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(92.dp))
    }

    // ==================== DIALOGS ====================

    if (showAddWorkDialog) {
        WorkStreamEditorDialog(
            initialWork = null,
            onDismiss = { showAddWorkDialog = false },
            onSave = { name, colorHex, defaultMins ->
                viewModel.addWorkStream(name, colorHex, defaultMins)
                showAddWorkDialog = false
            },
            onDelete = null
        )
    }

    editingWorkStream?.let { work ->
        WorkStreamEditorDialog(
            initialWork = work,
            onDismiss = { editingWorkStream = null },
            onSave = { name, colorHex, defaultMins ->
                viewModel.updateWorkStream(
                    work.copy(name = name, colorHex = colorHex, defaultBlockMinutes = defaultMins)
                )
                editingWorkStream = null
            },
            onDelete = {
                viewModel.deleteWorkStream(work)
                editingWorkStream = null
            }
        )
    }

    if (showCustomMinutesDialog) {
        CustomBlockMinutesDialog(
            currentMinutes = pomodoroState.focusMinutes,
            onDismiss = { showCustomMinutesDialog = false },
            onConfirm = { mins ->
                viewModel.setWorkBlockMinutes(mins)
                showCustomMinutesDialog = false
            }
        )
    }

    pendingSwitchWork?.let { nextWork ->
        val elapsedMins = pomodoroState.elapsedSeconds / 60
        AlertDialog(
            onDismissRequest = { pendingSwitchWork = null },
            containerColor = colors.surface,
            title = {
                Text(
                    text = "Switch to ${nextWork.name}?",
                    fontWeight = FontWeight.Bold,
                    color = colors.primaryInk
                )
            },
            text = {
                Text(
                    text = if (elapsedMins >= 1) {
                        "Your current timer has ${WorkAnalyticsCalculator.formatClock(pomodoroState.elapsedSeconds)} elapsed. Save ${elapsedMins}m before switching?"
                    } else {
                        "Your current timer is active (${WorkAnalyticsCalculator.formatClock(pomodoroState.elapsedSeconds)}). Switching will reset it and load ${nextWork.name}."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.secondaryInk
                )
            },
            confirmButton = {
                if (elapsedMins >= 1) {
                    Button(
                        onClick = {
                            viewModel.selectWorkStream(nextWork, logPartialBeforeSwitch = true)
                            pendingSwitchWork = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = Color.White
                        )
                    ) {
                        Text("Save ${elapsedMins}m & Switch")
                    }
                } else {
                    Button(
                        onClick = {
                            viewModel.selectWorkStream(nextWork, logPartialBeforeSwitch = false)
                            pendingSwitchWork = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primaryInk,
                            contentColor = colors.canvas
                        )
                    ) {
                        Text("Switch")
                    }
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (elapsedMins >= 1) {
                        TextButton(
                            onClick = {
                                viewModel.selectWorkStream(nextWork, logPartialBeforeSwitch = false)
                                pendingSwitchWork = null
                            }
                        ) {
                            Text("Discard", color = colors.danger)
                        }
                    }
                    TextButton(onClick = { pendingSwitchWork = null }) {
                        Text("Cancel", color = colors.secondaryInk)
                    }
                }
            }
        )
    }
}

@Composable
private fun WorkBreakdownRow(item: WorkBreakdownItem) {
    val colors = MonoDoThemeTokens.colors
    val dotColor = parseWorkColor(item.colorHex, colors.accent)
    val animatedShare by animateFloatAsState(
        targetValue = item.shareFraction.coerceIn(0.03f, 1f),
        label = "workShareBar"
    )
    val pct = (item.shareFraction * 100f).toInt()

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.primaryInk,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "• ${item.blockCount} ${if (item.blockCount == 1) "block" else "blocks"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedInk,
                    fontSize = 11.sp
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = WorkAnalyticsCalculator.formatDuration(item.totalMinutes),
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = colors.primaryInk,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${pct}%",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = colors.secondaryInk,
                    fontSize = 10.5.sp
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(colors.tileBg)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedShare)
                    .height(5.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(dotColor)
            )
        }
    }
}

@Composable
private fun WorkStreamEditorDialog(
    initialWork: WorkStreamEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, Int) -> Unit,
    onDelete: (() -> Unit)?
) {
    val colors = MonoDoThemeTokens.colors
    val isEditing = initialWork != null
    var name by remember { mutableStateOf(initialWork?.name ?: "") }
    var selectedHex by remember {
        mutableStateOf(initialWork?.colorHex ?: WorkAnalyticsCalculator.WORK_COLOR_PALETTE.first())
    }
    var blockMinutesText by remember {
        mutableStateOf((initialWork?.defaultBlockMinutes ?: 25).toString())
    }

    val parsedMins = blockMinutesText.toIntOrNull()?.coerceIn(1, 180) ?: 25

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Text(
                text = if (isEditing) "Edit Work Stream" else "New Work Stream",
                fontWeight = FontWeight.Bold,
                color = colors.primaryInk
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 28) name = it },
                    placeholder = { Text("e.g. Research, Scripting, Editing") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.primaryInk,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.primaryInk,
                        unfocusedTextColor = colors.primaryInk
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("work_name_input")
                )

                // Quick fill suggestions (only populate text field when user taps)
                if (!isEditing) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(WorkAnalyticsCalculator.QUICK_SUGGESTIONS) { suggestion ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.tileBg)
                                    .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                                    .clickable { name = suggestion }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = suggestion,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.secondaryInk,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                // Default Block Duration
                Column {
                    Text(
                        text = "DEFAULT BLOCK (MINUTES)",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.secondaryInk,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(25, 45, 50).forEach { preset ->
                            val active = blockMinutesText == preset.toString()
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (active) colors.primaryInk else colors.tileBg)
                                    .border(1.dp, if (active) colors.primaryInk else colors.border, RoundedCornerShape(8.dp))
                                    .clickable { blockMinutesText = preset.toString() }
                                    .padding(horizontal = 11.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "${preset}m",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = if (active) colors.canvas else colors.primaryInk,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        OutlinedTextField(
                            value = blockMinutesText,
                            onValueChange = { input ->
                                if (input.length <= 3 && input.all { it.isDigit() }) {
                                    blockMinutesText = input
                                }
                            },
                            singleLine = true,
                            suffix = { Text("m", style = MaterialTheme.typography.labelSmall) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.primaryInk,
                                unfocusedBorderColor = colors.border,
                                focusedTextColor = colors.primaryInk,
                                unfocusedTextColor = colors.primaryInk
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Color Dot Selector
                Column {
                    Text(
                        text = "ACCENT MARKER",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.secondaryInk,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        WorkAnalyticsCalculator.WORK_COLOR_PALETTE.forEach { hex ->
                            val swatch = parseWorkColor(hex, colors.accent)
                            val isChosen = selectedHex.equals(hex, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(
                                        width = if (isChosen) 2.5.dp else 1.dp,
                                        color = if (isChosen) colors.primaryInk else colors.border,
                                        shape = CircleShape
                                    )
                                    .clickable { selectedHex = hex },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isChosen) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim(), selectedHex, parsedMins) },
                enabled = name.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = Color.White
                ),
                modifier = Modifier.testTag("save_work_stream_button")
            ) {
                Text(if (isEditing) "Save" else "Add Work", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Delete", color = colors.danger)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = colors.secondaryInk)
                }
            }
        }
    )
}

@Composable
private fun CustomBlockMinutesDialog(
    currentMinutes: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val colors = MonoDoThemeTokens.colors
    var input by remember { mutableStateOf(currentMinutes.toString()) }
    val validMinutes = input.toIntOrNull()?.takeIf { it in 1..180 }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Text(
                text = "Custom Block Length",
                fontWeight = FontWeight.Bold,
                color = colors.primaryInk
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Timer auto-stops and logs when this cap is reached (1–180 min).",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryInk
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { raw ->
                        if (raw.length <= 3 && raw.all { it.isDigit() }) input = raw
                    },
                    singleLine = true,
                    suffix = { Text("minutes") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.primaryInk,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.primaryInk,
                        unfocusedTextColor = colors.primaryInk
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(15, 30, 45, 60, 90).forEach { m ->
                        val active = input == m.toString()
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) colors.primaryInk else colors.tileBg)
                                .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                                .clickable { input = m.toString() }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "${m}m",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = if (active) colors.canvas else colors.primaryInk,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { validMinutes?.let(onConfirm) },
                enabled = validMinutes != null,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = Color.White
                )
            ) {
                Text("Set Block", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.secondaryInk)
            }
        }
    )
}
