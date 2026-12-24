package com.moddingforge.ezplanner.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TransactionEntity::class,
        StandingOrderEntity::class,
        PotEntity::class,
        ExpenseTypeEntity::class,
        CategoryEntity::class,
        AccountEntity::class,
        ExchangeRateEntity::class,
        HoldingEntity::class,
    ],
    version = 8,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class EzDatabase : RoomDatabase() {
    abstract fun transactions(): TransactionDao
    abstract fun standingOrders(): StandingOrderDao
    abstract fun pots(): PotDao
    abstract fun expenseTypes(): ExpenseTypeDao
    abstract fun categories(): CategoryDao
    abstract fun accounts(): AccountDao
    abstract fun exchangeRates(): ExchangeRateDao
    abstract fun holdings(): HoldingDao

    companion object {
        fun create(context: Context): EzDatabase =
            Room.databaseBuilder(context, EzDatabase::class.java, "ezplanner.db")
                .addCallback(SeedCallback)
                .addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5, Migration5To6, Migration6To7, Migration7To8)
                .build()
    }
}

/** 2.3.0: built-in expense type "Investieren" (ETF, shares) for existing installs. */
private object Migration1To2 : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "INSERT INTO expense_types (name, countsTowardBudget, sortOrder, builtin) " +
                "SELECT 'Investieren', 0, 3, 1 WHERE NOT EXISTS (SELECT 1 FROM expense_types WHERE name = 'Investieren')",
        )
        // A custom type the user may already have called "Investieren" becomes the built-in one.
        db.execSQL("UPDATE expense_types SET builtin = 1 WHERE name = 'Investieren'")
    }
}

/** 2.5.0: types can count as saving; "Investieren" does. */
private object Migration2To3 : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE expense_types ADD COLUMN countsAsSaving INTEGER NOT NULL DEFAULT 0")
        // Built-in but none of the three original types = "Investieren", even if it was renamed.
        db.execSQL("UPDATE expense_types SET countsAsSaving = 1, countsTowardBudget = 0 WHERE builtin = 1 AND id NOT IN (1, 2, 3)")
    }
}

/** 2.6.0: several accounts, transfers, pot options, bookings maintained by the app. */
private object Migration3To4 : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `accounts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`name` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `archived` INTEGER NOT NULL)",
        )
        db.execSQL("INSERT INTO accounts (id, name, sortOrder, archived) VALUES (1, '${DefaultData.MAIN_ACCOUNT_NAME}', 0, 0)")
        db.execSQL("ALTER TABLE transactions ADD COLUMN accountId INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE transactions ADD COLUMN toAccountId INTEGER")
        db.execSQL("ALTER TABLE transactions ADD COLUMN autoKey TEXT")
        db.execSQL("ALTER TABLE standing_orders ADD COLUMN accountId INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE standing_orders ADD COLUMN toAccountId INTEGER")
        db.execSQL("ALTER TABLE pots ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE pots ADD COLUMN archiveOnGoal INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE pots ADD COLUMN system TEXT")
    }
}

/** 2.7.0: a currency per account, exchange rates, transfers between currencies. */
private object Migration4To5 : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE accounts ADD COLUMN currency TEXT NOT NULL DEFAULT 'EUR'")
        db.execSQL("ALTER TABLE transactions ADD COLUMN toAmountCents INTEGER")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `exchange_rates` (`date` INTEGER NOT NULL, `currency` TEXT NOT NULL, " +
                "`perEur` REAL NOT NULL, PRIMARY KEY(`date`, `currency`))",
        )
    }
}

/** 2.9.1: money carried into the next month. */
private object Migration5To6 : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN carryOver INTEGER NOT NULL DEFAULT 0")
    }
}

/** 2.11.0: transfers between pots, overdrawing per pot and account (existing ones keep allowing it). */
private object Migration6To7 : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN toPotId INTEGER")
        db.execSQL("ALTER TABLE pots ADD COLUMN overdraft TEXT NOT NULL DEFAULT 'ALLOW'")
        db.execSQL("ALTER TABLE accounts ADD COLUMN overdraft TEXT NOT NULL DEFAULT 'ALLOW'")
    }
}

/** 2.12.0: depot. */
private object Migration7To8 : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `holdings` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                "`kind` TEXT NOT NULL, `source` TEXT NOT NULL, `symbol` TEXT, `ticker` TEXT NOT NULL, `currency` TEXT NOT NULL, " +
                "`price` REAL, `priceFactor` REAL NOT NULL, `priceDate` INTEGER, `priceAt` INTEGER, " +
                "`initialQuantity` REAL NOT NULL, `initialCostCents` INTEGER)",
        )
        db.execSQL("ALTER TABLE transactions ADD COLUMN holdingId INTEGER")
        db.execSQL("ALTER TABLE transactions ADD COLUMN quantity REAL")
    }
}

/** Default data for a fresh install. Ids of the built-in expense types are fixed (see [DefaultData]). */
private object SeedCallback : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        db.execSQL("INSERT INTO accounts (id, name, sortOrder, archived, currency) VALUES (1, '${DefaultData.MAIN_ACCOUNT_NAME}', 0, 0, 'EUR')")
        DefaultData.expenseTypes.forEach {
            db.execSQL(
                "INSERT INTO expense_types (id, name, countsTowardBudget, sortOrder, builtin, countsAsSaving) VALUES (?, ?, ?, ?, ?, ?)",
                arrayOf<Any>(it.id, it.name, if (it.countsTowardBudget) 1 else 0, it.sortOrder, if (it.builtin) 1 else 0, if (it.countsAsSaving) 1 else 0),
            )
        }
        DefaultData.categories.forEach {
            db.execSQL(
                "INSERT INTO categories (name, color, sortOrder) VALUES (?, ?, ?)",
                arrayOf<Any>(it.name, it.color, it.sortOrder),
            )
        }
    }
}

object DefaultData {
    const val MAIN_ACCOUNT = 1L
    const val MAIN_ACCOUNT_NAME = "Girokonto"
    /** [PotEntity.system] of the pot that collects an overdrawn monthly budget. */
    const val SYSTEM_BUDGET_DEBT = "budget-debt"

    val mainAccount = AccountEntity(MAIN_ACCOUNT, MAIN_ACCOUNT_NAME, 0)

    const val TYPE_FIXED = 1L
    const val TYPE_BUDGET = 2L
    const val TYPE_SPECIAL = 3L
    /** Fixed id on fresh installs only; upgraded installs get it by migration (see [Migration1To2]). */
    const val TYPE_INVEST = 4L

    val expenseTypes = listOf(
        ExpenseTypeEntity(TYPE_FIXED, "Fixkosten", countsTowardBudget = false, sortOrder = 0, builtin = true),
        ExpenseTypeEntity(TYPE_BUDGET, "Budget", countsTowardBudget = true, sortOrder = 1, builtin = true),
        ExpenseTypeEntity(TYPE_SPECIAL, "Sonderausgaben", countsTowardBudget = false, sortOrder = 2, builtin = true),
        ExpenseTypeEntity(TYPE_INVEST, "Investieren", countsTowardBudget = false, sortOrder = 3, builtin = true, countsAsSaving = true),
    )

    val categories = listOf(
        CategoryEntity(name = "Wohnen", color = 0xFF7FA7FF, sortOrder = 0),
        CategoryEntity(name = "Lebensmittel", color = 0xFF4CD08A, sortOrder = 1),
        CategoryEntity(name = "Auto & Mobilität", color = 0xFFFFB454, sortOrder = 2),
        CategoryEntity(name = "Versicherungen", color = 0xFFB18CFF, sortOrder = 3),
        CategoryEntity(name = "Abos & Verträge", color = 0xFF4DD0E1, sortOrder = 4),
        CategoryEntity(name = "Freizeit", color = 0xFFFF7A9A, sortOrder = 5),
        CategoryEntity(name = "Gesundheit", color = 0xFFA5D66F, sortOrder = 6),
        CategoryEntity(name = "Urlaub", color = 0xFFFFD54F, sortOrder = 7),
        CategoryEntity(name = "Sonstiges", color = 0xFF9AA0A6, sortOrder = 8),
    )
}
