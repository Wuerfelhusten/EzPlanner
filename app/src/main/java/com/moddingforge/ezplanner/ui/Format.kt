package com.moddingforge.ezplanner.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.db.DebtDirection
import com.moddingforge.ezplanner.data.db.Interval
import com.moddingforge.ezplanner.data.db.PotEntity
import com.moddingforge.ezplanner.data.db.PotKind
import com.moddingforge.ezplanner.data.db.TxKind
import com.moddingforge.ezplanner.domain.Formats
import com.moddingforge.ezplanner.ui.i18n.localized
import com.moddingforge.ezplanner.ui.i18n.monthLabel
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle

/** "31.12.2026" / "31/12/2026" / "12/31/2026" / "2026-12-31", see Settings → Language & region. */
fun LocalDate.formatDate(): String = format(DateTimeFormatter.ofPattern(Formats.datePattern, Formats.dateLocale))

/** "Dienstag, 1. Dezember 2026" / "Tuesday, December 1, 2026" / "mardi 1 décembre 2026". */
fun LocalDate.formatDayHeader(): String =
    format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Formats.dateLocale))
        .replaceFirstChar { it.titlecase(Formats.dateLocale) }

// Used inside sentences: as the language writes it ("Dezember", "December", "décembre").
fun YearMonth.monthName(): String =
    month.getDisplayName(TextStyle.FULL_STANDALONE, Formats.dateLocale)

/** Short month name for chart axes: "Dez", "Dec", "déc.". */
fun YearMonth.shortMonthName(): String =
    month.getDisplayName(TextStyle.SHORT_STANDALONE, Formats.dateLocale).replaceFirstChar { it.titlecase(Formats.dateLocale) }

fun YearMonth.label(): String = monthLabel(this, Formats.dateLocale)

@get:StringRes
val Interval.labelRes: Int
    get() = when (this) {
        Interval.MONTHLY -> R.string.interval_monthly
        Interval.QUARTERLY -> R.string.interval_quarterly
        Interval.HALF_YEARLY -> R.string.interval_half_yearly
        Interval.YEARLY -> R.string.interval_yearly
    }

@Composable
fun Interval.label(): String = stringResource(labelRes)

@get:StringRes
val TxKind.labelRes: Int
    get() = when (this) {
        TxKind.INCOME -> R.string.kind_income
        TxKind.EXPENSE -> R.string.kind_expense
        TxKind.TO_POT -> R.string.kind_to_pot
        TxKind.FROM_POT -> R.string.kind_from_pot
        TxKind.ADJUSTMENT -> R.string.kind_adjustment
        TxKind.POT_ADJUSTMENT -> R.string.kind_pot_adjustment
        TxKind.TRANSFER -> R.string.kind_transfer
        TxKind.POT_TRANSFER -> R.string.kind_pot_transfer
        TxKind.FROM_DEPOT -> R.string.kind_from_depot
    }

@Composable
fun TxKind.label(): String = stringResource(labelRes)

/** Wording of a pot transfer, depending on the pot (savings, lent, borrowed). */
@StringRes
fun PotEntity?.actionLabelRes(kind: TxKind): Int {
    val pot = this
    return when {
        pot == null || pot.kind == PotKind.SAVINGS -> when (kind) {
            TxKind.TO_POT -> R.string.pot_action_deposit
            TxKind.FROM_POT -> R.string.pot_action_withdraw
            TxKind.POT_TRANSFER -> R.string.pot_action_move
            else -> R.string.pot_action_correct_savings
        }
        pot.direction == DebtDirection.I_OWE -> when (kind) {
            TxKind.FROM_POT -> R.string.pot_action_borrowed
            TxKind.TO_POT -> R.string.pot_action_repaid
            else -> R.string.pot_action_correct_debt
        }
        else -> when (kind) {
            TxKind.TO_POT -> R.string.pot_action_lent
            TxKind.FROM_POT -> R.string.pot_action_received
            else -> R.string.pot_action_correct_claim
        }
    }
}

@Composable
fun PotEntity?.actionLabel(kind: TxKind): String = stringResource(actionLabelRes(kind))

/** "Max schuldet mir" / "Ich schulde Max" / "Spartopf". */
@Composable
fun PotEntity.subtitle(): String = when {
    system != null -> stringResource(R.string.pot_subtitle_budget_debt)
    kind == PotKind.SAVINGS -> stringResource(R.string.pot_subtitle_savings)
    direction == DebtDirection.I_OWE -> person.orEmpty().let {
        if (it.isBlank()) stringResource(R.string.pot_subtitle_i_owe_someone) else stringResource(R.string.pot_subtitle_i_owe, localized(it))
    }
    else -> person.orEmpty().let {
        if (it.isBlank()) stringResource(R.string.pot_subtitle_someone_owes_me) else stringResource(R.string.pot_subtitle_owes_me, it)
    }
}
