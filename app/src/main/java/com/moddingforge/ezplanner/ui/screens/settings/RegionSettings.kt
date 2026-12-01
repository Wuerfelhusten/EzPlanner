package com.moddingforge.ezplanner.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.Settings
import com.moddingforge.ezplanner.domain.Fx
import com.moddingforge.ezplanner.ui.LocalRepository
import com.moddingforge.ezplanner.ui.components.SectionCard
import com.moddingforge.ezplanner.ui.formatDate
import com.moddingforge.ezplanner.ui.i18n.AppLanguage
import com.moddingforge.ezplanner.ui.i18n.RegionFormats
import kotlinx.coroutines.launch
import java.util.Currency
import java.util.Locale

/** Language, date and number format, main currency and exchange rates. */
@Composable
fun RegionSettings(s: Settings, onMessage: (String) -> Unit) {
    val repo = LocalRepository.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]

    SectionCard(title = stringResource(R.string.region_language)) {
        val current = AppLanguage.current()
        OptionRow(stringResource(R.string.region_language_system), current == null) { AppLanguage.set(null) }
        AppLanguage.supported.forEach { tag ->
            OptionRow(AppLanguage.displayName(tag), current == tag) { AppLanguage.set(tag) }
        }
        RegionHint(stringResource(R.string.region_language_hint))
    }

    SectionCard(title = stringResource(R.string.region_date_format)) {
        RegionFormats.datePatterns.forEach { p ->
            val sample = RegionFormats.sampleDate(p, locale)
            OptionRow(if (p.isEmpty()) stringResource(R.string.region_auto, sample) else sample, s.datePattern == p) {
                scope.launch { repo.settingsStore.setRegion(p, s.numberLocale) }
            }
        }
        RegionHint(stringResource(R.string.region_time_hint))
    }

    SectionCard(title = stringResource(R.string.region_number_format)) {
        RegionFormats.numberLocales.forEach { n ->
            val sample = RegionFormats.sampleNumber(n, locale)
            OptionRow(if (n.isEmpty()) stringResource(R.string.region_auto, sample) else sample, s.numberLocale == n) {
                scope.launch { repo.settingsStore.setRegion(s.datePattern, n) }
            }
        }
    }

    SectionCard(title = stringResource(R.string.region_base_currency)) {
        CurrencyField(s.baseCurrency, enabled = true, label = stringResource(R.string.region_base_currency)) { code ->
            scope.launch { repo.setBaseCurrency(code) }
        }
        RegionHint(stringResource(R.string.region_base_currency_hint))
    }

    SectionCard(title = stringResource(R.string.region_rates)) {
        val rates by repo.rates.collectAsStateWithLifecycle(null)
        val latest = rates?.latest
        RegionHint(
            if (latest == null) stringResource(R.string.region_rates_none)
            else stringResource(R.string.region_rates_from, latest.formatDate()),
        )
        if (Fx.current.missingRates.isNotEmpty()) {
            Text(
                stringResource(R.string.region_rates_missing, Fx.current.missingRates.joinToString()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        OutlinedButton(
            onClick = {
                scope.launch {
                    val ok = repo.updateRates(force = true)
                    onMessage(context.getString(if (ok) R.string.region_rates_updated else R.string.region_rates_failed))
                }
            },
            modifier = Modifier.padding(top = 8.dp),
        ) { Text(stringResource(R.string.region_rates_update)) }
        RegionHint(stringResource(R.string.region_rates_hint))
    }
}

@Composable
private fun OptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun RegionHint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
}

/** "EUR – Euro" in the app language. */
fun currencyLabel(code: String, locale: Locale): String =
    runCatching { "$code – " + Currency.getInstance(code).getDisplayName(locale) }.getOrDefault(code)

/** Read-only field that opens a list of the offered currencies. */
@Composable
fun CurrencyField(
    value: String,
    enabled: Boolean,
    label: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    onSelect: (String) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    var open by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = currencyLabel(value, locale),
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) },
            supportingText = supportingText?.let { { Text(it) } },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        // A read-only text field swallows clicks; this overlay opens the list.
        if (enabled) Box(Modifier.matchParentSize().clickable { open = true })
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(label) },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(Fx.currencies) { code ->
                        OptionRow(currencyLabel(code, locale), code == value) {
                            open = false
                            onSelect(code)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}
