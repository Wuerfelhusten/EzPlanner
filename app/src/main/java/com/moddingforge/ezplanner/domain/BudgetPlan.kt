package com.moddingforge.ezplanner.domain

import java.time.YearMonth

/**
 * The monthly budget over time. An entry in [changes] applies from its month on until the next
 * entry; [base] applies to all months before the first one.
 */
data class BudgetPlan(val base: Long = 0, val changes: Map<YearMonth, Long> = emptyMap()) {

    fun forMonth(month: YearMonth): Long =
        changes.filterKeys { !it.isAfter(month) }.maxByOrNull { it.key }?.value ?: base

    /**
     * New budget for [month]. From the [current] month on it also applies to the months after it;
     * a past month is corrected on its own. Earlier months always keep their budget.
     */
    fun with(month: YearMonth, cents: Long, current: YearMonth): BudgetPlan {
        // The very first budget has no history to protect.
        if (base == 0L && changes.isEmpty() && month == current) return copy(base = cents)
        val next = month.plusMonths(1)
        val new = changes.toMutableMap()
        if (month.isBefore(current)) new[next] = forMonth(next)
        new[month] = cents
        // Drop entries that change nothing.
        var last = base
        return copy(changes = new.toSortedMap().filterValues { v -> (v != last).also { last = v } })
    }

    /** "2026-12=40000,2027-02=50000" */
    fun encodeChanges(): String = changes.toSortedMap().entries.joinToString(",") { "${it.key}=${it.value}" }

    companion object {
        /** Reverse of [encodeChanges]; unreadable entries are skipped. */
        fun decodeChanges(text: String?): Map<YearMonth, Long> = text.orEmpty().split(',').mapNotNull { e ->
            runCatching { YearMonth.parse(e.substringBefore('=')) to e.substringAfter('=').toLong() }.getOrNull()
        }.toMap()
    }
}
