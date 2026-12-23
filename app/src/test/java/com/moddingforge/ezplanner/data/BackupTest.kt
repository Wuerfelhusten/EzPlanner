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
    fun `older backup without the saving flag`() {
        val old = BackupManager.toJson(snapshot).replace(Regex(""",\s*"countsAsSaving": (true|false)"""), "")
        assertFalse(old.contains("countsAsSaving"))
        assertEquals(DefaultData.expenseTypes, BackupManager.fromJson(old).expenseTypes)
    }
}
