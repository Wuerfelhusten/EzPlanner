package com.moddingforge.ezplanner.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Blocks of the overview, in their default order. */
enum class OverviewBlock(val label: String) {
    ACCOUNTS("Kontostand / Konten"),
    BUDGET("Monatsbudget"),
    SAVINGS("Spartöpfe"),
    DEBTS("Schuldentöpfe"),
}

data class Settings(
    val monthlyBudgetCents: Long = 0,
    /** Warn when this share of the budget is used up. */
    val warnPercent: Int = 80,
    /** Keep an overdrawn budget as a debt pot. */
    val budgetDebt: Boolean = true,
    /** First month the budget debt is tracked ("2026-12"); set on first use. */
    val budgetDebtSince: String? = null,
    /** 0 = like the system, 1 = light, 2 = dark. */
    val themeMode: Int = 2,
    /** Material You: colors from the wallpaper (Android 12+). */
    val dynamicColor: Boolean = false,
    /** Index into the dark / light background presets (see ui/theme). */
    val darkBackground: Int = 0,
    val lightBackground: Int = 0,
    val themeAccent: Long = 0xFF7FA7FF,
    /** 0 = automatic text color. */
    val themeText: Long = 0,
    val overviewOrder: List<OverviewBlock> = OverviewBlock.entries,
    val overviewHidden: Set<OverviewBlock> = emptySet(),
)

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsStore(private val context: Context) {
    private val budgetKey = longPreferencesKey("monthly_budget_cents")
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

    val settings: Flow<Settings> = context.dataStore.data.map { p ->
        val order = p[orderKey]?.split(',')?.mapNotNull { n -> OverviewBlock.entries.firstOrNull { it.name == n } }.orEmpty()
        Settings(
            monthlyBudgetCents = p[budgetKey] ?: 0,
            warnPercent = p[warnKey] ?: 80,
            budgetDebt = p[debtKey] ?: true,
            budgetDebtSince = p[debtSinceKey],
            themeMode = p[modeKey] ?: 2,
            dynamicColor = p[dynamicKey] ?: false,
            darkBackground = p[darkBgKey] ?: 0,
            lightBackground = p[lightBgKey] ?: 0,
            themeAccent = p[accentKey] ?: 0xFF7FA7FF,
            themeText = p[textKey] ?: 0,
            // Blocks added in a later version are appended.
            overviewOrder = order + OverviewBlock.entries.filter { it !in order },
            overviewHidden = p[hiddenKey]?.split(',')?.mapNotNull { n -> OverviewBlock.entries.firstOrNull { it.name == n } }?.toSet().orEmpty(),
        )
    }

    suspend fun current(): Settings = settings.first()

    suspend fun setBudget(cents: Long) {
        context.dataStore.edit { it[budgetKey] = cents }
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

    suspend fun setOverview(order: List<OverviewBlock>, hidden: Set<OverviewBlock>) {
        context.dataStore.edit {
            it[orderKey] = order.joinToString(",") { b -> b.name }
            it[hiddenKey] = hidden.joinToString(",") { b -> b.name }
        }
    }

    /** Restore from a backup: budget values only, the look of the app stays as it is. */
    suspend fun replace(settings: Settings) {
        context.dataStore.edit {
            it[budgetKey] = settings.monthlyBudgetCents
            it[warnKey] = settings.warnPercent
        }
    }
}
