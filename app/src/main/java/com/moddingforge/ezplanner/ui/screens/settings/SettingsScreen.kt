package com.moddingforge.ezplanner.ui.screens.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.moddingforge.ezplanner.BuildConfig
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.Settings
import com.moddingforge.ezplanner.data.Snapshot
import com.moddingforge.ezplanner.data.backup.BackupException
import com.moddingforge.ezplanner.data.backup.BackupManager
import com.moddingforge.ezplanner.data.db.AccountEntity
import com.moddingforge.ezplanner.data.db.CategoryEntity
import com.moddingforge.ezplanner.data.db.DefaultData
import com.moddingforge.ezplanner.data.db.Overdraft
import com.moddingforge.ezplanner.ui.components.OverdraftChoice
import com.moddingforge.ezplanner.data.db.ExpenseTypeEntity
import com.moddingforge.ezplanner.domain.Formats
import com.moddingforge.ezplanner.domain.Money
import com.moddingforge.ezplanner.ui.LocalRepository
import com.moddingforge.ezplanner.ui.LocalUpdater
import com.moddingforge.ezplanner.ui.Routes
import com.moddingforge.ezplanner.ui.components.BackTopBar
import com.moddingforge.ezplanner.ui.components.ChangelogDialog
import com.moddingforge.ezplanner.ui.components.ColorDot
import com.moddingforge.ezplanner.ui.components.ConfirmDialog
import com.moddingforge.ezplanner.ui.Highlights
import com.moddingforge.ezplanner.ui.components.HighlightsSheet
import com.moddingforge.ezplanner.ui.components.HSpace
import com.moddingforge.ezplanner.ui.open
import com.moddingforge.ezplanner.ui.components.MoneyField
import com.moddingforge.ezplanner.ui.components.MonthSwitcher
import com.moddingforge.ezplanner.ui.components.SectionCard
import com.moddingforge.ezplanner.ui.components.updateStatusText
import com.moddingforge.ezplanner.ui.i18n.localized
import com.moddingforge.ezplanner.ui.i18n.monthLabel
import com.moddingforge.ezplanner.ui.theme.AccentColors
import com.moddingforge.ezplanner.ui.theme.BackgroundPreset
import com.moddingforge.ezplanner.ui.theme.DarkBackgrounds
import com.moddingforge.ezplanner.ui.theme.LightBackgrounds
import com.moddingforge.ezplanner.ui.theme.TextColors
import com.moddingforge.ezplanner.ui.theme.contrast
import com.moddingforge.ezplanner.ui.theme.dynamicColorAvailable
import com.moddingforge.ezplanner.update.Changelog
import com.moddingforge.ezplanner.update.UpdateState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

private val Palette = listOf(
    0xFF7FA7FF, 0xFF4CD08A, 0xFFFFB454, 0xFFB18CFF, 0xFF4DD0E1, 0xFFFF7A9A,
    0xFFA5D66F, 0xFFFFD54F, 0xFFFF8A65, 0xFF90A4AE, 0xFFF06292, 0xFF81C784,
)

/** The pages of the settings, reached from the start page. */
enum class SettingsSection(val key: String, @StringRes val titleRes: Int, @StringRes val subtitleRes: Int, val icon: ImageVector) {
    BUDGET("budget", R.string.settings_section_budget, R.string.settings_section_budget_subtitle, Icons.Default.Savings),
    ACCOUNTS("accounts", R.string.settings_accounts, R.string.settings_section_accounts_subtitle, Icons.Default.AccountBalance),
    DEPOT("depot", R.string.depot_settings_title, R.string.depot_settings_subtitle, Icons.AutoMirrored.Filled.TrendingUp),
    TYPES("types", R.string.settings_section_types, R.string.settings_section_types_subtitle, Icons.Default.Category),
    APPEARANCE("appearance", R.string.settings_section_appearance, R.string.settings_section_appearance_subtitle, Icons.Default.Palette),
    REGION("region", R.string.region_title, R.string.region_subtitle, Icons.Default.Language),
    BACKUP("backup", R.string.settings_section_backup, R.string.settings_section_backup_subtitle, Icons.Default.Backup),
    ABOUT("about", R.string.settings_section_about, R.string.settings_section_about_subtitle, Icons.Default.Info),
}

@Composable
fun SettingsScreen(nav: NavController, sectionKey: String? = null) {
    val section = SettingsSection.entries.firstOrNull { it.key == sectionKey }
    val repo = LocalRepository.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val settings by repo.settings.collectAsStateWithLifecycle(null)
    val types by repo.expenseTypes.collectAsStateWithLifecycle(emptyList())
    val categories by repo.categories.collectAsStateWithLifecycle(emptyList())
    val accounts by repo.accounts.collectAsStateWithLifecycle(emptyList())
    val accountBalances by repo.accountBalances.collectAsStateWithLifecycle(emptyMap())

    var budgetMonth by rememberSaveable { mutableStateOf(YearMonth.now()) }
    var budgetInput by remember { mutableStateOf<String?>(null) }
    var warn by remember { mutableFloatStateOf(80f) }
    LaunchedEffect(settings) {
        val s = settings ?: return@LaunchedEffect
        if (budgetInput == null) budgetInput = Money.toInput(s.budget.forMonth(budgetMonth))
        warn = s.warnPercent.toFloat()
    }

    var editType by remember { mutableStateOf<ExpenseTypeEntity?>(null) }
    var deleteType by remember { mutableStateOf<ExpenseTypeEntity?>(null) }
    var editCategory by remember { mutableStateOf<CategoryEntity?>(null) }
    var deleteCategory by remember { mutableStateOf<CategoryEntity?>(null) }
    var editAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var deleteAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var pendingImport by remember { mutableStateOf<Snapshot?>(null) }

    fun message(text: String) = scope.launch { snackbar.showSnackbar(text) }

    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            runCatching { writeText(context, uri, BackupManager.toJson(repo.snapshot())) }
                .onSuccess { message(context.getString(R.string.settings_backup_saved)) }
                .onFailure { message(context.getString(R.string.settings_backup_failed, "${it.message}")) }
        }
    }
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            runCatching { writeText(context, uri, BackupManager.toCsv(context, repo.snapshot())) }
                .onSuccess { message(context.getString(R.string.settings_csv_exported)) }
                .onFailure { message(context.getString(R.string.settings_export_failed, "${it.message}")) }
        }
    }
    val importJson = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            runCatching { BackupManager.fromJson(readText(context, uri)) }
                .onSuccess { pendingImport = it }
                .onFailure { message(importError(context, it)) }
        }
    }

    Scaffold(
        topBar = { BackTopBar(stringResource(section?.titleRes ?: R.string.settings_title), { nav.popBackStack() }) },
        snackbarHost = { SnackbarHost(snackbar) },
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
            when (section) {
                null -> {
                    SettingsSection.entries.forEach { s ->
                        if (s == SettingsSection.BACKUP) {
                            HubRow(Icons.Default.ViewAgenda, stringResource(R.string.settings_arrange_title), stringResource(R.string.settings_arrange_subtitle)) {
                                nav.navigate(Routes.ARRANGE)
                            }
                        }
                        HubRow(s.icon, stringResource(s.titleRes), stringResource(s.subtitleRes)) { nav.navigate(Routes.settings(s.key)) }
                    }
                }

                SettingsSection.BUDGET -> {
                    SectionCard(title = stringResource(R.string.settings_section_budget)) {
                        Hint(stringResource(R.string.settings_budget_hint))
                        MonthSwitcher(
                            budgetMonth,
                            {
                                budgetMonth = it
                                budgetInput = Money.toInput(settings?.budget?.forMonth(it) ?: 0)
                            },
                            Modifier.padding(top = 8.dp),
                        )
                        val input = budgetInput.orEmpty()
                        MoneyField(input, { budgetInput = it }, stringResource(R.string.settings_budget_per_month), modifier = Modifier.padding(top = 8.dp))
                        Hint(
                            stringResource(
                                if (budgetMonth.isBefore(YearMonth.now())) R.string.settings_budget_only_month else R.string.settings_budget_from_month,
                                monthLabel(budgetMonth, Formats.dateLocale, capitalize = false),
                            ),
                        )
                        val parsed = if (input.isBlank()) 0L else Money.parse(input)
                        Button(
                            enabled = parsed != null && parsed >= 0 && parsed != settings?.budget?.forMonth(budgetMonth),
                            onClick = {
                                scope.launch {
                                    repo.setBudget(budgetMonth, parsed ?: 0)
                                    message(context.getString(R.string.settings_budget_saved))
                                }
                            },
                        ) { Text(stringResource(R.string.settings_budget_save)) }
                        Text(stringResource(R.string.settings_budget_warn, warn.toInt()), modifier = Modifier.padding(top = 8.dp))
                        Slider(
                            value = warn,
                            onValueChange = { warn = it },
                            valueRange = 50f..100f,
                            steps = 9,
                            onValueChangeFinished = { scope.launch { repo.setWarnPercent(warn.toInt()) } },
                        )
                    }
                    SectionCard(title = stringResource(R.string.settings_budget_over)) {
                        SwitchRow(
                            stringResource(R.string.settings_budget_debt_switch),
                            settings?.budgetDebt ?: true,
                        ) { on -> scope.launch { repo.setBudgetDebt(on) } }
                        Hint(stringResource(R.string.settings_budget_debt_hint))
                    }
                }

                SettingsSection.ACCOUNTS -> {
                    SectionCard(
                        title = stringResource(R.string.settings_accounts),
                        trailing = {
                            IconButton(onClick = { editAccount = AccountEntity(name = "", sortOrder = accounts.size) }) {
                                Icon(Icons.Default.Add, stringResource(R.string.settings_account_add))
                            }
                        },
                    ) {
                        accounts.forEachIndexed { i, a ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(localized(a.name), style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        Money.format(accountBalances[a.id] ?: 0, a.currency).let { if (a.archived) stringResource(R.string.settings_account_balance_archived, it) else it },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { editAccount = a }) { Icon(Icons.Default.Edit, stringResource(R.string.settings_rename)) }
                                if (a.id != DefaultData.MAIN_ACCOUNT) {
                                    IconButton(onClick = { deleteAccount = a }) { Icon(Icons.Default.Delete, stringResource(R.string.settings_remove)) }
                                }
                            }
                        }
                        Hint(stringResource(R.string.settings_accounts_hint))
                    }
                    SectionCard(title = stringResource(R.string.overdraft_title)) {
                        val overdraft = settings?.overdraft ?: Overdraft.ASK
                        OverdraftChoice(stringResource(R.string.overdraft_default), overdraft) { scope.launch { repo.setOverdraft(it) } }
                        Hint(stringResource(R.string.overdraft_default_hint))
                        TextButton(
                            onClick = {
                                scope.launch {
                                    repo.setOverdraftForAll(overdraft)
                                    message(context.getString(R.string.overdraft_applied))
                                }
                            },
                        ) { Text(stringResource(R.string.overdraft_apply_all)) }
                    }
                }

                SettingsSection.DEPOT -> settings?.let { s -> DepotSettings(s.depot, { nav.navigate(Routes.DEPOT) }) { message(it) } }

                SettingsSection.TYPES -> {
                    SectionCard(
                        title = stringResource(R.string.settings_expense_types),
                        trailing = {
                            IconButton(onClick = { editType = ExpenseTypeEntity(name = "", countsTowardBudget = false, sortOrder = types.size) }) {
                                Icon(Icons.Default.Add, stringResource(R.string.settings_type_add))
                            }
                        },
                    ) {
                        types.forEachIndexed { i, t ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(localized(t.name), style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        when {
                                            t.countsAsSaving -> stringResource(R.string.settings_type_counts_saving)
                                            t.countsTowardBudget -> stringResource(R.string.settings_type_counts_budget)
                                            else -> stringResource(R.string.settings_type_counts_not)
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { editType = t }) { Icon(Icons.Default.Edit, stringResource(R.string.settings_rename)) }
                                if (!t.builtin) {
                                    IconButton(onClick = { deleteType = t }) { Icon(Icons.Default.Delete, stringResource(R.string.common_delete)) }
                                }
                            }
                            // A type is either budget, saving, or a plain expense.
                            Row(Modifier.padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = t.countsTowardBudget,
                                    onClick = { scope.launch { repo.saveExpenseType(t.copy(countsTowardBudget = !t.countsTowardBudget, countsAsSaving = false)) } },
                                    label = { Text(stringResource(R.string.settings_chip_budget)) },
                                )
                                FilterChip(
                                    selected = t.countsAsSaving,
                                    onClick = { scope.launch { repo.saveExpenseType(t.copy(countsAsSaving = !t.countsAsSaving, countsTowardBudget = false)) } },
                                    label = { Text(stringResource(R.string.settings_chip_saving)) },
                                )
                            }
                        }
                    }
                    SectionCard(
                        title = stringResource(R.string.settings_categories),
                        trailing = {
                            IconButton(onClick = {
                                editCategory = CategoryEntity(name = "", color = Palette[categories.size % Palette.size], sortOrder = categories.size)
                            }) { Icon(Icons.Default.Add, stringResource(R.string.settings_category_add)) }
                        },
                    ) {
                        categories.forEachIndexed { i, c ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { editCategory = c }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ColorDot(Color(c.color.toInt()), size = 14)
                                HSpace(12)
                                Text(localized(c.name), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                IconButton(onClick = { deleteCategory = c }) { Icon(Icons.Default.Delete, stringResource(R.string.common_delete)) }
                            }
                        }
                    }
                    Hint(stringResource(R.string.settings_order_hint))
                }

                SettingsSection.APPEARANCE -> settings?.let { s ->
                    AppearanceSettings(s) { new -> scope.launch { repo.settingsStore.setAppearance(new) } }
                }

                SettingsSection.REGION -> settings?.let { s -> RegionSettings(s) { message(it) } }

                SettingsSection.BACKUP -> SectionCard(title = stringResource(R.string.settings_section_backup)) {
                    Hint(stringResource(R.string.settings_backup_hint))
                    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { exportJson.launch("EzPlanner-Backup-${LocalDate.now()}.json") }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.settings_backup_export))
                        }
                        OutlinedButton(onClick = { importJson.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.settings_backup_import))
                        }
                        OutlinedButton(onClick = { exportCsv.launch("EzPlanner-Buchungen-${LocalDate.now()}.csv") }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.settings_csv_export))
                        }
                    }
                }

                SettingsSection.ABOUT -> {
                    val updater = LocalUpdater.current
                    val updateState by updater.state.collectAsStateWithLifecycle()
                    var showChangelog by remember { mutableStateOf(false) }
                    var showHighlights by remember { mutableStateOf(false) }
                    SectionCard(title = stringResource(R.string.settings_app_version)) {
                        Text("EzPlanner ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyLarge)
                        if (updater.enabled) Hint(updateStatusText(updateState))
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (updater.enabled) {
                                Button(onClick = {
                                    when (val u = updateState) {
                                        is UpdateState.Available -> updater.download(u.release)
                                        is UpdateState.Failed -> u.release?.let(updater::download) ?: updater.check()
                                        is UpdateState.Downloading, is UpdateState.Installing, UpdateState.Checking -> Unit
                                        else -> updater.check()
                                    }
                                }) { Text(stringResource(if (updateState is UpdateState.Available) R.string.settings_update_now else R.string.settings_update_check)) }
                            }
                            OutlinedButton(onClick = { showHighlights = true }) { Text(stringResource(R.string.settings_whats_new)) }
                        }
                    }
                    if (showHighlights) {
                        HighlightsSheet(
                            stringResource(R.string.settings_whats_new),
                            Highlights.of(Highlights.all.map { it.version }),
                            onShow = {
                                showHighlights = false
                                nav.open(it)
                            },
                            onChangelog = {
                                showHighlights = false
                                showChangelog = true
                            },
                            onDismiss = { showHighlights = false },
                        )
                    }
                    if (showChangelog) {
                        val entries = remember { Changelog.load(context) }
                        ChangelogDialog(stringResource(R.string.settings_changes), entries, onDismiss = { showChangelog = false })
                    }
                }
            }
            Spacer(Modifier.padding(bottom = 8.dp))
        }
    }

    editType?.let { t ->
        NameDialog(
            title = stringResource(if (t.id == 0L) R.string.settings_type_new else R.string.settings_type_edit),
            initial = localized(t.name),
            onDismiss = { editType = null },
            extra = null,
        ) { name -> scope.launch { repo.saveExpenseType(t.copy(name = name)) } }
    }
    editCategory?.let { c ->
        var color by remember(c) { mutableStateOf(c.color) }
        NameDialog(
            title = stringResource(if (c.id == 0L) R.string.settings_category_new else R.string.settings_category_edit),
            initial = localized(c.name),
            onDismiss = { editCategory = null },
            extra = { ColorPicker(color) { color = it } },
        ) { name -> scope.launch { repo.saveCategory(c.copy(name = name, color = color)) } }
    }
    editAccount?.let { a ->
        val base = settings?.baseCurrency ?: "EUR"
        var currency by remember(a) { mutableStateOf(if (a.id == 0L) base else a.currency) }
        var overdraft by remember(a) { mutableStateOf(if (a.id == 0L) settings?.overdraft ?: Overdraft.ASK else a.overdraft) }
        var used by remember(a) { mutableStateOf(a.id != 0L) }
        LaunchedEffect(a) { if (a.id != 0L) used = repo.isAccountUsed(a.id) }
        NameDialog(
            title = stringResource(if (a.id == 0L) R.string.settings_account_new else R.string.settings_account_rename),
            initial = localized(a.name),
            onDismiss = { editAccount = null },
            extra = {
                CurrencyField(
                    currency,
                    enabled = !used,
                    label = stringResource(R.string.region_account_currency),
                    supportingText = if (used) stringResource(R.string.region_account_currency_locked) else null,
                ) { currency = it }
                OverdraftChoice(stringResource(R.string.overdraft_title), overdraft) { overdraft = it }
            },
        ) { name -> scope.launch { repo.saveAccount(a.copy(name = name, currency = currency, overdraft = overdraft)) } }
    }
    deleteType?.let { t ->
        ConfirmDialog(
            title = stringResource(R.string.settings_type_delete_title),
            text = stringResource(
                R.string.settings_type_delete_text,
                localized(t.name),
                localized(types.firstOrNull { it.id == DefaultData.TYPE_SPECIAL }?.name ?: stringResource(R.string.builtin_type_special)),
            ),
            confirmLabel = stringResource(R.string.common_delete),
            onConfirm = { scope.launch { repo.deleteExpenseType(t) } },
            onDismiss = { deleteType = null },
        )
    }
    deleteCategory?.let { c ->
        ConfirmDialog(
            title = stringResource(R.string.settings_category_delete_title),
            text = stringResource(R.string.settings_category_delete_text, localized(c.name)),
            confirmLabel = stringResource(R.string.common_delete),
            onConfirm = { scope.launch { repo.deleteCategory(c) } },
            onDismiss = { deleteCategory = null },
        )
    }
    deleteAccount?.let { a ->
        ConfirmDialog(
            title = stringResource(R.string.settings_account_remove_title, localized(a.name)),
            text = stringResource(R.string.settings_account_remove_text),
            confirmLabel = stringResource(R.string.settings_remove),
            onConfirm = {
                scope.launch {
                    if (repo.deleteAccount(a)) {
                        message(context.getString(R.string.settings_account_deleted))
                    } else {
                        repo.saveAccount(a.copy(archived = true))
                        message(context.getString(R.string.settings_account_archived))
                    }
                }
            },
            onDismiss = { deleteAccount = null },
        )
    }
    pendingImport?.let { snap ->
        ConfirmDialog(
            title = stringResource(R.string.settings_import_title),
            text = stringResource(
                R.string.settings_import_text,
                pluralStringResource(R.plurals.settings_import_bookings, snap.transactions.size, snap.transactions.size),
                pluralStringResource(R.plurals.settings_import_pots, snap.pots.size, snap.pots.size),
                pluralStringResource(R.plurals.settings_import_standing_orders, snap.standingOrders.size, snap.standingOrders.size),
            ),
            confirmLabel = stringResource(R.string.settings_import_replace),
            onConfirm = {
                scope.launch {
                    runCatching { repo.restore(snap) }
                        .onSuccess {
                            budgetInput = Money.toInput(snap.settings.budget.forMonth(budgetMonth))
                            repo.runDueStandingOrders()
                            message(context.getString(R.string.settings_backup_imported))
                        }
                        .onFailure { message(context.getString(R.string.settings_import_failed, "${it.message}")) }
                }
            },
            onDismiss = { pendingImport = null },
        )
    }
}

@Composable
private fun HubRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    SectionCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
            HSpace(14)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, enabled = enabled, onCheckedChange = onChange)
    }
}

/** Light/dark, Material You or own colors. Every change applies immediately. */
@Composable
private fun AppearanceSettings(s: Settings, onChange: (Settings) -> Unit) {
    SectionCard(title = stringResource(R.string.settings_mode)) {
        val modes = listOf(R.string.settings_mode_system, R.string.settings_mode_light, R.string.settings_mode_dark).map { stringResource(it) }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            modes.forEachIndexed { i, label ->
                SegmentedButton(
                    selected = s.themeMode == i,
                    onClick = { onChange(s.copy(themeMode = i)) },
                    shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                ) { Text(label) }
            }
        }
    }
    SectionCard(title = stringResource(R.string.settings_colors)) {
        SwitchRow("Material You", s.dynamicColor && dynamicColorAvailable, enabled = dynamicColorAvailable) {
            onChange(s.copy(dynamicColor = it))
        }
        Hint(
            if (dynamicColorAvailable) {
                stringResource(R.string.settings_material_you_hint)
            } else {
                stringResource(R.string.settings_material_you_unavailable)
            },
        )
    }
    if (s.dynamicColor && dynamicColorAvailable) return

    SectionCard(title = stringResource(R.string.settings_background_dark)) {
        PresetRow(DarkBackgrounds, s.darkBackground) { onChange(s.copy(darkBackground = it)) }
    }
    SectionCard(title = stringResource(R.string.settings_background_light)) {
        PresetRow(LightBackgrounds, s.lightBackground) { onChange(s.copy(lightBackground = it)) }
    }
    SectionCard(title = stringResource(R.string.settings_accent)) {
        Hint(stringResource(R.string.settings_accent_hint))
        Swatches(AccentColors, s.themeAccent, Modifier.padding(top = 8.dp)) { onChange(s.copy(themeAccent = it)) }
    }
    SectionCard(title = stringResource(R.string.settings_text_color)) {
        val bg = MaterialTheme.colorScheme.background
        Swatches(TextColors, s.themeText, Modifier.padding(bottom = 8.dp)) { onChange(s.copy(themeText = it)) }
        val chosen = s.themeText.takeIf { it != 0L }?.let { Color(it.toInt()) }
        Hint(
            when {
                chosen == null -> stringResource(R.string.settings_text_color_auto)
                contrast(chosen, bg) < 4.5f -> stringResource(R.string.settings_text_color_unreadable)
                else -> stringResource(R.string.settings_text_color_custom)
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetRow(presets: List<BackgroundPreset>, selected: Int, onSelect: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        presets.forEachIndexed { i, p ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(64.dp).clickable { onSelect(i) }) {
                Box(
                    Modifier
                        .size(52.dp)
                        .background(p.background, RoundedCornerShape(14.dp))
                        .border(
                            if (i == selected) 3.dp else 1.dp,
                            if (i == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            RoundedCornerShape(14.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(width = 30.dp, height = 18.dp).background(p.surfaceHigh, RoundedCornerShape(5.dp)))
                }
                Text(stringResource(p.nameRes), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/** Round color swatches; 0 = "automatic". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Swatches(colors: List<Long>, selected: Long, modifier: Modifier = Modifier, onSelect: (Long) -> Unit) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        colors.forEach { c ->
            val color = if (c == 0L) MaterialTheme.colorScheme.surfaceContainerHighest else Color(c.toInt())
            Box(
                Modifier
                    .size(38.dp)
                    .background(color, CircleShape)
                    .border(
                        if (c == selected) 3.dp else 1.dp,
                        if (c == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        CircleShape,
                    )
                    .clickable { onSelect(c) },
                contentAlignment = Alignment.Center,
            ) {
                when {
                    c == 0L -> Text(stringResource(R.string.settings_swatch_auto), style = MaterialTheme.typography.labelLarge)
                    c == selected -> Icon(Icons.Default.Check, null, tint = if (color.luminance() > 0.5f) Color.Black else Color.White)
                }
            }
        }
    }
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    extra: (@Composable () -> Unit)?,
    onSave: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.settings_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                extra?.invoke()
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onSave(name.trim()); onDismiss() }) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorPicker(selected: Long, onSelect: (Long) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Palette.forEach { c ->
            Box(
                Modifier
                    .size(32.dp)
                    .background(Color(c.toInt()), CircleShape)
                    .then(
                        if (c == selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier,
                    )
                    .clickable { onSelect(c) },
            )
        }
    }
}

private suspend fun writeText(context: android.content.Context, uri: Uri, text: String) = withContext(Dispatchers.IO) {
    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        ?: error(context.getString(R.string.settings_file_open_failed))
}

private suspend fun readText(context: android.content.Context, uri: Uri): String = withContext(Dispatchers.IO) {
    context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
        ?: error(context.getString(R.string.settings_file_open_failed))
}

/** Why an import failed, in the app language. */
private fun importError(context: android.content.Context, e: Throwable): String = when (e) {
    is BackupException -> context.getString(e.reason, e.detail.orEmpty())
    else -> e.message ?: context.getString(R.string.settings_import_failed_plain)
}
