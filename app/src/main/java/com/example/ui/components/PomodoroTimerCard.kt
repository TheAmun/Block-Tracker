package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.LectureItem
import com.example.data.model.PomodoroPhase
import com.example.data.model.PomodoroUiState
import com.example.ui.theme.LocalAppStrings
import com.example.ui.theme.LocalBlockColors

private val FOCUS_PRESET_MINUTES = listOf(15, 25, 45, 50)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PomodoroTimerCard(
    state: PomodoroUiState,
    allLectures: List<LectureItem>,
    lockedLecture: LectureItem? = null,
    collapsible: Boolean = false,
    initiallyExpanded: Boolean = true,
    onToggleStartPause: () -> Unit,
    onReset: () -> Unit,
    onSelectPhase: (PomodoroPhase) -> Unit,
    onSelectFocusMinutes: (Int) -> Unit,
    onSelectTargetLecture: (Long?) -> Unit,
    onSessionNoteChange: (String) -> Unit,
    onFinishAndLogEarly: () -> Unit,
    modifier: Modifier = Modifier
) {
    val blockColors = LocalBlockColors.current
    val strings = LocalAppStrings.current
    val haptic = LocalHapticFeedback.current
    var expanded by rememberSaveable(collapsible, initiallyExpanded) {
        mutableStateOf(initiallyExpanded || state.isRunning || state.hasStarted)
    }
    var lectureDropdownExpanded by remember { mutableStateOf(false) }

    val activeAccent by animateColorAsState(
        targetValue = when (state.phase) {
            PomodoroPhase.FOCUS -> MaterialTheme.colorScheme.primary
            PomodoroPhase.SHORT_BREAK -> blockColors.revised
            PomodoroPhase.LONG_BREAK -> MaterialTheme.colorScheme.secondary
        },
        animationSpec = tween(220),
        label = "pomodoro_accent"
    )
    val animatedProgress by animateFloatAsState(
        targetValue = state.progressFraction,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "pomodoro_progress"
    )

    val activeTargetLecture = remember(allLectures, state.targetLectureId) {
        allLectures.firstOrNull { it.lecture.id == state.targetLectureId }
    }
    val isBoundToDifferentLecture = lockedLecture != null &&
        state.targetLectureId != null &&
        state.targetLectureId != lockedLecture.lecture.id

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("pomodoro_timer_card"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (state.isRunning) activeAccent.copy(alpha = 0.45f) else blockColors.cardBorder
        ),
        tonalElevation = if (state.isRunning) 1.5.dp else 0.5.dp
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            // Header row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (collapsible) {
                            Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { expanded = !expanded }
                        } else Modifier
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(activeAccent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Timer,
                            contentDescription = null,
                            tint = activeAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = strings.pomodoroTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (state.isRunning) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(activeAccent)
                                )
                            }
                        }
                        val subtitle = when {
                            state.isRunning && activeTargetLecture != null ->
                                "${strings.pomodoroPhaseLabel(state.phase)} · ${state.formattedTime} · ${activeTargetLecture.lecture.name}"
                            state.isRunning ->
                                "${strings.pomodoroPhaseLabel(state.phase)} · ${state.formattedTime}"
                            state.completedFocusSessions > 0 ->
                                strings.pomodoroSessionsLogged(state.completedFocusSessions)
                            else ->
                                strings.pomodoroSubtitleDefault
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (collapsible) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (!expanded) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(activeAccent.copy(alpha = 0.14f))
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = state.formattedTime,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = activeAccent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (expanded) strings.pomodoroCollapseCd else strings.pomodoroExpandCd,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(24.dp)
                                .testTag("pomodoro_expand_toggle")
                        )
                    }
                } else if (state.completedFocusSessions > 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(blockColors.revisedBg)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = strings.pomodoroDonePill(state.completedFocusSessions),
                            style = MaterialTheme.typography.labelSmall,
                            color = blockColors.revised,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = !collapsible || expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Phase selector tabs
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            PomodoroPhase.entries.forEach { phase ->
                                val selected = state.phase == phase
                                val bg by animateColorAsState(
                                    targetValue = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                                    animationSpec = tween(160),
                                    label = "phase_bg_${phase.name}"
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(bg)
                                        .clickable { onSelectPhase(phase) }
                                        .padding(vertical = 8.dp)
                                        .testTag("pomodoro_phase_${phase.name.lowercase()}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = strings.pomodoroPhaseLabel(phase),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) activeAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Circular Countdown Ring
                    val trackColor = MaterialTheme.colorScheme.surfaceVariant
                    Box(
                        modifier = Modifier.size(164.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.matchParentSize()) {
                            val strokePx = 10.dp.toPx()
                            val inset = strokePx / 2f
                            val arcSize = Size(size.width - strokePx, size.height - strokePx)
                            val topLeft = Offset(inset, inset)

                            drawArc(
                                color = trackColor,
                                startAngle = -90f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round)
                            )
                            if (animatedProgress > 0.001f) {
                                drawArc(
                                    color = activeAccent,
                                    startAngle = -90f,
                                    sweepAngle = 360f * animatedProgress,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                                )
                            }
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = state.formattedTime,
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.testTag("pomodoro_time_display")
                            )
                            Text(
                                text = strings.pomodoroPhaseLabel(state.phase),
                                style = MaterialTheme.typography.labelMedium,
                                color = activeAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Focus duration presets (when in Focus mode and not running)
                    if (state.phase == PomodoroPhase.FOCUS && !state.isRunning && !state.hasStarted) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FOCUS_PRESET_MINUTES.forEach { mins ->
                                val selected = state.focusDurationMinutes == mins
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectFocusMinutes(mins) },
                                    label = { Text(strings.minutesShort(mins)) },
                                    shape = RoundedCornerShape(999.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier.testTag("pomodoro_preset_$mins")
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Target lecture selector (on Home) or active lecture indicator (in Lecture Detail)
                    if (lockedLecture == null) {
                        if (allLectures.isNotEmpty()) {
                            val displayLecture = activeTargetLecture?.let {
                                "${it.subjectName} · ${it.lecture.name}"
                            } ?: strings.pomodoroSelectLecturePrompt

                            ExposedDropdownMenuBox(
                                expanded = lectureDropdownExpanded,
                                onExpandedChange = { lectureDropdownExpanded = it },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedTextField(
                                    value = displayLecture,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text(strings.pomodoroLogToLectureLabel) },
                                    trailingIcon = {
                                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = lectureDropdownExpanded)
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        unfocusedBorderColor = blockColors.cardBorder
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                        .testTag("pomodoro_lecture_selector")
                                )
                                ExposedDropdownMenu(
                                    expanded = lectureDropdownExpanded,
                                    onDismissRequest = { lectureDropdownExpanded = false }
                                ) {
                                    allLectures.forEach { item ->
                                        DropdownMenuItem(
                                            text = {
                                                Column {
                                                    Text(
                                                        text = item.lecture.name,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${item.subjectName} · ${strings.weekShort(item.lecture.week)}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            },
                                            onClick = {
                                                onSelectTargetLecture(item.lecture.id)
                                                lectureDropdownExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = strings.pomodoroAddLectureHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else if (isBoundToDifferentLecture) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = strings.pomodoroLoggingTo(activeTargetLecture?.lecture?.name ?: strings.pomodoroAnotherLecture),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { onSelectTargetLecture(lockedLecture.lecture.id) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(strings.pomodoroUseThisLecture, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }

                    if (state.phase == PomodoroPhase.FOCUS && state.targetLectureId != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = state.sessionNote,
                            onValueChange = onSessionNoteChange,
                            placeholder = { Text(strings.pomodoroSessionTagPlaceholder) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedBorderColor = blockColors.cardBorder,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pomodoro_session_note_input")
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Action buttons row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalIconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onReset()
                            },
                            enabled = state.isRunning || state.hasStarted,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("pomodoro_reset_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = strings.pomodoroResetCd
                            )
                        }

                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleStartPause()
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = activeAccent),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("pomodoro_start_pause_button")
                        ) {
                            Icon(
                                imageVector = if (state.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when {
                                    state.isRunning -> strings.pomodoroPause
                                    state.hasStarted -> strings.pomodoroResume
                                    state.phase == PomodoroPhase.FOCUS -> strings.pomodoroStartFocus
                                    else -> strings.pomodoroStartBreak
                                },
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (state.canLogEarly) {
                            FilledTonalButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onFinishAndLogEarly()
                                },
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("pomodoro_log_early_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircleOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(strings.pomodoroLog)
                            }
                        }
                    }
                }
            }
        }
    }
}
