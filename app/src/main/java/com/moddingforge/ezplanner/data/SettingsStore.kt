package com.moddingforge.ezplanner.data

import android.content.Context
import androidx.annotation.StringRes
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.db.Overdraft
import com.moddingforge.ezplanner.domain.BudgetPlan
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Blocks of the overview, in their default order. */
/** [DEPOT] only shows up while the depot is switched on. */
enum class OverviewBlock(@StringRes val labelRes: Int) {
    ACCOUNTS(R.string.settings_block_accounts),
    BUDGET(R.string.settings_block_budget),
    SAVINGS(R.string.settings_block_savings),
    DEBTS(R.string.settings_block_debts),
    DEPOT(R.string.depot_title),
}

data class Settings(
    /** The monthly budget, with its changes over time. */
    val budget: BudgetPlan = BudgetPlan(),
    /** Warn when this share of the budget is used up. */
    val warnPercent: Int = 80,
    /** Keep an overdrawn budget as a debt pot. */
    val budgetDebt: Boolean = true,
    /** First month the budget debt is tracked ("2026-12"); set on first use. */
    val budgetDebtSince: String? = null,
    /** 0 = like the system, 1 = light, 2 = dark. */
    val themeMode: Int = 0,
    /** Material You: colors from the wallpaper (Android 12+). */
    val dynamicColor: Boolean = true,
    /** Index into the dark / light background presets (see ui/theme). */
    val darkBackground: Int = 0,
    val lightBackground: Int = 0,
    val themeAccent: Long = 0xFF7FA7FF,
    /** 0 = automatic text color. */
    val themeText: Long = 0,
    val overviewOrder: List<OverviewBlock> = OverviewBlock.entries,
    val overviewHidden: Set<OverviewBlock> = emptySet(),
    /** Date pattern, "" = by app language (see ui/i18n/RegionFormats). */
    val datePattern: String = "",
    /** Language tag that stands for the number style, "" = by app language. */
    val numberLocale: String = "",
    /** Currency of budget, pots, analytics and totals (ISO 4217). */
    val baseCurrency: String = "EUR",
    /** Orders screen: spread yearly etc. orders over the months instead of showing the real month. */
    val ordersAveraged: Boolean = false,
    /** Year whose review was closed on the overview. */
    val reviewDismissed: Int = 0,
    /** Preselected for new savings pots and accounts. */
    val overdraft: Overdraft = Overdraft.ASK,
    /** The setup on the first start was finished or skipped. */
    val setupDone: Boolean = false,
    /** Shares, ETFs and crypto (beta). */
    val depot: Boolean = false,
)

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsStore(private val context: Context) {
    private val budgetKey = longPreferencesKey("monthly_budget_cents")
    private val budgetChangesKey = stringPreferencesKey("monthly_budget_changes")
    private val warnKey = intPreferencesKey("warn_percent")
    private val debtKey = booleanPreferencesKey("budget_debt")
    private val debtSinceKey = stringPreferencesKey("budget_debt_since")
    private val modeKey = intPreferencesKey("theme_mode")
    private val dynamicKey = booleanPreferencesKey("theme_dynamic")
    private val darkBgKey = intPreferencesKey("theme_dark_background")
    private val lightBgKey = intPreferencesKey("theme_light_background")
    private val accentKey = longPreferencesKey("theme_accent")
    private val textKey = longPreferencesKey("theme_text")
    private val orderKey = stringPreferencesKey("overview_order")
    private val hiddenKey = stringPreferencesKey("overview_hidden")
    private val dateKey = stringPreferencesKey("date_pattern")
    private val numberKey = stringPreferencesKey("number_locale")
    private val baseCurrencyKey = stringPreferencesKey("base_currency")
    private val ordersAveragedKey = booleanPreferencesKey("orders_averaged")
    private val reviewDismissedKey = intPreferencesKey("review_dismissed")
    private val overdraftKey = stringPreferencesKey("overdraft")
    private val setupDoneKey = booleanPreferencesKey("setup_done")
    private val depotKey = booleanPreferencesKey("depot")

    val settings: Flow<Settings> = context.dataStore.data.map { p ->
        val order = p[orderKey]?.split(',')?.mapNotNull { n -> OverviewBlock.entries.firstOrNull { it.name == n } }.orEmpty()
        Settings(
            budget = BudgetPlan(p[budgetKey] ?: 0, BudgetPlan.decodeChanges(p[budgetChangesKey])),
            warnPercent = p[warnKey] ?: 80,
            budgetDebt = p[debtKey] ?: true,
            budgetDebtSince = p[debtSinceKey],
            themeMode = p[modeKey] ?: 0,
            dynamicColor = p[dynamicKey] ?: true,
            darkBackground = p[darkBgKey] ?: 0,
            lightBackground = p[lightBgKey] ?: 0,
            themeAccent = p[accentKey] ?: 0xFF7FA7FF,
            themeText = p[textKey] ?: 0,
            // Blocks added in a later version are appended.
            overviewOrder = order + OverviewBlock.entries.filter { it !in order },
            overviewHidden = p[hiddenKey]?.split(',')?.mapNotNull { n -> OverviewBlock.entries.firstOrNull { it.name == n } }?.toSet().orEmpty(),
            datePattern = p[dateKey] ?: "",
            numberLocale = p[numberKey] ?: "",
            baseCurrency = p[baseCurrencyKey] ?: "EUR",
            ordersAveraged = p[ordersAveragedKey] ?: false,
            reviewDismissed = p[reviewDismissedKey] ?: 0,
            overdraft = Overdraft.entries.firstOrNull { it.name == p[overdraftKey] } ?: Overdraft.ASK,
            setupDone = p[setupDoneKey] ?: false,
            depot = p[depotKey] ?: false,
        )
    }

    suspend fun current(): Settings = settings.first()

    suspend fun setBudget(plan: BudgetPlan) {
        context.dataStore.edit {
            it[budgetKey] = plan.base
            it[budgetChangesKey] = plan.encodeChanges()
        }
    }

    suspend fun setWarnPercent(percent: Int) {
        context.dataStore.edit { it[warnKey] = percent.coerceIn(1, 100) }
    }

    suspend fun setBudgetDebt(enabled: Boolean, since: String?) {
        context.dataStore.edit {
            it[debtKey] = enabled
            if (since != null) it[debtSinceKey] = since else it.remove(debtSinceKey)
        }
    }

    suspend fun setAppearance(s: Settings) {
        context.dataStore.edit {
            it[modeKey] = s.themeMode
            it[dynamicKey] = s.dynamicColor
            it[darkBgKey] = s.darkBackground
            it[lightBgKey] = s.lightBackground
            it[accentKey] = s.themeAccent
            it[textKey] = s.themeText
        }
    }

    suspend fun setRegion(datePattern: String, numberLocale: String) {
        context.dataStore.edit {
            it[dateKey] = datePattern
            it[numberKey] = numberLocale
        }
    }

    suspend fun setOrdersAveraged(on: Boolean) {
        context.dataStore.edit { it[ordersAveragedKey] = on }
    }

    suspend fun setReviewDismissed(year: Int) {
        context.dataStore.edit { it[reviewDismissedKey] = year }
    }

    suspend fun setSetupDone() {
        context.dataStore.edit { it[setupDoneKey] = true }
    }

    suspend fun setDepot(on: Boolean) {
        context.dataStore.edit { it[depotKey] = on }
    }

    suspend fun setOverdraft(value: Overdraft) {
        context.dataStore.edit { it[overdraftKey] = value.name }
    }

    suspend fun setBaseCurrency(code: String) {
        context.dataStore.edit { it[baseCurrencyKey] = code }
    }

    suspend fun setOverview(order: List<OverviewBlock>, hidden: Set<OverviewBlock>) {
        context.dataStore.edit {
            it[orderKey] = order.joinToString(",") { b -> b.name }
            it[hiddenKey] = hidden.joinToString(",") { b -> b.name }
        }
    }

    /** Restore from a backup: budget values only, the look of the app stays as it is. */
    suspend fun replace(settings: Settings) {
        context.dataStore.edit {
            it[budgetKey] = settings.budget.base
            it[budgetChangesKey] = settings.budget.encodeChanges()
            it[warnKey] = settings.warnPercent
            // Amounts in the backup are in its base currency.
            it[baseCurrencyKey] = settings.baseCurrency
            it[overdraftKey] = settings.overdraft.name
            it[depotKey] = settings.depot
        }
    }
}
