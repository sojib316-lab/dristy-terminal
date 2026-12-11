package com.example.terminal

import androidx.compose.ui.graphics.Color
import com.example.data.local.TerminalThemeId

data class TerminalColorTheme(
    val id: TerminalThemeId,
    val displayName: String,
    val background: Color,
    val foreground: Color,
    val cursor: Color,
    val selectionBg: Color,
    val ansi16: List<Color>
)

object TerminalColorPalettes {

    private val darkAnsi16 = listOf(
        Color(0xFF0F172A), // 0 Black
        Color(0xFFEF4444), // 1 Red
        Color(0xFF10B981), // 2 Green
        Color(0xFFF59E0B), // 3 Yellow
        Color(0xFF3B82F6), // 4 Blue
        Color(0xFFA855F7), // 5 Magenta
        Color(0xFF06B6D4), // 6 Cyan
        Color(0xFFE2E8F0), // 7 White
        Color(0xFF475569), // 8 Bright Black
        Color(0xFFF87171), // 9 Bright Red
        Color(0xFF34D399), // 10 Bright Green
        Color(0xFFFBBF24), // 11 Bright Yellow
        Color(0xFF60A5FA), // 12 Bright Blue
        Color(0xFFC084FC), // 13 Bright Magenta
        Color(0xFF22D3EE), // 14 Bright Cyan
        Color(0xFFFFFFFF)  // 15 Bright White
    )

    private val lightAnsi16 = listOf(
        Color(0xFF0F172A), // 0 Black
        Color(0xFFDC2626), // 1 Red
        Color(0xFF059669), // 2 Green
        Color(0xFFD97706), // 3 Yellow
        Color(0xFF2563EB), // 4 Blue
        Color(0xFF9333EA), // 5 Magenta
        Color(0xFF0891B2), // 6 Cyan
        Color(0xFF475569), // 7 White
        Color(0xFF64748B), // 8 Bright Black
        Color(0xFFEF4444), // 9 Bright Red
        Color(0xFF10B981), // 10 Bright Green
        Color(0xFFF59E0B), // 11 Bright Yellow
        Color(0xFF3B82F6), // 12 Bright Blue
        Color(0xFFA855F7), // 13 Bright Magenta
        Color(0xFF06B6D4), // 14 Bright Cyan
        Color(0xFF020617)  // 15 Bright White (high contrast on light)
    )

    val themes: Map<TerminalThemeId, TerminalColorTheme> = mapOf(
        TerminalThemeId.DRISTY_DARK to TerminalColorTheme(
            id = TerminalThemeId.DRISTY_DARK,
            displayName = "Dristy Navy",
            background = Color(0xFF050B16),
            foreground = Color(0xFFE2E8F0),
            cursor = Color(0xFF10B981),
            selectionBg = Color(0xFF1E3A5F),
            ansi16 = darkAnsi16
        ),
        TerminalThemeId.DRISTY_LIGHT to TerminalColorTheme(
            id = TerminalThemeId.DRISTY_LIGHT,
            displayName = "Clean Light",
            background = Color(0xFFF8FAFC),
            foreground = Color(0xFF0F172A),
            cursor = Color(0xFF059669),
            selectionBg = Color(0xFFBFDBFE),
            ansi16 = lightAnsi16
        ),
        TerminalThemeId.SOLARIZED_DARK to TerminalColorTheme(
            id = TerminalThemeId.SOLARIZED_DARK,
            displayName = "Solarized Dark",
            background = Color(0xFF002B36),
            foreground = Color(0xFF93A1A1),
            cursor = Color(0xFF2AA198),
            selectionBg = Color(0xFF073642),
            ansi16 = darkAnsi16
        ),
        TerminalThemeId.MONOKAI to TerminalColorTheme(
            id = TerminalThemeId.MONOKAI,
            displayName = "Monokai Pro",
            background = Color(0xFF1E1F1C),
            foreground = Color(0xFFF8F8F2),
            cursor = Color(0xFFA6E22E),
            selectionBg = Color(0xFF49483E),
            ansi16 = darkAnsi16
        )
    )

    fun getTheme(id: TerminalThemeId): TerminalColorTheme =
        themes[id] ?: themes.getValue(TerminalThemeId.DRISTY_DARK)

    fun resolveColor(colorCode: Int, isForeground: Boolean, theme: TerminalColorTheme): Color {
        if (colorCode == TerminalCell.DEFAULT_FG) return theme.foreground
        if (colorCode == TerminalCell.DEFAULT_BG) return Color.Transparent
        if ((colorCode and 0x01000000) != 0) {
            val r = (colorCode shr 16) and 0xFF
            val g = (colorCode shr 8) and 0xFF
            val b = colorCode and 0xFF
            return Color(r, g, b)
        }
        if (colorCode in 0..15) {
            return theme.ansi16[colorCode]
        }
        if (colorCode in 16..231) {
            val idx = colorCode - 16
            val r = (idx / 36)
            val g = (idx % 36) / 6
            val b = idx % 6
            fun level(v: Int) = if (v == 0) 0 else 55 + v * 40
            return Color(level(r), level(g), level(b))
        }
        if (colorCode in 232..255) {
            val gray = 8 + (colorCode - 232) * 10
            return Color(gray, gray, gray)
        }
        return if (isForeground) theme.foreground else Color.Transparent
    }
}
