package com.moddingforge.ezplanner.domain

import com.moddingforge.ezplanner.data.db.CategoryEntity
import com.moddingforge.ezplanner.data.db.ExpenseTypeEntity
import com.moddingforge.ezplanner.data.db.PotEntity
import com.moddingforge.ezplanner.data.db.TransactionEntity
import com.moddingforge.ezplanner.data.db.TxKind
import java.time.YearMonth

enum class SankeyRole {
    INCOME, OTHER_INCOME, FROM_POTS, FROM_DEPOT, FROM_DEBTS, CARRY_OVER, DEFICIT, TOTAL,
    EXPENSE_TYPE, INVESTING, SAVING, DEBTS, REST, CATEGORY, POT, DEBT_POT,
}

data class SankeyNode(
    val key: String,
    /**
     * A user-defined name (expense type / category), shown as is. null for the nodes the app
     * names itself (income, total, rest ..., or a missing type / category): the UI picks their
     * text from [role].
     */
    val label: String?,
    val column: Int,
    val role: SankeyRole,
    /** Own color (categories), otherwise chosen from [role] / position by the UI. */
    val color: Long? = null,
)

data class SankeyLink(val from: String, val to: String, val value: Long)

data class SankeyData(val nodes: List<SankeyNode>, val links: List<SankeyLink>) {
    val isEmpty: Boolean get() = links.none { it.value > 0 }

    /** Node value = larger of incoming and outgoing flow. */
    fun value(key: String): Long = maxOf(links.filter { it.to == key }.sumOf { it.value }, links.filter { it.from == key }.sumOf { it.value })
}

/**
 * Money flow of a period:
 *   income sources -> "Gesamt" -> expense types, saving, debts, rest  (-> categories and pots, optional).
 * If more goes out than comes in, the gap is shown as source "Aus dem Konto" (deficit).
 * What was paid from last month's money has its own source, so it does not come out of the income.
 */
object SankeyBuilder {
    fun build(
        list: List<TransactionEntity>,
        types: List<ExpenseTypeEntity>,
        categories: List<CategoryEntity>,
        byCategory: Boolean,
        fx: Fx = Fx.current,
        /** First month of the period: only its carry-over comes from outside the period. Null = one month. */
        firstMonth: YearMonth? = null,
        /** Most that can come from before the period, see [carryOverAvailable]. */
        carryOverLimit: Long = Long.MAX_VALUE,
        /** To tell debts from savings, and for the names. */
        pots: List<PotEntity> = emptyList(),
    ): SankeyData {
        val s = MonthSummaryCalculator.summarize(list, types, categories, fx)
        val nodes = mutableListOf<SankeyNode>()
        val links = mutableListOf<SankeyLink>()
        val total = "total"

        // Net per pot: money that only passes through a pot (in and out again in this period) is
        // the same money, so it must not be counted a second time on either side.
        val potNets = list
            .filter { it.kind == TxKind.TO_POT || it.kind == TxKind.FROM_POT }
            .groupBy { it.potId }
            .mapValues { (_, txs) -> txs.sumOf { if (it.kind == TxKind.TO_POT) fx.toBase(it) else -fx.toBase(it) } }
        val debtIds = Ledger.debtIds(pots)
        val (debtNets, savingNets) = potNets.entries.partition { it.key in debtIds }
        val toPots = savingNets.filter { it.value > 0 }.sumOf { it.value }
        val fromPots = -savingNets.filter { it.value < 0 }.sumOf { it.value }
        val toDebts = debtNets.filter { it.value > 0 }.sumOf { it.value }
        val fromDebts = -debtNets.filter { it.value < 0 }.sumOf { it.value }

        val carryOver = fromCarryOver(list.filter { firstMonth == null || it.countedMonth == firstMonth }, fx, carryOverLimit)
        val inflow = s.incomeRegular + s.incomeOther + fromPots + s.fromDepot + fromDebts + carryOver
        val outflow = s.expensesTotal + s.invested + toPots + toDebts
        fun source(key: String, role: SankeyRole, value: Long) {
            if (value <= 0) return
            nodes += SankeyNode(key, null, 0, role)
            links += SankeyLink(key, total, value)
        }
        source("in:regular", SankeyRole.INCOME, s.incomeRegular)
        source("in:other", SankeyRole.OTHER_INCOME, s.incomeOther)
        source("in:pots", SankeyRole.FROM_POTS, fromPots)
        source("in:depot", SankeyRole.FROM_DEPOT, s.fromDepot)
        source("in:debts", SankeyRole.FROM_DEBTS, fromDebts)
        source("in:carry", SankeyRole.CARRY_OVER, carryOver)
        source("in:deficit", SankeyRole.DEFICIT, outflow - inflow)
        if (links.isEmpty()) return SankeyData(emptyList(), emptyList())
        // "Gesamt", not "Einnahmen": it also contains money from pots and from the account.
        nodes += SankeyNode(total, null, 1, SankeyRole.TOTAL)

        s.expensesByType.filter { it.cents > 0 }.sortedByDescending { it.cents }.forEach { t ->
            val key = "type:${t.type?.id ?: 0}"
            // null = "Ohne Typ"
            nodes += SankeyNode(key, t.type?.name, 2, SankeyRole.EXPENSE_TYPE)
            links += SankeyLink(total, key, t.cents)
        }
        s.investedByType.filter { it.cents > 0 }.forEach { t ->
            val key = "type:${t.type?.id ?: 0}"
            nodes += SankeyNode(key, t.type?.name.orEmpty(), 2, SankeyRole.INVESTING)
            links += SankeyLink(total, key, t.cents)
        }
        if (toPots > 0) {
            nodes += SankeyNode("saving", null, 2, SankeyRole.SAVING)
            links += SankeyLink(total, "saving", toPots)
        }
        if (toDebts > 0) {
            nodes += SankeyNode("debts", null, 2, SankeyRole.DEBTS)
            links += SankeyLink(total, "debts", toDebts)
        }
        if (inflow > outflow) {
            nodes += SankeyNode("rest", null, 2, SankeyRole.REST)
            links += SankeyLink(total, "rest", inflow - outflow)
        }

        if (byCategory) {
            val typeIds = types.map { it.id }.toSet()
            val categoryById = categories.associateBy { it.id }
            val investing = types.filter { it.countsAsSaving }.map { it.id }.toSet()
            // Investing rarely has a category; without one it simply ends at its type.
            val expenses = list.filter { it.kind == TxKind.EXPENSE && (it.expenseTypeId !in investing || categoryById.containsKey(it.categoryId)) }
            // Type -> category flows; one node per category, shared by all types.
            val pairs = expenses.groupBy { (it.expenseTypeId?.takeIf(typeIds::contains) ?: 0L) to (it.categoryId?.takeIf(categoryById::containsKey) ?: 0L) }
                .mapValues { (_, txs) -> txs.sumOf { fx.toBase(it) } }
            // Next to the type most of it comes from, so that the bands cross as little as possible.
            val typeOrder = nodes.filter { it.column == 2 }.withIndex().associate { it.value.key to it.index }
            val byCat = pairs.entries.groupBy({ it.key.second }, { it.key.first to it.value })
            fun mainType(catId: Long) = typeOrder["type:${byCat.getValue(catId).maxBy { it.second }.first}"] ?: Int.MAX_VALUE
            byCat.keys.sortedWith(compareBy<Long> { mainType(it) }.thenByDescending { id -> byCat.getValue(id).sumOf { it.second } }).forEach { catId ->
                val cat = categoryById[catId]
                nodes += SankeyNode("cat:$catId", cat?.name /* null = "Ohne Kategorie" */, 3, SankeyRole.CATEGORY, cat?.color ?: 0xFF5F6670)
            }
            pairs.forEach { (key, cents) -> links += SankeyLink("type:${key.first}", "cat:${key.second}", cents) }
            fun potNodes(nets: List<Map.Entry<Long?, Long>>, from: String, role: SankeyRole) =
                nets.filter { it.value > 0 }.sortedByDescending { it.value }.forEach { (potId, cents) ->
                    nodes += SankeyNode("pot:$potId", pots.firstOrNull { it.id == potId }?.name, 3, role)
                    links += SankeyLink(from, "pot:$potId", cents)
                }
            potNodes(savingNets, "saving", SankeyRole.POT)
            potNodes(debtNets, "debts", SankeyRole.DEBT_POT)
        }
        return SankeyData(nodes, links.filter { it.value > 0 })
    }
}
