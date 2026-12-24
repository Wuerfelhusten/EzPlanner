package com.moddingforge.ezplanner.ui.screens.depot

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.db.HoldingEntity
import com.moddingforge.ezplanner.data.db.HoldingKind
import com.moddingforge.ezplanner.data.db.PriceSource
import com.moddingforge.ezplanner.data.rates.PriceMatch
import com.moddingforge.ezplanner.domain.Decimals
import com.moddingforge.ezplanner.domain.Formats
import com.moddingforge.ezplanner.domain.Money
import com.moddingforge.ezplanner.ui.LocalRepository
import com.moddingforge.ezplanner.ui.Routes
import com.moddingforge.ezplanner.ui.components.BackTopBar
import com.moddingforge.ezplanner.ui.components.BottomActionButton
import com.moddingforge.ezplanner.ui.components.ChoiceChips
import com.moddingforge.ezplanner.ui.components.ConfirmDialog
import com.moddingforge.ezplanner.ui.components.DecimalField
import com.moddingforge.ezplanner.ui.components.MoneyField
import com.moddingforge.ezplanner.ui.components.SectionCard
import com.moddingforge.ezplanner.ui.components.label
import com.moddingforge.ezplanner.ui.screens.settings.CurrencyField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Form state; a ViewModel so it survives rotation and a detour to the settings. */
class HoldingForm : ViewModel() {
    var loaded = false
    var existing by mutableStateOf<HoldingEntity?>(null)
    var kind by mutableStateOf(HoldingKind.ETF)
    var name by mutableStateOf("")
    var query by mutableStateOf("")
    var results by mutableStateOf<List<PriceMatch>?>(null)
    /** Where the price is loaded from; null = by hand. */
    var match by mutableStateOf<PriceMatch?>(null)
    var currency by mutableStateOf(Formats.baseCurrency)
    var price by mutableStateOf("")
    var quantity by mutableStateOf("")
    var cost by mutableStateOf("")
    var showErrors by mutableStateOf(false)
}

@Composable
fun HoldingEditScreen(nav: NavController, id: Long) {
    val repo = LocalRepository.current
    val form: HoldingForm = viewModel(key = "holding-$id")
    val key by repo.apiKeys.eodhd.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(id) {
        if (form.loaded) return@LaunchedEffect
        form.loaded = true
        val h = (if (id != 0L) repo.getHolding(id) else null) ?: return@LaunchedEffect
        form.existing = h
        form.kind = h.kind
        form.name = h.name
        form.match = h.symbol?.let { PriceMatch(h.source, it, h.name, h.ticker, h.currency, h.priceFactor) }
        form.currency = h.currency
        form.price = h.price?.let(Decimals::toInput).orEmpty()
        form.quantity = h.initialQuantity.takeIf { it > 0 }?.let(Decimals::toInput).orEmpty()
        form.cost = h.initialCostCents?.let { Money.toInput(it).ifEmpty { "0" } }.orEmpty()
    }

    fun search() {
        val query = form.query.trim()
        if (query.isEmpty() || searching) return
        focus.clearFocus()
        searching = true
        error = null
        scope.launch {
            try {
                form.results = repo.searchHoldings(form.kind, query)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                form.results = null
                error = e
            } finally {
                searching = false
            }
        }
    }

    fun save() {
        val price = Decimals.parse(form.price)
        val quantity = if (form.quantity.isBlank()) 0.0 else Decimals.parse(form.quantity)
        val cost = if (form.cost.isBlank()) null else Money.parse(form.cost)
        if (form.name.isBlank() || quantity == null || (form.cost.isNotBlank() && (cost == null || cost < 0)) || (form.price.isNotBlank() && price == null)) {
            form.showErrors = true
            return
        }
        val old = form.existing
        val match = form.match
        val base = (old ?: HoldingEntity(name = "", kind = form.kind)).copy(
            name = form.name.trim(),
            kind = form.kind,
            source = match?.source ?: PriceSource.MANUAL,
            symbol = match?.symbol,
            ticker = match?.ticker.orEmpty(),
            currency = match?.currency ?: form.currency,
            priceFactor = match?.factor ?: 1.0,
            initialQuantity = quantity,
            initialCostCents = cost.takeIf { quantity > 0 },
        )
        val holding = when {
            match == null -> {
                // By hand: dated today, unless it was not touched.
                val same = old != null && old.price == price && old.currency == form.currency
                base.copy(price = price, priceDate = if (same) old!!.priceDate else price?.let { LocalDate.now() }, priceAt = null)
            }
            old?.symbol == match.symbol && old.source == match.source -> base
            // Another security: the old price has nothing to do with it.
            else -> base.copy(price = null, priceDate = null, priceAt = null)
        }
        scope.launch {
            repo.saveHolding(holding)
            nav.popBackStack()
        }
    }

    Scaffold(
        topBar = {
            BackTopBar(stringResource(if (id == 0L) R.string.depot_add else R.string.depot_edit), { nav.popBackStack() }) {
                if (form.existing != null) {
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, stringResource(R.string.common_delete)) }
                }
            }
        },
        bottomBar = { BottomActionButton(stringResource(R.string.common_save), onClick = ::save) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ChoiceChips(
                options = HoldingKind.entries,
                selected = form.kind,
                onSelect = {
                    // Coins and shares are priced by different services.
                    if ((it == HoldingKind.CRYPTO) != (form.kind == HoldingKind.CRYPTO) || it == HoldingKind.OTHER) form.match = null
                    form.kind = it
                    form.results = null
                    error = null
                },
                label = { it.label() },
            )
            val match = form.match
            val crypto = form.kind == HoldingKind.CRYPTO
            when {
                match != null -> SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(match.ticker, style = MaterialTheme.typography.titleMedium)
                            Hint(stringResource(if (match.source == PriceSource.COINGECKO) R.string.depot_auto_coingecko else R.string.depot_auto_eodhd))
                        }
                        IconButton(onClick = {
                            form.currency = match.currency
                            form.match = null
                        }) { Icon(Icons.Default.Close, stringResource(R.string.depot_auto_remove)) }
                    }
                }
                form.kind == HoldingKind.OTHER -> Unit
                !crypto && key.isBlank() -> Column {
                    Hint(stringResource(R.string.depot_key_hint))
                    TextButton(onClick = { nav.navigate(Routes.settings("depot")) }) { Text(stringResource(R.string.depot_open_settings)) }
                }
                else -> {
                    OutlinedTextField(
                        value = form.query,
                        onValueChange = { form.query = it },
                        label = { Text(stringResource(if (crypto) R.string.depot_search_crypto else R.string.depot_search_share)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { search() }),
                        trailingIcon = {
                            if (searching) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                IconButton(onClick = ::search) { Icon(Icons.Default.Search, stringResource(R.string.depot_search)) }
                            }
                        },
                        supportingText = { Text(stringResource(R.string.depot_search_hint)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    error?.let { Text(stringResource(priceErrorRes(it)), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    form.results?.let { results ->
                        if (results.isEmpty()) Hint(stringResource(R.string.depot_search_empty))
                        else SectionCard {
                            results.forEachIndexed { i, r ->
                                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            form.match = r
                                            form.name = r.name
                                            form.results = null
                                        }
                                        .padding(vertical = 10.dp),
                                ) {
                                    Text(r.name, style = MaterialTheme.typography.bodyLarge)
                                    Hint("${r.ticker} · ${r.currency}")
                                }
                            }
                        }
                    }
                }
            }
            OutlinedTextField(
                value = form.name,
                onValueChange = { form.name = it },
                label = { Text(stringResource(R.string.depot_name)) },
                singleLine = true,
                isError = form.showErrors && form.name.isBlank(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
            )
            if (match == null) {
                DecimalField(form.price, { form.price = it }, stringResource(R.string.depot_price_manual), suffix = Money.symbol(form.currency))
                CurrencyField(form.currency, enabled = true, label = stringResource(R.string.depot_price_currency)) { form.currency = it }
            }
            DecimalField(
                form.quantity,
                { form.quantity = it },
                stringResource(R.string.depot_initial_quantity),
                supportingText = stringResource(R.string.depot_initial_quantity_hint),
            )
            if (form.quantity.isNotBlank()) {
                MoneyField(
                    form.cost,
                    { form.cost = it },
                    stringResource(R.string.depot_initial_cost),
                    supportingText = stringResource(R.string.depot_initial_cost_hint),
                )
            }
        }
    }

    val existing = form.existing
    if (confirmDelete && existing != null) {
        ConfirmDialog(
            title = stringResource(R.string.depot_delete_title, existing.name),
            text = stringResource(R.string.depot_delete_text),
            confirmLabel = stringResource(R.string.common_delete),
            onConfirm = {
                scope.launch {
                    repo.deleteHolding(existing)
                    // Past the page of the holding, which no longer exists.
                    nav.popBackStack(Routes.DEPOT, inclusive = false)
                }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}
