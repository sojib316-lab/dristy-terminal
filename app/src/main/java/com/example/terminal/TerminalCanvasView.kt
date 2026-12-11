package com.example.terminal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.CursorStyle
import com.example.data.local.TerminalThemeId
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.launch

@Composable
fun TerminalEmulatorView(
    snapshot: TerminalSnapshot,
    fontSizeSp: Float,
    themeId: TerminalThemeId,
    cursorStyle: CursorStyle,
    onSendInput: (String) -> Unit,
    onResize: (cols: Int, rows: Int) -> Unit,
    onCopyText: (String) -> Unit,
    onRequestPaste: () -> String?,
    modifier: Modifier = Modifier
) {
    val theme = remember(themeId) { TerminalColorPalettes.getTheme(themeId) }
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    var ctrlActive by remember { mutableStateOf(false) }
    var altActive by remember { mutableStateOf(false) }
    var selectionStartLine by remember { mutableStateOf<Int?>(null) }
    var selectionEndLine by remember { mutableStateOf<Int?>(null) }
    var selectionMode by remember { mutableStateOf(false) }

    // Sentinel IME buffer so backspace & predictive typing work smoothly
    val sentinel = " "
    var imeValue by remember {
        mutableStateOf(TextFieldValue(sentinel, selection = TextRange(1)))
    }

    val charStyle = remember(fontSizeSp) {
        TextStyle(
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * 1.32f).sp
        )
    }

    val cellMetrics = remember(fontSizeSp) {
        val measured = textMeasurer.measure(AnnotatedString("W"), style = charStyle)
        measured.size.width.coerceAtLeast(8) to measured.size.height.coerceAtLeast(16)
    }

    fun sendWithModifiers(raw: String) {
        if (raw.length == 1 && (ctrlActive || altActive)) {
            val ch = raw[0]
            var out = raw
            if (ctrlActive) {
                val upper = ch.uppercaseChar()
                if (upper in 'A'..'Z') {
                    out = ((upper.code - 'A'.code) + 1).toChar().toString()
                }
                ctrlActive = false
            }
            if (altActive) {
                out = "\u001b$out"
                altActive = false
            }
            onSendInput(out)
        } else {
            if (altActive && !raw.startsWith("\u001b")) {
                altActive = false
                onSendInput("\u001b$raw")
            } else {
                onSendInput(raw)
            }
        }
    }

    fun arrowSeq(letter: Char): String =
        if (snapshot.applicationCursorKeys) "\u001bO$letter" else "\u001b[$letter"

    // Auto-scroll to bottom when new output arrives unless user scrolled far up
    LaunchedEffect(snapshot.lines.size, snapshot.cursorRow) {
        val lastIdx = (snapshot.lines.size - 1).coerceAtLeast(0)
        val visibleInfo = listState.layoutInfo.visibleItemsInfo
        val lastVisible = visibleInfo.lastOrNull()?.index ?: 0
        if (lastIdx - lastVisible <= 6 || snapshot.lines.size <= snapshot.rows + 2) {
            listState.scrollToItem(lastIdx)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(theme.background)
            .imePadding()
    ) {
        // Hidden IME input bridge
        BasicTextField(
            value = imeValue,
            onValueChange = { next ->
                val newText = next.text
                if (newText.isEmpty()) {
                    // User tapped backspace against sentinel
                    onSendInput("\u007f")
                } else if (newText.length > sentinel.length) {
                    val inserted = if (newText.startsWith(sentinel)) {
                        newText.removePrefix(sentinel)
                    } else {
                        newText
                    }
                    if (inserted.isNotEmpty()) {
                        if (inserted == "\n") {
                            onSendInput("\r")
                        } else {
                            sendWithModifiers(inserted)
                        }
                    }
                }
                imeValue = TextFieldValue(sentinel, selection = TextRange(1))
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Send,
                autoCorrectEnabled = false
            ),
            keyboardActions = KeyboardActions(
                onSend = { onSendInput("\r") }
            ),
            cursorBrush = SolidColor(Color.Transparent),
            modifier = Modifier
                .size(1.dp)
                .alpha(0f)
                .focusRequester(focusRequester)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) {
                        when (event.key) {
                            Key.Enter -> {
                                onSendInput("\r")
                                true
                            }
                            Key.Backspace -> {
                                onSendInput("\u007f")
                                true
                            }
                            Key.Tab -> {
                                onSendInput("\t")
                                true
                            }
                            Key.Escape -> {
                                onSendInput("\u001b")
                                true
                            }
                            Key.DirectionUp -> {
                                onSendInput(arrowSeq('A'))
                                true
                            }
                            Key.DirectionDown -> {
                                onSendInput(arrowSeq('B'))
                                true
                            }
                            Key.DirectionRight -> {
                                onSendInput(arrowSeq('C'))
                                true
                            }
                            Key.DirectionLeft -> {
                                onSendInput(arrowSeq('D'))
                                true
                            }
                            Key.C -> if (event.isCtrlPressed) {
                                onSendInput("\u0003")
                                true
                            } else false
                            Key.D -> if (event.isCtrlPressed) {
                                onSendInput("\u0004")
                                true
                            } else false
                            Key.Z -> if (event.isCtrlPressed) {
                                onSendInput("\u001a")
                                true
                            } else false
                            else -> false
                        }
                    } else false
                }
        )

        // Selection bar when user activates line selection mode
        if (selectionMode) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (selectionStartLine == null) "Tap lines to select text"
                        else "Selected lines ${(selectionStartLine!! + 1)}..${(selectionEndLine ?: selectionStartLine!!) + 1}",
                        style = MaterialTheme.typography.labelSmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            onClick = {
                                val start = (selectionStartLine ?: 0).coerceIn(0, snapshot.lines.lastIndex)
                                val end = (selectionEndLine ?: start).coerceIn(start, snapshot.lines.lastIndex)
                                val copied = (start..end).joinToString("\n") { idx ->
                                    snapshot.lines[idx].joinToString("") { it.char.toString() }.trimEnd()
                                }
                                onCopyText(copied)
                                selectionMode = false
                                selectionStartLine = null
                                selectionEndLine = null
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = EmeraldPrimary
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(14.dp), tint = Color.Black)
                                Text("Copy", style = MaterialTheme.typography.labelSmall, color = Color.Black)
                            }
                        }
                        Surface(
                            onClick = {
                                selectionMode = false
                                selectionStartLine = null
                                selectionEndLine = null
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.outline
                        ) {
                            Text(
                                "Done",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        // Terminal Screen Viewport
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(selectionMode) {
                    detectTapGestures(
                        onTap = {
                            if (!selectionMode) {
                                focusRequester.requestFocus()
                                keyboardController?.show()
                            }
                        },
                        onLongPress = {
                            selectionMode = !selectionMode
                            selectionStartLine = null
                            selectionEndLine = null
                        }
                    )
                }
        ) {
            val horizontalPaddingPx = with(density) { 12.dp.toPx() }
            val availWidthPx = (constraints.maxWidth - horizontalPaddingPx).coerceAtLeast(100f)
            val availHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(100f)

            val computedCols = (availWidthPx / cellMetrics.first).toInt().coerceIn(20, 220)
            val computedRows = (availHeightPx / cellMetrics.second).toInt().coerceIn(6, 100)

            LaunchedEffect(computedCols, computedRows) {
                onResize(computedCols, computedRows)
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .testTag("terminal_output_list")
            ) {
                itemsIndexed(snapshot.lines) { lineIndex, cells ->
                    val isCursorLine = lineIndex == snapshot.cursorRow && snapshot.cursorVisible
                    val isSelectedLine = selectionMode && selectionStartLine != null && run {
                        val s = selectionStartLine!!
                        val e = selectionEndLine ?: s
                        lineIndex in minOf(s, e)..maxOf(s, e)
                    }

                    val annotated = remember(cells, isCursorLine, snapshot.cursorCol, cursorStyle, isSelectedLine, theme) {
                        buildAnnotatedLine(
                            cells = cells,
                            cursorCol = if (isCursorLine) snapshot.cursorCol else -1,
                            cursorStyle = cursorStyle,
                            isSelectedLine = isSelectedLine,
                            theme = theme
                        )
                    }

                    Text(
                        text = annotated,
                        style = charStyle,
                        softWrap = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (selectionMode) {
                                    Modifier.clickable {
                                        if (selectionStartLine == null) {
                                            selectionStartLine = lineIndex
                                            selectionEndLine = lineIndex
                                        } else {
                                            selectionEndLine = lineIndex
                                        }
                                    }
                                } else Modifier
                            )
                    )
                }
            }

            // Jump to bottom pill if scrolled into scrollback
            val showJumpBottom = remember(listState.firstVisibleItemIndex, snapshot.lines.size) {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                snapshot.lines.size - lastVisible > 8
            }
            if (showJumpBottom) {
                SmallFloatingActionButton(
                    onClick = {
                        scope.launch {
                            listState.scrollToItem((snapshot.lines.size - 1).coerceAtLeast(0))
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                ) {
                    Icon(Icons.Default.ArrowDownward, contentDescription = "Scroll to bottom")
                }
            }
        }

        // Custom Terminal Extra Keys Keyboard Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TermKeyButton("KB", active = false) {
                    focusRequester.requestFocus()
                    keyboardController?.show()
                }
                TermKeyButton("ESC", active = false) { onSendInput("\u001b") }
                TermKeyButton("TAB", active = false) { onSendInput("\t") }
                TermKeyButton("CTRL", active = ctrlActive) { ctrlActive = !ctrlActive }
                TermKeyButton("ALT", active = altActive) { altActive = !altActive }
                TermKeyButton("^C", active = false) { onSendInput("\u0003") }
                TermKeyButton("^D", active = false) { onSendInput("\u0004") }
                TermKeyButton("^Z", active = false) { onSendInput("\u001a") }
                TermKeyButton("←", active = false) { onSendInput(arrowSeq('D')) }
                TermKeyButton("↓", active = false) { onSendInput(arrowSeq('B')) }
                TermKeyButton("↑", active = false) { onSendInput(arrowSeq('A')) }
                TermKeyButton("→", active = false) { onSendInput(arrowSeq('C')) }
                TermKeyButton("HOME", active = false) { onSendInput("\u001b[H") }
                TermKeyButton("END", active = false) { onSendInput("\u001b[F") }
                TermKeyButton("PGUP", active = false) { onSendInput("\u001b[5~") }
                TermKeyButton("PGDN", active = false) { onSendInput("\u001b[6~") }
                TermKeyButton("DEL", active = false) { onSendInput("\u001b[3~") }
                TermKeyButton("|", active = false) { sendWithModifiers("|") }
                TermKeyButton("/", active = false) { sendWithModifiers("/") }
                TermKeyButton("~", active = false) { sendWithModifiers("~") }
                TermKeyButton("-", active = false) { sendWithModifiers("-") }
                TermKeyButton("SEL", active = selectionMode) {
                    selectionMode = !selectionMode
                    selectionStartLine = null
                    selectionEndLine = null
                }
                TermKeyButton("PASTE", active = false) {
                    val clip = onRequestPaste()
                    if (!clip.isNullOrEmpty()) {
                        if (snapshot.bracketedPasteMode) {
                            onSendInput("\u001b[200~$clip\u001b[201~")
                        } else {
                            onSendInput(clip)
                        }
                    }
                }
                TermKeyButton("RET", active = false) { onSendInput("\r") }
            }
        }
    }
}

@Composable
private fun TermKeyButton(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (active) EmeraldPrimary else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            1.dp,
            if (active) EmeraldPrimary else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier
            .height(38.dp)
            .testTag("term_key_${label.lowercase()}")
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 10.dp)
        ) {
            Text(
                text = label,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (active) Color.Black else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

private fun buildAnnotatedLine(
    cells: Array<TerminalCell>,
    cursorCol: Int,
    cursorStyle: CursorStyle,
    isSelectedLine: Boolean,
    theme: TerminalColorTheme
): AnnotatedString {
    return buildAnnotatedString {
        val lastNonSpace = cells.indexOfLast {
            it.char != ' ' || it.bgColor != TerminalCell.DEFAULT_BG || it.inverse
        }
        val renderLength = maxOf(lastNonSpace + 1, if (cursorCol >= 0) cursorCol + 1 else 0)
            .coerceAtMost(cells.size)

        for (col in 0 until renderLength) {
            val cell = cells[col]
            val isCursor = col == cursorCol
            var fg = TerminalColorPalettes.resolveColor(cell.fgColor, true, theme)
            var bg = TerminalColorPalettes.resolveColor(cell.bgColor, false, theme)

            if (cell.inverse) {
                val tmp = fg
                fg = if (bg == Color.Transparent) theme.background else bg
                bg = tmp
            }
            if (cell.dim) {
                fg = fg.copy(alpha = 0.65f)
            }
            if (isSelectedLine) {
                bg = theme.selectionBg
            }
            if (isCursor) {
                when (cursorStyle) {
                    CursorStyle.BLOCK -> {
                        bg = theme.cursor
                        fg = theme.background
                    }
                    CursorStyle.UNDERLINE -> {
                        // Rendered via underline decoration on cursor cell
                    }
                    CursorStyle.BAR -> {
                        bg = theme.cursor.copy(alpha = 0.45f)
                    }
                }
            }

            val span = SpanStyle(
                color = fg,
                background = bg,
                fontWeight = if (cell.bold) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (cell.italic) FontStyle.Italic else FontStyle.Normal,
                textDecoration = when {
                    cell.underline || (isCursor && cursorStyle == CursorStyle.UNDERLINE) -> TextDecoration.Underline
                    else -> TextDecoration.None
                }
            )
            pushStyle(span)
            append(cell.char)
            pop()
        }
    }
}
