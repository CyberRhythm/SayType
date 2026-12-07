package com.saytype.ime.models

data class ReplacementRule(
    val from: String,
    val to: String
)

object ReplacementEngine {

    private fun isWordChar(ch: Char): Boolean {
        return Character.isLetterOrDigit(ch) || ch == '\u200C'
    }

    fun applyToText(text: String, rules: List<ReplacementRule>): String {
        if (text.isEmpty() || rules.isEmpty()) return text
        val validRules = rules
            .map { ReplacementRule(it.from.trim(), it.to.trim()) }
            .filter { it.from.isNotEmpty() && !it.from.equals(it.to, ignoreCase = false) }
            .sortedByDescending { it.from.length }
        if (validRules.isEmpty()) return text

        var result = text
        for (rule in validRules) {
            result = replaceWholeMatches(result, rule.from, rule.to)
        }
        return result
    }

    private fun replaceWholeMatches(source: String, target: String, replacement: String): String {
        val sb = StringBuilder(source.length)
        var cursor = 0
        val targetLen = target.length
        while (cursor < source.length) {
            val idx = source.indexOf(target, startIndex = cursor, ignoreCase = true)
            if (idx < 0) {
                sb.append(source, cursor, source.length)
                break
            }
            val startOk = idx == 0 || !isWordChar(source[idx - 1])
            val endIdx = idx + targetLen
            val endOk = endIdx == source.length || !isWordChar(source[endIdx])
            if (startOk && endOk) {
                sb.append(source, cursor, idx)
                sb.append(replacement)
                cursor = endIdx
            } else {
                sb.append(source, cursor, idx + 1)
                cursor = idx + 1
            }
        }
        return sb.toString()
    }

    /**
     * Used when typing on the text keyboard right before a space/punctuation delimiter.
     * Returns (charsToDeleteBeforeCursor, replacementText) if a rule matches at the end of textBeforeCursor.
     */
    fun findTriggerReplacement(textBeforeCursor: String, rules: List<ReplacementRule>): Pair<Int, String>? {
        if (textBeforeCursor.isEmpty() || rules.isEmpty()) return null
        val sorted = rules
            .map { ReplacementRule(it.from.trim(), it.to.trim()) }
            .filter { it.from.isNotEmpty() && !it.from.equals(it.to, ignoreCase = false) }
            .sortedByDescending { it.from.length }

        for (rule in sorted) {
            val len = rule.from.length
            if (textBeforeCursor.length < len) continue
            val startIdx = textBeforeCursor.length - len
            val candidate = textBeforeCursor.substring(startIdx)
            if (!candidate.equals(rule.from, ignoreCase = true)) continue
            val boundaryOk = startIdx == 0 || !isWordChar(textBeforeCursor[startIdx - 1])
            if (boundaryOk) {
                return len to rule.to
            }
        }
        return null
    }
}