package com.moddingforge.ezplanner.ui.screens.depot

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.db.TxKind
import com.moddingforge.ezplanner.domain.Decimals
import com.moddingforge.ezplanner.domain.Fx
import com.moddingforge.ezplanner.domain.Ledger
import com.moddingforge.ezplanner.domain.Money
import com.moddingforge.ezplanner.ui.LocalRepository
import com.moddingforge.ezplanner.ui.Routes
import com.moddingforge.ezplanner.ui.components.AmountRow
import com.moddingforge.ezplanner.ui.components.BackTopBar
import com.moddingforge.ezplanner.ui.components.GainText
import com.moddingforge.ezplanner.ui.components.SectionCard
import com.moddingforge.ezplanner.ui.formatDate
import com.moddingforge.ezplanner.ui.i18n.displayTitle
import com.moddingforge.ezplanner.ui.theme.Ez

@Composable
fun HoldingScreen(nav: NavController, id: Long) {
    val repo = LocalRepository.current
    val positions by repo.positions.collectAsStateWithLifecycle(emptyList())
    val transactions by repo.transactions.collectAsStateWithLifecycle(emptyList())
    val p = positions.firstOrNull { it.holding.id == id }
    val trades = transactions.filter { it.holdingId == id }

    Scaffold(
        topBar = {
            BackTopBar(p?.holding?.name.orEmpty(), { nav.popBackStack() }) {
                IconButton(onClick = { nav.navigate(Routes.editHolding(id)) }) { Icon(Icons.Default.Edit, stringResource(R.string.common_edit)) }
            }
        },
    ) { padding ->
        if (p == null) return@Scaffold
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionCard {
                Text(p.value?.let { Money.format(it) } ?: stringResource(R.string.depot_no_price), style = MaterialTheme.typography.headlineMedium)
                if (!p.isSold) p.gain?.let { GainText(it, p.gainPercent) }
                TextRow(stringResource(R.string.depot_quantity), Decimals.format(p.quantity), Modifier.padding(top = 8.dp))
                val h = p.holding
                h.price?.let { price ->
                    TextRow(stringResource(R.string.depot_price), Decimals.price(price, h.currency))
                    h.priceDate?.let { Hint(stringResource(R.string.depot_price_from, it.formatDate())) }
                }
                if (!p.isSold) {
                    val cost = p.cost
                    if (cost != null) AmountRow(stringResource(R.string.depot_paid), cost) else Hint(stringResource(R.string.depot_cost_unknown))
                }
                if (p.realized != 0L) AmountRow(stringResource(R.string.depot_realized), p.realized, signed = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { nav.navigate(Routes.trade(TxKind.EXPENSE, id)) }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.depot_buy), maxLines = 1)
                }
                FilledTonalButton(onClick = { nav.navigate(Routes.trade(TxKind.FROM_DEPOT, id)) }, enabled = !p.isSold, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.depot_sell), maxLines = 1)
                }
            }
            if (trades.isNotEmpty()) {
                SectionCard(title = stringResource(R.string.depot_bookings)) {
                    trades.forEachIndexed { i, tx ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            Modifier.fillMaxWidth().clickable { nav.navigate(Routes.editTransaction(tx.id)) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(tx.displayTitle(), style = MaterialTheme.typography.bodyLarge)
                                val sign = if (tx.kind == TxKind.FROM_DEPOT) "−" else "+"
                                Hint("${tx.date.formatDate()} · $sign${Decimals.format(tx.quantity ?: 0.0)}")
                            }
                            Text(Money.formatSigned(Ledger.accountDelta(tx), Fx.current.currencyOf(tx.accountId)), color = Ez.money.transfer)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TextRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}
