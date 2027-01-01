package com.moddingforge.ezplanner.ui

import androidx.annotation.StringRes
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.update.Changelog

enum class HighlightKind(@StringRes val title: Int) {
    NEW(R.string.highlight_new),
    /** Something that is now found in another place. */
    MOVED(R.string.highlight_moved),
}

/**
 * A change worth pointing out after an update, in the app's language (the changelog itself is German).
 * [route] is where "Zeigen" leads; null if there is no single place.
 */
data class Highlight(
    val version: String,
    val kind: HighlightKind,
    @StringRes val title: Int,
    @StringRes val text: Int,
    val route: String? = null,
)

/**
 * Add an entry here when a release brings a feature that is easy to miss, or moves something.
 * Small fixes only belong in CHANGELOG.md. Without entries the update shows the plain changelog.
 */
object Highlights {
    val all = listOf(
        Highlight("2.12.2", HighlightKind.MOVED, R.string.highlight_debts_title, R.string.highlight_debts_text),
        Highlight("2.12.2", HighlightKind.NEW, R.string.highlight_settle_title, R.string.highlight_settle_text),
        Highlight("2.12.0", HighlightKind.NEW, R.string.highlight_depot_title, R.string.highlight_depot_text, Routes.settings("depot")),
        Highlight("2.11.0", HighlightKind.NEW, R.string.highlight_year_title, R.string.highlight_year_text, Routes.ANALYTICS),
        Highlight("2.11.0", HighlightKind.NEW, R.string.highlight_move_title, R.string.highlight_move_text),
        Highlight("2.11.0", HighlightKind.NEW, R.string.overdraft_title, R.string.highlight_overdraft_text, Routes.settings("accounts")),
        Highlight("2.10.0", HighlightKind.MOVED, R.string.highlight_book_title, R.string.highlight_book_text),
        Highlight("2.10.0", HighlightKind.MOVED, R.string.highlight_settings_title, R.string.highlight_settings_text, Routes.SETTINGS),
        Highlight("2.10.0", HighlightKind.MOVED, R.string.highlight_form_title, R.string.highlight_form_text),
        Highlight("2.10.0", HighlightKind.MOVED, R.string.highlight_charts_title, R.string.highlight_charts_text, Routes.ANALYTICS),
        Highlight("2.10.0", HighlightKind.MOVED, R.string.highlight_pot_title, R.string.highlight_pot_text),
        Highlight("2.10.0", HighlightKind.NEW, R.string.highlight_search_title, R.string.highlight_search_text, Routes.HISTORY),
        Highlight("2.10.0", HighlightKind.NEW, R.string.highlight_orders_title, R.string.highlight_orders_text, Routes.ORDERS),
        Highlight("2.9.1", HighlightKind.NEW, R.string.highlight_carry_title, R.string.highlight_carry_text),
        Highlight("2.9.1", HighlightKind.NEW, R.string.highlight_budget_title, R.string.highlight_budget_text, Routes.settings("budget")),
    )

    /** Newest version first, for the given [versions] only. */
    fun of(versions: Collection<String>): List<Highlight> =
        all.filter { it.version in versions }.sortedByDescending { Changelog.versionCode(it.version) }
}
