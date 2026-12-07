package com.saytype.ime.ime

enum class KeyAction {
    CHAR,
    SHIFT,
    BACKSPACE,
    SPACE,
    ZWNJ,
    ENTER,
    MODE_SYM1,
    MODE_SYM2,
    MODE_ALPHA
}

enum class LayoutMode {
    FA,
    EN,
    SYM1_FA,
    SYM1_EN,
    SYM2
}

enum class ShiftState {
    OFF,
    ONCE,
    LOCKED
}

data class KeySpec(
    val label: String,
    val output: String = label,
    val longPressOutput: String? = null,
    val hint: String? = null,
    val action: KeyAction = KeyAction.CHAR,
    val weight: Float = 1f,
    val isFunctional: Boolean = false
)

object KeyboardLayouts {

    const val ZWNJ_CHAR = "\u200C"

    fun nextShiftOnTap(current: ShiftState, isDoubleTap: Boolean): ShiftState {
        return when {
            isDoubleTap && current != ShiftState.LOCKED -> ShiftState.LOCKED
            current == ShiftState.OFF -> ShiftState.ONCE
            else -> ShiftState.OFF
        }
    }

    fun shiftAfterChar(current: ShiftState): ShiftState {
        return if (current == ShiftState.ONCE) ShiftState.OFF else current
    }

    fun normalizeLocaleToLangCode(rawLocale: String?): String? {
        if (rawLocale.isNullOrBlank()) return null
        val base = rawLocale.trim().lowercase().replace('_', '-').substringBefore('-')
        return when (base) {
            "fa", "pes", "prs" -> "fa"
            "en" -> "en"
            "ar" -> "ar"
            "tr" -> "tr"
            "az" -> "az"
            "ru" -> "ru"
            "uk" -> "uk"
            "es" -> "es"
            "it" -> "it"
            "pt" -> "pt"
            "fr" -> "fr"
            "de" -> "de"
            "zh" -> "zh"
            "hi" -> "hi"
            "ur" -> "ur"
            else -> null
        }
    }

    fun rowsFor(mode: LayoutMode, shift: ShiftState, baseLang: String): List<List<KeySpec>> {
        return when (mode) {
            LayoutMode.FA -> persianRows()
            LayoutMode.EN -> englishRows(shift)
            LayoutMode.SYM1_FA -> sym1FaRows()
            LayoutMode.SYM1_EN -> sym1EnRows()
            LayoutMode.SYM2 -> sym2Rows(baseLang)
        }
    }

    private fun persianRows(): List<List<KeySpec>> = listOf(
        listOf(
            KeySpec("ض", "ض", "۱", "۱"),
            KeySpec("ص", "ص", "۲", "۲"),
            KeySpec("ث", "ث", "۳", "۳"),
            KeySpec("ق", "ق", "۴", "۴"),
            KeySpec("ف", "ف", "۵", "۵"),
            KeySpec("غ", "غ", "۶", "۶"),
            KeySpec("ع", "ع", "۷", "۷"),
            KeySpec("ه", "ه", "ة", "ة"),
            KeySpec("خ", "خ", "۸", "۸"),
            KeySpec("ح", "ح", "۹", "۹"),
            KeySpec("ج", "ج", "۰", "۰")
        ),
        listOf(
            KeySpec("ش"),
            KeySpec("س"),
            KeySpec("ی", "ی", "ئ", "ئ"),
            KeySpec("ب"),
            KeySpec("ل"),
            KeySpec("ا", "ا", "آ", "آ"),
            KeySpec("ت"),
            KeySpec("ن"),
            KeySpec("م"),
            KeySpec("ک"),
            KeySpec("گ")
        ),
        listOf(
            KeySpec("چ"),
            KeySpec("ظ"),
            KeySpec("ط"),
            KeySpec("ژ"),
            KeySpec("ز"),
            KeySpec("ر"),
            KeySpec("ذ"),
            KeySpec("د"),
            KeySpec("پ"),
            KeySpec("و", "و", "ؤ", "ؤ"),
            KeySpec("⌫", "", action = KeyAction.BACKSPACE, weight = 1.45f, isFunctional = true)
        ),
        listOf(
            KeySpec("۱۲۳", "", action = KeyAction.MODE_SYM1, weight = 1.4f, isFunctional = true),
            KeySpec("،", "،", "؟", "؟", weight = 1.0f, isFunctional = true),
            KeySpec("فاصله", " ", action = KeyAction.SPACE, weight = 3.5f),
            KeySpec("‌⎵", ZWNJ_CHAR, action = KeyAction.ZWNJ, weight = 1.15f, isFunctional = true),
            KeySpec(".", ".", "!", "!", weight = 1.0f, isFunctional = true),
            KeySpec("↵", "", action = KeyAction.ENTER, weight = 1.55f, isFunctional = true)
        )
    )

    private fun englishRows(shift: ShiftState): List<List<KeySpec>> {
        val upper = shift != ShiftState.OFF
        fun k(ch: String, lp: String? = null): KeySpec {
            val out = if (upper) ch.uppercase() else ch
            return KeySpec(out, out, lp, lp)
        }
        return listOf(
            listOf(
                k("q", "1"), k("w", "2"), k("e", "3"), k("r", "4"), k("t", "5"),
                k("y", "6"), k("u", "7"), k("i", "8"), k("o", "9"), k("p", "0")
            ),
            listOf(
                k("a"), k("s"), k("d"), k("f"), k("g"),
                k("h"), k("j"), k("k"), k("l")
            ),
            listOf(
                KeySpec("⇧", "", action = KeyAction.SHIFT, weight = 1.45f, isFunctional = true),
                k("z"), k("x"), k("c"), k("v"), k("b"), k("n"), k("m"),
                KeySpec("⌫", "", action = KeyAction.BACKSPACE, weight = 1.45f, isFunctional = true)
            ),
            listOf(
                KeySpec("?123", "", action = KeyAction.MODE_SYM1, weight = 1.45f, isFunctional = true),
                KeySpec(",", ",", "?", "?", weight = 1.0f, isFunctional = true),
                KeySpec("English", " ", action = KeyAction.SPACE, weight = 4.5f),
                KeySpec(".", ".", "!", "!", weight = 1.0f, isFunctional = true),
                KeySpec("↵", "", action = KeyAction.ENTER, weight = 1.55f, isFunctional = true)
            )
        )
    }

    private fun sym1FaRows(): List<List<KeySpec>> = listOf(
        listOf(
            KeySpec("۱", "۱", "1", "1"), KeySpec("۲", "۲", "2", "2"), KeySpec("۳", "۳", "3", "3"),
            KeySpec("۴", "۴", "4", "4"), KeySpec("۵", "۵", "5", "5"), KeySpec("۶", "۶", "6", "6"),
            KeySpec("۷", "۷", "7", "7"), KeySpec("۸", "۸", "8", "8"), KeySpec("۹", "۹", "9", "9"),
            KeySpec("۰", "۰", "0", "0")
        ),
        listOf(
            KeySpec("@"), KeySpec("#"), KeySpec("﷼"), KeySpec("%"), KeySpec("&"),
            KeySpec("-"), KeySpec("+"), KeySpec("("), KeySpec(")"), KeySpec("/")
        ),
        listOf(
            KeySpec("=\\<", "", action = KeyAction.MODE_SYM2, weight = 1.4f, isFunctional = true),
            KeySpec("آ"), KeySpec("ئ"), KeySpec("«"), KeySpec("»"),
            KeySpec(":"), KeySpec("؛"), KeySpec("!"), KeySpec("؟"),
            KeySpec("⌫", "", action = KeyAction.BACKSPACE, weight = 1.45f, isFunctional = true)
        ),
        listOf(
            KeySpec("ابج", "", action = KeyAction.MODE_ALPHA, weight = 1.4f, isFunctional = true),
            KeySpec("،", "،", "؟", "؟", weight = 1.0f, isFunctional = true),
            KeySpec("فاصله", " ", action = KeyAction.SPACE, weight = 3.5f),
            KeySpec("‌⎵", ZWNJ_CHAR, action = KeyAction.ZWNJ, weight = 1.15f, isFunctional = true),
            KeySpec(".", ".", "!", "!", weight = 1.0f, isFunctional = true),
            KeySpec("↵", "", action = KeyAction.ENTER, weight = 1.55f, isFunctional = true)
        )
    )

    private fun sym1EnRows(): List<List<KeySpec>> = listOf(
        listOf(
            KeySpec("1"), KeySpec("2"), KeySpec("3"), KeySpec("4"), KeySpec("5"),
            KeySpec("6"), KeySpec("7"), KeySpec("8"), KeySpec("9"), KeySpec("0")
        ),
        listOf(
            KeySpec("@"), KeySpec("#"), KeySpec("$"), KeySpec("_"), KeySpec("&"),
            KeySpec("-"), KeySpec("+"), KeySpec("("), KeySpec(")"), KeySpec("/")
        ),
        listOf(
            KeySpec("=\\<", "", action = KeyAction.MODE_SYM2, weight = 1.45f, isFunctional = true),
            KeySpec("*"), KeySpec("\""), KeySpec("'"), KeySpec(":"),
            KeySpec(";"), KeySpec("!"), KeySpec("?"),
            KeySpec("⌫", "", action = KeyAction.BACKSPACE, weight = 1.45f, isFunctional = true)
        ),
        listOf(
            KeySpec("ABC", "", action = KeyAction.MODE_ALPHA, weight = 1.45f, isFunctional = true),
            KeySpec(",", ",", "?", "?", weight = 1.0f, isFunctional = true),
            KeySpec("Space", " ", action = KeyAction.SPACE, weight = 4.5f),
            KeySpec(".", ".", "!", "!", weight = 1.0f, isFunctional = true),
            KeySpec("↵", "", action = KeyAction.ENTER, weight = 1.55f, isFunctional = true)
        )
    )

    private fun sym2Rows(baseLang: String): List<List<KeySpec>> {
        val alphaLabel = if (baseLang == "fa") "ابج" else "ABC"
        val spaceLabel = if (baseLang == "fa") "فاصله" else "Space"
        return listOf(
            listOf(
                KeySpec("1"), KeySpec("2"), KeySpec("3"), KeySpec("4"), KeySpec("5"),
                KeySpec("6"), KeySpec("7"), KeySpec("8"), KeySpec("9"), KeySpec("0")
            ),
            listOf(
                KeySpec("~"), KeySpec("`"), KeySpec("|"), KeySpec("•"), KeySpec("√"),
                KeySpec("π"), KeySpec("÷"), KeySpec("×"), KeySpec("{"), KeySpec("}")
            ),
            listOf(
                KeySpec("123", "", action = KeyAction.MODE_SYM1, weight = 1.45f, isFunctional = true),
                KeySpec("\\"), KeySpec("["), KeySpec("]"), KeySpec("<"),
                KeySpec(">"), KeySpec("="), KeySpec("^"), KeySpec("€"),
                KeySpec("⌫", "", action = KeyAction.BACKSPACE, weight = 1.45f, isFunctional = true)
            ),
            listOf(
                KeySpec(alphaLabel, "", action = KeyAction.MODE_ALPHA, weight = 1.45f, isFunctional = true),
                KeySpec(",", ",", "?", "?", weight = 1.0f, isFunctional = true),
                KeySpec(spaceLabel, " ", action = KeyAction.SPACE, weight = 4.5f),
                KeySpec(".", ".", "!", "!", weight = 1.0f, isFunctional = true),
                KeySpec("↵", "", action = KeyAction.ENTER, weight = 1.55f, isFunctional = true)
            )
        )
    }
}