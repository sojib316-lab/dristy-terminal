package com.example.terminal

/**
 * Stateful ANSI / VT100 / xterm-256color escape sequence parser.
 * Handles 16-color, 256-color (38;5;n / 48;5;n), 24-bit RGB (38;2;r;g;b),
 * CSI cursor/erase/scroll/DEC private modes, OSC titles, and DSR responses.
 */
class AnsiEscapeParser(
    private val buffer: TerminalBuffer,
    private val onDeviceResponse: (String) -> Unit = {},
    private val onBell: () -> Unit = {}
) {
    private enum class State {
        GROUND,
        ESCAPE,
        CSI,
        OSC,
        OSC_ESC,
        CHARSET
    }

    private var state = State.GROUND
    private val csiParams = StringBuilder()
    private val oscBuffer = StringBuilder()

    fun feed(text: String) {
        for (ch in text) {
            processChar(ch)
        }
    }

    fun feedBytes(bytes: ByteArray, length: Int = bytes.size) {
        feed(String(bytes, 0, length, Charsets.UTF_8))
    }

    private fun processChar(ch: Char) {
        when (state) {
            State.GROUND -> handleGround(ch)
            State.ESCAPE -> handleEscape(ch)
            State.CSI -> handleCsi(ch)
            State.OSC -> handleOsc(ch)
            State.OSC_ESC -> {
                if (ch == '\\') {
                    applyOsc(oscBuffer.toString())
                    oscBuffer.clear()
                    state = State.GROUND
                } else {
                    oscBuffer.append('\u001b').append(ch)
                    state = State.OSC
                }
            }
            State.CHARSET -> state = State.GROUND
        }
    }

    private fun handleGround(ch: Char) {
        when (ch) {
            '\u001b' -> state = State.ESCAPE
            '\r' -> buffer.carriageReturn()
            '\n', '\u000b', '\u000c' -> buffer.lineFeed()
            '\b' -> buffer.backspace()
            '\t' -> buffer.tab()
            '\u0007' -> onBell()
            else -> {
                if (ch.code >= 0x20 && ch.code != 0x7F) {
                    buffer.putChar(ch)
                }
            }
        }
    }

    private fun handleEscape(ch: Char) {
        when (ch) {
            '[' -> {
                csiParams.clear()
                state = State.CSI
            }
            ']' -> {
                oscBuffer.clear()
                state = State.OSC
            }
            '(', ')', '*', '+' -> state = State.CHARSET
            '7' -> {
                buffer.saveCursor()
                state = State.GROUND
            }
            '8' -> {
                buffer.restoreCursor()
                state = State.GROUND
            }
            'M' -> {
                buffer.reverseIndex()
                state = State.GROUND
            }
            'c' -> {
                buffer.resetAll()
                state = State.GROUND
            }
            '=', '>' -> state = State.GROUND
            else -> state = State.GROUND
        }
    }

    private fun handleOsc(ch: Char) {
        when (ch) {
            '\u0007' -> {
                applyOsc(oscBuffer.toString())
                oscBuffer.clear()
                state = State.GROUND
            }
            '\u001b' -> state = State.OSC_ESC
            else -> {
                if (oscBuffer.length < 512) oscBuffer.append(ch)
            }
        }
    }

    private fun applyOsc(payload: String) {
        val idx = payload.indexOf(';')
        if (idx > 0) {
            val code = payload.substring(0, idx)
            val data = payload.substring(idx + 1)
            if (code == "0" || code == "2") {
                buffer.windowTitle = data
            }
        }
    }

    private fun handleCsi(ch: Char) {
        if (ch.code in 0x30..0x3F || ch == ' ') {
            if (csiParams.length < 64) csiParams.append(ch)
            return
        }
        val raw = csiParams.toString()
        state = State.GROUND
        executeCsi(raw, ch)
    }

    private fun executeCsi(rawParams: String, finalChar: Char) {
        val isPrivate = rawParams.startsWith("?")
        val clean = if (isPrivate) rawParams.drop(1) else rawParams
        val params = if (clean.isEmpty()) {
            emptyList()
        } else {
            clean.split(';').map { it.toIntOrNull() ?: 0 }
        }
        fun p(index: Int, default: Int): Int =
            params.getOrNull(index)?.takeIf { it > 0 } ?: default

        if (isPrivate) {
            when (finalChar) {
                'h', 'l' -> {
                    val enable = finalChar == 'h'
                    for (mode in params) {
                        when (mode) {
                            1 -> buffer.applicationCursorKeys = enable
                            25 -> buffer.cursorVisible = enable
                            47, 1047, 1049 -> buffer.useAlternateScreen(enable)
                            2004 -> buffer.bracketedPasteMode = enable
                        }
                    }
                }
            }
            return
        }

        when (finalChar) {
            'A' -> buffer.moveCursor(-p(0, 1), 0)
            'B' -> buffer.moveCursor(p(0, 1), 0)
            'C' -> buffer.moveCursor(0, p(0, 1))
            'D' -> buffer.moveCursor(0, -p(0, 1))
            'E' -> {
                buffer.moveCursor(p(0, 1), 0)
                buffer.carriageReturn()
            }
            'F' -> {
                buffer.moveCursor(-p(0, 1), 0)
                buffer.carriageReturn()
            }
            'G' -> buffer.setCursorPosition(buffer.cursorRow + 1, p(0, 1))
            'H', 'f' -> buffer.setCursorPosition(p(0, 1), p(1, 1))
            'd' -> buffer.setCursorPosition(p(0, 1), buffer.cursorCol + 1)
            'J' -> buffer.eraseDisplay(params.firstOrNull() ?: 0)
            'K' -> buffer.eraseLine(params.firstOrNull() ?: 0)
            'L' -> buffer.insertLines(p(0, 1))
            'M' -> buffer.deleteLines(p(0, 1))
            '@' -> buffer.insertChars(p(0, 1))
            'P' -> buffer.deleteChars(p(0, 1))
            'X' -> buffer.eraseChars(p(0, 1))
            'S' -> buffer.scrollUp(p(0, 1))
            'T' -> buffer.scrollDown(p(0, 1))
            'r' -> {
                val top = p(0, 1)
                val bottom = p(1, buffer.rows)
                buffer.setScrollRegion(top, bottom)
            }
            's' -> buffer.saveCursor()
            'u' -> buffer.restoreCursor()
            'n' -> {
                if ((params.firstOrNull() ?: 0) == 6) {
                    onDeviceResponse("\u001b[${buffer.cursorRow + 1};${buffer.cursorCol + 1}R")
                }
            }
            'c' -> onDeviceResponse("\u001b[?1;2c")
            'm' -> applySgr(if (params.isEmpty()) listOf(0) else params)
        }
    }

    private fun applySgr(params: List<Int>) {
        var style = buffer.currentStyle
        var i = 0
        while (i < params.size) {
            when (val code = params[i]) {
                0 -> style = TerminalStyle()
                1 -> style = style.copy(bold = true)
                2 -> style = style.copy(dim = true)
                3 -> style = style.copy(italic = true)
                4 -> style = style.copy(underline = true)
                7 -> style = style.copy(inverse = true)
                22 -> style = style.copy(bold = false, dim = false)
                23 -> style = style.copy(italic = false)
                24 -> style = style.copy(underline = false)
                27 -> style = style.copy(inverse = false)
                in 30..37 -> style = style.copy(fgColor = code - 30)
                39 -> style = style.copy(fgColor = TerminalCell.DEFAULT_FG)
                in 40..47 -> style = style.copy(bgColor = code - 40)
                49 -> style = style.copy(bgColor = TerminalCell.DEFAULT_BG)
                in 90..97 -> style = style.copy(fgColor = (code - 90) + 8)
                in 100..107 -> style = style.copy(bgColor = (code - 100) + 8)
                38, 48 -> {
                    val isFg = code == 38
                    val mode = params.getOrNull(i + 1)
                    if (mode == 5) {
                        val colorIdx = params.getOrNull(i + 2)?.coerceIn(0, 255) ?: 0
                        style = if (isFg) style.copy(fgColor = colorIdx) else style.copy(bgColor = colorIdx)
                        i += 2
                    } else if (mode == 2) {
                        val r = params.getOrNull(i + 2)?.coerceIn(0, 255) ?: 0
                        val g = params.getOrNull(i + 3)?.coerceIn(0, 255) ?: 0
                        val b = params.getOrNull(i + 4)?.coerceIn(0, 255) ?: 0
                        val packedRgb = (0x01000000) or (r shl 16) or (g shl 8) or b
                        style = if (isFg) style.copy(fgColor = packedRgb) else style.copy(bgColor = packedRgb)
                        i += 4
                    }
                }
            }
            i++
        }
        buffer.currentStyle = style
    }
}
