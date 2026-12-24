package com.moddingforge.ezplanner.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController

import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.OverviewBlock
import com.moddingforge.ezplanner.data.db.PotKind
import com.moddingforge.ezplanner.ui.LocalRepository
import com.moddingforge.ezplanner.ui.components.BackTopBar
import com.moddingforge.ezplanner.ui.components.SectionCard
import com.moddingforge.ezplanner.ui.i18n.localized
import kotlinx.coroutines.launch

private fun <T> List<T>.moved(index: Int, delta: Int): List<T> {
    val target = index + delta
    if (target !in indices) return this
    return toMutableList().apply { add(target, removeAt(index)) }
}

/**
 * "Übersicht anpassen": which blocks the overview shows and in which order, plus the order of
 * accounts, pots, expense types and categories (also used in all selections).
 */
@Composable
fun ArrangeScreen(nav: NavController) {
    val repo = LocalRepository.current
    val scope = rememberCoroutineScope()
    val settings by repo.settings.collectAsStateWithLifecycle(null)
    val accounts by repo.accounts.collectAsStateWithLifecycle(emptyList())
    val pots by repo.pots.collectAsStateWithLifecycle(emptyList())
    val types by repo.expenseTypes.collectAsStateWithLifecycle(emptyList())
    val categories by repo.categories.collectAsStateWithLifecycle(emptyList())

    Scaffold(topBar = { BackTopBar(stringResource(R.string.settings_arrange_title), { nav.popBackStack() }) }) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            settings?.let { s ->
                SectionCard(title = stringResource(R.string.settings_arrange_blocks)) {
                    Text(
                        stringResource(R.string.settings_arrange_blocks_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // Switched off, the depot is not there at all and keeps its place at the end.
                    val off = if (s.depot) emptyList() else listOf(OverviewBlock.DEPOT)
                    OrderList(s.overviewOrder - off.toSet(), { stringResource(it.labelRes) }, onMove = { list ->
                        scope.launch { repo.settingsStore.setOverview(list + off, s.overviewHidden) }
                    }) { block ->
                        val hidden = block in s.overviewHidden
                        IconButton(onClick = {
                            val newHidden = if (hidden) s.overviewHidden - block else s.overviewHidden + block
                            scope.launch { repo.settingsStore.setOverview(s.overviewOrder, newHidden) }
                        }) {
                            if (hidden) Icon(Icons.Default.VisibilityOff, stringResource(R.string.settings_arrange_show)) else Icon(Icons.Default.Visibility, stringResource(R.string.settings_arrange_hide))
                        }
                    }
                }
            }
            val activeAccounts = accounts.filter { !it.archived }
            if (activeAccounts.size > 1) {
                SectionCard(title = stringResource(R.string.settings_accounts)) {
                    OrderList(activeAccounts, { localized(it.name) }, onMove = { scope.launch { repo.reorderAccounts(it) } })
                }
            }
            val savings = pots.filter { !it.archived && it.kind == PotKind.SAVINGS }
            if (savings.size > 1) {
                SectionCard(title = stringResource(R.string.settings_block_savings)) {
                    OrderList(savings, { localized(it.name) }, onMove = { scope.launch { repo.reorderPots(it) } })
                }
            }
            val debts = pots.filter { !it.archived && it.kind == PotKind.DEBT }
            if (debts.size > 1) {
                SectionCard(title = stringResource(R.string.settings_block_debts)) {
                    OrderList(debts, { localized(it.name) }, onMove = { scope.launch { repo.reorderPots(it) } })
                }
            }
            SectionCard(title = stringResource(R.string.settings_expense_types)) {
                OrderList(types, { localized(it.name) }, onMove = { scope.launch { repo.reorderExpenseTypes(it) } })
            }
            SectionCard(title = stringResource(R.string.settings_categories)) {
                OrderList(categories, { localized(it.name) }, onMove = { scope.launch { repo.reorderCategories(it) } })
            }
        }
    }
}

@Composable
private fun <T> OrderList(
    items: List<T>,
    label: @Composable (T) -> String,
    onMove: (List<T>) -> Unit,
    extra: (@Composable (T) -> Unit)? = null,
) {
    items.forEachIndexed { i, item ->
        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label(item), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            extra?.invoke(item)
            IconButton(onClick = { onMove(items.moved(i, -1)) }, enabled = i > 0) {
                Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.settings_arrange_move_up))
            }
            IconButton(onClick = { onMove(items.moved(i, 1)) }, enabled = i < items.lastIndex) {
                Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.settings_arrange_move_down))
            }
        }
    }
}

