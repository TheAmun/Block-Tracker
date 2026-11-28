package com.example.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import com.example.data.model.AppLanguage
import com.example.data.model.FocusReason
import com.example.data.model.LectureSortOption
import com.example.data.model.MainTab
import com.example.data.model.MaterialType
import com.example.data.model.PomodoroPhase
import com.example.data.model.SessionType
import com.example.data.model.StudyStatus
import com.example.data.model.SubjectSortOption
import com.example.data.model.ThemeMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.abs

interface AppStrings {
    val language: AppLanguage

    // App & Nav
    val appTitle: String
    val creatorWatermarkSubtitle: String
    val creatorWatermarkFooter: String
    val navHome: String
    val navSubjects: String
    val navProgress: String
    val navMaterial: String

    // Common Actions
    val actionSearch: String
    val actionBack: String
    val actionToggleTheme: String
    val actionToggleLanguage: String
    val actionCancel: String
    val actionSave: String
    val actionSaveChanges: String
    val actionAdd: String
    val actionDelete: String
    val actionDeleteAll: String
    val actionDone: String
    val actionClose: String
    val actionSelect: String
    val actionMove: String
    val actionAll: String
    val actionNone: String
    val actionResetFilters: String
    val actionShowAll: String

    // Study Statuses
    val statusNotStudied: String
    val statusStudied: String
    val statusRevised: String

    // Session Types
    val typeLecture: String
    val typeLab: String

    // Material Types
    val materialPdf: String
    val materialImage: String
    val materialLink: String
    val materialText: String

    // Lecture Sort
    val sortSubject: String
    val sortWeek: String
    val sortName: String
    val sortLeastDone: String

    // Subject Sort
    val subjectSortCustom: String
    val subjectSortName: String
    val subjectSortLeastDone: String
    val subjectSortMostDone: String

    // Theme Modes
    val themeSystem: String
    val themeLight: String
    val themeDark: String

    // Exam Countdown
    val defaultExamTitle: String
    val examSetDatePrompt: String
    val examSetDateSubtitle: String
    val examIsToday: String
    val setExamDateCd: String
    val examCountdownDialogTitle: String
    val examTitleLabel: String
    val examTitlePlaceholder: String
    val examDateLabel: String
    val tapToChooseDate: String
    val clearExamDate: String

    // Overall Progress Card
    val overallProgressTitle: String

    // Home Screen
    val importExcel: String
    val importingEllipsis: String
    val addLecture: String
    val editLecture: String
    val importFormatGuideCd: String
    val selectLecturesCd: String
    val cancelSelectionCd: String
    val sortLecturesCd: String
    val lecturesSectionTitle: String
    val emptyHomeTitle: String
    val emptyHomeSubtitle: String
    val importFile: String
    val addManually: String
    val noLecturesInSubjectYet: String
    val attachedMaterialsRemainSubject: String

    // Drive Sync
    val driveSyncTitle: String
    val driveSyncSubtitle: String
    val driveSheetDefaultLabel: String
    val driveCheckingUpdates: String
    val driveSyncIssueFallback: String
    val driveLinkSharedSheetPrompt: String
    val driveManualMode: String
    val driveSyncNow: String
    val driveSyncing: String
    val driveSyncingEllipsis: String
    val driveConnect: String
    val driveInstructions: String
    val driveLinkLabel: String
    val drivePasteLinkCd: String
    val driveLabelOptional: String
    val driveLabelPlaceholder: String
    val driveAutoUpdateTitle: String
    val driveAutoUpdateSubtitle: String
    val driveIntervalOnOpen: String
    val driveInterval6h: String
    val driveIntervalDaily: String
    val driveIntervalShortOnOpen: String
    val driveIntervalShort6h: String
    val driveIntervalShortDaily: String
    val driveSaveAndSync: String
    val driveDisconnect: String
    val driveNotSyncedYet: String
    val driveSyncedJustNow: String
    val driveSyncedYesterday: String
    val driveLastSyncPrefix: String

    // Pomodoro Timer
    val pomodoroTitle: String
    val pomodoroFocus: String
    val pomodoroShortBreak: String
    val pomodoroLongBreak: String
    val pomodoroSubtitleDefault: String
    val pomodoroCollapseCd: String
    val pomodoroExpandCd: String
    val pomodoroSelectLecturePrompt: String
    val pomodoroLogToLectureLabel: String
    val pomodoroAddLectureHint: String
    val pomodoroAnotherLecture: String
    val pomodoroUseThisLecture: String
    val pomodoroSessionTagPlaceholder: String
    val pomodoroResetCd: String
    val pomodoroPause: String
    val pomodoroResume: String
    val pomodoroStartFocus: String
    val pomodoroStartBreak: String
    val pomodoroLog: String

    // Subjects Screen
    val selectSubjectsCd: String
    val deleteSelectedSubjectsCd: String
    val sortSubjectsCd: String
    val emptySubjectsTitle: String
    val emptySubjectsSubtitle: String
    val addSubject: String
    val newSubject: String
    val renameSubject: String
    val renameAndColor: String
    val subjectNameLabel: String
    val subjectNamePlaceholder: String
    val subjectDuplicateError: String
    val accentColorLabel: String
    val selectedColorCd: String
    val tapCardsToSelect: String
    val moveUpCd: String
    val moveDownCd: String
    val subjectOptionsCd: String
    val deleteSubjectsWarning: String

    // Subject Detail
    val subjectProgressTitle: String

    // Lecture Detail
    val editLectureCd: String
    val deleteLectureCd: String
    val deleteLectureTitle: String
    val notesTitle: String
    val savedOffline: String
    val savingEllipsis: String
    val notesPlaceholder: String
    val addMaterial: String
    val noMaterialsAttachedTitle: String
    val noMaterialsAttachedSubtitle: String

    // Progress Dashboard
    val noProgressTitle: String
    val noProgressSubtitle: String
    val completedLabel: String
    val lecturesLabel: String
    val labsLabel: String
    val completedLower: String
    val notesWrittenLabel: String
    val lecturesNotedSubtitle: String
    val focusLogsLabel: String
    val subjectReadinessTitle: String
    val needsFocusFirst: String
    val studyPaceTargetTitle: String
    val paceDone: String
    val paceAllRevised: String
    val progressByWeekTitle: String

    // Material Library
    val selectMaterialsCd: String
    val allTypes: String
    val allSubjects: String
    val emptyMaterialsTitle: String
    val emptyMaterialsSubtitle: String
    val noMaterialsMatchFilters: String
    val deleteMaterialsWarning: String
    val savedOfflinePdf: String
    val savedOfflineImage: String
    val deleteMaterialCd: String

    // Add / Edit Lecture Sheet
    val existingSubjectChip: String
    val newSubjectChip: String
    val subjectLabel: String
    val lectureNameLabel: String
    val lectureNamePlaceholder: String
    val weekLabel: String
    val dayLabel: String
    val dayPlaceholder: String
    val typeLabel: String
    val statusLabel: String

    // Add Material Sheet
    val addStudyMaterialTitle: String
    val selectSubjectPrompt: String
    val noneSubjectWide: String
    val addSubjectFirstWarning: String
    val attachToSubjectLabel: String
    val attachToLectureOptionalLabel: String
    val titlePdfLabel: String
    val titleImageLabel: String
    val titleLinkLabel: String
    val titleTextLabel: String
    val placeholderPdf: String
    val placeholderImage: String
    val placeholderLink: String
    val placeholderText: String
    val choosePdfFile: String
    val pdfSelected: String
    val pdfOfflineHint: String
    val pickImageGallery: String
    val imageSelected: String
    val imageHint: String
    val urlLabel: String
    val contentLabel: String
    val contentPlaceholder: String
    val saveMaterial: String

    // Search Screen
    val searchPlaceholder: String
    val clearSearchCd: String
    val searchEmptyPrompt: String
    val searchEmptySubtitle: String
    val searchNoResults: String
    val searchGroupSubjects: String
    val searchGroupLectures: String
    val searchGroupNotes: String
    val searchGroupMaterials: String

    // Import Dialogs
    val importCompleteTitle: String
    val syncCompleteTitle: String
    val lecturesAddedRow: String
    val lecturesUpdatedRow: String
    val materialsAttachedRow: String
    val materialsUpdatedRow: String
    val newSubjectsCreatedRow: String
    val duplicatesSkippedRow: String
    val incompleteRowsSkippedRow: String
    val notesPreservedHint: String
    val formatGuideTitle: String
    val formatGuideIntro: String
    val formatGuideFooter: String
    val chooseFile: String

    // Viewers
    val pdfNotFound: String
    val pdfRenderError: String
    val closePdfCd: String
    val openExternalAppCd: String
    val openExternalViewer: String
    val previousPageCd: String
    val nextPageCd: String
    val closeImageViewerCd: String
    val editTextMaterialTitle: String
    val copyTextCd: String
    val editTextCd: String
    val studyNotesTextLabel: String
    val noTextContent: String

    // Card accessibility
    val hasNotesCd: String
    val studyMaterialsCd: String
    val openLectureCd: String

    // Today's Focus & Flagging
    val todaysFocusTitle: String
    val todaysFocusAllCaughtUpTitle: String
    val todaysFocusAllCaughtUpSubtitle: String
    val focusReasonFlagged: String
    val focusReasonNextUp: String
    val focusReasonRevise: String
    val flaggedFilterLabel: String
    val flaggedBadgeLabel: String
    val flagLectureCd: String
    val unflagLectureCd: String
    val noFlaggedLecturesInSubject: String

    // Snackbars / ViewModel feedback
    val msgSubjectAdded: String
    val msgSubjectUpdated: String
    val msgLectureAdded: String
    val msgLectureUpdated: String
    val msgLectureDeleted: String
    val msgPdfSaved: String
    val msgImageSaved: String
    val msgLinkSaved: String
    val msgTextMaterialSaved: String
    val msgMaterialUpdated: String
    val msgMaterialDeleted: String
    val msgNoPdfApp: String
    val msgUnableOpenLink: String
    val msgExamSaved: String
    val msgExamCleared: String
    val msgDriveDisconnected: String
    val msgDriveUpToDate: String
    val msgDriveSyncFailed: String
    val msgBreakFinished: String
    val msgLanguageSwitched: String

    fun tabLabel(tab: MainTab): String = when (tab) {
        MainTab.HOME -> navHome
        MainTab.SUBJECTS -> navSubjects
        MainTab.PROGRESS -> navProgress
        MainTab.MATERIAL -> navMaterial
    }

    fun statusLabel(status: StudyStatus): String = when (status) {
        StudyStatus.NOT_STUDIED -> statusNotStudied
        StudyStatus.STUDIED -> statusStudied
        StudyStatus.REVISED -> statusRevised
    }

    fun sessionTypeLabel(type: SessionType): String = when (type) {
        SessionType.LECTURE -> typeLecture
        SessionType.LAB -> typeLab
    }

    fun materialTypeLabel(type: MaterialType): String = when (type) {
        MaterialType.PDF -> materialPdf
        MaterialType.IMAGE -> materialImage
        MaterialType.LINK -> materialLink
        MaterialType.TEXT -> materialText
    }

    fun lectureSortLabel(option: LectureSortOption): String = when (option) {
        LectureSortOption.SUBJECT -> sortSubject
        LectureSortOption.WEEK -> sortWeek
        LectureSortOption.NAME -> sortName
        LectureSortOption.LEAST_DONE -> sortLeastDone
    }

    fun subjectSortLabel(option: SubjectSortOption): String = when (option) {
        SubjectSortOption.CUSTOM -> subjectSortCustom
        SubjectSortOption.NAME -> subjectSortName
        SubjectSortOption.LEAST_DONE -> subjectSortLeastDone
        SubjectSortOption.MOST_DONE -> subjectSortMostDone
    }

    fun themeLabel(mode: ThemeMode): String = when (mode) {
        ThemeMode.SYSTEM -> themeSystem
        ThemeMode.LIGHT -> themeLight
        ThemeMode.DARK -> themeDark
    }

    fun pomodoroPhaseLabel(phase: PomodoroPhase): String = when (phase) {
        PomodoroPhase.FOCUS -> pomodoroFocus
        PomodoroPhase.SHORT_BREAK -> pomodoroShortBreak
        PomodoroPhase.LONG_BREAK -> pomodoroLongBreak
    }

    fun weekShort(week: Int): String = if (language == AppLanguage.ARABIC) "أسبوع $week" else "Wk $week"
    fun weekFull(week: Int): String = if (language == AppLanguage.ARABIC) "الأسبوع $week" else "Week $week"
    fun weekChartLabel(week: Int): String = if (language == AppLanguage.ARABIC) "أ$week" else "W$week"

    fun selectedCount(count: Int): String =
        if (language == AppLanguage.ARABIC) "تم تحديد $count" else "$count selected"

    fun deleteWithCount(count: Int): String =
        if (language == AppLanguage.ARABIC) "حذف ($count)" else "Delete ($count)"

    fun deleteLecturesQuestion(count: Int): String = if (language == AppLanguage.ARABIC) {
        if (count == 1) "حذف محاضرة واحدة؟" else "حذف $count محاضرات؟"
    } else {
        "Delete $count ${if (count == 1) "lecture" else "lectures"}?"
    }

    fun deleteSubjectsQuestion(count: Int): String = if (language == AppLanguage.ARABIC) {
        if (count == 1) "حذف مادة واحدة؟" else "حذف $count مواد؟"
    } else {
        "Delete $count ${if (count == 1) "subject" else "subjects"}?"
    }

    fun deleteMaterialsQuestion(count: Int): String = if (language == AppLanguage.ARABIC) {
        if (count == 1) "حذف ملف واحد؟" else "حذف $count ملفات؟"
    } else {
        "Delete $count ${if (count == 1) "material" else "materials"}?"
    }

    fun moveLecturesToTitle(count: Int): String = if (language == AppLanguage.ARABIC) {
        if (count == 1) "نقل محاضرة واحدة إلى…" else "نقل $count محاضرات إلى…"
    } else {
        "Move $count ${if (count == 1) "lecture" else "lectures"} to…"
    }

    fun sortByLabel(option: LectureSortOption): String =
        if (language == AppLanguage.ARABIC) "ترتيب حسب ${lectureSortLabel(option)}"
        else "Sort by ${lectureSortLabel(option)}"

    fun orderLabel(option: SubjectSortOption): String =
        if (language == AppLanguage.ARABIC) "الترتيب: ${subjectSortLabel(option)}"
        else "Order: ${subjectSortLabel(option)}"

    fun allProgressChip(completed: Int, total: Int): String =
        if (language == AppLanguage.ARABIC) "الكل $completed/$total" else "All $completed/$total"

    fun lecturesCompletedSubtitle(completed: Int, total: Int): String =
        if (language == AppLanguage.ARABIC) "تم إنجاز $completed من أصل $total محاضرة"
        else "$completed of $total lectures completed"

    fun examCountdownHeadline(daysDelta: Long): String = if (language == AppLanguage.ARABIC) {
        when {
            daysDelta > 1 -> "متبقي $daysDelta يوم"
            daysDelta == 1L -> "متبقي يوم واحد"
            daysDelta == 0L -> examIsToday
            daysDelta == -1L -> "منذ يوم واحد"
            else -> "منذ ${abs(daysDelta)} يوم"
        }
    } else {
        when {
            daysDelta > 1 -> "$daysDelta days left"
            daysDelta == 1L -> "1 day left"
            daysDelta == 0L -> examIsToday
            daysDelta == -1L -> "1 day ago"
            else -> "${abs(daysDelta)} days ago"
        }
    }

    fun subjectsCount(count: Int): String = if (language == AppLanguage.ARABIC) {
        if (count == 1) "مادة واحدة" else "$count مواد"
    } else {
        "$count ${if (count == 1) "subject" else "subjects"}"
    }

    fun lecturesCount(count: Int): String = if (language == AppLanguage.ARABIC) {
        if (count == 1) "محاضرة واحدة" else "$count محاضرات"
    } else {
        "$count ${if (count == 1) "lecture" else "lectures"}"
    }

    fun itemsCount(count: Int): String = if (language == AppLanguage.ARABIC) {
        if (count == 1) "عنصر واحد" else "$count عناصر"
    } else {
        "$count ${if (count == 1) "item" else "items"}"
    }

    fun subjectLeftCount(count: Int): String =
        if (language == AppLanguage.ARABIC) "متبقي $count" else "$count left"

    fun subjectStudiedCount(count: Int): String =
        if (language == AppLanguage.ARABIC) "$count مدروسة" else "$count studied"

    fun subjectRevisedCount(count: Int): String =
        if (language == AppLanguage.ARABIC) "$count مراجعة" else "$count revised"

    fun statusCountRow(status: StudyStatus, count: Int): String =
        "${statusLabel(status)}: $count"

    fun deleteSubjectTitle(name: String): String =
        if (language == AppLanguage.ARABIC) "حذف $name؟" else "Delete $name?"

    fun deleteSubjectBody(name: String): String =
        if (language == AppLanguage.ARABIC) "سيؤدي هذا أيضاً إلى حذف جميع المحاضرات والملفات المرتبطة بـ $name."
        else "This will also remove all lectures and study materials attached to $name."

    fun deleteLectureBody(lectureName: String, subjectName: String): String =
        if (language == AppLanguage.ARABIC) "حذف \"$lectureName\"؟ ستبقى الملفات المرفقة محفوظة تحت $subjectName."
        else "Delete \"$lectureName\"? Attached study materials will remain saved under $subjectName."

    fun attachedMaterialsRemainIn(subjectName: String): String =
        if (language == AppLanguage.ARABIC) "ستبقى الملفات المرفقة محفوظة تحت $subjectName."
        else "Attached study materials will remain saved under $subjectName."

    fun noLecturesInSubjectName(subjectName: String): String =
        if (language == AppLanguage.ARABIC) "لا توجد محاضرات في $subjectName بعد"
        else "No lectures in $subjectName yet"

    fun studyMaterialsHeader(count: Int): String =
        if (language == AppLanguage.ARABIC) "المواد الدراسية ($count)" else "Study Materials ($count)"

    fun masteryScore(pct: Int): String =
        if (language == AppLanguage.ARABIC) "درجة الإتقان: $pct%" else "Mastery Score: $pct%"

    fun materialsSavedSubtitle(count: Int): String =
        if (language == AppLanguage.ARABIC) "$count ملف محفوظ" else "$count materials saved"

    fun examPaceNoDate(examTitle: String): String =
        if (language == AppLanguage.ARABIC) "اضغط لتحديد موعد $examTitle وحساب عدد المحاضرات المطلوبة يومياً."
        else "Tap to set your $examTitle date and calculate your required lectures per day."

    fun examPaceToday(examTitle: String): String =
        if (language == AppLanguage.ARABIC) "$examTitle اليوم — ركّز على أهم النقاط للمراجعة!"
        else "$examTitle is today — focus on high-yield revisions!"

    fun examPacePassed(examTitle: String): String =
        if (language == AppLanguage.ARABIC) "انتهى موعد $examTitle. اضغط لتحديد موعد اختبار البلوك القادم."
        else "$examTitle date has passed. Tap to set your next block exam."

    fun perDayRate(rate: Double): String =
        if (language == AppLanguage.ARABIC) String.format(Locale.US, "%.1f / يوم", rate)
        else String.format(Locale.US, "%.1f / day", rate)

    fun onePerDays(days: Int): String =
        if (language == AppLanguage.ARABIC) "1 / $days يوم" else "1 / ${days}d"

    fun firstPassLeft(left: Int): String =
        if (language == AppLanguage.ARABIC) "دراسة أولى (متبقي $left)" else "First pass ($left left)"

    fun fullRevisionDaysLeft(days: Long): String =
        if (language == AppLanguage.ARABIC) "مراجعة كاملة (متبقي $days يوم)" else "Full revision ($days d left)"

    fun pomodoroSessionsLogged(count: Int): String = if (language == AppLanguage.ARABIC) {
        if (count == 1) "تم تسجيل جلسة تركيز واحدة" else "تم تسجيل $count جلسات تركيز"
    } else {
        "$count focus ${if (count == 1) "session" else "sessions"} logged"
    }

    fun pomodoroDonePill(count: Int): String =
        if (language == AppLanguage.ARABIC) "تم $count" else "$count done"

    fun minutesShort(mins: Int): String =
        if (language == AppLanguage.ARABIC) "$mins د" else "${mins}m"

    fun pomodoroLoggingTo(lectureName: String): String =
        if (language == AppLanguage.ARABIC) "التسجيل إلى: $lectureName" else "Logging to: $lectureName"

    fun matchingExistingSubjectHint(name: String): String =
        if (language == AppLanguage.ARABIC) "يطابق المادة الموجودة \"$name\" — سيتم استخدامها بدون تكرار."
        else "Matches existing subject \"$name\" — will reuse it without duplicating."

    fun duplicateLectureError(week: Int): String =
        if (language == AppLanguage.ARABIC) "هذه المحاضرة موجودة بالفعل في هذه المادة للأسبوع $week."
        else "This lecture already exists in this subject for Week $week."

    fun nothingMatchedQuery(query: String): String =
        if (language == AppLanguage.ARABIC) "لا توجد نتائج مطابقة لـ \"$query\"."
        else "Nothing matched \"$query\"."

    fun pdfPageOf(current: Int, total: Int): String =
        if (language == AppLanguage.ARABIC) "صفحة $current من $total" else "Page $current of $total"

    fun pdfPageSlash(current: Int, total: Int): String =
        if (language == AppLanguage.ARABIC) "صفحة $current / $total" else "Page $current / $total"

    fun pdfRenderPageError(page: Int): String =
        if (language == AppLanguage.ARABIC) "تعذر عرض الصفحة $page." else "Could not render page $page."

    fun intervalShortLabel(hours: Int): String = when (hours) {
        6 -> driveIntervalShort6h
        24 -> driveIntervalShortDaily
        else -> driveIntervalShortOnOpen
    }

    fun formatRelativeSyncTime(millis: Long?): String {
        if (millis == null || millis <= 0L) return driveNotSyncedYet
        val diff = (System.currentTimeMillis() - millis).coerceAtLeast(0L)
        val mins = TimeUnit.MILLISECONDS.toMinutes(diff)
        val hours = TimeUnit.MILLISECONDS.toHours(diff)
        val days = TimeUnit.MILLISECONDS.toDays(diff)
        return if (language == AppLanguage.ARABIC) {
            when {
                mins < 1 -> driveSyncedJustNow
                mins < 60 -> "تمت المزامنة منذ $mins د"
                hours < 24 -> "تمت المزامنة منذ $hours س"
                days == 1L -> driveSyncedYesterday
                else -> "تمت المزامنة منذ $days يوم"
            }
        } else {
            when {
                mins < 1 -> driveSyncedJustNow
                mins < 60 -> "Synced ${mins}m ago"
                hours < 24 -> "Synced ${hours}h ago"
                days == 1L -> driveSyncedYesterday
                else -> "Synced ${days}d ago"
            }
        }
    }

    fun formatUtcDate(utcDateMillis: Long): String {
        val locale = if (language == AppLanguage.ARABIC) Locale("ar") else Locale.getDefault()
        val fmt = SimpleDateFormat("EEE, MMM d, yyyy", locale)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(utcDateMillis))
    }

    fun msgThemeChanged(mode: ThemeMode): String =
        if (language == AppLanguage.ARABIC) "المظهر: ${themeLabel(mode)}" else "Theme: ${themeLabel(mode)}"

    fun msgDeletedSubject(name: String): String =
        if (language == AppLanguage.ARABIC) "تم حذف $name" else "Deleted $name"

    fun msgDeletedSubjects(count: Int): String = if (language == AppLanguage.ARABIC) {
        if (count == 1) "تم حذف مادة واحدة" else "تم حذف $count مواد"
    } else {
        "Deleted $count ${if (count == 1) "subject" else "subjects"}"
    }

    fun msgDeletedLectures(count: Int): String = if (language == AppLanguage.ARABIC) {
        if (count == 1) "تم حذف محاضرة واحدة" else "تم حذف $count محاضرات"
    } else {
        "Deleted $count ${if (count == 1) "lecture" else "lectures"}"
    }

    fun msgDeletedMaterials(count: Int): String = if (language == AppLanguage.ARABIC) {
        if (count == 1) "تم حذف ملف واحد" else "تم حذف $count ملفات"
    } else {
        "Deleted $count ${if (count == 1) "material" else "materials"}"
    }

    fun msgMarkedLectures(count: Int, status: StudyStatus): String = if (language == AppLanguage.ARABIC) {
        "تم تحديث $count محاضرة إلى: ${statusLabel(status)}"
    } else {
        "Marked $count ${if (count == 1) "lecture" else "lectures"} as ${statusLabel(status)}"
    }

    fun msgMovedLectures(moved: Int, skipped: Int, targetName: String): String = if (language == AppLanguage.ARABIC) {
        when {
            moved > 0 && skipped > 0 -> "تم نقل $moved إلى $targetName (تم تخطي $skipped مكررة)"
            moved > 0 -> "تم نقل $moved إلى $targetName"
            skipped > 0 -> "تم تخطي $skipped محاضرة مكررة في $targetName"
            else -> "المحاضرات المحددة موجودة بالفعل في $targetName"
        }
    } else {
        when {
            moved > 0 && skipped > 0 -> "Moved $moved to $targetName ($skipped duplicates skipped)"
            moved > 0 -> "Moved $moved ${if (moved == 1) "lecture" else "lectures"} to $targetName"
            skipped > 0 -> "Skipped $skipped duplicate ${if (skipped == 1) "lecture" else "lectures"} in $targetName"
            else -> "Selected lectures are already in $targetName"
        }
    }

    fun msgAutoSyncedDrive(addedLec: Int, updatedLec: Int, addedMat: Int, updatedMat: Int): String {
        val parts = if (language == AppLanguage.ARABIC) {
            buildList {
                if (addedLec > 0) add("+$addedLec محاضرات")
                if (updatedLec > 0) add("تحديث $updatedLec محاضرات")
                if (addedMat > 0) add("+$addedMat ملفات")
                if (updatedMat > 0) add("تحديث $updatedMat ملفات")
            }
        } else {
            buildList {
                if (addedLec > 0) add("+$addedLec lectures")
                if (updatedLec > 0) add("$updatedLec lectures updated")
                if (addedMat > 0) add("+$addedMat materials")
                if (updatedMat > 0) add("$updatedMat materials updated")
            }
        }
        return if (language == AppLanguage.ARABIC) {
            "تمت المزامنة من Google Drive: ${parts.joinToString("، ")}"
        } else {
            "Auto-synced from Google Drive: ${parts.joinToString(", ")}"
        }
    }

    fun msgLoggedFocusEarly(elapsedSec: Int, lectureName: String): String = if (language == AppLanguage.ARABIC) {
        val dur = if (elapsedSec >= 60) "${(elapsedSec + 30) / 60} دقيقة" else "$elapsedSec ثانية"
        "تم تسجيل جلسة تركيز ($dur) في ملاحظات $lectureName"
    } else {
        val dur = if (elapsedSec >= 60) "${(elapsedSec + 30) / 60} min" else "$elapsedSec sec"
        "Logged $dur focus session to $lectureName notes"
    }

    fun msgFocusCompleteLogged(minutes: Int, lectureName: String): String = if (language == AppLanguage.ARABIC) {
        "اكتمل التركيز! تم تسجيل $minutes دقيقة في ملاحظات $lectureName"
    } else {
        "Focus complete! Logged $minutes min to $lectureName notes"
    }

    fun msgFocusCompleteBreak(nextPhase: PomodoroPhase): String = if (language == AppLanguage.ARABIC) {
        "اكتملت جلسة التركيز! حان وقت ${pomodoroPhaseLabel(nextPhase)}."
    } else {
        "Focus session complete! Ready for ${pomodoroPhaseLabel(nextPhase).lowercase()}."
    }

    fun focusReasonLabel(reason: FocusReason): String = when (reason) {
        FocusReason.FLAGGED -> focusReasonFlagged
        FocusReason.NEXT_UP -> focusReasonNextUp
        FocusReason.READY_TO_REVISE -> focusReasonRevise
    }

    fun flaggedChipCount(count: Int): String =
        if (language == AppLanguage.ARABIC) "$flaggedFilterLabel ($count)" else "$flaggedFilterLabel ($count)"

    fun flaggedSummaryPill(count: Int): String = if (language == AppLanguage.ARABIC) {
        "$count مميزة"
    } else {
        "$count flagged"
    }

    companion object {
        fun forLanguage(language: AppLanguage): AppStrings = when (language) {
            AppLanguage.ENGLISH -> EnglishStrings
            AppLanguage.ARABIC -> ArabicStrings
        }
    }
}

val LocalAppStrings = staticCompositionLocalOf<AppStrings> { EnglishStrings }
