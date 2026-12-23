package com.moddingforge.ezplanner.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSearchTest {
    private val texts = listOf("Netflix Abo", null, "Unterhaltung", "14,80 €")

    @Test fun ignoresCaseAndOrder() {
        assertTrue(matchesSearch("unterhaltung NETFLIX", texts))
        assertTrue(matchesSearch(" 14,8 ", texts))
        assertTrue(matchesSearch("", texts))
    }

    @Test fun everyWordMustOccur() = assertFalse(matchesSearch("netflix miete", texts))
}
