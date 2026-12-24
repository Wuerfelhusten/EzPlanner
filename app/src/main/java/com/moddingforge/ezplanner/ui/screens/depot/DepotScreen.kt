package com.moddingforge.ezplanner.ui.screens.depot

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.db.PriceSource
import com.moddingforge.ezplanner.data.rates.HttpException
import com.moddingforge.ezplanner.domain.Depot
import com.moddingforge.ezplanner.ui.LocalRepository
import com.moddingforge.ezplanner.ui.Routes
import com.moddingforge.ezplanner.ui.components.BackTopBar
import com.moddingforge.ezplanner.ui.components.BetaBadge
import com.moddingforge.ezplanner.ui.components.DepotTotalText
import com.moddingforge.ezplanner.ui.components.HSpace
import com.moddingforge.ezplanner.ui.components.PositionRow
import com.moddingforge.ezplanner.ui.components.SectionCard
import com.moddingforge.ezplanner.ui.theme.Ez
import kotlinx.coroutines.launch

/** What went wrong while loading prices, in words the user can act on. */
@StringRes
fun priceErrorRes(error: Throwable): Int = when ((error as? HttpException)?.code) {
    null -> if (error is java.io.IOException) R.string.depot_error_offline else R.string.depot_error_other
    401, 403 -> R.string.depot_error_key
    402, 429 -> R.string.depot_error_limit
    404 -> R.string.depot_error_unknown
    else -> R.string.depot_error_other
}

@Composable
fun DepotScreen(nav: NavController) {
    val repo = LocalRepository.current
    val positions by repo.positions.collectAsStateWithLifecycle(null)
    val key by repo.apiKeys.eodhd.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Throwable?>(null) }

    fun refresh(force: Boolean) {
        if (loading) return
        loading = true
        scope.launch {
            error = repo.refreshPrices(force)
            loading = false
        }
    }
    // Prices are only loaded while the depot is open.
    LaunchedEffect(Unit) { refresh(force = false) }

    val list = positions
    Scaffold(
        topBar = {
            BackTopBar(stringResource(R.string.depot_title), { nav.popBackStack() }) {
                BetaBadge()
                HSpace(8)
                if (loading) {
                    CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
                } else if (list.orEmpty().any { it.holding.symbol != null }) {
                    IconButton(onClick = { refresh(force = true) }) { Icon(Icons.Default.Refresh, stringResource(R.string.depot_refresh)) }
                }
            }
        },
    ) { padding ->
        // Nothing until the positions are loaded, to avoid a flash of the empty state.
        if (list == null) return@Scaffold
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (list.isNotEmpty()) {
                SectionCard(title = stringResource(R.string.depot_total)) {
                    DepotTotalText(Depot.total(list))
                    Hint(stringResource(R.string.depot_not_in_balance), Modifier.padding(top = 4.dp))
                }
            }
            error?.let { Text(stringResource(priceErrorRes(it)), color = Ez.money.warning, style = MaterialTheme.typography.bodyMedium) }
            if (key.isBlank() && list.any { it.holding.source == PriceSource.EODHD }) {
                Hint(stringResource(R.string.depot_key_missing))
                TextButton(onClick = { nav.navigate(Routes.settings("depot")) }) { Text(stringResource(R.string.depot_open_settings)) }
            }
            SectionCard(title = stringResource(R.string.depot_positions)) {
                if (list.isEmpty()) Hint(stringResource(R.string.depot_empty))
                list.forEachIndexed { i, p ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    PositionRow(p, Modifier.clickable { nav.navigate(Routes.holding(p.holding.id)) }.padding(vertical = 8.dp))
                }
                TextButton(onClick = { nav.navigate(Routes.editHolding(0)) }, modifier = Modifier.padding(top = 4.dp)) {
                    Icon(Icons.Default.Add, null)
                    Text(stringResource(R.string.depot_add))
                }
            }
            Credits(list.map { it.holding.source }.toSet())
        }
    }
}

/** CoinGecko requires being named and linked. */
@Composable
private fun Credits(sources: Set<PriceSource>) {
    val uri = LocalUriHandler.current
    Column {
        if (PriceSource.COINGECKO in sources) {
            TextButton(onClick = { uri.openUri("https://www.coingecko.com") }) { Text(stringResource(R.string.depot_credit_coingecko)) }
        }
        if (PriceSource.EODHD in sources) {
            TextButton(onClick = { uri.openUri("https://eodhd.com") }) { Text(stringResource(R.string.depot_credit_eodhd)) }
        }
    }
}

@Composable
internal fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}
