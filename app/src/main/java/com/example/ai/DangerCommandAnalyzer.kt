package com.example.ai

enum class CommandRiskLevel {
    SAFE,
    CAUTION,
    DANGEROUS
}

data class CommandSafetyReport(
    val command: String,
    val riskLevel: CommandRiskLevel,
    val warningReason: String? = null
)

object DangerCommandAnalyzer {

    private val dangerousPatterns: List<Pair<Regex, String>> = listOf(
        Regex("""rm\s+(-[a-zA-Z]*[rf][a-zA-Z]*\s+)*(/\*?|~|\${'$'}HOME)\b""") to "Recursive deletion of root or home directory",
        Regex("""rm\s+-[a-zA-Z]*r[a-zA-Z]*f""") to "Force recursive file deletion (rm -rf)",
        Regex("""\bmkfs(\.\w+)?\b""") to "Formats a disk partition (destroys all data)",
        Regex("""\bdd\s+.*\bof=/dev/""") to "Raw block device write (can overwrite disk)",
        Regex(""":\(\)\s*\{\s*:\|:\s*&\s*\}\s*;:""") to "Fork bomb pattern",
        Regex("""\bchmod\s+(-R\s+)?777\s+/""") to "Sets world-writable permissions on system paths",
        Regex("""\b(shutdown|reboot|poweroff|halt|init\s+0|init\s+6)\b""") to "Shuts down or reboots the server",
        Regex("""\b(DROP\s+DATABASE|DROP\s+TABLE|TRUNCATE\s+TABLE)\b""", RegexOption.IGNORE_CASE) to "Destructive SQL database operation",
        Regex("""\biptables\s+-F\b|\bufw\s+disable\b""") to "Flushes or disables firewall rules",
        Regex("""\bsystemctl\s+(stop|disable)\s+(ssh|sshd)\b""") to "Stops SSH daemon — may lock you out of the server",
        Regex("""\b(curl|wget)\b.*\|\s*(sh|bash|zsh)\b""") to "Pipes remote script directly into shell execution",
        Regex(""">\s*/dev/(sd|nvme|vd|xvd)[a-z0-9]*""") to "Redirects output directly to raw storage device"
    )

    private val cautionPatterns: List<Pair<Regex, String>> = listOf(
        Regex("""\bsudo\b""") to "Executes with elevated root privileges",
        Regex("""\brm\b""") to "Deletes files or directories",
        Regex("""\bsystemctl\s+(restart|stop|reload)\b""") to "Restarts or stops a running system service",
        Regex("""\bkill\s+-9\b|\bkillall\b|\bpkill\b""") to "Force-terminates running processes",
        Regex("""\bdocker\s+(rm|rmi|system\s+prune|stop)\b""") to "Modifies or removes Docker containers/images",
        Regex("""\b(apt|yum|dnf)\s+(remove|purge|autoremove)\b""") to "Uninstalls system packages",
        Regex("""\b(chmod|chown)\b""") to "Changes file permissions or ownership"
    )

    fun analyze(command: String): CommandSafetyReport {
        val trimmed = command.trim()
        for ((regex, reason) in dangerousPatterns) {
            if (regex.containsMatchIn(trimmed)) {
                return CommandSafetyReport(trimmed, CommandRiskLevel.DANGEROUS, reason)
            }
        }
        for ((regex, reason) in cautionPatterns) {
            if (regex.containsMatchIn(trimmed)) {
                return CommandSafetyReport(trimmed, CommandRiskLevel.CAUTION, reason)
            }
        }
        return CommandSafetyReport(trimmed, CommandRiskLevel.SAFE, null)
    }

    /**
     * Redacts any accidental private key blocks or inline passwords before sending text to Gemini.
     */
    fun redactSensitiveMaterial(input: String): String {
        var sanitized = input.replace(
            Regex("""-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----[\s\S]*?-----END [A-Z0-9 ]*PRIVATE KEY-----"""),
            "[REDACTED_PRIVATE_KEY]"
        )
        sanitized = sanitized.replace(
            Regex("""PuTTY-User-Key-File-[0-9]+:[\s\S]*?(?=(\n\n|$))"""),
            "[REDACTED_PPK_KEY]"
        )
        sanitized = sanitized.replace(
            Regex("""(?i)(password|passwd|passphrase|secret|token|api_key)\s*[:=]\s*\S+"""),
            "$1=[REDACTED]"
        )
        return sanitized
    }

    fun extractCommandsFromMarkdown(markdown: String): List<CommandSafetyReport> {
        val blockRegex = Regex("```(?:bash|sh|shell|zsh)?\\s*\\n([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
        val commands = mutableListOf<String>()
        for (match in blockRegex.findAll(markdown)) {
            val block = match.groupValues[1].trim()
            if (block.isNotBlank()) {
                block.lines()
                    .map { it.trim() }
                    .filter { it.isNotBlank() && !it.startsWith("#") }
                    .forEach { line ->
                        val cleaned = line.removePrefix("$ ").trim()
                        if (cleaned.isNotBlank() && cleaned !in commands) {
                            commands.add(cleaned)
                        }
                    }
            }
        }
        return commands.map { analyze(it) }
    }
}
