package com.moddingforge.ezplanner.ui.i18n

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.os.LocaleListCompat
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.domain.BudgetDebt
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/**
 * Texts live in res/values/strings*.xml (source language English) and their translations in
 * res/values-de/, res/values-fr/ ..., the standard Android format that Weblate edits directly.
 * Adding a language = adding a values-xx folder plus an entry in [AppLanguage.supported].
 */
object AppLanguage {
    /** Languages with a translation; the order is the one shown in the settings. */
    val supported = listOf("de", "en", "fr")

    /** The chosen app language, or null when the app follows the system. */
    fun current(): String? = AppCompatDelegate.getApplicationLocales().get(0)?.language

    /** null = follow the system. Recreates the activity with the new language. */
    fun set(tag: String?) {
        AppCompatDelegate.setApplicationLocales(
            if (tag == null) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag),
        )
    }

    /** Name of a language in that language: "Deutsch", "English", "Français". */
    fun displayName(tag: String): String = Locale.forLanguageTag(tag).let { it.getDisplayLanguage(it) }.replaceFirstChar { it.titlecase() }
}

/**
 * Names and titles the app creates itself (built-in expense types and categories, the main
 * account, the budget-debt pot, "Kontostand-Anpassung" ...) are stored as text in the language
 * of the moment. They are shown in the current language as long as the user did not rename
 * them: a stored text that matches any translation of a built-in string is replaced by its
 * translation in the current language.
 */
object Builtins {
    private val ids = listOf(
        R.string.builtin_type_fixed,
        R.string.builtin_type_budget,
        R.string.builtin_type_special,
        R.string.builtin_type_invest,
        R.string.builtin_cat_housing,
        R.string.builtin_cat_groceries,
        R.string.builtin_cat_mobility,
        R.string.builtin_cat_insurance,
        R.string.builtin_cat_subscriptions,
        R.string.builtin_cat_leisure,
        R.string.builtin_cat_health,
        R.string.builtin_cat_holiday,
        R.string.builtin_cat_other,
        R.string.builtin_account_main,
        R.string.builtin_pot_budget_debt,
        R.string.builtin_pot_budget_debt_note,
        R.string.builtin_title_adjustment,
        R.string.builtin_title_initial,
        R.string.builtin_title_pot_corrected,
    )

    @Volatile private var variants: Map<String, Int>? = null

    /** Every translation of every built-in string -> its resource id. */
    private fun variants(context: Context): Map<String, Int> = variants ?: synchronized(this) {
        variants ?: buildMap {
            for (tag in AppLanguage.supported + "") {
                val config = Configuration(context.resources.configuration)
                config.setLocale(if (tag.isEmpty()) Locale.ROOT else Locale.forLanguageTag(tag))
                val res = context.createConfigurationContext(config).resources
                for (id in ids) put(res.getString(id), id)
            }
        }.also { variants = it }
    }

    /** [text] in the current language if it is a built-in string, otherwise unchanged. */
    fun localize(context: Context, text: String): String = variants(context)[text]?.let(context::getString) ?: text

    /** The stored text for a new built-in item, in the current language. */
    fun text(context: Context, @StringRes id: Int): String = context.getString(id)
}

/** A stored name (type, category, account, pot) as shown: built-in names follow the language. */
@Composable
fun localized(text: String): String {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(text, configuration) { Builtins.localize(context, text) }
}

/** Month name in the app language: "Dezember 2026", "December 2026", "décembre 2026". */
fun monthLabel(month: YearMonth, locale: Locale, capitalize: Boolean = true): String =
    month.month.getDisplayName(TextStyle.FULL_STANDALONE, locale)
        .let { if (capitalize) it.replaceFirstChar { c -> c.titlecase(locale) } else it } + " " + month.year

/** Title of a booking as shown; bookings the app keeps itself are named from their key. */
@Composable
fun TransactionEntity.displayTitle(): String {
    val key = autoKey
    val locale = LocalConfiguration.current.locales[0]
    return when {
        key != null && key.startsWith(BudgetDebt.DEBT_PREFIX) ->
            stringResource(R.string.auto_budget_over, monthLabel(YearMonth.parse(key.substringAfter(':')), locale, capitalize = false))
        key != null && key.startsWith(BudgetDebt.REPAY_PREFIX) ->
            stringResource(R.string.auto_budget_repaid, monthLabel(YearMonth.parse(key.substringAfter(':')), locale, capitalize = false))
        key != null && key.startsWith(BudgetDebt.SETTLE_PREFIX) ->
            stringResource(R.string.auto_budget_settled, monthLabel(YearMonth.parse(key.substringAfter(':')), locale, capitalize = false))
        else -> localized(title)
    }
}

/** Plain-context variant of [displayTitle] (CSV export, share texts). */
fun TransactionEntity.displayTitle(context: Context): String {
    val key = autoKey
    val locale = context.resources.configuration.locales[0]
    return when {
        key != null && key.startsWith(BudgetDebt.DEBT_PREFIX) ->
            context.getString(R.string.auto_budget_over, monthLabel(YearMonth.parse(key.substringAfter(':')), locale, capitalize = false))
        key != null && key.startsWith(BudgetDebt.REPAY_PREFIX) ->
            context.getString(R.string.auto_budget_repaid, monthLabel(YearMonth.parse(key.substringAfter(':')), locale, capitalize = false))
        key != null && key.startsWith(BudgetDebt.SETTLE_PREFIX) ->
            context.getString(R.string.auto_budget_settled, monthLabel(YearMonth.parse(key.substringAfter(':')), locale, capitalize = false))
        else -> Builtins.localize(context, title)
    }
}

/**
 * Date and number format. "" = automatic: follows the app language (and the system region for
 * English, so the US get 12/31/2026 and the UK 31/12/2026).
 */
object RegionFormats {
    val datePatterns = listOf("", "dd.MM.yyyy", "dd/MM/yyyy", "MM/dd/yyyy", "yyyy-MM-dd")

    /** Locales that stand for a number style: 1.234,56 · 1,234.56 · 1 234,56 · 1'234.56. */
    val numberLocales = listOf("", "de-DE", "en-US", "fr-FR", "de-CH")

    fun autoDatePattern(locale: Locale): String = when (locale.language) {
        "de" -> "dd.MM.yyyy"
        "fr" -> "dd/MM/yyyy"
        "en" -> if (locale.country == "US" || locale.country.isEmpty()) "MM/dd/yyyy" else "dd/MM/yyyy"
        else -> "yyyy-MM-dd"
    }

    /** Sets [com.moddingforge.ezplanner.domain.Formats] for the app language [locale]. */
    fun apply(locale: Locale, datePattern: String, numberLocale: String, baseCurrency: String) {
        val f = com.moddingforge.ezplanner.domain.Formats
        f.dateLocale = locale
        f.datePattern = datePattern.ifEmpty { autoDatePattern(locale) }
        f.numberLocale = if (numberLocale.isEmpty()) locale else Locale.forLanguageTag(numberLocale)
        f.baseCurrency = baseCurrency
    }

    /** Sample for the settings: "31.12.2026". */
    fun sampleDate(pattern: String, locale: Locale): String =
        java.time.LocalDate.of(2026, 12, 31).format(java.time.format.DateTimeFormatter.ofPattern(pattern.ifEmpty { autoDatePattern(locale) }, locale))

    /** Sample for the settings: "1.234,56". */
    fun sampleNumber(numberLocale: String, locale: Locale): String =
        java.text.NumberFormat.getNumberInstance(if (numberLocale.isEmpty()) locale else Locale.forLanguageTag(numberLocale))
            .apply { minimumFractionDigits = 2; maximumFractionDigits = 2 }.format(1234.56)
}
