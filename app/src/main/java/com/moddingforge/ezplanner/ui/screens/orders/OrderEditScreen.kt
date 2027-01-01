package com.moddingforge.ezplanner.ui.screens.orders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.db.DefaultData
import com.moddingforge.ezplanner.data.db.Interval
import com.moddingforge.ezplanner.data.db.PotKind
import com.moddingforge.ezplanner.domain.Ledger
import com.moddingforge.ezplanner.data.db.StandingOrderEntity
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import com.moddingforge.ezplanner.domain.Fx
import com.moddingforge.ezplanner.domain.Money
import com.moddingforge.ezplanner.domain.Schedule
import com.moddingforge.ezplanner.ui.LocalRepository
import com.moddingforge.ezplanner.ui.Routes
import com.moddingforge.ezplanner.ui.actionLabel
import com.moddingforge.ezplanner.ui.components.BackTopBar
import com.moddingforge.ezplanner.ui.components.BottomActionButton
import com.moddingforge.ezplanner.ui.components.ChoiceChips
import com.moddingforge.ezplanner.ui.components.ConfirmDialog
import com.moddingforge.ezplanner.ui.components.DateField
import com.moddingforge.ezplanner.ui.components.MoneyField
import com.moddingforge.ezplanner.ui.components.SectionCard
import com.moddingforge.ezplanner.ui.formatDate
import com.moddingforge.ezplanner.ui.label
import com.moddingforge.ezplanner.ui.screens.booking.Classification
import com.moddingforge.ezplanner.ui.screens.booking.ClassificationFields
import com.moddingforge.ezplanner.ui.screens.booking.KindGroup
import kotlinx.coroutines.launch
import java.time.LocalDate

class OrderForm : ViewModel() {
    var loaded = false
    var existing by mutableStateOf<StandingOrderEntity?>(null)
    var title by mutableStateOf("")
    var amount by mutableStateOf("")
    // Standing orders are mostly fixed costs, so "Ausgabe / Fixkosten" is preselected.
    var cls by mutableStateOf(Classification(group = KindGroup.EXPENSE, expenseTypeId = DefaultData.TYPE_FIXED))
    var interval by mutableStateOf(Interval.MONTHLY)
    var startDate by mutableStateOf(LocalDate.now())
    var hasEnd by mutableStateOf(false)
    var endDate by mutableStateOf(LocalDate.now().plusYears(1))
    var note by mutableStateOf("")
    var showErrors by mutableStateOf(false)
    /** Most recent booking of this order (editing only). */
    var lastBooking by mutableStateOf<TransactionEntity?>(null)
    /** Apply the changes to [lastBooking] as well. */
    var adjustLast by mutableStateOf(false)
}

@Composable
fun OrderEditScreen(nav: NavController, id: Long, initialPotId: Long? = null) {
    val repo = LocalRepository.current
    val form: OrderForm = viewModel(key = "order-$id-$initialPotId")
    val scope = rememberCoroutineScope()
    val types by repo.expenseTypes.collectAsStateWithLifecycle(emptyList())
    val categories by repo.categories.collectAsStateWithLifecycle(emptyList())
    val allPots by repo.pots.collectAsStateWithLifecycle(emptyList())
    val allAccounts by repo.accounts.collectAsStateWithLifecycle(emptyList())
    var confirmDelete by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val context = LocalContext.current

    LaunchedEffect(id) {
        if (form.loaded) return@LaunchedEffect
        form.loaded = true
        if (id == 0L) {
            // Opened from a pot: pay into a savings pot, or pay off / get back a debt.
            if (initialPotId != null) {
                val pot = repo.getPot(initialPotId)
                val action = pot?.let(Ledger::repaymentKind) ?: TxKind.TO_POT
                form.cls = Classification(group = if (pot?.kind == PotKind.DEBT) KindGroup.DEBT else KindGroup.POT, potId = initialPotId, potAction = action)
                if (pot?.kind == PotKind.DEBT && form.title.isBlank()) form.title = context.getString(R.string.orders_installment_title, pot.person ?: pot.name)
            }
            return@LaunchedEffect
        }
        val o = repo.getStandingOrder(id)
        if (o == null) {
            nav.popBackStack()
            return@LaunchedEffect
        }
        form.existing = o
        form.title = o.title
        form.amount = Money.toInput(o.amountCents, Fx.current.currencyOf(o.accountId))
        form.cls = Classification.of(
            o.kind, o.expenseTypeId, o.categoryId, o.incomeType, o.potId, DefaultData.TYPE_FIXED,
            accountId = o.accountId, toAccountId = o.toAccountId, debt = o.potId?.let { repo.getPot(it) }?.kind == PotKind.DEBT,
        )
        form.interval = o.interval
        form.startDate = o.startDate
        form.hasEnd = o.endDate != null
        o.endDate?.let { form.endDate = it }
        form.note = o.note
        val last = repo.lastBookingOfOrder(o.id)
        form.lastBooking = last
        // Off by default: editing an order only changes future bookings. Correcting the last booking is opt-in.
        form.adjustLast = false
    }

    val existing = form.existing
    val pots = allPots.filter { it.system == null && (!it.archived || it.id == form.cls.potId) }
    val selectedPot = pots.firstOrNull { it.id == form.cls.potId }
    val accounts = allAccounts.filter { !it.archived || it.id == form.cls.accountId || it.id == form.cls.toAccountId }
    val today = LocalDate.now()
    // Entered in the currency of the account it is booked on.
    val currency = Fx.current.currencyOf(form.cls.accountId)

    val draft = StandingOrderEntity(
        id = existing?.id ?: 0,
        title = form.title.trim(),
        amountCents = Money.parse(form.amount, currency) ?: 0,
        kind = form.cls.kind,
        interval = form.interval,
        startDate = form.startDate,
        endDate = if (form.hasEnd) form.endDate else null,
        nextIndex = 0,
        expenseTypeId = if (form.cls.kind == TxKind.EXPENSE) form.cls.expenseTypeId else null,
        categoryId = if (form.cls.kind == TxKind.EXPENSE) form.cls.categoryId else null,
        incomeType = if (form.cls.kind == TxKind.INCOME) form.cls.incomeType else null,
        potId = if (form.cls.group.usesPot) form.cls.potId else null,
        active = existing?.active ?: true,
        note = form.note.trim(),
        accountId = form.cls.accountId,
        toAccountId = if (form.cls.kind == TxKind.TRANSFER) form.cls.toAccountId else null,
    )

    fun save() {
        val cents = Money.parse(form.amount, currency)
        val titleOk = form.title.isNotBlank()
        val amountOk = cents != null && cents > 0
        val clsOk = form.cls.isComplete(pots)
        val endOk = !form.hasEnd || !form.endDate.isBefore(form.startDate)
        if (!titleOk || !amountOk || !clsOk || !endOk) {
            form.showErrors = true
            // The end date is the only field with an error further down.
            scope.launch { scroll.animateScrollTo(if (titleOk && amountOk && clsOk) scroll.maxValue else 0) }
            return
        }
        scope.launch {
            repo.saveStandingOrder(draft, adjustLastBooking = form.adjustLast && form.lastBooking != null)
            nav.popBackStack()
        }
    }

    Scaffold(
        topBar = {
            BackTopBar(stringResource(if (existing != null) R.string.orders_edit_title else R.string.orders_create_title), { nav.popBackStack() }) {
                if (existing != null) {
                    IconButton(onClick = {
                        scope.launch {
                            repo.setStandingOrderActive(existing, !existing.active)
                            form.existing = repo.getStandingOrder(existing.id)
                        }
                    }) {
                        if (existing.active) Icon(Icons.Default.Pause, stringResource(R.string.orders_pause)) else Icon(Icons.Default.PlayArrow, stringResource(R.string.orders_resume))
                    }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, stringResource(R.string.common_delete)) }
                }
            }
        },
        bottomBar = { BottomActionButton(stringResource(if (existing != null) R.string.common_save else R.string.orders_create_title), onClick = ::save) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()

                .verticalScroll(scroll)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (existing != null && !existing.active) {
                Text(stringResource(R.string.orders_paused_hint), color = MaterialTheme.colorScheme.error)
            }
            OutlinedTextField(
                value = form.title,
                onValueChange = { form.title = it },
                label = { Text(stringResource(R.string.common_title)) },
                singleLine = true,
                isError = form.showErrors && form.title.isBlank(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            MoneyField(form.amount, { form.amount = it }, stringResource(R.string.common_amount), currency = currency, showError = form.showErrors)
            ClassificationFields(
                value = form.cls,
                onChange = { form.cls = it },
                types = types,
                categories = categories,
                pots = pots,
                accounts = accounts,
                allowPotsOnly = false,
                showError = form.showErrors,
                onCreatePot = { nav.navigate(Routes.newPot(it)) },
            )
            ChoiceChips(
                title = stringResource(R.string.orders_due),
                options = Interval.entries,
                selected = form.interval,
                onSelect = { form.interval = it },
                label = { it.label() },
            )
            DateField(form.startDate, { form.startDate = it }, stringResource(R.string.orders_first_run))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.orders_end_date), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = form.hasEnd, onCheckedChange = { form.hasEnd = it })
            }
            if (form.hasEnd) {
                DateField(form.endDate, { form.endDate = it }, stringResource(R.string.orders_last_run_latest))
                if (form.showErrors && form.endDate.isBefore(form.startDate)) {
                    Text(stringResource(R.string.orders_end_before_start), color = MaterialTheme.colorScheme.error)
                }
            }
            OutlinedTextField(
                value = form.note,
                onValueChange = { form.note = it },
                label = { Text(stringResource(R.string.common_note_optional)) },
                modifier = Modifier.fillMaxWidth(),
            )

            SchedulePreview(
                draft, isNew = existing == null, today = today, potLabel = selectedPot.actionLabel(draft.kind),
                endsWhenSettled = selectedPot != null && Ledger.repaymentKind(selectedPot) == draft.kind,
            )

            val last = form.lastBooking
            if (existing != null && last != null) {
                val scheduleChanged = existing.startDate != form.startDate || existing.interval != form.interval
                SectionCard(title = stringResource(R.string.orders_already_booked)) {
                    Text(
                        stringResource(R.string.orders_last_booking, last.date.formatDate(), Money.format(last.amountCents, currency)),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.orders_adjust_last), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Switch(checked = form.adjustLast, onCheckedChange = { form.adjustLast = it })
                    }
                    Text(
                        when {
                            !form.adjustLast -> stringResource(R.string.orders_changes_future_only)
                            scheduleChanged -> stringResource(R.string.orders_changes_rebook, last.date.formatDate())
                            else -> stringResource(R.string.orders_changes_apply_last)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

        }
    }

    if (confirmDelete && existing != null) {
        ConfirmDialog(
            title = stringResource(R.string.orders_delete_title),
            text = stringResource(R.string.orders_delete_text, existing.title),
            confirmLabel = stringResource(R.string.common_delete),
            onConfirm = {
                scope.launch {
                    repo.deleteStandingOrder(existing)
                    nav.popBackStack()
                }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun SchedulePreview(draft: StandingOrderEntity, isNew: Boolean, today: LocalDate, potLabel: String, endsWhenSettled: Boolean) {
    val catchUp = if (isNew) Schedule.dueOccurrences(draft, today) else emptyList()
    val upcoming = generateSequence(0) { it + 1 }
        .map { Schedule.dueDate(draft, it) }
        .filter { it.isAfter(today) }
        .takeWhile { draft.endDate == null || !it.isAfter(draft.endDate) }
        .take(3)
        .toList()

    SectionCard(title = stringResource(R.string.orders_execution)) {
        Text(
            stringResource(R.string.orders_execution_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (draft.kind == TxKind.TO_POT || draft.kind == TxKind.FROM_POT) {
            Text(stringResource(R.string.orders_operation, potLabel), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
        }
        if (endsWhenSettled) {
            Text(
                stringResource(R.string.orders_ends_when_settled),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        when {
            catchUp.size == 1 && catchUp[0].second == today ->
                Text(stringResource(R.string.orders_booked_today), modifier = Modifier.padding(top = 6.dp))
            catchUp.isNotEmpty() -> Text(
                pluralStringResource(R.plurals.orders_catch_up, catchUp.size, catchUp.size, catchUp.first().second.formatDate()),
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (upcoming.isNotEmpty()) {
            Text(
                stringResource(R.string.orders_next_dates, upcoming.joinToString(", ") { it.formatDate() }),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 6.dp),
            )
        } else if (catchUp.isEmpty()) {
            Text(stringResource(R.string.orders_no_more_dates), modifier = Modifier.padding(top = 6.dp))
        }
    }
}
