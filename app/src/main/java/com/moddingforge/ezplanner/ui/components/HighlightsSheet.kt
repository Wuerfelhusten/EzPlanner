package com.moddingforge.ezplanner.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.ui.Highlight
import com.moddingforge.ezplanner.ui.HighlightKind

/** After an update: what is where now, then what is new. The full changelog is one tap away. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HighlightsSheet(
    title: String,
    highlights: List<Highlight>,
    onShow: (String) -> Unit,
    onChangelog: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                listOf(HighlightKind.MOVED, HighlightKind.NEW).forEach { kind ->
                    val list = highlights.filter { it.kind == kind }
                    if (list.isEmpty()) return@forEach
                    Text(
                        stringResource(kind.title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
                    )
                    list.forEach { h ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(h.title), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(h.text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            h.route?.let { route -> TextButton(onClick = { onShow(route) }) { Text(stringResource(R.string.highlight_show)) } }
                        }
                    }
                }
                Text(
                    stringResource(R.string.highlight_again),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onChangelog) { Text(stringResource(R.string.highlight_all_changes)) }
                Button(onClick = onDismiss) { Text(stringResource(R.string.common_ok)) }
            }
        }
    }
}
