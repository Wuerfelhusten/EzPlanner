package com.moddingforge.ezplanner.ui

import com.moddingforge.ezplanner.update.Changelog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HighlightsTest {
    /** A typo in the version would silently hide the entry after the update. */
    @Test fun everyVersionHasAChangelogSection() {
        val versions = Changelog.parse(File("../CHANGELOG.md").readText()).map { it.version }
        assertTrue(versions.isNotEmpty())
        assertEquals(emptyList<String>(), Highlights.all.map { it.version }.filter { it !in versions })
    }

    @Test fun onlyTheGivenVersionsNewestFirst() {
        assertEquals(setOf("2.9.1"), Highlights.of(listOf("2.9.1", "1.0.0")).map { it.version }.toSet())
        assertEquals("2.10.0", Highlights.of(listOf("2.9.1", "2.10.0")).first().version)
        assertTrue(Highlights.of(listOf("1.0.0")).isEmpty())
    }
}
