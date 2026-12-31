package com.saytype.ime.ui

import android.graphics.Color

enum class UiStyle(val id: String, val displayName: String) {
    BENTO_DOCK("bento", "Bento Dock"),
    COCKPIT("cockpit", "Cockpit"),
    ATELIER("atelier", "Atelier"),
    ORIGINAL("original", "Original");

    companion object {
        fun fromId(id: String?): UiStyle =
            entries.firstOrNull { it.id == id } ?: ORIGINAL
    }
}

enum class KeyboardHeightPreset(val id: String, val rowHeightDp: Int, val textSizeSp: Float) {
    COMPACT("compact", 48, 19.5f),
    NORMAL("normal", 54, 21.5f),
    TALL("tall", 60, 22.5f),
    EXTRA_TALL("extra_tall", 66, 23.5f);

    companion object {
        fun fromId(id: String?): KeyboardHeightPreset =
            entries.firstOrNull { it.id == id } ?: NORMAL
    }
}

data class ThemePalette(
    val style: UiStyle,
    val isLight: Boolean,
    val bg: Int,
    val imeBg: Int,
    val surface: Int,
    val surfaceElevated: Int,
    val border: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val accent: Int,
    val accentPressed: Int,
    val accentSoft: Int,
    val accentGlow: Int,
    val onAccent: Int,
    val danger: Int,
    val dangerSoft: Int,
    val success: Int,
    val successSoft: Int,
    val keyRadiusDp: Float,
    val cardRadiusDp: Float,
    val useMonospaceLabels: Boolean = false
)

object SayTypeTheme {
    fun palette(style: UiStyle): ThemePalette = when (style) {
        UiStyle.BENTO_DOCK -> ThemePalette(
            style = UiStyle.BENTO_DOCK,
            isLight = false,
            bg = Color.parseColor("#0B0D12"),
            imeBg = Color.parseColor("#0E1117"),
            surface = Color.parseColor("#161B24"),
            surfaceElevated = Color.parseColor("#1F2633"),
            border = Color.parseColor("#283142"),
            textPrimary = Color.parseColor("#F8FAFC"),
            textSecondary = Color.parseColor("#94A3B8"),
            accent = Color.parseColor("#A3E635"),
            accentPressed = Color.parseColor("#84CC16"),
            accentSoft = Color.parseColor("#26A3E635"),
            accentGlow = Color.parseColor("#BEF264"),
            onAccent = Color.parseColor("#0B0D12"),
            danger = Color.parseColor("#FB7185"),
            dangerSoft = Color.parseColor("#26FB7185"),
            success = Color.parseColor("#4ADE80"),
            successSoft = Color.parseColor("#244ADE80"),
            keyRadiusDp = 12f,
            cardRadiusDp = 18f
        )
        UiStyle.COCKPIT -> ThemePalette(
            style = UiStyle.COCKPIT,
            isLight = false,
            bg = Color.parseColor("#090A0D"),
            imeBg = Color.parseColor("#0C0E12"),
            surface = Color.parseColor("#14171D"),
            surfaceElevated = Color.parseColor("#1D222B"),
            border = Color.parseColor("#2C3340"),
            textPrimary = Color.parseColor("#F3F4F6"),
            textSecondary = Color.parseColor("#8B949E"),
            accent = Color.parseColor("#F59E0B"),
            accentPressed = Color.parseColor("#D97706"),
            accentSoft = Color.parseColor("#26F59E0B"),
            accentGlow = Color.parseColor("#FBBF24"),
            onAccent = Color.parseColor("#090A0D"),
            danger = Color.parseColor("#F87171"),
            dangerSoft = Color.parseColor("#26F87171"),
            success = Color.parseColor("#34D399"),
            successSoft = Color.parseColor("#2434D399"),
            keyRadiusDp = 3f,
            cardRadiusDp = 6f,
            useMonospaceLabels = true
        )
        UiStyle.ATELIER -> ThemePalette(
            style = UiStyle.ATELIER,
            isLight = true,
            bg = Color.parseColor("#F3EFE6"),
            imeBg = Color.parseColor("#E9E4D8"),
            surface = Color.parseColor("#FFFFFF"),
            surfaceElevated = Color.parseColor("#DFD9CA"),
            border = Color.parseColor("#D4CDBE"),
            textPrimary = Color.parseColor("#1C1917"),
            textSecondary = Color.parseColor("#57534E"),
            accent = Color.parseColor("#0F766E"),
            accentPressed = Color.parseColor("#115E59"),
            accentSoft = Color.parseColor("#1F0F766E"),
            accentGlow = Color.parseColor("#14B8A6"),
            onAccent = Color.parseColor("#FFFFFF"),
            danger = Color.parseColor("#DC2626"),
            dangerSoft = Color.parseColor("#1CDC2626"),
            success = Color.parseColor("#15803D"),
            successSoft = Color.parseColor("#1C15803D"),
            keyRadiusDp = 10f,
            cardRadiusDp = 16f
        )
        UiStyle.ORIGINAL -> ThemePalette(
            style = UiStyle.ORIGINAL,
            isLight = false,
            bg = Color.parseColor("#0B1020"),
            imeBg = Color.parseColor("#0E1528"),
            surface = Color.parseColor("#151F38"),
            surfaceElevated = Color.parseColor("#1E2C4D"),
            border = Color.parseColor("#283A63"),
            textPrimary = Color.parseColor("#F1F5F9"),
            textSecondary = Color.parseColor("#94A3B8"),
            accent = Color.parseColor("#38BDF8"),
            accentPressed = Color.parseColor("#0284C7"),
            accentSoft = Color.parseColor("#2638BDF8"),
            accentGlow = Color.parseColor("#7DD3FC"),
            onAccent = Color.parseColor("#0B1020"),
            danger = Color.parseColor("#F43F5E"),
            dangerSoft = Color.parseColor("#26F43F5E"),
            success = Color.parseColor("#22C55E"),
            successSoft = Color.parseColor("#2422C55E"),
            keyRadiusDp = 9f,
            cardRadiusDp = 14f
        )
    }
}