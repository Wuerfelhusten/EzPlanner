package com.moddingforge.ezplanner.ui.screens.pots

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Switch
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.db.DebtDirection
import com.moddingforge.ezplanner.data.db.Overdraft
import com.moddingforge.ezplanner.data.db.PotEntity
import com.moddingforge.ezplanner.data.db.PotKind
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import com.moddingforge.ezplanner.domain.Money
import com.moddingforge.ezplanner.ui.LocalRepository
import com.moddingforge.ezplanner.ui.components.BackTopBar
import com.moddingforge.ezplanner.ui.components.ChoiceChips
import com.moddingforge.ezplanner.ui.components.MoneyField
import com.moddingforge.ezplanner.ui.components.OverdraftChoice
import com.moddingforge.ezplanner.ui.i18n.Builtins
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

class PotForm : ViewModel() {
    var loaded = false
    var existing by mutableStateOf<PotEntity?>(null)
    var name by mutableStateOf("")
    var kind by mutableStateOf(PotKind.SAVINGS)
    var person by mutableStateOf("")
    var direction by mutableStateOf(DebtDirection.OWES_ME)
    var target by mutableStateOf("")
    var initial by mutableStateOf("")
    /** Balance when the pot was opened for editing. */
    var loadedBalance by mutableStateOf<Long?>(null)
    var note by mutableStateOf("")
    var archiveOnGoal by mutableStateOf(false)
    var overdraft by mutableStateOf(Overdraft.ASK)
    var showErrors by mutableStateOf(false)
}

@Composable
fun PotEditScreen(nav: NavController, id: Long, initialKind: PotKind) {
    val repo = LocalRepository.current
    val form: PotForm = viewModel(key = "pot-$id-$initialKind")
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(id) {
        if (form.loaded) return@LaunchedEffect
        form.loaded = true
        form.kind = initialKind
        if (id != 0L) {
            val p = repo.getPot(id) ?: return@LaunchedEffect
            val balance = repo.getPotBalance(p)
            form.loadedBalance = balance
            form.initial = Money.toInput(balance).ifEmpty { "0,00" }
            form.existing = p
            form.name = Builtins.localize(context, p.name)
            form.kind = p.kind
            form.person = p.person.orEmpty()
            form.direction = p.direction ?: DebtDirection.OWES_ME
            form.target = p.targetCents?.let(Money::toInput).orEmpty()
            form.note = p.note
            form.archiveOnGoal = p.archiveOnGoal
            form.overdraft = p.overdraft
        } else {
            form.overdraft = repo.settings.first().overdraft
        }
    }

    val existing = form.existing
    val isDebt = form.kind == PotKind.DEBT

    fun save() {
        val initial = if (form.initial.isBlank()) 0L else Money.parse(form.initial)
        val target = if (form.target.isBlank()) null else Money.parse(form.target)
        val nameOk = form.name.isNotBlank() || (isDebt && form.person.isNotBlank())
        if (!nameOk || initial == null || (form.target.isNotBlank() && target == null)) {
            form.showErrors = true
            return
        }
        val pot = (existing ?: PotEntity(name = "", kind = form.kind)).copy(
            name = form.name.trim().ifEmpty { form.person.trim() },
            kind = form.kind,
            person = if (isDebt) form.person.trim() else null,
            direction = if (isDebt) form.direction else null,
            targetCents = if (isDebt) null else target,
            note = form.note.trim(),
            archiveOnGoal = !isDebt && target != null && form.archiveOnGoal,
            overdraft = if (isDebt) Overdraft.ALLOW else form.overdraft,
        )
        scope.launch {
            if (existing != null) {
                // Only correct the balance when the user changed it.
                repo.savePotWithBalance(pot, initial.takeIf { form.initial.isNotBlank() && it != form.loadedBalance })
                nav.popBackStack()
                return@launch
            }
            val potId = repo.savePot(pot)
            if (initial != 0L) {
                // Starting amount: pot only, the account is not touched.
                repo.saveTransaction(
                    TransactionEntity(
                        date = LocalDate.now(),
                        amountCents = initial,
                        kind = TxKind.POT_ADJUSTMENT,
                        title = context.getString(R.string.builtin_title_initial),
                        potId = potId,
                    ),
                )
            }
            nav.popBackStack()
        }
    }

    Scaffold(
        topBar = {
            BackTopBar(
                when {
                    existing != null -> stringResource(R.string.pots_edit_title)
                    isDebt -> stringResource(R.string.pots_new_debt)
                    else -> stringResource(R.string.pots_new_savings)
                },
                onBack = { nav.popBackStack() },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (existing == null) {
                ChoiceChips(
                    title = stringResource(R.string.pots_kind),
                    options = PotKind.entries,
                    selected = form.kind,
                    onSelect = { form.kind = it },
                    label = { if (it == PotKind.SAVINGS) stringResource(R.string.pot_subtitle_savings) else stringResource(R.string.pots_kind_debt) },
                )
            }
            if (isDebt) {
                ChoiceChips(
                    title = stringResource(R.string.pots_direction),
                    options = DebtDirection.entries,
                    selected = form.direction,
                    onSelect = { form.direction = it },
                    label = { if (it == DebtDirection.OWES_ME) stringResource(R.string.pot_subtitle_someone_owes_me) else stringResource(R.string.pot_subtitle_i_owe_someone) },
                )
                OutlinedTextField(
                    value = form.person,
                    onValueChange = { form.person = it },
                    label = { Text(stringResource(R.string.pots_person)) },
                    singleLine = true,
                    isError = form.showErrors && form.person.isBlank() && form.name.isBlank(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            OutlinedTextField(
                value = form.name,
                onValueChange = { form.name = it },
                label = { Text(if (isDebt) stringResource(R.string.pots_name_debt) else stringResource(R.string.pots_name_savings)) },
                singleLine = true,
                isError = form.showErrors && form.name.isBlank() && !(isDebt && form.person.isNotBlank()),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            if (!isDebt) {
                MoneyField(form.target, { form.target = it }, stringResource(R.string.pots_goal_optional))
                if (form.target.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.pots_archive_on_goal), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (form.archiveOnGoal) {
                                    stringResource(R.string.pots_archive_on_goal_on)
                                } else {
                                    stringResource(R.string.pots_archive_on_goal_off)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = form.archiveOnGoal, onCheckedChange = { form.archiveOnGoal = it })
                    }
                }
            }
            if (existing != null) {
                val diff = (Money.parse(form.initial) ?: form.loadedBalance ?: 0L) - (form.loadedBalance ?: 0L)
                MoneyField(
                    form.initial,
                    { form.initial = it },
                    if (isDebt) stringResource(R.string.pots_current_debt) else stringResource(R.string.pots_current_balance),
                    allowNegative = true,
                    supportingText = if (diff == 0L) {
                        stringResource(R.string.pots_balance_hint_unchanged)
                    } else {
                        stringResource(R.string.pots_balance_hint_correction, Money.formatSigned(diff))
                    },
                )
            } else {
                MoneyField(
                    form.initial,
                    { form.initial = it },
                    if (isDebt) stringResource(R.string.pots_current_debt_optional) else stringResource(R.string.pots_current_balance_optional),
                    supportingText = stringResource(R.string.pots_initial_hint),
                )
            }
            if (!isDebt) OverdraftChoice(stringResource(R.string.overdraft_title), form.overdraft) { form.overdraft = it }
            OutlinedTextField(
                value = form.note,
                onValueChange = { form.note = it },
                label = { Text(stringResource(R.string.common_note_optional)) },
                modifier = Modifier.fillMaxWidth(),
            )
            if (isDebt) {
                Text(
                    stringResource(R.string.pots_debt_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                onClick = ::save,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) { Text(stringResource(R.string.common_save)) }
        }
    }
}
