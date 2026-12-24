package com.moddingforge.ezplanner.data.backup

import android.content.Context
import androidx.annotation.StringRes
import com.moddingforge.ezplanner.R
import com.moddingforge.ezplanner.data.Settings
import com.moddingforge.ezplanner.data.Snapshot
import com.moddingforge.ezplanner.data.db.AccountEntity
import com.moddingforge.ezplanner.data.db.CategoryEntity
import com.moddingforge.ezplanner.data.db.DebtDirection
import com.moddingforge.ezplanner.data.db.DefaultData
import com.moddingforge.ezplanner.data.db.ExpenseTypeEntity
import com.moddingforge.ezplanner.data.db.HoldingEntity
import com.moddingforge.ezplanner.data.db.HoldingKind
import com.moddingforge.ezplanner.data.db.IncomeType
import com.moddingforge.ezplanner.data.db.Interval
import com.moddingforge.ezplanner.data.db.Overdraft
import com.moddingforge.ezplanner.data.db.PotEntity
import com.moddingforge.ezplanner.data.db.PotKind
import com.moddingforge.ezplanner.data.db.PriceSource
import com.moddingforge.ezplanner.data.db.StandingOrderEntity
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import com.moddingforge.ezplanner.domain.BudgetPlan
import com.moddingforge.ezplanner.domain.Ledger
import com.moddingforge.ezplanner.domain.Money
import com.moddingforge.ezplanner.ui.i18n.Builtins
import com.moddingforge.ezplanner.ui.i18n.displayTitle
import com.moddingforge.ezplanner.ui.labelRes
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.YearMonth

/**
 * Backup format (JSON, versioned). Dates are ISO strings ("2026-11-22"), amounts are cents.
 * Kept separate from the Room entities so the database can change without breaking old backups.
 */
@Serializable
data class BackupFile(
    val format: String = FORMAT,
    val version: Int = 1,
    val createdAt: String,
    val settings: BSettings,
    val expenseTypes: List<BExpenseType>,
    val categories: List<BCategory>,
    val pots: List<BPot>,
    val standingOrders: List<BStandingOrder>,
    val transactions: List<BTransaction>,
    /** Missing in backups before 2.6.0 (only the main account existed). */
    val accounts: List<BAccount> = emptyList(),
    /** Missing in backups before 2.12.0. */
    val holdings: List<BHolding> = emptyList(),
) {
    companion object {
        const val FORMAT = "ezplanner-backup"
    }
}

@Serializable data class BSettings(
    val monthlyBudgetCents: Long, val warnPercent: Int, val baseCurrency: String = "EUR",
    /** Month ("2026-12") -> budget from then on. Missing in backups before 2.9.1. */
    val budgetChanges: Map<String, Long> = emptyMap(),
    /** Missing in backups before 2.11.0. */
    val overdraft: String = Overdraft.ASK.name,
    val depot: Boolean = false,
)

@Serializable data class BHolding(
    val id: Long, val name: String, val kind: String, val source: String, val symbol: String? = null, val ticker: String = "",
    val currency: String, val price: Double? = null, val priceFactor: Double = 1.0, val priceDate: String? = null,
    val initialQuantity: Double = 0.0, val initialCostCents: Long? = null,
)

@Serializable data class BExpenseType(
    val id: Long, val name: String, val countsTowardBudget: Boolean, val sortOrder: Int, val builtin: Boolean,
    /** Missing in backups before 2.5.0. */
    val countsAsSaving: Boolean? = null,
)

@Serializable data class BAccount(
    val id: Long, val name: String, val sortOrder: Int = 0, val archived: Boolean = false, val currency: String = "EUR",
    val overdraft: String = Overdraft.ALLOW.name,
)

@Serializable data class BCategory(val id: Long, val name: String, val color: Long, val sortOrder: Int)

@Serializable data class BPot(
    val id: Long, val name: String, val kind: String, val person: String? = null, val direction: String? = null,
    val targetCents: Long? = null, val note: String = "", val archived: Boolean = false,
    val sortOrder: Int = 0, val archiveOnGoal: Boolean = false, val system: String? = null,
    val overdraft: String = Overdraft.ALLOW.name,
)

@Serializable data class BStandingOrder(
    val id: Long, val title: String, val amountCents: Long, val kind: String, val interval: String,
    val startDate: String, val endDate: String? = null, val nextIndex: Int, val expenseTypeId: Long? = null,
    val categoryId: Long? = null, val incomeType: String? = null, val potId: Long? = null,
    val active: Boolean = true, val note: String = "",
    val accountId: Long = DefaultData.MAIN_ACCOUNT, val toAccountId: Long? = null,
)

@Serializable data class BTransaction(
    val id: Long, val date: String, val amountCents: Long, val kind: String, val title: String, val note: String = "",
    val expenseTypeId: Long? = null, val categoryId: Long? = null, val incomeType: String? = null,
    val potId: Long? = null, val standingOrderId: Long? = null, val dueDate: String? = null,
    val accountId: Long = DefaultData.MAIN_ACCOUNT, val toAccountId: Long? = null, val autoKey: String? = null,
    val toAmountCents: Long? = null, val carryOver: Boolean = false, val toPotId: Long? = null,
    val holdingId: Long? = null, val quantity: Double? = null,
)

/**
 * A file that cannot be restored. [reason] is the message shown to the user; [detail] is filled
 * into its placeholder where it has one (what exactly is damaged).
 */
class BackupException(
    @StringRes val reason: Int,
    val detail: String? = null,
    cause: Throwable? = null,
) : IllegalArgumentException(detail, cause)

object BackupManager {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun toJson(s: Snapshot, now: LocalDate = LocalDate.now()): String = json.encodeToString(
        BackupFile.serializer(),
        BackupFile(
            // Unknown to older apps, which should ask for an update: the depot (before 2.12.0) and
            // transfers between pots (before 2.11.0).
            version = when {
                s.holdings.isNotEmpty() || s.transactions.any { it.kind == TxKind.FROM_DEPOT } -> 3
                s.transactions.any { it.kind == TxKind.POT_TRANSFER } -> 2
                else -> 1
            },
            createdAt = now.toString(),
            settings = BSettings(
                s.settings.budget.base, s.settings.warnPercent, s.settings.baseCurrency,
                s.settings.budget.changes.mapKeys { it.key.toString() }, s.settings.overdraft.name, s.settings.depot,
            ),
            expenseTypes = s.expenseTypes.map { BExpenseType(it.id, it.name, it.countsTowardBudget, it.sortOrder, it.builtin, it.countsAsSaving) },
            categories = s.categories.map { BCategory(it.id, it.name, it.color, it.sortOrder) },
            pots = s.pots.map {
                BPot(
                    it.id, it.name, it.kind.name, it.person, it.direction?.name, it.targetCents, it.note, it.archived,
                    it.sortOrder, it.archiveOnGoal, it.system, it.overdraft.name,
                )
            },
            standingOrders = s.standingOrders.map {
                BStandingOrder(
                    it.id, it.title, it.amountCents, it.kind.name, it.interval.name, it.startDate.toString(),
                    it.endDate?.toString(), it.nextIndex, it.expenseTypeId, it.categoryId, it.incomeType?.name,
                    it.potId, it.active, it.note, it.accountId, it.toAccountId,
                )
            },
            transactions = s.transactions.map {
                BTransaction(
                    it.id, it.date.toString(), it.amountCents, it.kind.name, it.title, it.note, it.expenseTypeId,
                    it.categoryId, it.incomeType?.name, it.potId, it.standingOrderId, it.dueDate?.toString(),
                    it.accountId, it.toAccountId, it.autoKey, it.toAmountCents, it.carryOver, it.toPotId,
                    it.holdingId, it.quantity,
                )
            },
            accounts = s.accounts.map { BAccount(it.id, it.name, it.sortOrder, it.archived, it.currency, it.overdraft.name) },
            holdings = s.holdings.map {
                BHolding(
                    it.id, it.name, it.kind.name, it.source.name, it.symbol, it.ticker, it.currency, it.price, it.priceFactor,
                    it.priceDate?.toString(), it.initialQuantity, it.initialCostCents,
                )
            },
        ),
    )

    /** Parses a backup; throws [BackupException] with a readable reason if it is not one. */
    fun fromJson(text: String): Snapshot {
        val file = try {
            json.decodeFromString(BackupFile.serializer(), text)
        } catch (e: Exception) {
            throw BackupException(R.string.settings_backup_error_invalid, cause = e)
        }
        if (file.format != BackupFile.FORMAT) throw BackupException(R.string.settings_backup_error_foreign)
        if (file.version > 3) throw BackupException(R.string.settings_backup_error_newer)
        return try {
            Snapshot(
                expenseTypes = file.expenseTypes.map {
                    // Older backups: the built-in type beyond the three original ones is "Investieren".
                    val saving = it.countsAsSaving ?: (it.builtin && it.id > DefaultData.TYPE_SPECIAL)
                    ExpenseTypeEntity(it.id, it.name, it.countsTowardBudget && !saving, it.sortOrder, it.builtin, saving)
                },
                categories = file.categories.map { CategoryEntity(it.id, it.name, it.color, it.sortOrder) },
                pots = file.pots.map {
                    PotEntity(
                        it.id, it.name, PotKind.valueOf(it.kind), it.person, it.direction?.let(DebtDirection::valueOf),
                        it.targetCents, it.note, it.archived, it.sortOrder, it.archiveOnGoal, it.system,
                        Overdraft.valueOf(it.overdraft),
                    )
                },
                standingOrders = file.standingOrders.map {
                    StandingOrderEntity(
                        it.id, it.title, it.amountCents, TxKind.valueOf(it.kind), Interval.valueOf(it.interval),
                        LocalDate.parse(it.startDate), it.endDate?.let(LocalDate::parse), it.nextIndex, it.expenseTypeId,
                        it.categoryId, it.incomeType?.let(IncomeType::valueOf), it.potId, it.active, it.note,
                        it.accountId, it.toAccountId,
                    )
                },
                transactions = file.transactions.map {
                    TransactionEntity(
                        it.id, LocalDate.parse(it.date), it.amountCents, TxKind.valueOf(it.kind), it.title, it.note,
                        it.expenseTypeId, it.categoryId, it.incomeType?.let(IncomeType::valueOf), it.potId,
                        it.standingOrderId, it.dueDate?.let(LocalDate::parse), it.accountId, it.toAccountId, it.autoKey,
                        it.toAmountCents, it.carryOver, it.toPotId, it.holdingId, it.quantity,
                    )
                },
                settings = Settings(
                    BudgetPlan(file.settings.monthlyBudgetCents, file.settings.budgetChanges.mapKeys { YearMonth.parse(it.key) }),
                    file.settings.warnPercent,
                    baseCurrency = file.settings.baseCurrency,
                    overdraft = Overdraft.valueOf(file.settings.overdraft),
                    depot = file.settings.depot,
                ),
                holdings = file.holdings.map {
                    HoldingEntity(
                        it.id, it.name, HoldingKind.valueOf(it.kind), PriceSource.valueOf(it.source), it.symbol, it.ticker, it.currency,
                        it.price, it.priceFactor, it.priceDate?.let(LocalDate::parse), null, it.initialQuantity, it.initialCostCents,
                    )
                },
                accounts = file.accounts.map { AccountEntity(it.id, it.name, it.sortOrder, it.archived, it.currency, Overdraft.valueOf(it.overdraft)) }
                    .ifEmpty { listOf(DefaultData.mainAccount) },
            )
        } catch (e: Exception) {
            throw BackupException(R.string.settings_backup_error_damaged, "${e.message}", e)
        }
    }

    /** All bookings as CSV (semicolon separated, German number format, opens directly in Excel). */
    fun toCsv(context: Context, s: Snapshot): String {
        val types = s.expenseTypes.associateBy { it.id }
        val categories = s.categories.associateBy { it.id }
        val pots = s.pots.associateBy { it.id }
        val accounts = s.accounts.associateBy { it.id }
        // Built-in names (main account, types, categories) in the current language.
        fun name(n: String?) = n?.let { Builtins.localize(context, it) }
        val header = listOf(
            R.string.common_date,
            R.string.settings_csv_kind,
            R.string.common_account,
            R.string.common_title,
            R.string.common_amount,
            R.string.settings_csv_account_effect,
            R.string.settings_csv_expense_type,
            R.string.settings_csv_category,
            R.string.settings_csv_income_type,
            R.string.settings_csv_pot,
            R.string.settings_csv_standing_order,
            R.string.settings_csv_note,
        ).map(context::getString)
        val regular = context.getString(R.string.settings_csv_income_regular)
        val other = context.getString(R.string.settings_csv_income_other)
        val yes = context.getString(R.string.settings_csv_yes)
        val sb = StringBuilder("﻿") // BOM so Excel detects UTF-8
        sb.appendLine(header.joinToString(";") { csvCell(it) })
        for (tx in s.transactions.sortedWith(compareBy({ it.date }, { it.id }))) {
            val cells = listOf(
                tx.date.toString(),
                context.getString(tx.kind.labelRes),
                listOfNotNull(name(accounts[tx.accountId]?.name), tx.toAccountId?.let { name(accounts[it]?.name) }).joinToString(" → "),
                tx.displayTitle(context),
                Money.toInput(tx.amountCents).ifEmpty { "0" },
                Money.toInput(Ledger.accountDelta(tx)).ifEmpty { "0" },
                name(tx.expenseTypeId?.let(types::get)?.name).orEmpty(),
                name(tx.categoryId?.let(categories::get)?.name).orEmpty(),
                when (tx.incomeType) { IncomeType.REGULAR -> regular; IncomeType.OTHER -> other; null -> "" },
                listOfNotNull(tx.potId, tx.toPotId).mapNotNull { name(pots[it]?.name) }.joinToString(" → "),
                if (tx.standingOrderId != null) yes else "",
                tx.note,
            )
            sb.appendLine(cells.joinToString(";") { csvCell(it) })
        }
        return sb.toString()
    }

    private fun csvCell(v: String): String =
        if (v.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) "\"" + v.replace("\"", "\"\"") + "\"" else v
}
