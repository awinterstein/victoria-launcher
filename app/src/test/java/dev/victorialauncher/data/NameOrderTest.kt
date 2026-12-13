// SPDX-License-Identifier: GPL-3.0-or-later
package dev.victorialauncher.data

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class NameOrderTest {
    @Test
    fun accentedNamesSitBesideTheirPlainNeighbours() {
        Locale.setDefault(Locale.ENGLISH)
        val sorted = listOf("Zebra", "Émile", "Eagle", "emile", "Echo").sortedWith(byName { it })
        assertEquals(listOf("Eagle", "Echo", "emile", "Émile", "Zebra"), sorted)
    }
}
