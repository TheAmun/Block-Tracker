package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.local.BlockTrackerDatabase
import com.example.data.local.PreferencesStore
import com.example.data.model.AppLanguage
import com.example.data.model.StudyStatus
import com.example.ui.components.calculateDaysUntilUtcDate
import com.example.ui.theme.AppStrings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

class BlockTrackerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        if (appWidgetIds.isEmpty()) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val views = buildWidgetRemoteViews(appContext)
                for (widgetId in appWidgetIds) {
                    appWidgetManager.updateAppWidget(widgetId, views)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        internal suspend fun buildWidgetRemoteViews(context: Context): RemoteViews {
            val prefs = PreferencesStore(context)
            val dao = BlockTrackerDatabase.getInstance(context).blockTrackerDao()

            val countdown = prefs.examCountdown.first()
            val language = prefs.appLanguage.first()
            val strings = AppStrings.forLanguage(language)
            val lectures = dao.getAllLecturesOnce()

            val total = lectures.size
            val studied = lectures.count { it.studyStatus == StudyStatus.STUDIED }
            val revised = lectures.count { it.studyStatus == StudyStatus.REVISED }
            val completed = studied + revised
            val flagged = lectures.count { it.isFlagged }
            val percent = if (total == 0) 0 else ((completed * 100f) / total).toInt().coerceIn(0, 100)
            val revisedPercent = if (total == 0) 0 else ((revised * 100f) / total).toInt().coerceIn(0, 100)

            val displayExamTitle = if (countdown.title.equals("Block Exam", ignoreCase = true)) {
                strings.defaultExamTitle
            } else {
                countdown.title
            }
            val examHeader = if (language == AppLanguage.ARABIC) {
                displayExamTitle
            } else {
                displayExamTitle.uppercase(Locale.getDefault())
            }

            val daysDelta = countdown.examDateMillis?.let { calculateDaysUntilUtcDate(it) }
            val headline = if (daysDelta == null) {
                strings.examSetDatePrompt
            } else {
                strings.examCountdownHeadline(daysDelta)
            }

            val subtitle = if (total == 0) {
                strings.emptyHomeSubtitle
            } else if (language == AppLanguage.ARABIC) {
                buildString {
                    append("$completed/$total مكتمل · $revised مراجعة")
                    if (flagged > 0) append(" · $flagged مهم")
                }
            } else {
                buildString {
                    append("$completed/$total done · $revised revised")
                    if (flagged > 0) append(" · $flagged flagged")
                }
            }

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                1001,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            return RemoteViews(context.packageName, R.layout.widget_block_tracker).apply {
                setTextViewText(R.id.widget_exam_title, examHeader)
                setTextViewText(R.id.widget_countdown_headline, headline)
                setTextViewText(R.id.widget_progress_percent, "$percent%")
                setProgressBar(R.id.widget_progress_bar, 100, percent, false)
                setInt(R.id.widget_progress_bar, "setSecondaryProgress", revisedPercent)
                setTextViewText(R.id.widget_progress_subtitle, subtitle)
                setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            }
        }
    }
}

object BlockTrackerWidgetUpdater {
    suspend fun updateAllWidgets(context: Context) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext) ?: return
        val component = ComponentName(appContext, BlockTrackerWidgetProvider::class.java)
        val widgetIds = manager.getAppWidgetIds(component)
        if (widgetIds.isEmpty()) return
        val views = BlockTrackerWidgetProvider.buildWidgetRemoteViews(appContext)
        for (widgetId in widgetIds) {
            manager.updateAppWidget(widgetId, views)
        }
    }
}
