package com.example.monitoring

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.schmizz.sshj.SSHClient
import java.util.concurrent.TimeUnit

enum class ServerToolAction(
    val title: String,
    val subtitle: String,
    val command: String,
    val requiresConfirmation: Boolean,
    val confirmationMessage: String = ""
) {
    NGINX_STATUS(
        title = "Nginx Status & Config Test",
        subtitle = "Check nginx service & syntax",
        command = "(systemctl status nginx --no-pager -n 15 2>&1 || service nginx status 2>&1); echo '---'; nginx -t 2>&1",
        requiresConfirmation = false
    ),
    NGINX_RESTART(
        title = "Restart Nginx",
        subtitle = "Reload/restart nginx web server",
        command = "sudo systemctl restart nginx 2>&1 || systemctl restart nginx 2>&1",
        requiresConfirmation = true,
        confirmationMessage = "Restarting Nginx will briefly interrupt active HTTP connections. Continue?"
    ),
    APACHE_STATUS(
        title = "Apache Status",
        subtitle = "Inspect apache2 / httpd status",
        command = "systemctl status apache2 --no-pager -n 15 2>&1 || systemctl status httpd --no-pager -n 15 2>&1",
        requiresConfirmation = false
    ),
    APACHE_RESTART(
        title = "Restart Apache",
        subtitle = "Restart apache2 / httpd service",
        command = "(sudo systemctl restart apache2 2>&1 || sudo systemctl restart httpd 2>&1)",
        requiresConfirmation = true,
        confirmationMessage = "Restarting Apache will briefly drop active web requests. Continue?"
    ),
    PHP_VERSION(
        title = "PHP Version & Modules",
        subtitle = "Check installed PHP CLI & FPM",
        command = "php -v 2>&1; echo '---'; systemctl list-units --type=service --all 2>/dev/null | grep -i php || true",
        requiresConfirmation = false
    ),
    MYSQL_STATUS(
        title = "MySQL / MariaDB Status",
        subtitle = "Database service state",
        command = "systemctl status mysql --no-pager -n 15 2>&1 || systemctl status mariadb --no-pager -n 15 2>&1",
        requiresConfirmation = false
    ),
    POSTGRES_STATUS(
        title = "PostgreSQL Status",
        subtitle = "Inspect postgresql service",
        command = "systemctl status postgresql --no-pager -n 15 2>&1",
        requiresConfirmation = false
    ),
    DOCKER_CONTAINERS(
        title = "Docker Containers",
        subtitle = "List running & stopped containers",
        command = "docker ps -a --format 'table {{.ID}}\t{{.Names}}\t{{.Status}}\t{{.Ports}}' 2>&1",
        requiresConfirmation = false
    ),
    SERVICE_MANAGER(
        title = "Active Systemd Services",
        subtitle = "List running system units",
        command = "systemctl list-units --type=service --state=running --no-pager 2>&1 | head -n 45",
        requiresConfirmation = false
    ),
    SYSTEM_LOGS(
        title = "System Logs (Last 80 lines)",
        subtitle = "Inspect journalctl / syslog",
        command = "journalctl -n 80 --no-pager 2>/dev/null || tail -n 80 /var/log/syslog 2>/dev/null || tail -n 80 /var/log/messages 2>&1",
        requiresConfirmation = false
    ),
    DISK_CLEANUP_INSPECT(
        title = "Disk Usage & Cleanup Audit",
        subtitle = "Analyze /var/log, /tmp, apt & docker cache",
        command = "echo '=== Top /var/log ==='; du -sh /var/log/* 2>/dev/null | sort -hr | head -n 12; echo '=== /tmp ==='; du -sh /tmp 2>/dev/null; echo '=== Docker DF ==='; docker system df 2>/dev/null || true",
        requiresConfirmation = false
    ),
    DISK_CLEANUP_VACUUM_LOGS(
        title = "Vacuum Journal Logs (>7d)",
        subtitle = "Safely prune old systemd journal logs",
        command = "sudo journalctl --vacuum-time=7d 2>&1 || journalctl --vacuum-time=7d 2>&1",
        requiresConfirmation = true,
        confirmationMessage = "This will delete archived systemd journal logs older than 7 days. Continue?"
    )
}

class ServerToolsService {

    suspend fun runCommand(sshClient: SSHClient, command: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val session = sshClient.startSession()
                try {
                    val cmd = session.exec(command)
                    cmd.join(20, TimeUnit.SECONDS)
                    val stdout = cmd.inputStream.bufferedReader().use { it.readText() }
                    val stderr = cmd.errorStream.bufferedReader().use { it.readText() }
                    buildString {
                        if (stdout.isNotBlank()) append(stdout.trimEnd())
                        if (stderr.isNotBlank()) {
                            if (isNotEmpty()) append("\n")
                            append(stderr.trimEnd())
                        }
                        if (isEmpty()) append("(Command completed with no output; exit=${cmd.exitStatus})")
                    }
                } finally {
                    runCatching { session.close() }
                }
            }
        }

    suspend fun fetchDockerLogs(sshClient: SSHClient, containerNameOrId: String): Result<String> {
        val safeTarget = containerNameOrId.replace(Regex("[^a-zA-Z0-9_.-]"), "")
        require(safeTarget.isNotBlank()) { "Invalid container identifier" }
        return runCommand(sshClient, "docker logs --tail 100 $safeTarget 2>&1")
    }

    suspend fun checkGitStatus(sshClient: SSHClient, directoryPath: String): Result<String> {
        val safePath = directoryPath.replace("'", "'\\''")
        return runCommand(sshClient, "cd '$safePath' && git status 2>&1")
    }

    suspend fun killProcess(sshClient: SSHClient, pid: String): Result<String> {
        val numericPid = pid.filter { it.isDigit() }
        require(numericPid.isNotBlank()) { "Invalid PID" }
        return runCommand(sshClient, "kill -15 $numericPid 2>&1 || sudo kill -15 $numericPid 2>&1")
    }
}
