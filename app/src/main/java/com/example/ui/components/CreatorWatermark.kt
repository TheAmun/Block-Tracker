package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalAppStrings

@Composable
fun CreatorWatermarkFooter(
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.44f)
    val hairlineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.16f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp)
            .testTag("creator_watermark_footer"),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HorizontalDivider(
            modifier = Modifier.width(20.dp),
            thickness = 0.75.dp,
            color = hairlineColor
        )
        Text(
            text = strings.creatorWatermarkFooter,
            style = MaterialTheme.typography.labelSmall.copy(
                letterSpacing = 0.4.sp,
                fontWeight = FontWeight.Medium
            ),
            color = mutedColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        HorizontalDivider(
            modifier = Modifier.width(20.dp),
            thickness = 0.75.dp,
            color = hairlineColor
        )
    }
}
