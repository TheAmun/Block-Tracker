package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.OverallProgress
import com.example.ui.theme.LocalAppStrings
import com.example.ui.theme.LocalBlockColors

@Composable
fun OverallProgressCard(
    progress: OverallProgress,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val blockColors = LocalBlockColors.current
    val strings = LocalAppStrings.current
    val animatedCompleted by animateFloatAsState(
        targetValue = progress.completedFraction,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "overall_completed"
    )
    val animatedRevised by animateFloatAsState(
        targetValue = progress.revisedFraction,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "overall_revised"
    )
    val percent = if (progress.total == 0) 0 else ((progress.completed * 100f) / progress.total).toInt()

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clip(RoundedCornerShape(22.dp))
                } else Modifier
            )
            .testTag("overall_progress_card"),
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, blockColors.cardBorder),
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = strings.overallProgressTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = strings.lecturesCompletedSubtitle(progress.completed, progress.total),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Text(
                    text = "$percent%",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Multi-segment progress track: Revised (deep sage) + Studied (calm teal) over track
            SegmentedProgressBar(
                completedFraction = animatedCompleted,
                revisedFraction = animatedRevised,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ProgressLegendPill(
                    label = strings.statusNotStudied,
                    count = progress.notStudied,
                    dotColor = blockColors.notStudied,
                    containerColor = blockColors.notStudiedBg,
                    modifier = Modifier.weight(1f)
                )
                ProgressLegendPill(
                    label = strings.statusStudied,
                    count = progress.studied,
                    dotColor = blockColors.studied,
                    containerColor = blockColors.studiedBg,
                    modifier = Modifier.weight(1f)
                )
                ProgressLegendPill(
                    label = strings.statusRevised,
                    count = progress.revised,
                    dotColor = blockColors.revised,
                    containerColor = blockColors.revisedBg,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun SegmentedProgressBar(
    completedFraction: Float,
    revisedFraction: Float,
    modifier: Modifier = Modifier
) {
    val blockColors = LocalBlockColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        if (completedFraction > 0.001f) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(completedFraction.coerceIn(0f, 1f))
                    .clip(RoundedCornerShape(999.dp))
                    .background(blockColors.studied)
            )
        }
        if (revisedFraction > 0.001f) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(revisedFraction.coerceIn(0f, 1f))
                    .clip(RoundedCornerShape(999.dp))
                    .background(blockColors.revised)
            )
        }
    }
}

@Composable
private fun ProgressLegendPill(
    label: String,
    count: Int,
    dotColor: Color,
    containerColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleSmall,
                color = dotColor,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
