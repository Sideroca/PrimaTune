package com.sideroca.xiting.ui.core.model

/** Semantic color keys from 《夕汀前端规范》: 11 slots. */
object ThemeSlots {
    const val BG = "bg"
    const val CARD = "card"
    const val ACCENT = "accent"
    const val TEXT = "text"
    const val SUB_TEXT = "subText"
    const val PANEL_BG = "panelBg"
    const val PANEL_TEXT = "panelText"
    const val PANEL_SUB = "panelSub"
    const val BAR_BG = "barBg"
    const val BAR_TEXT = "barText"
    const val CARD_STROKE = "cardStroke"

    val ALL = listOf(BG, CARD, ACCENT, TEXT, SUB_TEXT, PANEL_BG, PANEL_TEXT, PANEL_SUB, BAR_BG, BAR_TEXT, CARD_STROKE)
}

data class ShapeDefaults(
    val cardRadius: Float? = null,
    val btnRadius: Float? = null,
    val elev: Float? = null,
    val solidBtn: Boolean? = null,
)

data class ThemeTokens(
    /** Reference to one of the 64 built-in palettes, or null for an independent palette. */
    val paletteRef: String? = null,
    /** Color overrides by semantic slot name (ARGB Int). */
    val colors: Map<String, Int> = emptyMap(),
    /** Optional derived colors, e.g. gen / ball / sel / danger / onAcc. */
    val derived: Map<String, Int> = emptyMap(),
    val shapeDefaults: ShapeDefaults = ShapeDefaults(),
    val fontFamily: String? = null,
    val animationDefaults: Map<String, Float> = emptyMap(),
)
