package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.SessionType
import com.example.data.model.StudyStatus
import com.example.ui.components.CreatorWatermarkFooter
import com.example.ui.components.SegmentedProgressBar
import com.example.ui.components.calculateDaysUntilUtcDate
import com.example.ui.theme.LocalAppStrings
import com.example.ui.theme.LocalBlockColors
import com.example.ui.viewmodel.BlockTrackerUiState
import kotlin.math.ceil

private data class WeekStats(
    val week: Int,
    val total: Int,
    val studied: Int,
    val revised: Int
) {
    val completed: Int get() = studied + revised
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressDashboardScreen(
    uiState: BlockTrackerUiState,
    onOpenSearch: () -> Unit,
    onEditExamDate: () -> Unit,
    onSubjectClick: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val blockColors = LocalBlockColors.current
    val strings = LocalAppStrings.current
    val progress = uiState.overallProgress

    val weeklyStats = remember(uiState.allLectures) {
        uiState.allLectures
            .groupBy { it.lecture.week }
            .entries
            .sortedBy { it.key }
            .map { (week, items) ->
                WeekStats(
                    week = week,
                    total = items.size,
                    studied = items.count { it.lecture.studyStatus == StudyStatus.STUDIED },
                    revised = items.count { it.lecture.studyStatus == StudyStatus.REVISED }
                )
            }
    }

    val lectureOnlyStats = remember(uiState.allLectures) {
        val list = uiState.allLectures.filter { it.lecture.sessionType == SessionType.LECTURE }
        val done = list.count { it.lecture.studyStatus != StudyStatus.NOT_STUDIED }
        done to list.size
    }

    val labOnlyStats = remember(uiState.allLectures) {
        val list = uiState.allLectures.filter { it.lecture.sessionType == SessionType.LAB }
        val done = list.count { it.lecture.studyStatus != StudyStatus.NOT_STUDIED }
        done to list.size
    }

    val notesWrittenCount = remember(uiState.allLectures) {
        uiState.allLectures.count { it.lecture.notes.isNotBlank() }
    }

    val loggedPomodoroSessions = remember(uiState.allLectures) {
        val regex = Regex("Pomodoro #\\d+")
        uiState.allLectures.sumOf { regex.findAll(it.lecture.notes).count() }
    }

    val subjectsByReadiness = remember(uiState.subjectsWithStats) {
        uiState.subjectsWithStats.sortedWith(
            compareBy<com.example.data.model.SubjectWithStats> { it.completionFraction }
                .thenBy { it.revisedFraction }
                .thenBy { it.subject.name.lowercase() }
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = strings.navProgress,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            },
            actions = {
                IconButton(
                    onClick = onOpenSearch,
                    modifier = Modifier.testTag("progress_search_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = strings.actionSearch
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        if (uiState.allLectures.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, blockColors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Insights,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = strings.noProgressTitle,
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = strings.noProgressSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("progress_dashboard_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Mastery Donut Card
                item(key = "mastery_donut") {
                    MasteryDonutCard(
                        total = progress.total,
                        notStudied = progress.notStudied,
                        studied = progress.studied,
                        revised = progress.revised
                    )
                }

                // 2. Exam Pace & Daily Target Card
                item(key = "exam_pace") {
                    ExamPaceCard(
                        examTitle = uiState.examCountdown.title,
                        examDateMillis = uiState.examCountdown.examDateMillis,
                        notStudiedCount = progress.notStudied,
                        notRevisedCount = progress.notStudied + progress.studied,
                        onEditExamDate = onEditExamDate
                    )
                }

                // 3. Weekly Progress Stacked Bar Chart
                if (weeklyStats.isNotEmpty()) {
                    item(key = "weekly_chart") {
                        WeeklyProgressChartCard(weeks = weeklyStats)
                    }
                }

                // 4. Activity & Format Breakdown Grid (2x2)
                item(key = "activity_grid") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            DashboardStatTile(
                                icon = Icons.Outlined.MenuBook,
                                label = strings.lecturesLabel,
                                value = "${lectureOnlyStats.first}/${lectureOnlyStats.second}",
                                subtitle = strings.completedLower,
                                accent = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            DashboardStatTile(
                                icon = Icons.Outlined.Science,
                                label = strings.labsLabel,
                                value = "${labOnlyStats.first}/${labOnlyStats.second}",
                                subtitle = strings.completedLower,
                                accent = blockColors.revised,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            DashboardStatTile(
                                icon = Icons.Outlined.Description,
                                label = strings.notesWrittenLabel,
                                value = "$notesWrittenCount/${progress.total}",
                                subtitle = strings.lecturesNotedSubtitle,
                                accent = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f)
                            )
                            DashboardStatTile(
                                icon = Icons.Rounded.Timer,
                                label = strings.focusLogsLabel,
                                value = loggedPomodoroSessions.toString(),
                                subtitle = strings.materialsSavedSubtitle(uiState.allMaterials.size),
                                accent = blockColors.textAccent,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // 5. Subject Readiness Leaderboard (Least done first -> focus priority)
                if (subjectsByReadiness.isNotEmpty()) {
                    item(key = "subject_readiness_card") {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, blockColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(18.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = strings.subjectReadinessTitle,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = strings.needsFocusFirst,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(modifier = Modifier.height(14.dp))

                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    subjectsByReadiness.forEach { stat ->
                                        val swatch = blockColors.subjectColor(stat.subject.colorIndex)
                                        val pct = if (stat.totalLectures == 0) 0
                                        else ((stat.completedCount * 100f) / stat.totalLectures).toInt()

                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { onSubjectClick(stat.subject.id) }
                                                .padding(vertical = 4.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(9.dp)
                                                        .clip(CircleShape)
                                                        .background(swatch)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = stat.subject.name,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Text(
                                                    text = "${stat.completedCount}/${stat.totalLectures} ($pct%)",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = swatch,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            SegmentedProgressBar(
                                                completedFraction = stat.completionFraction,
                                                revisedFraction = stat.revisedFraction,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(7.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "creator_watermark_footer") {
                    CreatorWatermarkFooter()
                }
            }
        }
    }
}

@Composable
private fun MasteryDonutCard(
    total: Int,
    notStudied: Int,
    studied: Int,
    revised: Int
) {
    val blockColors = LocalBlockColors.current
    val strings = LocalAppStrings.current
    val completed = studied + revised
    val completedPct = if (total == 0) 0 else ((completed * 100f) / total).toInt()
    val revisedPct = if (total == 0) 0 else ((revised * 100f) / total).toInt()
    // Mastery weights Studied at 50% and Revised at 100%
    val masteryScore = if (total == 0) 0 else (((studied * 0.5f + revised) / total) * 100f).toInt()

    val animCompleted by animateFloatAsState(
        targetValue = if (total == 0) 0f else completed.toFloat() / total.toFloat(),
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "donut_completed"
    )
    val animRevised by animateFloatAsState(
        targetValue = if (total == 0) 0f else revised.toFloat() / total.toFloat(),
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "donut_revised"
    )

    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, blockColors.cardBorder),
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Box(
                    modifier = Modifier.size(134.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val stroke = 14.dp.toPx()
                        val inset = stroke / 2f
                        val arcSize = Size(size.width - stroke, size.height - stroke)
                        val topLeft = Offset(inset, inset)

                        drawArc(
                            color = trackColor,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                        if (animCompleted > 0.001f) {
                            drawArc(
                                color = blockColors.studied,
                                startAngle = -90f,
                                sweepAngle = 360f * animCompleted,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = stroke, cap = StrokeCap.Round)
                            )
                        }
                        if (animRevised > 0.001f) {
                            drawArc(
                                color = blockColors.revised,
                                startAngle = -90f,
                                sweepAngle = 360f * animRevised,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = stroke, cap = StrokeCap.Round)
                            )
                        }
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "$completedPct%",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = strings.completedLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = strings.masteryScore(masteryScore),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    DonutLegendRow(strings.statusRevised, revised, "$revisedPct%", blockColors.revised)
                    DonutLegendRow(
                        strings.statusStudied,
                        studied,
                        "${if (total == 0) 0 else ((studied * 100f) / total).toInt()}%",
                        blockColors.studied
                    )
                    DonutLegendRow(
                        strings.statusNotStudied,
                        notStudied,
                        "${if (total == 0) 0 else ((notStudied * 100f) / total).toInt()}%",
                        blockColors.notStudied
                    )
                }
            }
        }
    }
}

@Composable
private fun DonutLegendRow(label: String, count: Int, pct: String, dotColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = "$count ($pct)",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun ExamPaceCard(
    examTitle: String,
    examDateMillis: Long?,
    notStudiedCount: Int,
    notRevisedCount: Int,
    onEditExamDate: () -> Unit
) {
    val blockColors = LocalBlockColors.current
    val strings = LocalAppStrings.current
    val displayExamTitle = if (examTitle.equals("Block Exam", ignoreCase = true)) {
        strings.defaultExamTitle
    } else {
        examTitle
    }
    val daysLeft = remember(examDateMillis) {
        examDateMillis?.let { calculateDaysUntilUtcDate(it) }
    }

    Surface(
        onClick = onEditExamDate,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, blockColors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CalendarMonth,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = strings.studyPaceTargetTitle,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                if (examDateMillis != null) {
                    Text(
                        text = strings.formatUtcDate(examDateMillis),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            when {
                daysLeft == null -> {
                    Text(
                        text = strings.examPaceNoDate(displayExamTitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                daysLeft <= 0 -> {
                    Text(
                        text = if (daysLeft == 0L) strings.examPaceToday(displayExamTitle) else strings.examPacePassed(displayExamTitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                else -> {
                    val firstPassPerDay = if (notStudiedCount == 0) strings.paceDone else {
                        val rate = notStudiedCount.toDouble() / daysLeft.toDouble()
                        if (rate < 1.0) strings.onePerDays(ceil(1.0 / rate).toInt()) else strings.perDayRate(rate)
                    }
                    val revisePerDay = if (notRevisedCount == 0) strings.paceAllRevised else {
                        val rate = notRevisedCount.toDouble() / daysLeft.toDouble()
                        if (rate < 1.0) strings.onePerDays(ceil(1.0 / rate).toInt()) else strings.perDayRate(rate)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(blockColors.studiedBg)
                                .padding(12.dp)
                        ) {
                            Text(
                                text = firstPassPerDay,
                                style = MaterialTheme.typography.titleLarge,
                                color = blockColors.studied,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = strings.firstPassLeft(notStudiedCount),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(blockColors.revisedBg)
                                .padding(12.dp)
                        ) {
                            Text(
                                text = revisePerDay,
                                style = MaterialTheme.typography.titleLarge,
                                color = blockColors.revised,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = strings.fullRevisionDaysLeft(daysLeft),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeeklyProgressChartCard(weeks: List<WeekStats>) {
    val blockColors = LocalBlockColors.current
    val strings = LocalAppStrings.current
    val maxTotal = (weeks.maxOfOrNull { it.total } ?: 1).coerceAtLeast(1)

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, blockColors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.progressByWeekTitle,
                    style = MaterialTheme.typography.titleMedium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MiniLegendDot(strings.statusStudied, blockColors.studied)
                    MiniLegendDot(strings.statusRevised, blockColors.revised)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                weeks.forEach { w ->
                    val maxBarHeight = 108.dp
                    val totalRatio = w.total.toFloat() / maxTotal.toFloat()
                    val barHeight = (maxBarHeight * totalRatio).coerceAtLeast(24.dp)
                    val completedFraction = if (w.total == 0) 0f else w.completed.toFloat() / w.total.toFloat()
                    val revisedFraction = if (w.total == 0) 0f else w.revised.toFloat() / w.total.toFloat()

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(46.dp)
                    ) {
                        Text(
                            text = "${w.completed}/${w.total}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .height(maxBarHeight)
                                .width(28.dp),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(28.dp)
                                    .height(barHeight)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                if (completedFraction > 0.001f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(barHeight * completedFraction)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(blockColors.studied)
                                    )
                                }
                                if (revisedFraction > 0.001f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(barHeight * revisedFraction)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(blockColors.revised)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = strings.weekChartLabel(w.week),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniLegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DashboardStatTile(
    icon: ImageVector,
    label: String,
    value: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val blockColors = LocalBlockColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, blockColors.cardBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
