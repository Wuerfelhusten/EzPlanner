package com.moddingforge.ezplanner.ui.screens.booking

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.moddingforge.ezplanner.data.db.AccountEntity
import com.moddingforge.ezplanner.data.db.CategoryEntity
import com.moddingforge.ezplanner.data.db.DefaultData
import com.moddingforge.ezplanner.data.db.ExpenseTypeEntity
import com.moddingforge.ezplanner.data.db.IncomeType
import com.moddingforge.ezplanner.data.db.PotEntity
import com.moddingforge.ezplanner.data.db.PotKind
import com.moddingforge.ezplanner.data.db.TxKind
import com.moddingforge.ezplanner.ui.actionLabel
import com.moddingforge.ezplanner.ui.components.ChoiceChips
import com.moddingforge.ezplanner.ui.components.ColorDot
import com.moddingforge.ezplanner.ui.subtitle

enum class KindGroup(val label: String, val shortLabel: String) {
    EXPENSE("Ausgabe", "Ausgabe"),
    INCOME("Einkommen", "Einnahme"),
    POT("Sparen", "Sparen"),
    /** Only offered with more than one account. */
    TRANSFER("Umbuchung", "Umbuchen"),
}

/** What a booking or standing order is: kind plus the details that belong to that kind. */
data class Classification(
    val group: KindGroup = KindGroup.EXPENSE,
    val expenseTypeId: Long = DefaultData.TYPE_BUDGET,
    val categoryId: Long? = null,
    val incomeType: IncomeType = IncomeType.REGULAR,
    val potId: Long? = null,
    /** TO_POT, FROM_POT or POT_ADJUSTMENT. */
    val potAction: TxKind = TxKind.TO_POT,
    /** Account the money moves on; for a transfer the source. */
    val accountId: Long = DefaultData.MAIN_ACCOUNT,
    /** Transfer only. */
    val toAccountId: Long? = null,
) {
    val kind: TxKind
        get() = when (group) {
            KindGroup.EXPENSE -> TxKind.EXPENSE
            KindGroup.INCOME -> TxKind.INCOME
            KindGroup.POT -> potAction
            KindGroup.TRANSFER -> TxKind.TRANSFER
        }

    /** Everything needed for the selected kind is filled in. */
    fun isComplete(pots: List<PotEntity>): Boolean = when (group) {
        KindGroup.POT -> pots.any { it.id == potId }
        KindGroup.TRANSFER -> toAccountId != null && toAccountId != accountId
        else -> true
    }

    companion object {
        fun of(
            kind: TxKind,
            expenseTypeId: Long?,
            categoryId: Long?,
            incomeType: IncomeType?,
            potId: Long?,
            defaultExpenseType: Long = DefaultData.TYPE_BUDGET,
            accountId: Long = DefaultData.MAIN_ACCOUNT,
            toAccountId: Long? = null,
        ) = Classification(
            group = when (kind) {
                TxKind.INCOME -> KindGroup.INCOME
                TxKind.TO_POT, TxKind.FROM_POT, TxKind.POT_ADJUSTMENT -> KindGroup.POT
                TxKind.TRANSFER -> KindGroup.TRANSFER
                else -> KindGroup.EXPENSE
            },
            expenseTypeId = expenseTypeId ?: defaultExpenseType,
            categoryId = categoryId,
            incomeType = incomeType ?: IncomeType.REGULAR,
            potId = potId,
            potAction = if (kind == TxKind.FROM_POT || kind == TxKind.POT_ADJUSTMENT) kind else TxKind.TO_POT,
            accountId = accountId,
            toAccountId = toAccountId,
        )
    }
}

/**
 * Kind selector and the fields that depend on it. Only the fields of the selected kind are
 * shown: expense type + category for expenses, income type for income, pot + action for pots,
 * the two accounts for a transfer. The account choice only appears with more than one account.
 */
@Composable
fun ClassificationFields(
    value: Classification,
    onChange: (Classification) -> Unit,
    types: List<ExpenseTypeEntity>,
    categories: List<CategoryEntity>,
    pots: List<PotEntity>,
    accounts: List<AccountEntity>,
    allowPotAdjustment: Boolean,
    showError: Boolean,
    onCreatePot: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Pots: preselect one (savings first), also right after a new pot was created from here.
    LaunchedEffect(value.group, pots) {
        if (value.group == KindGroup.POT && pots.none { it.id == value.potId } && pots.isNotEmpty()) {
            val pick = pots.firstOrNull { it.kind == PotKind.SAVINGS } ?: pots.first()
            onChange(value.copy(potId = pick.id))
        }
    }
    // Transfer: preselect the first other account as target.
    LaunchedEffect(value.group, value.accountId, accounts) {
        if (value.group == KindGroup.TRANSFER && (value.toAccountId == null || value.toAccountId == value.accountId)) {
            accounts.firstOrNull { it.id != value.accountId }?.let { onChange(value.copy(toAccountId = it.id)) }
        }
    }
    val multipleAccounts = accounts.size > 1
    val groups = KindGroup.entries.filter { it != KindGroup.TRANSFER || multipleAccounts || value.group == it }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            groups.forEachIndexed { i, g ->
                SegmentedButton(
                    selected = value.group == g,
                    onClick = { onChange(value.copy(group = g)) },
                    shape = SegmentedButtonDefaults.itemShape(i, groups.size),
                    // With four segments there is no room for the check mark.
                    icon = if (groups.size > 3) ({}) else ({ SegmentedButtonDefaults.Icon(value.group == g) }),
                ) {
                    if (groups.size > 3) {
                        Text(g.shortLabel, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                    } else {
                        Text(g.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        when (value.group) {
            KindGroup.EXPENSE -> {
                ChoiceChips(
                    title = "Ausgabentyp",
                    options = types.map { it.id },
                    selected = value.expenseTypeId,
                    onSelect = { onChange(value.copy(expenseTypeId = it)) },
                    label = { id -> types.firstOrNull { it.id == id }?.name.orEmpty() },
                )
                types.firstOrNull { it.id == value.expenseTypeId }?.let { t ->
                    Text(
                        when {
                            t.countsAsSaving -> "Zählt als Sparen, nicht als Ausgabe."
                            t.countsTowardBudget -> "Wird vom Monatsbudget abgezogen."
                            else -> "Zählt nicht zum Monatsbudget."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ChoiceChips(
                    title = "Kategorie (optional)",
                    options = listOf<Long?>(null) + categories.map { it.id },
                    selected = value.categoryId,
                    onSelect = { onChange(value.copy(categoryId = it)) },
                    label = { id -> id?.let { categories.firstOrNull { c -> c.id == it }?.name } ?: "Keine" },
                    leading = { id ->
                        categories.firstOrNull { it.id == id }?.let { ColorDot(Color(it.color.toInt())) }
                    },
                )
            }

            KindGroup.INCOME -> ChoiceChips(
                title = "Art des Einkommens",
                options = IncomeType.entries,
                selected = value.incomeType,
                onSelect = { onChange(value.copy(incomeType = it)) },
                label = { if (it == IncomeType.REGULAR) "Regulär (z. B. Gehalt)" else "Sonstiges" },
            )

            KindGroup.POT -> {
                if (pots.isEmpty()) {
                    Text(
                        "Noch kein Spartopf vorhanden – lege einen an (z. B. Notgroschen), danach geht es hier weiter.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = onCreatePot) { Text("Spartopf anlegen") }
                } else {
                    ChoiceChips(
                        title = "Topf",
                        options = pots.map { it.id },
                        selected = value.potId ?: -1L,
                        onSelect = { onChange(value.copy(potId = it)) },
                        label = { id -> pots.firstOrNull { it.id == id }?.let { "${it.name} · ${it.subtitle()}" }.orEmpty() },
                    )
                    if (showError && value.potId == null) {
                        Text("Bitte einen Topf wählen", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    val pot = pots.firstOrNull { it.id == value.potId }
                    val actions = listOf(TxKind.TO_POT, TxKind.FROM_POT) +
                        if (allowPotAdjustment) listOf(TxKind.POT_ADJUSTMENT) else emptyList()
                    ChoiceChips(
                        title = "Vorgang",
                        options = actions,
                        selected = value.potAction,
                        onSelect = { onChange(value.copy(potAction = it)) },
                        label = { pot.actionLabel(it) },
                    )
                    Text(
                        potActionHint(value.potAction),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            KindGroup.TRANSFER -> {
                ChoiceChips(
                    title = "Von",
                    options = accounts.map { it.id },
                    selected = value.accountId,
                    onSelect = { onChange(value.copy(accountId = it)) },
                    label = { id -> accounts.firstOrNull { it.id == id }?.name.orEmpty() },
                )
                ChoiceChips(
                    title = "Nach",
                    options = accounts.filter { it.id != value.accountId }.map { it.id },
                    selected = value.toAccountId ?: -1L,
                    onSelect = { onChange(value.copy(toAccountId = it)) },
                    label = { id -> accounts.firstOrNull { it.id == id }?.name.orEmpty() },
                )
                Text(
                    "Geld wechselt nur das Konto – zählt weder als Einkommen noch als Ausgabe.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (value.group != KindGroup.TRANSFER && multipleAccounts && !(value.group == KindGroup.POT && value.potAction == TxKind.POT_ADJUSTMENT)) {
            ChoiceChips(
                title = "Konto",
                options = accounts.map { it.id },
                selected = value.accountId,
                onSelect = { onChange(value.copy(accountId = it)) },
                label = { id -> accounts.firstOrNull { it.id == id }?.name.orEmpty() },
            )
        }
    }
}

private fun potActionHint(action: TxKind) = when (action) {
    TxKind.TO_POT -> "Geld geht vom Konto ab."
    TxKind.FROM_POT -> "Geld kommt aufs Konto."
    else -> "Ändert nur den Topf, nicht das Konto. Negative Beträge verringern den Topf."
}
