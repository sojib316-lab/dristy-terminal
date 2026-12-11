package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ai.AiTurnMessage
import com.example.ai.CommandRiskLevel
import com.example.ai.CommandSafetyReport
import com.example.data.local.AiLanguage
import com.example.ui.components.DristyCard
import com.example.ui.components.DristyTopBar
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun AiAssistantScreen(
    messages: List<AiTurnMessage>,
    streamingText: String?,
    isLoading: Boolean,
    language: AiLanguage,
    hasActiveTerminal: Boolean,
    onChangeLanguage: (AiLanguage) -> Unit,
    onSendPrompt: (prompt: String, includeServerContext: Boolean) -> Unit,
    onClearChat: () -> Unit,
    onCopyCommand: (String) -> Unit,
    onExecuteCommand: (CommandSafetyReport) -> Boolean,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var inputPrompt by remember { mutableStateOf("") }
    var includeContext by remember { mutableStateOf(true) }
    var pendingConfirmCommand by remember { mutableStateOf<CommandSafetyReport?>(null) }
    var feedbackBanner by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    val quickPrompts = remember(language) {
        when (language) {
            AiLanguage.BENGALI -> listOf(
                "উবুন্টুতে Nginx 502 Bad Gateway এরর কিভাবে ঠিক করবো?",
                "ডকারের সব বন্ধ কন্টেইনার ও অপ্রয়োজনীয় ইমেজ পরিষ্কার করার কমান্ড দাও",
                "লিনাক্সে কোন পোর্টে কোন সার্ভিস চলছে তা দেখার কমান্ড কী?"
            )
            else -> listOf(
                "Explain why Nginx returns 502 Bad Gateway & how to check logs",
                "Find the top 10 largest files taking disk space in /var",
                "Show Docker container logs and check why a container exited",
                "Generate safe UFW firewall rules for SSH, HTTP, and HTTPS"
            )
        }
    }

    LaunchedEffect(messages.size, streamingText) {
        val total = messages.size + (if (streamingText != null) 1 else 0)
        if (total > 0) listState.animateScrollToItem(total - 1)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            DristyTopBar(
                title = "AI Terminal Assistant",
                subtitle = "Zero-credential Gemini Linux & DevOps Ops",
                onBack = onBack,
                actions = {
                    if (messages.isNotEmpty()) {
                        IconButton(onClick = onClearChat) {
                            Icon(Icons.Default.Delete, contentDescription = "Clear chat")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            // Security Guarantee + Language Bar
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = EmeraldPrimary, modifier = Modifier.size(16.dp))
                        Text(
                            "SSH passwords & private keys are never sent to AI. Commands require your confirmation.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(AiLanguage.entries) { lang ->
                                FilterChip(
                                    selected = language == lang,
                                    onClick = { onChangeLanguage(lang) },
                                    label = {
                                        Text(
                                            when (lang) {
                                                AiLanguage.ENGLISH -> "English"
                                                AiLanguage.BENGALI -> "বাংলা"
                                                AiLanguage.BILINGUAL -> "EN + বাংলা"
                                            }
                                        )
                                    }
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Host Info", style = MaterialTheme.typography.labelSmall)
                            Spacer(Modifier.width(4.dp))
                            Switch(checked = includeContext, onCheckedChange = { includeContext = it })
                        }
                    }
                }
            }

            if (!feedbackBanner.isNullOrBlank()) {
                Surface(color = EmeraldPrimary.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(feedbackBanner!!, style = MaterialTheme.typography.bodySmall, color = EmeraldPrimary)
                        TextButton(onClick = { feedbackBanner = null }) { Text("OK") }
                    }
                }
            }

            // Messages or Starter Chips
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (messages.isEmpty() && streamingText == null) {
                    item {
                        DristyCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = EmeraldPrimary)
                                    Text("Ask in English or বাংলা", style = MaterialTheme.typography.titleMedium)
                                }
                                Text(
                                    "Translate natural language to shell commands, explain flags, diagnose Nginx/Apache/Docker logs, and check for destructive commands before running.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                quickPrompts.forEach { sample ->
                                    OutlinedButton(
                                        onClick = { onSendPrompt(sample, includeContext) },
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Text(sample, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth())
                                    }
                                }
                            }
                        }
                    }
                }

                items(messages, key = { it.id }) { turn ->
                    AiMessageBubble(
                        turn = turn,
                        hasActiveTerminal = hasActiveTerminal,
                        onCopyCommand = {
                            onCopyCommand(it)
                            feedbackBanner = "Copied command to clipboard"
                        },
                        onRequestExecute = { report ->
                            pendingConfirmCommand = report
                        }
                    )
                }

                if (streamingText != null) {
                    item(key = "streaming") {
                        DristyCard(borderColor = EmeraldPrimary, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                    Text("Dristy AI", style = MaterialTheme.typography.labelMedium, color = EmeraldPrimary)
                                }
                                if (streamingText.isNotEmpty()) {
                                    Text(streamingText, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }

            // Input Row
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = inputPrompt,
                        onValueChange = { inputPrompt = it },
                        placeholder = { Text("Ask command, paste error log, or write in বাংলা...") },
                        maxLines = 4,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ai_prompt_input")
                    )
                    Button(
                        onClick = {
                            val prompt = inputPrompt
                            inputPrompt = ""
                            onSendPrompt(prompt, includeContext)
                        },
                        enabled = inputPrompt.isNotBlank() && !isLoading,
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("ai_send_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send prompt")
                    }
                }
            }
        }
    }

    pendingConfirmCommand?.let { report ->
        val isDanger = report.riskLevel == CommandRiskLevel.DANGEROUS
        AlertDialog(
            onDismissRequest = { pendingConfirmCommand = null },
            icon = {
                Icon(
                    Icons.Default.Warning,
                    contentDescription = null,
                    tint = if (isDanger) CoralDanger else AmberWarning
                )
            },
            title = {
                Text(
                    when (report.riskLevel) {
                        CommandRiskLevel.DANGEROUS -> "DANGEROUS COMMAND WARNING"
                        CommandRiskLevel.CAUTION -> "Confirm Command Execution"
                        CommandRiskLevel.SAFE -> "Run Command in Terminal?"
                    },
                    color = if (isDanger) CoralDanger else MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!report.warningReason.isNullOrBlank()) {
                        Text(
                            text = "Safety Warning: ${report.warningReason}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isDanger) CoralDanger else AmberWarning,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Text(
                            text = report.command,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        )
                    }
                    if (!hasActiveTerminal) {
                        Text(
                            "No active SSH terminal session is connected. Connect a session first or copy the command.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CoralDanger
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val executed = onExecuteCommand(report)
                        feedbackBanner = if (executed) {
                            "Sent command to active SSH terminal"
                        } else {
                            "No active connected SSH session"
                        }
                        pendingConfirmCommand = null
                    },
                    enabled = hasActiveTerminal,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isDanger) CoralDanger else MaterialTheme.colorScheme.primary
                    )
                ) {
                    Text(if (isDanger) "I Understand, Execute" else "Execute in Terminal")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirmCommand = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AiMessageBubble(
    turn: AiTurnMessage,
    hasActiveTerminal: Boolean,
    onCopyCommand: (String) -> Unit,
    onRequestExecute: (CommandSafetyReport) -> Unit
) {
    val isUser = turn.role == "user"
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            color = when {
                turn.isError -> CoralDanger.copy(alpha = 0.14f)
                isUser -> EmeraldPrimary.copy(alpha = 0.18f)
                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
            },
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(
                1.dp,
                when {
                    turn.isError -> CoralDanger
                    isUser -> EmeraldPrimary.copy(alpha = 0.5f)
                    else -> MaterialTheme.colorScheme.outline
                }
            ),
            modifier = Modifier.fillMaxWidth(if (isUser) 0.86f else 1f)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isUser) "You" else "Dristy AI",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isUser) EmeraldPrimary else CyanAccent
                )
                Text(
                    text = turn.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (turn.isError) CoralDanger else MaterialTheme.colorScheme.onSurface
                )

                if (turn.suggestedCommands.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text("Extracted Commands (Review Before Running)", style = MaterialTheme.typography.labelSmall)
                    turn.suggestedCommands.forEach { report ->
                        val riskColor = when (report.riskLevel) {
                            CommandRiskLevel.SAFE -> EmeraldPrimary
                            CommandRiskLevel.CAUTION -> AmberWarning
                            CommandRiskLevel.DANGEROUS -> CoralDanger
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, riskColor.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatusPill(report.riskLevel.name, riskColor)
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        IconButton(
                                            onClick = { onCopyCommand(report.command) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy command", modifier = Modifier.size(16.dp))
                                        }
                                        Button(
                                            onClick = { onRequestExecute(report) },
                                            enabled = hasActiveTerminal,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier.height(32.dp)
                                        ) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Run", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                                Text(
                                    text = report.command,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall
                                )
                                if (!report.warningReason.isNullOrBlank()) {
                                    Text(
                                        text = report.warningReason,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = riskColor
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
