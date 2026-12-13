// SPDX-License-Identifier: GPL-3.0-or-later
package dev.victorialauncher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyShortcutTest {
    private val plain = LegacyShortcuts.IntentFacts(
        hasSelector = false,
        hasClipData = false,
        flags = 0,
        hasActionOrComponent = true,
        targetsThisApp = false,
    )

    @Test
    fun `a plain intent is acceptable`() = assertTrue(LegacyShortcuts.isAcceptable(plain))

    @Test
    fun `a selector or clip data is refused`() {
        assertFalse(LegacyShortcuts.isAcceptable(plain.copy(hasSelector = true)))
        assertFalse(LegacyShortcuts.isAcceptable(plain.copy(hasClipData = true)))
    }

    @Test
    fun `any uri grant flag is refused`() {
        for (flag in listOf(0x1, 0x2, 0x40, 0x80)) {
            assertFalse(LegacyShortcuts.isAcceptable(plain.copy(flags = flag or 0x10000000)))
        }
        assertTrue(LegacyShortcuts.isAcceptable(plain.copy(flags = 0x10000000)))
    }

    @Test
    fun `an intent with nothing to start or aimed at this app is refused`() {
        assertFalse(LegacyShortcuts.isAcceptable(plain.copy(hasActionOrComponent = false)))
        assertFalse(LegacyShortcuts.isAcceptable(plain.copy(targetsThisApp = true)))
    }

    @Test
    fun `a label is one trimmed line and is cut short`() {
        assertEquals("a b c", LegacyShortcuts.cleanLabel("  a\nb\u0000 c  "))
        assertEquals(LegacyShortcuts.MAX_LABEL_LENGTH, LegacyShortcuts.cleanLabel("x".repeat(500))?.length)
        assertNull(LegacyShortcuts.cleanLabel(" \n\t "))
        assertNull(LegacyShortcuts.cleanLabel(null))
    }

    @Test
    fun `records survive a round trip`() {
        val list = listOf(LegacyShortcut("abc-123", "Home", "intent:#Intent;end", "com.example"))
        assertEquals(list, LegacyShortcuts.fromJson(LegacyShortcuts.toJson(list)))
    }

    @Test
    fun `a bad entry or file is dropped without losing the rest`() {
        val good = LegacyShortcut("ok-1", "Fine", "intent:#Intent;end", "com.example")
        val bad = """{"id":"../evil","label":"x","uri":"u","pkg":"p"},{"id":"no-label"}"""
        val json = LegacyShortcuts.toJson(listOf(good)).dropLast(1) + "," + bad + "]"
        assertEquals(listOf(good), LegacyShortcuts.fromJson(json))
        assertEquals(emptyList<LegacyShortcut>(), LegacyShortcuts.fromJson("not json"))
        assertEquals(emptyList<LegacyShortcut>(), LegacyShortcuts.fromJson(null))
    }

    @Test
    fun `ids are only letters digits and dashes`() {
        assertTrue(LegacyShortcuts.isSafeId("3f2a-9c"))
        assertFalse(LegacyShortcuts.isSafeId("../x"))
        assertFalse(LegacyShortcuts.isSafeId(""))
    }

    @Test
    fun `a legacy key cannot be taken for an app or a shortcut`() {
        val key = EntryKeys.legacy("abc-1")
        assertTrue(EntryKeys.isLegacy(key))
        assertFalse(EntryKeys.isShortcut(key))
        assertNull(EntryKeys.appPackage(key))
        assertNull(EntryKeys.parseShortcut(key))
    }
}
