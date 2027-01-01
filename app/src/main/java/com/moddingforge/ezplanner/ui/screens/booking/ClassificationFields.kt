package com.moddingforge.ezplanner.ui.screens.booking

import androidx.annotation.StringRes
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.db.AccountEntity
import com.moddingforge.ezplanner.data.db.CategoryEntity
import com.moddingforge.ezplanner.data.db.DefaultData
import com.moddingforge.ezplanner.data.db.ExpenseTypeEntity
import com.moddingforge.ezplanner.data.db.IncomeType
import com.moddingforge.ezplanner.data.db.PotEntity
import com.moddingforge.ezplanner.data.db.PotKind
import com.moddingforge.ezplanner.data.db.TxKind
import com.moddingforge.ezplanner.domain.Ledger
import com.moddingforge.ezplanner.ui.actionLabel
import com.moddingforge.ezplanner.ui.components.ChoiceChips
import com.moddingforge.ezplanner.ui.components.ColorDot
import com.moddingforge.ezplanner.ui.i18n.localized
import com.moddingforge.ezplanner.ui.subtitle

enum class KindGroup(@StringRes val label: Int, @StringRes val shortLabel: Int) {
    EXPENSE(R.string.kind_expense, R.string.kind_expense),
    INCOME(R.string.kind_income, R.string.booking_group_income_short),
    /** Savings pots. */
    POT(R.string.booking_group_saving, R.string.booking_group_saving),
    /** Debt pots; only offered when there are any. */
    DEBT(R.string.booking_group_debts, R.string.booking_group_debts),
    /** Only offered with more than one account. */
    TRANSFER(R.string.kind_transfer, R.string.booking_group_transfer_short);

    val usesPot: Boolean get() = this == POT || this == DEBT

    /** The pots that can be chosen for this kind. */
    fun potsOf(pots: List<PotEntity>): List<PotEntity> = when (this) {
        POT -> pots.filter { it.kind == PotKind.SAVINGS }
        DEBT -> pots.filter { it.kind == PotKind.DEBT }
        else -> emptyList()
    }
}

/** What a booking or standing order is: kind plus the details that belong to that kind. */
data class Classification(
    val group: KindGroup = KindGroup.EXPENSE,
    val expenseTypeId: Long = DefaultData.TYPE_BUDGET,
    val categoryId: Long? = null,
    val incomeType: IncomeType = IncomeType.REGULAR,
    val potId: Long? = null,
    /** TO_POT, FROM_POT, POT_ADJUSTMENT or POT_TRANSFER. */
    val potAction: TxKind = TxKind.TO_POT,
    /** POT_TRANSFER only: the pot the money goes to. */
    val toPotId: Long? = null,
    /** Account the money moves on; for a transfer the source. */
    val accountId: Long = DefaultData.MAIN_ACCOUNT,
    /** Transfer only. */
    val toAccountId: Long? = null,
) {
    val kind: TxKind
        get() = when (group) {
            KindGroup.EXPENSE -> TxKind.EXPENSE
            KindGroup.INCOME -> TxKind.INCOME
            KindGroup.POT, KindGroup.DEBT -> potAction
            KindGroup.TRANSFER -> TxKind.TRANSFER
        }

    /** Everything needed for the selected kind is filled in. */
    fun isComplete(pots: List<PotEntity>): Boolean = when (group) {
        KindGroup.POT, KindGroup.DEBT -> group.potsOf(pots).any { it.id == potId } && (potAction != TxKind.POT_TRANSFER || moveTargets(pots).any { it.id == toPotId })
        KindGroup.TRANSFER -> toAccountId != null && toAccountId != accountId
        else -> true
    }

    /** Pots money can be moved to from the selected one; only between savings pots. */
    fun moveTargets(pots: List<PotEntity>): List<PotEntity> =
        if (pots.any { it.id == potId && it.kind == PotKind.SAVINGS }) pots.filter { it.kind == PotKind.SAVINGS && it.id != potId } else emptyList()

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
            toPotId: Long? = null,
            /** [potId] is a debt pot. */
            debt: Boolean = false,
        ) = Classification(
            group = when (kind) {
                TxKind.INCOME -> KindGroup.INCOME
                TxKind.TO_POT, TxKind.FROM_POT, TxKind.POT_ADJUSTMENT, TxKind.POT_TRANSFER -> if (debt) KindGroup.DEBT else KindGroup.POT
                TxKind.TRANSFER -> KindGroup.TRANSFER
                else -> KindGroup.EXPENSE
            },
            expenseTypeId = expenseTypeId ?: defaultExpenseType,
            categoryId = categoryId,
            incomeType = incomeType ?: IncomeType.REGULAR,
            potId = potId,
            potAction = if (kind == TxKind.FROM_POT || kind.potsOnly) kind else TxKind.TO_POT,
            toPotId = toPotId,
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
    /** Offer what only changes pots: corrections and moving money to another pot. Not for standing orders. */
    allowPotsOnly: Boolean,
    showError: Boolean,
    onCreatePot: (PotKind) -> Unit,
    modifier: Modifier = Modifier,
    /** Shown right below the kind selector, e.g. the amount. */
    belowKind: @Composable () -> Unit = {},
) {
    // Pots: preselect one, also right after a new pot was created from here. For a debt: pay it back.
    LaunchedEffect(value.group, pots) {
        val own = value.group.potsOf(pots)
        if (own.isNotEmpty() && own.none { it.id == value.potId }) {
            onChange(value.copy(potId = own.first().id, potAction = Ledger.repaymentKind(own.first()) ?: value.potAction))
        }
    }
    // Between pots: preselect the target; without one it becomes a deposit.
    LaunchedEffect(value.potId, value.potAction, pots) {
        if (value.potAction == TxKind.POT_TRANSFER && pots.any { it.id == value.potId }) {
            val targets = value.moveTargets(pots)
            if (targets.none { it.id == value.toPotId }) {
                onChange(if (targets.isEmpty()) value.copy(potAction = TxKind.TO_POT) else value.copy(toPotId = targets.first().id))
            }
        }
    }
    // Transfer: preselect the first other account as target.
    LaunchedEffect(value.group, value.accountId, accounts) {
        if (value.group == KindGroup.TRANSFER && (value.toAccountId == null || value.toAccountId == value.accountId)) {
            accounts.firstOrNull { it.id != value.accountId }?.let { onChange(value.copy(toAccountId = it.id)) }
        }
    }
    val multipleAccounts = accounts.size > 1
    val groups = KindGroup.entries.filter {
        when (it) {
            KindGroup.TRANSFER -> multipleAccounts
            KindGroup.DEBT -> it.potsOf(pots).isNotEmpty()
            else -> true
        } || value.group == it
    }
    // Saving and debts have different pots and actions: start over with the usual one.
    fun select(g: KindGroup) {
        if (g != value.group) onChange(if (g.usesPot) value.copy(group = g, potId = null, potAction = TxKind.TO_POT) else value.copy(group = g))
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Five do not fit next to each other, four only as long as the font is not large.
        if (groups.size > 4 || (groups.size == 4 && LocalDensity.current.fontScale > 1.15f)) ChoiceChips(
            options = groups,
            selected = value.group,
            onSelect = ::select,
            label = { stringResource(it.label) },
        ) else SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            groups.forEachIndexed { i, g ->
                SegmentedButton(
                    selected = value.group == g,
                    onClick = { select(g) },
                    shape = SegmentedButtonDefaults.itemShape(i, groups.size),
                    // With four segments there is no room for the check mark.
                    icon = if (groups.size > 3) ({}) else ({ SegmentedButtonDefaults.Icon(value.group == g) }),
                ) {
                    if (groups.size > 3) {
                        Text(stringResource(g.shortLabel), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                    } else {
                        Text(stringResource(g.label), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        belowKind()

        when (value.group) {
            KindGroup.EXPENSE -> {
                ChoiceChips(
                    title = stringResource(R.string.booking_expense_type),
                    options = types.map { it.id },
                    selected = value.expenseTypeId,
                    onSelect = { onChange(value.copy(expenseTypeId = it)) },
                    label = { id -> types.firstOrNull { it.id == id }?.name?.let { localized(it) }.orEmpty() },
                )
                types.firstOrNull { it.id == value.expenseTypeId }?.let { t ->
                    Text(
                        when {
                            t.countsAsSaving -> stringResource(R.string.booking_type_hint_saving)
                            t.countsTowardBudget -> stringResource(R.string.booking_type_hint_budget)
                            else -> stringResource(R.string.booking_type_hint_no_budget)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ChoiceChips(
                    title = stringResource(R.string.booking_category_optional),
                    options = listOf<Long?>(null) + categories.map { it.id },
                    selected = value.categoryId,
                    onSelect = { onChange(value.copy(categoryId = it)) },
                    label = { id ->
                        id?.let { categories.firstOrNull { c -> c.id == it }?.name }?.let { localized(it) }
                            ?: stringResource(R.string.common_none)
                    },
                    leading = { id ->
                        categories.firstOrNull { it.id == id }?.let { ColorDot(Color(it.color.toInt())) }
                    },
                )
            }

            KindGroup.INCOME -> ChoiceChips(
                title = stringResource(R.string.booking_income_type),
                options = IncomeType.entries,
                selected = value.incomeType,
                onSelect = { onChange(value.copy(incomeType = it)) },
                label = {
                    if (it == IncomeType.REGULAR) stringResource(R.string.booking_income_regular) else stringResource(R.string.booking_income_other)
                },
            )

            KindGroup.POT, KindGroup.DEBT -> {
                val debts = value.group == KindGroup.DEBT
                val own = value.group.potsOf(pots)
                if (own.isEmpty()) {
                    Text(
                        stringResource(if (debts) R.string.booking_no_debt_hint else R.string.booking_no_pot_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { onCreatePot(if (debts) PotKind.DEBT else PotKind.SAVINGS) }) {
                        Text(stringResource(if (debts) R.string.overview_debts_add else R.string.booking_create_pot))
                    }
                } else {
                    ChoiceChips(
                        title = stringResource(if (debts) R.string.pots_kind_debt else R.string.booking_pot),
                        options = own.map { it.id },
                        selected = value.potId ?: -1L,
                        onSelect = { id ->
                            // "Paid back" stays "paid back", no matter who owes whom.
                            val before = own.firstOrNull { it.id == value.potId }?.let(Ledger::repaymentKind)
                            val after = own.firstOrNull { it.id == id }?.let(Ledger::repaymentKind)
                            val action = if (after != null && value.potAction == before) after else value.potAction
                            onChange(value.copy(potId = id, potAction = action))
                        },
                        label = { id -> own.firstOrNull { it.id == id }?.let { if (debts) "${localized(it.name)} · ${it.subtitle()}" else localized(it.name) }.orEmpty() },
                    )
                    if (showError && value.potId == null) {
                        Text(stringResource(R.string.booking_error_choose_pot), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    val pot = own.firstOrNull { it.id == value.potId }
                    val targets = value.moveTargets(pots)
                    val actions = listOfNotNull(
                        TxKind.TO_POT,
                        TxKind.FROM_POT,
                        TxKind.POT_TRANSFER.takeIf { allowPotsOnly && targets.isNotEmpty() },
                        TxKind.POT_ADJUSTMENT.takeIf { allowPotsOnly },
                    )
                    ChoiceChips(
                        title = stringResource(R.string.booking_pot_action),
                        options = actions,
                        selected = value.potAction,
                        onSelect = { onChange(value.copy(potAction = it)) },
                        label = { pot.actionLabel(it) },
                    )
                    if (value.potAction == TxKind.POT_TRANSFER) {
                        ChoiceChips(
                            title = stringResource(R.string.booking_transfer_to),
                            options = targets.map { it.id },
                            selected = value.toPotId ?: -1L,
                            onSelect = { onChange(value.copy(toPotId = it)) },
                            label = { id -> targets.firstOrNull { it.id == id }?.name?.let { localized(it) }.orEmpty() },
                        )
                    }
                    Text(
                        stringResource(potActionHint(value.potAction)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            KindGroup.TRANSFER -> {
                ChoiceChips(
                    title = stringResource(R.string.booking_transfer_from),
                    options = accounts.map { it.id },
                    selected = value.accountId,
                    onSelect = { onChange(value.copy(accountId = it)) },
                    label = { id -> accounts.firstOrNull { it.id == id }?.name?.let { localized(it) }.orEmpty() },
                )
                ChoiceChips(
                    title = stringResource(R.string.booking_transfer_to),
                    options = accounts.filter { it.id != value.accountId }.map { it.id },
                    selected = value.toAccountId ?: -1L,
                    onSelect = { onChange(value.copy(toAccountId = it)) },
                    label = { id -> accounts.firstOrNull { it.id == id }?.name?.let { localized(it) }.orEmpty() },
                )
                Text(
                    stringResource(R.string.booking_transfer_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (value.group != KindGroup.TRANSFER && multipleAccounts && !(value.group.usesPot && value.potAction.potsOnly)) {
            ChoiceChips(
                title = stringResource(R.string.common_account),
                options = accounts.map { it.id },
                selected = value.accountId,
                onSelect = { onChange(value.copy(accountId = it)) },
                label = { id -> accounts.firstOrNull { it.id == id }?.name?.let { localized(it) }.orEmpty() },
            )
        }
    }
}

@StringRes
private fun potActionHint(action: TxKind): Int = when (action) {
    TxKind.TO_POT -> R.string.booking_pot_hint_deposit
    TxKind.FROM_POT -> R.string.booking_pot_hint_withdraw
    TxKind.POT_TRANSFER -> R.string.booking_pot_hint_move
    else -> R.string.booking_pot_hint_adjust
}
