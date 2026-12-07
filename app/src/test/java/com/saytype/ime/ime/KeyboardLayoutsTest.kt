package com.saytype.ime.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardLayoutsTest {

    @Test
    fun persianLayoutContainsAll32LettersAndZwnj() {
        val rows = KeyboardLayouts.rowsFor(LayoutMode.FA, ShiftState.OFF, "fa")
        val allKeys = rows.flatten()
        val outputs = allKeys.map { it.output }.toSet()

        val persianAlphabet = listOf(
            "ا", "ب", "پ", "ت", "ث", "ج", "چ", "ح", "خ", "د", "ذ", "ر", "ز", "ژ",
            "س", "ش", "ص", "ض", "ط", "ظ", "ع", "غ", "ف", "ق", "ک", "گ", "ل", "م",
            "ن", "و", "ه", "ی"
        )
        for (ch in persianAlphabet) {
            assertTrue("Missing Persian letter: $ch", outputs.contains(ch))
        }
        assertTrue("Missing ZWNJ key", allKeys.any { it.action == KeyAction.ZWNJ && it.output == "\u200C" })
    }

    @Test
    fun persianLayoutHasQuickPunctuationAndLongPressForms() {
        val allKeys = KeyboardLayouts.rowsFor(LayoutMode.FA, ShiftState.OFF, "fa").flatten()
        val directAndLong = (allKeys.map { it.output } + allKeys.mapNotNull { it.longPressOutput }).toSet()

        for (mark in listOf("،", "؟", ".", "!", "آ", "ئ", "ؤ", "ة")) {
            assertTrue("Missing Persian mark/variant: $mark", directAndLong.contains(mark))
        }
    }

    @Test
    fun englishLayoutHas26LettersAndShiftBehavior() {
        val lowerOutputs = KeyboardLayouts.rowsFor(LayoutMode.EN, ShiftState.OFF, "en")
            .flatten().map { it.output }.toSet()
        val upperOutputs = KeyboardLayouts.rowsFor(LayoutMode.EN, ShiftState.ONCE, "en")
            .flatten().map { it.output }.toSet()

        for (ch in 'a'..'z') {
            assertTrue("Missing lowercase $ch", lowerOutputs.contains(ch.toString()))
            assertTrue("Missing uppercase ${ch.uppercaseChar()}", upperOutputs.contains(ch.uppercaseChar().toString()))
        }

        assertEquals(ShiftState.ONCE, KeyboardLayouts.nextShiftOnTap(ShiftState.OFF, isDoubleTap = false))
        assertEquals(ShiftState.LOCKED, KeyboardLayouts.nextShiftOnTap(ShiftState.ONCE, isDoubleTap = true))
        assertEquals(ShiftState.OFF, KeyboardLayouts.shiftAfterChar(ShiftState.ONCE))
        assertEquals(ShiftState.LOCKED, KeyboardLayouts.shiftAfterChar(ShiftState.LOCKED))
    }

    @Test
    fun allLayoutModesHaveFourValidRows() {
        for (mode in LayoutMode.values()) {
            val rows = KeyboardLayouts.rowsFor(mode, ShiftState.OFF, if (mode == LayoutMode.EN) "en" else "fa")
            assertEquals("Expected 4 rows for $mode", 4, rows.size)
            for (row in rows) {
                assertTrue("Empty row in $mode", row.isNotEmpty())
                assertTrue("All weights must be positive in $mode", row.all { it.weight > 0f })
            }
            val actions = rows.flatten().map { it.action }.toSet()
            assertTrue("Missing BACKSPACE in $mode", actions.contains(KeyAction.BACKSPACE))
            assertTrue("Missing ENTER in $mode", actions.contains(KeyAction.ENTER))
            assertTrue("Missing SPACE in $mode", actions.contains(KeyAction.SPACE))
        }
    }

    @Test
    fun localeNormalizationHandlesStandardVariants() {
        assertEquals("fa", KeyboardLayouts.normalizeLocaleToLangCode("fa-IR"))
        assertEquals("fa", KeyboardLayouts.normalizeLocaleToLangCode("fa_IR"))
        assertEquals("fa", KeyboardLayouts.normalizeLocaleToLangCode("pes"))
        assertEquals("en", KeyboardLayouts.normalizeLocaleToLangCode("en_US"))
        assertEquals("tr", KeyboardLayouts.normalizeLocaleToLangCode("TR-tr"))
        assertNull(KeyboardLayouts.normalizeLocaleToLangCode(null))
        assertNull(KeyboardLayouts.normalizeLocaleToLangCode("   "))
        assertNull(KeyboardLayouts.normalizeLocaleToLangCode("xx-ZZ"))
        assertNotNull(KeyboardLayouts.normalizeLocaleToLangCode("de-DE"))
    }
}