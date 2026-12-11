package com.example.monitoring

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.schmizz.sshj.SSHClient
import java.util.concurrent.TimeUnit

data class DiskPartitionInfo(
    val filesystem: String,
    val mountPoint: String,
    val totalKb: Long,
    val usedKb: Long,
    val availableKb: Long,
    val usagePercent: Int
)

data class ProcessInfo(
    val pid: String,
    val user: String,
    val cpuPercent: String,
    val memPercent: String,
    val command: String
)

data class NetworkInterfaceInfo(
    val name: String,
    val state: String,
    val addresses: String
)

data class ServerTelemetry(
    val collectedAtMs: Long,
    val hostname: String,
    val osInfo: String,
    val kernelInfo: String,
    val uptimeText: String,
    val load1m: String,
    val load5m: String,
    val load15m: String,
    val cpuUsagePercent: Float?,
    val ramTotalMb: Long,
    val ramUsedMb: Long,
    val swapTotalMb: Long,
    val swapUsedMb: Long,
    val publicIp: String,
    val localIps: String,
    val partitions: List<DiskPartitionInfo>,
    val interfaces: List<NetworkInterfaceInfo>,
    val processes: List<ProcessInfo>
)

class ServerMonitoringService {

    suspend fun collectTelemetry(sshClient: SSHClient): Result<ServerTelemetry> = withContext(Dispatchers.IO) {
        runCatching {
            val script = """
                echo "===HOST==="; hostname 2>/dev/null || echo "unknown"
                echo "===OS==="; grep -E '^(PRETTY_NAME)=' /etc/os-release 2>/dev/null | head -n1 | cut -d= -f2- | tr -d '"' || uname -s
                echo "===UNAME==="; uname -srm 2>/dev/null
                echo "===UPTIME==="; (uptime -p 2>/dev/null || uptime 2>/dev/null)
                echo "===LOAD==="; cat /proc/loadavg 2>/dev/null || uptime 2>/dev/null
                echo "===CPU==="; awk '/^cpu /{u=$2+$4; t=$2+$4+$5; if(t>0) printf "%.1f\n", (u/t)*100}' /proc/stat 2>/dev/null || top -bn1 2>/dev/null | grep -i "Cpu(s)" | head -n1
                echo "===MEM==="; free -m 2>/dev/null
                echo "===DISK==="; df -kP 2>/dev/null | tail -n +2
                echo "===NET==="; ip -br addr 2>/dev/null || ifconfig -a 2>/dev/null | grep -E '^[a-zA-Z0-9]|inet '
                echo "===LOCALIP==="; hostname -I 2>/dev/null || echo ""
                echo "===PUBIP==="; (curl -s --max-time 2 https://checkip.amazonaws.com 2>/dev/null || wget -qO- --timeout=2 https://checkip.amazonaws.com 2>/dev/null || echo "")
                echo "===PS==="; ps -eo pid,user,pcpu,pmem,comm --sort=-pcpu 2>/dev/null | head -n 21 | tail -n +2
            """.trimIndent()

            val output = executeReadOnly(sshClient, script)
            parseTelemetryOutput(output)
        }
    }

    private fun executeReadOnly(sshClient: SSHClient, command: String): String {
        val session = sshClient.startSession()
        try {
            val cmd = session.exec(command)
            cmd.join(12, TimeUnit.SECONDS)
            return cmd.inputStream.bufferedReader().use { it.readText() }
        } finally {
            runCatching { session.close() }
        }
    }

    internal fun parseTelemetryOutput(raw: String): ServerTelemetry {
        val sections = splitSections(raw)
        val hostname = sections["HOST"]?.trim().orEmpty().ifEmpty { "Unknown" }
        val osInfo = sections["OS"]?.trim().orEmpty().ifEmpty { "Linux / POSIX" }
        val kernelInfo = sections["UNAME"]?.trim().orEmpty()
        val uptimeText = sections["UPTIME"]?.trim().orEmpty().ifEmpty { "Unavailable" }

        val loadParts = sections["LOAD"]?.trim()?.split(Regex("\\s+")).orEmpty()
        val load1m = loadParts.getOrNull(0) ?: "-"
        val load5m = loadParts.getOrNull(1) ?: "-"
        val load15m = loadParts.getOrNull(2) ?: "-"

        val cpuRaw = sections["CPU"]?.trim().orEmpty()
        val cpuPct = cpuRaw.toFloatOrNull() ?: parseTopCpu(cpuRaw)

        val memLines = sections["MEM"]?.lines().orEmpty()
        var ramTotal = 0L
        var ramUsed = 0L
        var swapTotal = 0L
        var swapUsed = 0L
        for (line in memLines) {
            val cols = line.trim().split(Regex("\\s+"))
            if (cols.firstOrNull()?.startsWith("Mem") == true && cols.size >= 3) {
                ramTotal = cols[1].toLongOrNull() ?: 0L
                ramUsed = cols[2].toLongOrNull() ?: 0L
            } else if (cols.firstOrNull()?.startsWith("Swap") == true && cols.size >= 3) {
                swapTotal = cols[1].toLongOrNull() ?: 0L
                swapUsed = cols[2].toLongOrNull() ?: 0L
            }
        }

        val partitions = sections["DISK"]?.lines().orEmpty()
            .mapNotNull { line ->
                val cols = line.trim().split(Regex("\\s+"))
                if (cols.size >= 6) {
                    val total = cols[1].toLongOrNull() ?: return@mapNotNull null
                    val used = cols[2].toLongOrNull() ?: 0L
                    val avail = cols[3].toLongOrNull() ?: 0L
                    val pct = cols[4].trimEnd('%').toIntOrNull() ?: 0
                    val mount = cols.drop(5).joinToString(" ")
                    if (mount.startsWith("/snap") || cols[0] == "tmpfs" && total == 0L) null
                    else DiskPartitionInfo(cols[0], mount, total, used, avail, pct)
                } else null
            }

        val interfaces = sections["NET"]?.lines().orEmpty()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val cols = line.trim().split(Regex("\\s+"))
                if (cols.size >= 2) {
                    NetworkInterfaceInfo(
                        name = cols[0],
                        state = cols[1],
                        addresses = cols.drop(2).joinToString(", ").ifEmpty { "-" }
                    )
                } else null
            }

        val processes = sections["PS"]?.lines().orEmpty()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val cols = line.trim().split(Regex("\\s+"), limit = 5)
                if (cols.size == 5) {
                    ProcessInfo(cols[0], cols[1], cols[2], cols[3], cols[4])
                } else null
            }

        return ServerTelemetry(
            collectedAtMs = System.currentTimeMillis(),
            hostname = hostname,
            osInfo = osInfo,
            kernelInfo = kernelInfo,
            uptimeText = uptimeText,
            load1m = load1m,
            load5m = load5m,
            load15m = load15m,
            cpuUsagePercent = cpuPct,
            ramTotalMb = ramTotal,
            ramUsedMb = ramUsed,
            swapTotalMb = swapTotal,
            swapUsedMb = swapUsed,
            publicIp = sections["PUBIP"]?.trim().orEmpty().ifEmpty { "Unavailable" },
            localIps = sections["LOCALIP"]?.trim().orEmpty().ifEmpty { "-" },
            partitions = partitions,
            interfaces = interfaces,
            processes = processes
        )
    }

    private fun parseTopCpu(line: String): Float? {
        val idleMatch = Regex("([0-9]+\\.?[0-9]*)\\s*id").find(line) ?: return null
        val idle = idleMatch.groupValues[1].toFloatOrNull() ?: return null
        return (100f - idle).coerceIn(0f, 100f)
    }

    private fun splitSections(raw: String): Map<String, String> {
        val map = mutableMapOf<String, StringBuilder>()
        var currentKey: String? = null
        for (line in raw.lines()) {
            if (line.startsWith("===") && line.endsWith("===")) {
                currentKey = line.removePrefix("===").removeSuffix("===")
                map[currentKey] = StringBuilder()
            } else if (currentKey != null) {
                map[currentKey]?.appendLine(line)
            }
        }
        return map.mapValues { it.value.toString() }
    }
}
