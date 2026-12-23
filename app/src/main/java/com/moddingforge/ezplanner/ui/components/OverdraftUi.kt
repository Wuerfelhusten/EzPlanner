package com.moddingforge.ezplanner.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.db.Overdraft
import com.moddingforge.ezplanner.domain.Money
import com.moddingforge.ezplanner.domain.Shortfall
import com.moddingforge.ezplanner.ui.i18n.localized

/** Allow / ask / block, with a line saying what the choice does. */
@Composable
fun OverdraftChoice(title: String, selected: Overdraft, modifier: Modifier = Modifier, onSelect: (Overdraft) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ChoiceChips(
            title = title,
            options = Overdraft.entries,
            selected = selected,
            onSelect = onSelect,
            label = {
                stringResource(
                    when (it) {
                        Overdraft.ALLOW -> R.string.overdraft_allow
                        Overdraft.ASK -> R.string.overdraft_ask
                        Overdraft.BLOCK -> R.string.overdraft_block
                    },
                )
            },
        )
        Text(
            stringResource(
                when (selected) {
                    Overdraft.ALLOW -> R.string.overdraft_allow_hint
                    Overdraft.ASK -> R.string.overdraft_ask_hint
                    Overdraft.BLOCK -> R.string.overdraft_block_hint
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Shown before a booking that would overdraw something; [onConfirm] is only offered if nothing blocks it. */
@Composable
fun OverdraftDialog(shortfalls: List<Shortfall>, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val blocked = shortfalls.filter { it.overdraft == Overdraft.BLOCK }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.overdraft_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                shortfalls.forEach {
                    Text(
                        stringResource(
                            R.string.overdraft_dialog_line,
                            localized(it.name), Money.format(it.available, it.currency), Money.format(it.after, it.currency),
                        ),
                    )
                }
                blocked.forEach { Text(stringResource(R.string.overdraft_dialog_blocked, localized(it.name))) }
            }
        },
        confirmButton = {
            if (blocked.isEmpty()) {
                TextButton(onClick = { onDismiss(); onConfirm() }) { Text(stringResource(R.string.overdraft_dialog_confirm)) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_ok)) }
            }
        },
        dismissButton = if (blocked.isEmpty()) {
            { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
        } else {
            null
        },
    )
}
