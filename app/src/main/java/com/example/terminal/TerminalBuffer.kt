package com.example.terminal

data class TerminalCell(
    val char: Char = ' ',
    val fgColor: Int = DEFAULT_FG,
    val bgColor: Int = DEFAULT_BG,
    val bold: Boolean = false,
    val dim: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val inverse: Boolean = false
) {
    companion object {
        const val DEFAULT_FG = -1
        const val DEFAULT_BG = -2
    }
}

data class TerminalStyle(
    val fgColor: Int = TerminalCell.DEFAULT_FG,
    val bgColor: Int = TerminalCell.DEFAULT_BG,
    val bold: Boolean = false,
    val dim: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val inverse: Boolean = false
) {
    fun toCell(ch: Char): TerminalCell = TerminalCell(
        char = ch,
        fgColor = fgColor,
        bgColor = bgColor,
        bold = bold,
        dim = dim,
        italic = italic,
        underline = underline,
        inverse = inverse
    )
}

/**
 * Genuine VT100/xterm-256color terminal grid + scrollback + alternate screen buffer.
 */
class TerminalBuffer(
    initialCols: Int = 80,
    initialRows: Int = 24,
    private val maxScrollback: Int = 2500
) {
    var cols: Int = initialCols.coerceAtLeast(10)
        private set
    var rows: Int = initialRows.coerceAtLeast(4)
        private set

    var cursorRow: Int = 0
    var cursorCol: Int = 0
    var cursorVisible: Boolean = true
    var applicationCursorKeys: Boolean = false
    var bracketedPasteMode: Boolean = false
    var windowTitle: String = ""

    var currentStyle: TerminalStyle = TerminalStyle()
    private var savedCursorRow = 0
    private var savedCursorCol = 0
    private var savedStyle = TerminalStyle()

    private var scrollTop = 0
    private var scrollBottom = rows - 1

    private var mainScreen: MutableList<Array<TerminalCell>> = createEmptyGrid(rows, cols)
    private var altScreen: MutableList<Array<TerminalCell>>? = null
    private var usingAltScreen: Boolean = false

    private val scrollback: ArrayDeque<Array<TerminalCell>> = ArrayDeque()

    private val activeScreen: MutableList<Array<TerminalCell>>
        get() = if (usingAltScreen) (altScreen ?: mainScreen) else mainScreen

    private fun createEmptyRow(width: Int): Array<TerminalCell> = Array(width) { TerminalCell() }

    private fun createEmptyGrid(height: Int, width: Int): MutableList<Array<TerminalCell>> =
        MutableList(height) { createEmptyRow(width) }

    @Synchronized
    fun resize(newCols: Int, newRows: Int) {
        val targetCols = newCols.coerceAtLeast(10)
        val targetRows = newRows.coerceAtLeast(4)
        if (targetCols == cols && targetRows == rows) return

        mainScreen = resizeGrid(mainScreen, targetRows, targetCols)
        altScreen = altScreen?.let { resizeGrid(it, targetRows, targetCols) }

        cols = targetCols
        rows = targetRows
        scrollTop = 0
        scrollBottom = rows - 1
        cursorRow = cursorRow.coerceIn(0, rows - 1)
        cursorCol = cursorCol.coerceIn(0, cols - 1)
    }

    private fun resizeGrid(
        old: MutableList<Array<TerminalCell>>,
        newRows: Int,
        newCols: Int
    ): MutableList<Array<TerminalCell>> {
        val next = MutableList(newRows) { r ->
            val row = createEmptyRow(newCols)
            if (r < old.size) {
                val copyLen = minOf(old[r].size, newCols)
                System.arraycopy(old[r], 0, row, 0, copyLen)
            }
            row
        }
        return next
    }

    @Synchronized
    fun putChar(ch: Char) {
        if (cursorCol >= cols) {
            cursorCol = 0
            lineFeed()
        }
        val screen = activeScreen
        val row = cursorRow.coerceIn(0, rows - 1)
        val col = cursorCol.coerceIn(0, cols - 1)
        screen[row][col] = currentStyle.toCell(ch)
        cursorCol++
    }

    @Synchronized
    fun backspace() {
        if (cursorCol > 0) cursorCol--
    }

    @Synchronized
    fun tab() {
        val nextStop = ((cursorCol / 8) + 1) * 8
        cursorCol = nextStop.coerceAtMost(cols - 1)
    }

    @Synchronized
    fun carriageReturn() {
        cursorCol = 0
    }

    @Synchronized
    fun lineFeed() {
        if (cursorRow == scrollBottom) {
            scrollUp(1)
        } else if (cursorRow < rows - 1) {
            cursorRow++
        }
    }

    @Synchronized
    fun reverseIndex() {
        if (cursorRow == scrollTop) {
            scrollDown(1)
        } else if (cursorRow > 0) {
            cursorRow--
        }
    }

    @Synchronized
    fun scrollUp(count: Int = 1) {
        val screen = activeScreen
        repeat(count.coerceAtLeast(1)) {
            val removed = screen.removeAt(scrollTop)
            if (!usingAltScreen && scrollTop == 0) {
                scrollback.addLast(removed)
                while (scrollback.size > maxScrollback) {
                    scrollback.removeFirst()
                }
            }
            screen.add(scrollBottom, createEmptyRow(cols))
        }
    }

    @Synchronized
    fun scrollDown(count: Int = 1) {
        val screen = activeScreen
        repeat(count.coerceAtLeast(1)) {
            screen.removeAt(scrollBottom)
            screen.add(scrollTop, createEmptyRow(cols))
        }
    }

    @Synchronized
    fun setCursorPosition(row1Based: Int, col1Based: Int) {
        cursorRow = (row1Based - 1).coerceIn(0, rows - 1)
        cursorCol = (col1Based - 1).coerceIn(0, cols - 1)
    }

    @Synchronized
    fun moveCursor(dRow: Int, dCol: Int) {
        cursorRow = (cursorRow + dRow).coerceIn(0, rows - 1)
        cursorCol = (cursorCol + dCol).coerceIn(0, cols - 1)
    }

    @Synchronized
    fun eraseDisplay(mode: Int) {
        val screen = activeScreen
        when (mode) {
            0 -> { // Cursor to end
                eraseLine(0)
                for (r in (cursorRow + 1) until rows) {
                    screen[r] = createEmptyRow(cols)
                }
            }
            1 -> { // Start to cursor
                for (r in 0 until cursorRow) {
                    screen[r] = createEmptyRow(cols)
                }
                eraseLine(1)
            }
            2, 3 -> { // Whole screen (and scrollback for 3)
                for (r in 0 until rows) {
                    screen[r] = createEmptyRow(cols)
                }
                if (mode == 3) scrollback.clear()
            }
        }
    }

    @Synchronized
    fun eraseLine(mode: Int) {
        val screen = activeScreen
        val row = screen[cursorRow.coerceIn(0, rows - 1)]
        val c = cursorCol.coerceIn(0, cols - 1)
        when (mode) {
            0 -> for (i in c until cols) row[i] = TerminalCell()
            1 -> for (i in 0..c) row[i] = TerminalCell()
            2 -> for (i in 0 until cols) row[i] = TerminalCell()
        }
    }

    @Synchronized
    fun eraseChars(count: Int) {
        val screen = activeScreen
        val row = screen[cursorRow.coerceIn(0, rows - 1)]
        val end = (cursorCol + count).coerceAtMost(cols)
        for (i in cursorCol until end) {
            row[i] = TerminalCell()
        }
    }

    @Synchronized
    fun insertLines(count: Int) {
        if (cursorRow !in scrollTop..scrollBottom) return
        val screen = activeScreen
        repeat(count.coerceAtLeast(1)) {
            screen.removeAt(scrollBottom)
            screen.add(cursorRow, createEmptyRow(cols))
        }
    }

    @Synchronized
    fun deleteLines(count: Int) {
        if (cursorRow !in scrollTop..scrollBottom) return
        val screen = activeScreen
        repeat(count.coerceAtLeast(1)) {
            screen.removeAt(cursorRow)
            screen.add(scrollBottom, createEmptyRow(cols))
        }
    }

    @Synchronized
    fun insertChars(count: Int) {
        val screen = activeScreen
        val row = screen[cursorRow.coerceIn(0, rows - 1)]
        val c = cursorCol.coerceIn(0, cols - 1)
        val n = count.coerceAtLeast(1)
        for (i in (cols - 1) downTo (c + n)) {
            row[i] = row[i - n]
        }
        for (i in c until minOf(c + n, cols)) {
            row[i] = TerminalCell()
        }
    }

    @Synchronized
    fun deleteChars(count: Int) {
        val screen = activeScreen
        val row = screen[cursorRow.coerceIn(0, rows - 1)]
        val c = cursorCol.coerceIn(0, cols - 1)
        val n = count.coerceAtLeast(1)
        for (i in c until (cols - n)) {
            row[i] = row[i + n]
        }
        for (i in (cols - n).coerceAtLeast(c) until cols) {
            row[i] = TerminalCell()
        }
    }

    @Synchronized
    fun setScrollRegion(top1Based: Int, bottom1Based: Int) {
        val t = (top1Based - 1).coerceIn(0, rows - 1)
        val b = (bottom1Based - 1).coerceIn(0, rows - 1)
        if (t < b) {
            scrollTop = t
            scrollBottom = b
        } else {
            scrollTop = 0
            scrollBottom = rows - 1
        }
        cursorRow = 0
        cursorCol = 0
    }

    @Synchronized
    fun useAlternateScreen(enable: Boolean) {
        if (enable && !usingAltScreen) {
            altScreen = createEmptyGrid(rows, cols)
            usingAltScreen = true
            cursorRow = 0
            cursorCol = 0
        } else if (!enable && usingAltScreen) {
            usingAltScreen = false
            altScreen = null
        }
    }

    @Synchronized
    fun saveCursor() {
        savedCursorRow = cursorRow
        savedCursorCol = cursorCol
        savedStyle = currentStyle
    }

    @Synchronized
    fun restoreCursor() {
        cursorRow = savedCursorRow.coerceIn(0, rows - 1)
        cursorCol = savedCursorCol.coerceIn(0, cols - 1)
        currentStyle = savedStyle
    }

    @Synchronized
    fun resetAll() {
        currentStyle = TerminalStyle()
        usingAltScreen = false
        altScreen = null
        mainScreen = createEmptyGrid(rows, cols)
        scrollTop = 0
        scrollBottom = rows - 1
        cursorRow = 0
        cursorCol = 0
        cursorVisible = true
        applicationCursorKeys = false
    }

    @Synchronized
    fun snapshotAllLines(): TerminalSnapshot {
        val combined = ArrayList<Array<TerminalCell>>(scrollback.size + rows)
        if (!usingAltScreen) {
            for (line in scrollback) {
                combined.add(line.copyOf())
            }
        }
        val screen = activeScreen
        for (line in screen) {
            combined.add(line.copyOf())
        }
        val scrollbackCount = if (usingAltScreen) 0 else scrollback.size
        return TerminalSnapshot(
            lines = combined,
            scrollbackSize = scrollbackCount,
            cols = cols,
            rows = rows,
            cursorRow = scrollbackCount + cursorRow,
            cursorCol = cursorCol,
            cursorVisible = cursorVisible,
            applicationCursorKeys = applicationCursorKeys,
            bracketedPasteMode = bracketedPasteMode,
            title = windowTitle
        )
    }

    @Synchronized
    fun getVisibleText(): String {
        return activeScreen.joinToString("\n") { row ->
            row.joinToString("") { it.char.toString() }.trimEnd()
        }
    }
}

data class TerminalSnapshot(
    val lines: List<Array<TerminalCell>>,
    val scrollbackSize: Int,
    val cols: Int,
    val rows: Int,
    val cursorRow: Int,
    val cursorCol: Int,
    val cursorVisible: Boolean,
    val applicationCursorKeys: Boolean,
    val bracketedPasteMode: Boolean = false,
    val title: String
)
