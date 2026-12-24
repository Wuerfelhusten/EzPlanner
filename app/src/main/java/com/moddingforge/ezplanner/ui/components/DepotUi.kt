package com.moddingforge.ezplanner.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.db.HoldingEntity
import com.moddingforge.ezplanner.data.db.HoldingKind
import com.moddingforge.ezplanner.domain.Decimals
import com.moddingforge.ezplanner.domain.DepotTotal
import com.moddingforge.ezplanner.domain.Money
import com.moddingforge.ezplanner.domain.Position
import com.moddingforge.ezplanner.ui.theme.Ez

@Composable
fun BetaBadge(modifier: Modifier = Modifier) {
    Surface(modifier, color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(6.dp)) {
        Text(
            "BETA",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/** Input for quantities and prices per share. */
@Composable
fun DecimalField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    suffix: String? = null,
    showError: Boolean = false,
    supportingText: String? = null,
) {
    val invalid = value.isNotBlank() && Decimals.parse(value) == null
    OutlinedTextField(
        value = value,
        onValueChange = { new -> onValueChange(new.filter { it.isDigit() || it in ",." }) },
        label = { Text(label) },
        suffix = suffix?.let { { Text(it) } },
        singleLine = true,
        isError = invalid || (showError && (Decimals.parse(value) ?: 0.0) <= 0.0),
        supportingText = when {
            invalid -> ({ Text(stringResource(R.string.depot_invalid_number)) })
            supportingText != null -> ({ Text(supportingText) })
            else -> null
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth(),
    )
}

/** "+120,00 € (+4,3 %)" in green or red. */
@Composable
fun GainText(gain: Long, percent: Double?, modifier: Modifier = Modifier) {
    Text(
        Money.formatSigned(gain) + percent?.let { " (${Decimals.percent(it)})" }.orEmpty(),
        style = MaterialTheme.typography.bodyMedium,
        color = when {
            gain > 0 -> Ez.money.income
            gain < 0 -> Ez.money.expense
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = modifier,
    )
}

/** Value of the whole depot with its profit or loss. */
@Composable
fun DepotTotalText(total: DepotTotal) {
    Text(Money.format(total.value), style = MaterialTheme.typography.headlineMedium)
    if (total.cost > 0 || total.gain != 0L) GainText(total.gain, total.gainPercent)
    if (total.withoutPrice > 0) {
        Text(
            stringResource(R.string.depot_without_price, total.withoutPrice),
            style = MaterialTheme.typography.bodySmall,
            color = Ez.money.warning,
        )
    }
}

/** On the overview; [positions] may be empty. */
@Composable
fun DepotCard(positions: List<Position>, total: DepotTotal, onOpen: () -> Unit) {
    SectionCard(title = stringResource(R.string.depot_title), trailing = { BetaBadge() }, onClick = onOpen) {
        if (positions.isEmpty()) {
            Text(
                stringResource(R.string.depot_empty_card),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            DepotTotalText(total)
            Text(
                stringResource(R.string.depot_not_in_balance),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** Which holding a booking belongs to and how many shares. [suggested] comes from the last price. */
@Composable
fun HoldingFields(
    /** Empty = the holding is fixed (sale). */
    options: List<HoldingEntity>,
    selected: Long?,
    onSelect: (Long?) -> Unit,
    quantity: String,
    onQuantity: (String) -> Unit,
    suggested: Double?,
    suggestedLabel: Int,
    showError: Boolean,
    errorText: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (options.isNotEmpty()) {
            ChoiceChips(
                title = stringResource(R.string.depot_booking_holding),
                options = listOf<Long?>(null) + options.map { it.id },
                selected = selected,
                onSelect = onSelect,
                label = { id -> options.firstOrNull { it.id == id }?.name ?: stringResource(R.string.common_none) },
            )
        }
        if (selected == null) return@Column
        DecimalField(quantity, onQuantity, stringResource(R.string.depot_quantity), showError = showError)
        if (errorText != null) Text(errorText, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        if (suggested != null) {
            TextButton(onClick = { onQuantity(Decimals.toInput(suggested)) }) {
                Text(stringResource(suggestedLabel, Decimals.format(suggested)))
            }
        }
    }
}

@Composable
fun HoldingKind.label(): String = stringResource(
    when (this) {
        HoldingKind.STOCK -> R.string.depot_kind_stock
        HoldingKind.ETF -> R.string.depot_kind_etf
        HoldingKind.CRYPTO -> R.string.depot_kind_crypto
        HoldingKind.OTHER -> R.string.depot_kind_other
    },
)

@Composable
fun PositionRow(p: Position, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(p.holding.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                if (p.isSold) stringResource(R.string.depot_sold)
                else listOfNotNull(Decimals.format(p.quantity), p.holding.price?.let { Decimals.price(it, p.holding.currency) }).joinToString(" × "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                p.value?.let { Money.format(it) } ?: stringResource(R.string.depot_no_price),
                style = MaterialTheme.typography.titleMedium,
            )
            if (!p.isSold) p.gain?.let { GainText(it, p.gainPercent) }
        }
    }
}
