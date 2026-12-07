package com.saytype.ime.ime

import com.saytype.ime.models.ReplacementEngine
import com.saytype.ime.models.ReplacementRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReplacementEngineTest {

    @Test
    fun replacesPersianAndEnglishWordsWithBoundaries() {
        val rules = listOf(
            ReplacementRule("سای تایپ", "SayType"),
            ReplacementRule("میخوام", "می‌خواهم"),
            ReplacementRule("gh", "GitHub")
        )
        assertEquals(
            "سلام من می‌خواهم با SayType کار کنم!",
            ReplacementEngine.applyToText("سلام من میخوام با سای تایپ کار کنم!", rules)
        )
        assertEquals(
            "Check GitHub repo, not ghost.",
            ReplacementEngine.applyToText("Check gh repo, not ghost.", rules)
        )
    }

    @Test
    fun respectsPersianZwnjAsPartOfWord() {
        val rules = listOf(ReplacementRule("می", "ME"))
        assertEquals(
            "می‌خواهم بروم",
            ReplacementEngine.applyToText("می‌خواهم بروم", rules)
        )
    }

    @Test
    fun keyboardDelimiterTriggerFindsLongestMatch() {
        val rules = listOf(
            ReplacementRule("سای", "Say"),
            ReplacementRule("سای تایپ", "SayType"),
            ReplacementRule("omw", "On my way!")
        )
        assertEquals(8 to "SayType", ReplacementEngine.findTriggerReplacement("برنامه سای تایپ", rules))
        assertEquals(3 to "On my way!", ReplacementEngine.findTriggerReplacement("Hello omw", rules))
        assertNull(ReplacementEngine.findTriggerReplacement("Hello showme", rules))
    }
}