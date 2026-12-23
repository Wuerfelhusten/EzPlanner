package com.moddingforge.ezplanner.ui.screens.booking

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.db.PotKind
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import com.moddingforge.ezplanner.domain.Fx
import com.moddingforge.ezplanner.domain.Money
import com.moddingforge.ezplanner.domain.Shortfall
import com.moddingforge.ezplanner.ui.LocalRepository
import com.moddingforge.ezplanner.ui.Routes
import com.moddingforge.ezplanner.ui.actionLabelRes
import com.moddingforge.ezplanner.ui.components.BackTopBar
import com.moddingforge.ezplanner.ui.components.BottomActionButton
import com.moddingforge.ezplanner.ui.components.ConfirmDialog
import com.moddingforge.ezplanner.ui.components.DateField
import com.moddingforge.ezplanner.ui.components.MoneyField
import com.moddingforge.ezplanner.ui.components.OverdraftDialog
import com.moddingforge.ezplanner.ui.formatDate
import com.moddingforge.ezplanner.ui.i18n.Builtins
import com.moddingforge.ezplanner.ui.i18n.displayTitle
import com.moddingforge.ezplanner.ui.i18n.localized
import com.moddingforge.ezplanner.ui.monthName
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

/** The hint only appears once it is on, to keep the form short. */
@Composable
private fun CarryOverSwitch(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(checked = checked, onCheckedChange = onChange)
        }
        if (checked) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Form state; a ViewModel so it survives rotation. */
class TxForm : ViewModel() {
    var loaded = false
    var existing by mutableStateOf<TransactionEntity?>(null)
    var title by mutableStateOf("")
    var amount by mutableStateOf("")
    /** Transfer between currencies: amount credited to the target account; blank = at the day's rate. */
    var received by mutableStateOf("")
    var date by mutableStateOf(LocalDate.now())
    var note by mutableStateOf("")
    var cls by mutableStateOf(Classification())
    var carryOver by mutableStateOf(false)
    var showErrors by mutableStateOf(false)
    /** Title, note and carry-over are rarely needed and folded away for a new booking. */
    var showMore by mutableStateOf(false)
    var amountFocused = false
}

@Composable
fun TransactionEditScreen(nav: NavController, id: Long, initialKind: TxKind, initialPotId: Long?) {
    val repo = LocalRepository.current
    val form: TxForm = viewModel(key = "tx-$id-$initialKind-$initialPotId")
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val types by repo.expenseTypes.collectAsStateWithLifecycle(emptyList())
    val categories by repo.categories.collectAsStateWithLifecycle(emptyList())
    val allPots by repo.pots.collectAsStateWithLifecycle(emptyList())
    val allAccounts by repo.accounts.collectAsStateWithLifecycle(emptyList())
    var confirmDelete by remember { mutableStateOf(false) }
    // Waiting for an answer: the booking and what it would overdraw.
    var overdraw by remember { mutableStateOf<Pair<TransactionEntity, List<Shortfall>>?>(null) }
    var orderTitle by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(id) {
        if (form.loaded) return@LaunchedEffect
        form.loaded = true
        if (id != 0L) {
            val tx = repo.getTransaction(id)
            if (tx == null) {
                nav.popBackStack()
                return@LaunchedEffect
            }
            form.existing = tx
            form.showMore = true
            form.title = tx.title
            form.amount = Money.toInput(
                tx.amountCents,
                if (tx.kind.potsOnly) Fx.current.base else Fx.current.currencyOf(tx.accountId),
            )
            form.received = tx.toAmountCents?.let { Money.toInput(it, Fx.current.currencyOf(tx.toAccountId)) }.orEmpty()
            form.date = tx.date
            form.note = tx.note
            form.carryOver = tx.carryOver
            form.cls = Classification.of(
                tx.kind, tx.expenseTypeId, tx.categoryId, tx.incomeType, tx.potId,
                accountId = tx.accountId, toAccountId = tx.toAccountId, toPotId = tx.toPotId,
            )
        } else {
            form.cls = Classification.of(initialKind, null, null, null, initialPotId)
        }
    }
    LaunchedEffect(form.existing?.standingOrderId) {
        orderTitle = form.existing?.standingOrderId?.let { repo.getStandingOrder(it)?.title }
    }

    val scroll = rememberScrollState()
    val amountFocus = remember { FocusRequester() }
    // New booking: start typing the amount right away, but only once (not after coming back from another screen).
    LaunchedEffect(Unit) {
        if (id == 0L && !form.amountFocused) {
            form.amountFocused = true
            amountFocus.requestFocus()
        }
    }

    val existing = form.existing
    val isAdjustment = existing?.kind == TxKind.ADJUSTMENT
    val kind = if (isAdjustment) TxKind.ADJUSTMENT else form.cls.kind
    val signedAllowed = kind == TxKind.ADJUSTMENT || kind == TxKind.POT_ADJUSTMENT
    // The budget-debt pot is kept by the app itself and is not offered here.
    val pots = allPots.filter { it.system == null && (!it.archived || it.id == form.cls.potId || it.id == form.cls.toPotId) }
    val selectedPot = pots.firstOrNull { it.id == form.cls.potId }
    val accounts = allAccounts.filter { !it.archived || it.id == form.cls.accountId || it.id == form.cls.toAccountId }
    fun accountName(id: Long?) = allAccounts.firstOrNull { it.id == id }?.name?.let { Builtins.localize(context, it) }.orEmpty()
    fun potName(id: Long?) = allPots.firstOrNull { it.id == id }?.name?.let { Builtins.localize(context, it) }.orEmpty()
    val fx = Fx.current
    // Amounts are entered in the currency of the account; pot corrections in the main currency.
    val currency = when {
        kind.potsOnly -> fx.base
        isAdjustment -> fx.currencyOf(existing?.accountId)
        else -> fx.currencyOf(form.cls.accountId)
    }
    val toCurrency = if (kind == TxKind.TRANSFER && form.cls.toAccountId != null) fx.currencyOf(form.cls.toAccountId) else currency

    val screenTitle = when {
        isAdjustment -> stringResource(R.string.kind_adjustment)
        existing != null -> stringResource(R.string.booking_edit_title)
        else -> stringResource(R.string.booking_new_title)
    }

    suspend fun book(tx: TransactionEntity) {
        repo.saveTransaction(tx)
        nav.popBackStack()
    }

    fun save() {
        val cents = Money.parse(form.amount, currency)
        val received = if (toCurrency != currency && form.received.isNotBlank()) Money.parse(form.received, toCurrency) else null
        val amountOk = cents != null && cents != 0L && (signedAllowed || cents > 0) &&
            (toCurrency == currency || form.received.isBlank() || (received != null && received > 0))
        val clsOk = isAdjustment || form.cls.isComplete(pots)
        if (!amountOk || !clsOk) {
            form.showErrors = true
            scope.launch { scroll.animateScrollTo(0) }
            return
        }
        val cls = form.cls
        val defaultTitle = when (kind) {
            TxKind.EXPENSE -> (categories.firstOrNull { it.id == cls.categoryId }?.name
                ?: types.firstOrNull { it.id == cls.expenseTypeId }?.name)?.let { Builtins.localize(context, it) }
                ?: context.getString(R.string.kind_expense)
            TxKind.INCOME -> context.getString(R.string.kind_income)
            TxKind.ADJUSTMENT -> context.getString(R.string.builtin_title_adjustment)
            TxKind.TRANSFER -> context.getString(R.string.booking_default_title_transfer, accountName(cls.accountId), accountName(cls.toAccountId))
            TxKind.POT_TRANSFER -> context.getString(R.string.booking_default_title_transfer, potName(cls.potId), potName(cls.toPotId))
            else -> context.getString(
                R.string.booking_default_title_pot,
                potName(cls.potId),
                context.getString(selectedPot.actionLabelRes(kind)),
            )
        }
        val base = existing ?: TransactionEntity(date = form.date, amountCents = 0, kind = kind, title = "")
        val tx = base.copy(
            date = form.date,
            amountCents = cents!!,
            kind = kind,
            title = form.title.trim().ifEmpty { defaultTitle },
            note = form.note.trim(),
            expenseTypeId = if (kind == TxKind.EXPENSE) cls.expenseTypeId else null,
            categoryId = if (kind == TxKind.EXPENSE) cls.categoryId else null,
            incomeType = if (kind == TxKind.INCOME) cls.incomeType else null,
            potId = if (cls.group == KindGroup.POT && !isAdjustment) cls.potId else null,
            accountId = if (isAdjustment) base.accountId else cls.accountId,
            toAccountId = if (kind == TxKind.TRANSFER) cls.toAccountId else null,
            toAmountCents = if (kind == TxKind.TRANSFER) received else null,
            toPotId = if (kind == TxKind.POT_TRANSFER) cls.toPotId else null,
            carryOver = form.carryOver && kind in listOf(TxKind.EXPENSE, TxKind.TO_POT, TxKind.FROM_POT),
        )
        scope.launch {
            val short = repo.shortfalls(tx)
            if (short.isEmpty()) book(tx) else overdraw = tx to short
        }
    }

    Scaffold(
        topBar = {
            BackTopBar(screenTitle, onBack = { nav.popBackStack() }) {
                if (existing != null) {
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, stringResource(R.string.common_delete)) }
                }
            }
        },
        bottomBar = { BottomActionButton(stringResource(if (existing != null) R.string.common_save else R.string.booking_submit), onClick = ::save) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (orderTitle != null) {
                Text(
                    stringResource(R.string.booking_from_order, localized(orderTitle.orEmpty()), existing?.dueDate?.formatDate().orEmpty()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val amountFields = @Composable {
                MoneyField(
                    value = form.amount,
                    onValueChange = { form.amount = it },
                    label = stringResource(R.string.common_amount),
                    modifier = Modifier.focusRequester(amountFocus),
                    allowNegative = signedAllowed,
                    currency = currency,
                    showError = form.showErrors,
                    supportingText = if (signedAllowed) stringResource(R.string.booking_negative_hint) else null,
                )
                if (toCurrency != currency) {
                    val estimate = Money.parse(form.amount, currency)?.let { fx.convert(it, currency, toCurrency, form.date) }
                    MoneyField(
                        value = form.received,
                        onValueChange = { form.received = it },
                        label = stringResource(R.string.booking_received, accountName(form.cls.toAccountId)),
                        currency = toCurrency,
                        supportingText = estimate?.let { stringResource(R.string.booking_received_hint, Money.format(it, toCurrency)) },
                    )
                }
            }
            if (isAdjustment) {
                amountFields()
            } else {
                ClassificationFields(
                    value = form.cls,
                    onChange = {
                        // The switch means something else for another kind.
                        if (it.kind != form.cls.kind) form.carryOver = false
                        form.cls = it
                    },
                    types = types,
                    categories = categories,
                    pots = pots,
                    accounts = accounts,
                    allowPotsOnly = true,
                    showError = form.showErrors,
                    onCreatePot = { nav.navigate(Routes.newPot(PotKind.SAVINGS)) },
                    belowKind = amountFields,
                )
            }
            DateField(form.date, { form.date = it }, stringResource(R.string.common_date))
            if (form.date.isAfter(LocalDate.now())) {
                Text(
                    stringResource(R.string.booking_planned_hint, form.date.formatDate()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { form.showMore = !form.showMore }) {
                Icon(if (form.showMore) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                Text(stringResource(R.string.common_more))
            }
            if (!form.showMore) return@Column
            OutlinedTextField(
                value = form.title,
                onValueChange = { form.title = it },
                label = { Text(stringResource(R.string.common_title_optional)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            if (kind == TxKind.FROM_POT) {
                val next = YearMonth.from(form.date).plusMonths(1).monthName()
                CarryOverSwitch(
                    stringResource(R.string.booking_carry_for_month, next),
                    stringResource(R.string.booking_carry_for_month_hint, next),
                    form.carryOver,
                ) { form.carryOver = it }
            } else if (kind == TxKind.EXPENSE || kind == TxKind.TO_POT) {
                CarryOverSwitch(
                    stringResource(R.string.booking_carry_pay),
                    stringResource(R.string.booking_carry_pay_hint),
                    form.carryOver,
                ) { form.carryOver = it }
            }
            OutlinedTextField(
                value = form.note,
                onValueChange = { form.note = it },
                label = { Text(stringResource(R.string.common_note_optional)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

        }
    }

    overdraw?.let { (tx, short) ->
        OverdraftDialog(short, onConfirm = { scope.launch { book(tx) } }, onDismiss = { overdraw = null })
    }

    if (confirmDelete && existing != null) {
        ConfirmDialog(
            title = stringResource(R.string.booking_delete_title),
            text = stringResource(R.string.booking_delete_text, existing.displayTitle(), Money.format(existing.amountCents, currency)),
            confirmLabel = stringResource(R.string.common_delete),
            onConfirm = {
                scope.launch {
                    repo.deleteTransaction(existing)
                    nav.popBackStack()
                }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}
