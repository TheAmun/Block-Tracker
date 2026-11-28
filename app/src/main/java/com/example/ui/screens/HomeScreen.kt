package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.PomodoroPhase
import com.example.data.model.PomodoroUiState
import com.example.data.model.ThemeMode
import com.example.ui.components.CreatorWatermarkFooter
import com.example.ui.components.DriveSyncBannerCard
import com.example.ui.components.ExamCountdownCard
import com.example.ui.components.OverallProgressCard
import com.example.ui.components.PomodoroTimerCard
import com.example.ui.components.TodayFocusCard
import com.example.ui.theme.LocalAppStrings
import com.example.ui.theme.LocalBlockColors
import com.example.ui.viewmodel.BlockTrackerUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: BlockTrackerUiState,
    pomodoroState: PomodoroUiState,
    onOpenSearch: () -> Unit,
    onOpenProgressDashboard: () -> Unit,
    onCycleTheme: () -> Unit,
    onToggleLanguage: () -> Unit,
    onEditExamDate: () -> Unit,
    onImportExcelClick: () -> Unit,
    onShowImportGuide: () -> Unit,
    onOpenDriveSync: () -> Unit,
    onSyncDriveNow: () -> Unit,
    onAddLectureClick: () -> Unit,
    onLectureClick: (Long) -> Unit,
    onTogglePomodoro: () -> Unit,
    onResetPomodoro: () -> Unit,
    onSelectPomodoroPhase: (PomodoroPhase) -> Unit,
    onSelectPomodoroMinutes: (Int) -> Unit,
    onSelectPomodoroLecture: (Long?) -> Unit,
    onPomodoroNoteChange: (String) -> Unit,
    onFinishAndLogPomodoroEarly: () -> Unit,
    modifier: Modifier = Modifier
) {
    val blockColors = LocalBlockColors.current
    val strings = LocalAppStrings.current

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = strings.appTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = strings.creatorWatermarkSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("creator_watermark_subtitle")
                    )
                }
            },
            actions = {
                Surface(
                    onClick = onToggleLanguage,
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                    modifier = Modifier
                        .padding(horizontal = 2.dp)
                        .semantics { contentDescription = strings.actionToggleLanguage }
                        .testTag("language_toggle_button")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = uiState.appLanguage.toggleLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                val themeIcon = when (uiState.themeMode) {
                    ThemeMode.SYSTEM -> Icons.Outlined.BrightnessAuto
                    ThemeMode.LIGHT -> Icons.Outlined.LightMode
                    ThemeMode.DARK -> Icons.Outlined.DarkMode
                }
                IconButton(
                    onClick = onCycleTheme,
                    modifier = Modifier.testTag("theme_toggle_button")
                ) {
                    Icon(
                        imageVector = themeIcon,
                        contentDescription = strings.actionToggleTheme
                    )
                }
                IconButton(
                    onClick = onOpenSearch,
                    modifier = Modifier.testTag("home_search_button")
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

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 4.dp,
                bottom = 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Exam Countdown Hero Card
            item(key = "exam_countdown") {
                ExamCountdownCard(
                    countdown = uiState.examCountdown,
                    onEditClick = onEditExamDate
                )
            }

            // Overall Progress Card (tap to open full Progress Dashboard)
            item(key = "overall_progress") {
                OverallProgressCard(
                    progress = uiState.overallProgress,
                    onClick = onOpenProgressDashboard
                )
            }

            // Compact Today's Focus Card (up to 3 priority lectures)
            if (uiState.allLectures.isNotEmpty()) {
                item(key = "todays_focus") {
                    TodayFocusCard(
                        suggestions = uiState.todaysFocus,
                        flaggedTotalCount = uiState.flaggedLecturesCount,
                        onLectureClick = onLectureClick
                    )
                }
            }

            // Integrated Pomodoro Study Timer Card (collapsible on Home)
            item(key = "home_pomodoro_timer") {
                PomodoroTimerCard(
                    state = pomodoroState,
                    allLectures = uiState.allLectures,
                    lockedLecture = null,
                    collapsible = true,
                    initiallyExpanded = false,
                    onToggleStartPause = onTogglePomodoro,
                    onReset = onResetPomodoro,
                    onSelectPhase = onSelectPomodoroPhase,
                    onSelectFocusMinutes = onSelectPomodoroMinutes,
                    onSelectTargetLecture = onSelectPomodoroLecture,
                    onSessionNoteChange = onPomodoroNoteChange,
                    onFinishAndLogEarly = onFinishAndLogPomodoroEarly
                )
            }

            // Quick Actions: Import Excel/CSV + Add Lecture
            item(key = "quick_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onImportExcelClick,
                        enabled = !uiState.isImporting,
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                        modifier = Modifier
                            .weight(1.15f)
                            .testTag("import_excel_button")
                    ) {
                        if (uiState.isImporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.UploadFile,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (uiState.isImporting) strings.importingEllipsis else strings.importExcel,
                            maxLines = 1
                        )
                    }

                    OutlinedButton(
                        onClick = onAddLectureClick,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, blockColors.cardBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_add_lecture_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.addLecture, maxLines = 1)
                    }

                    Surface(
                        onClick = onShowImportGuide,
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, blockColors.cardBorder),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("import_guide_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = strings.importFormatGuideCd,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Google Drive / Sheets Auto-Sync Card
            item(key = "drive_sync_card") {
                DriveSyncBannerCard(
                    config = uiState.driveSyncConfig,
                    isSyncing = uiState.isSyncingDrive,
                    onOpenSettings = onOpenDriveSync,
                    onSyncNow = onSyncDriveNow
                )
            }

            // First-time onboarding card when no lectures exist yet
            if (uiState.allLectures.isEmpty()) {
                item(key = "empty_home_state") {
                    EmptyHomeStateCard(
                        onImportClick = onImportExcelClick,
                        onAddLectureClick = onAddLectureClick
                    )
                }
            }

            item(key = "creator_watermark_footer") {
                CreatorWatermarkFooter()
            }
        }
    }
}

@Composable
private fun EmptyHomeStateCard(
    onImportClick: () -> Unit,
    onAddLectureClick: () -> Unit
) {
    val blockColors = LocalBlockColors.current
    val strings = LocalAppStrings.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, blockColors.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_study_1795826917362),
                contentDescription = strings.emptyHomeTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(16.dp))
            )
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = strings.emptyHomeTitle,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = strings.emptyHomeSubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(18.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onImportClick,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(strings.importFile)
                }
                OutlinedButton(
                    onClick = onAddLectureClick,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(strings.addManually)
                }
            }
        }
    }
}
