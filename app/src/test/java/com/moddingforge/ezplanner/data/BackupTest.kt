package com.moddingforge.ezplanner.data

import com.moddingforge.ezplanner.data.backup.BackupManager
import com.moddingforge.ezplanner.data.db.DefaultData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class BackupTest {
    private val snapshot = Snapshot(DefaultData.expenseTypes, emptyList(), emptyList(), emptyList(), emptyList(), Settings())

    @Test
    fun `round trip keeps expense types`() {
        assertEquals(DefaultData.expenseTypes, BackupManager.fromJson(BackupManager.toJson(snapshot)).expenseTypes)
    }

    @Test
    fun `accounts, transfers and pot options survive a backup`() {
        val accounts = listOf(DefaultData.mainAccount, com.moddingforge.ezplanner.data.db.AccountEntity(2, "Tagesgeld", 1))
        val pot = com.moddingforge.ezplanner.data.db.PotEntity(
            5, "Urlaub", com.moddingforge.ezplanner.data.db.PotKind.SAVINGS, targetCents = 100000, sortOrder = 2, archiveOnGoal = true,
            overdraft = com.moddingforge.ezplanner.data.db.Overdraft.BLOCK,
        )
        val tx = com.moddingforge.ezplanner.data.db.TransactionEntity(
            id = 7, date = java.time.LocalDate.parse("2026-12-01"), amountCents = 5000,
            kind = com.moddingforge.ezplanner.data.db.TxKind.TRANSFER, title = "Umbuchung", accountId = 1, toAccountId = 2, carryOver = true,
        )
        val s = snapshot.copy(accounts = accounts, pots = listOf(pot), transactions = listOf(tx))
        val back = BackupManager.fromJson(BackupManager.toJson(s))
        assertEquals(accounts, back.accounts)
        assertEquals(listOf(pot), back.pots)
        assertEquals(listOf(tx), back.transactions)
        // Older backups have no accounts: the main account is created.
        val old = BackupManager.toJson(snapshot).replace(Regex(""",\s*"accounts": \[[^\]]*]"""), "")
        assertEquals(listOf(DefaultData.mainAccount), BackupManager.fromJson(old).accounts)
    }

    @Test
    fun `the depot survives a backup`() {
        val holding = com.moddingforge.ezplanner.data.db.HoldingEntity(
            3, "All-World", com.moddingforge.ezplanner.data.db.HoldingKind.ETF, com.moddingforge.ezplanner.data.db.PriceSource.EODHD, "VWCE.XETRA",
            "VWCE.XETRA", "EUR", 170.36, 1.0, java.time.LocalDate.parse("2026-12-23"), null, 1.5, 20000,
        )
        val tx = com.moddingforge.ezplanner.data.db.TransactionEntity(
            id = 7, date = java.time.LocalDate.parse("2026-12-01"), amountCents = 5000,
            kind = com.moddingforge.ezplanner.data.db.TxKind.FROM_DEPOT, title = "", holdingId = 3, quantity = 0.25,
        )
        val json = BackupManager.toJson(snapshot.copy(holdings = listOf(holding), transactions = listOf(tx), settings = Settings(depot = true)))
        assertEquals(true, json.contains("\"version\": 3"))
        val back = BackupManager.fromJson(json)
        assertEquals(listOf(holding), back.holdings)
        assertEquals(listOf(tx), back.transactions)
        assertEquals(true, back.settings.depot)
    }

    @Test
    fun `transfers between pots survive a backup and need a newer app`() {
        val tx = com.moddingforge.ezplanner.data.db.TransactionEntity(
            id = 7, date = java.time.LocalDate.parse("2026-12-01"), amountCents = 5000,
            kind = com.moddingforge.ezplanner.data.db.TxKind.POT_TRANSFER, title = "", potId = 1, toPotId = 2,
        )
        val settings = Settings(overdraft = com.moddingforge.ezplanner.data.db.Overdraft.BLOCK)
        val json = BackupManager.toJson(snapshot.copy(transactions = listOf(tx), settings = settings))
        assertEquals(true, json.contains("\"version\": 2"))
        assertEquals(true, BackupManager.toJson(snapshot).contains("\"version\": 1"))
        val back = BackupManager.fromJson(json)
        assertEquals(listOf(tx), back.transactions)
        assertEquals(settings.overdraft, back.settings.overdraft)
        // Without the setting (before 2.11.0), nothing starts to ask or block.
        val old = json.replace(Regex(""",\s*"overdraft": "[A-Z]+""""), "")
        assertFalse(old.contains("overdraft"))
        assertEquals(com.moddingforge.ezplanner.data.db.Overdraft.ALLOW, BackupManager.fromJson(old).accounts.first().overdraft)
    }

    @Test
    fun `older backup without the saving flag`() {
        val old = BackupManager.toJson(snapshot).replace(Regex(""",\s*"countsAsSaving": (true|false)"""), "")
        assertFalse(old.contains("countsAsSaving"))
        assertEquals(DefaultData.expenseTypes, BackupManager.fromJson(old).expenseTypes)
    }
}
