package com.example

import com.example.ai.CommandRiskLevel
import com.example.ai.DangerCommandAnalyzer
import com.example.monitoring.ServerMonitoringService
import com.example.ssh.KeyInspectionResult
import com.example.ssh.SshKeyManager
import com.example.terminal.AnsiEscapeParser
import com.example.terminal.TerminalBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalAndSecurityUnitTest {

    @Test
    fun `ansi parser handles 16 256 rgb colors cursor moves and alt screen`() {
        val buffer = TerminalBuffer(initialCols = 40, initialRows = 10, maxScrollback = 100)
        val responses = mutableListOf<String>()
        val parser = AnsiEscapeParser(buffer, onDeviceResponse = { responses.add(it) })

        // Write colored text
        parser.feed("\u001b[1;32mOK\u001b[0m \u001b[38;5;196mERR\u001b[0m \u001b[38;2;16;185;129mRGB\u001b[0m")
        val snap = buffer.snapshotAllLines()
        assertEquals('O', snap.lines[0][0].char)
        assertTrue(snap.lines[0][0].bold)
        assertEquals(2, snap.lines[0][0].fgColor) // Green
        assertEquals(196, snap.lines[0][3].fgColor) // 256-color
        assertEquals(0x0110B981, snap.lines[0][7].fgColor) // 24-bit RGB

        // DSR cursor report
        parser.feed("\u001b[6n")
        assertEquals(listOf("\u001b[1;11R"), responses)

        // Alternate screen buffer preserves main screen
        parser.feed("\u001b[?1049hALT_CONTENT")
        assertTrue(buffer.getVisibleText().contains("ALT_CONTENT"))
        parser.feed("\u001b[?1049l")
        assertFalse(buffer.getVisibleText().contains("ALT_CONTENT"))
        assertTrue(buffer.getVisibleText().contains("OK ERR RGB"))
    }

    @Test
    fun `terminal scrollback retains history beyond viewport`() {
        val buffer = TerminalBuffer(initialCols = 20, initialRows = 4, maxScrollback = 50)
        val parser = AnsiEscapeParser(buffer)
        for (i in 1..10) {
            parser.feed("line-$i\r\n")
        }
        val snap = buffer.snapshotAllLines()
        assertTrue(snap.scrollbackSize >= 6)
        assertTrue(snap.lines.first().joinToString("") { it.char.toString() }.startsWith("line-1"))
    }

    @Test
    fun `ssh key manager detects rsa 4096 ed25519 and passphrase protection`() {
        val km = SshKeyManager()
        val rsa4096 = km.generateKeyPair("RSA_4096", passphrase = "secret")
        assertEquals("RSA", rsa4096.keyType)
        assertEquals(4096, rsa4096.bitLength)

        assertTrue(km.inspectKey(rsa4096.privateKeyContent, passphrase = null) is KeyInspectionResult.PassphraseRequired)
        assertTrue(km.inspectKey(rsa4096.privateKeyContent, passphrase = "wrong") is KeyInspectionResult.Invalid)
        assertTrue(km.inspectKey(rsa4096.privateKeyContent, passphrase = "secret") is KeyInspectionResult.Valid)

        val ed = km.generateKeyPair("ED25519")
        assertEquals("ED25519", ed.keyType)
        assertTrue(ed.fingerprintSha256.startsWith("SHA256:"))
    }

    @Test
    fun `danger command analyzer detects destructive commands and redacts secrets`() {
        assertEquals(CommandRiskLevel.DANGEROUS, DangerCommandAnalyzer.analyze("rm -rf /var/www").riskLevel)
        assertEquals(CommandRiskLevel.DANGEROUS, DangerCommandAnalyzer.analyze("DROP DATABASE prod;").riskLevel)
        assertEquals(CommandRiskLevel.CAUTION, DangerCommandAnalyzer.analyze("sudo systemctl restart nginx").riskLevel)
        assertEquals(CommandRiskLevel.SAFE, DangerCommandAnalyzer.analyze("df -h && free -m").riskLevel)

        val redacted = DangerCommandAnalyzer.redactSensitiveMaterial(
            "password=MySecret123\n-----BEGIN RSA PRIVATE KEY-----\nABC\n-----END RSA PRIVATE KEY-----"
        )
        assertFalse(redacted.contains("MySecret123"))
        assertFalse(redacted.contains("ABC"))
        assertTrue(redacted.contains("[REDACTED_PRIVATE_KEY]"))
    }

    @Test
    fun `server monitoring parser extracts real telemetry sections`() {
        val sample = """
            ===HOST===
            prod-ec2-01
            ===OS===
            Ubuntu 24.04 LTS
            ===UNAME===
            Linux 6.8.0-aws x86_64
            ===UPTIME===
            up 4 days, 2 hours
            ===LOAD===
            0.42 0.35 0.28 1/120 4512
            ===CPU===
            18.4
            ===MEM===
            Mem:           3920        1420        1800          12         700        2300
            Swap:          1024          64         960
            ===DISK===
            /dev/nvme0n1p1 51475068 12345678 39129390 24% /
            ===NET===
            eth0 UP 172.31.12.44/20
            ===LOCALIP===
            172.31.12.44
            ===PUBIP===
            54.120.11.9
            ===PS===
            1240 www-data 12.1 3.4 nginx
        """.trimIndent()

        val telemetry = ServerMonitoringService().parseTelemetryOutput(sample)
        assertEquals("prod-ec2-01", telemetry.hostname)
        assertEquals("Ubuntu 24.04 LTS", telemetry.osInfo)
        assertEquals(18.4f, telemetry.cpuUsagePercent)
        assertEquals(3920L, telemetry.ramTotalMb)
        assertEquals(1420L, telemetry.ramUsedMb)
        assertEquals("54.120.11.9", telemetry.publicIp)
        assertEquals(1, telemetry.partitions.size)
        assertEquals(24, telemetry.partitions.first().usagePercent)
        assertEquals("nginx", telemetry.processes.first().command)
    }
}
