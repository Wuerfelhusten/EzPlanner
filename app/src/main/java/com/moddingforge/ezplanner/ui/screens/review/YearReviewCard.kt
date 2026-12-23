package com.moddingforge.ezplanner.ui.screens.review

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.domain.YearPeriod
import com.moddingforge.ezplanner.ui.shortMonthName

/** "Nov – Dez 2026" */
fun periodLabel(p: YearPeriod): String =
    if (p.months == 1) "${p.first.shortMonthName()} ${p.first.year}" else "${p.first.shortMonthName()} – ${p.last.shortMonthName()} ${p.last.year}"

/** Way into the review: on the overview in January (with [onDismiss]), later in the analytics. */
@Composable
fun YearReviewCard(year: Int, onOpen: () -> Unit, onDismiss: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF5B3FD1), Color(0xFF8C2A6B))))
            .clickable(onClick = onOpen)
            .padding(start = 18.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.AutoAwesome, null, tint = Color.White)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(stringResource(R.string.review_card_title, year), style = MaterialTheme.typography.titleMedium, color = Color.White)
            Text(stringResource(R.string.review_card_text), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
        }
        if (onDismiss != null) IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, stringResource(R.string.common_close), tint = Color.White) }
    }
}
