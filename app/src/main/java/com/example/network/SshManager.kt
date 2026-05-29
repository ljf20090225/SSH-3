package com.example.network

import android.util.Log
import com.example.data.database.Server
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.io.InputStreamReader
import java.io.BufferedReader
import java.util.Properties

object SshManager {
    private const val TAG = "SshManager"

    // Model representing server metrics parsed from the SSH script
    data class ServerMetrics(
        val osName: String = "Linux",
        val osVersion: String = "Ubuntu 22.04 LTS",
        val uptime: String = "up 12 mins",
        val cpuUsage: Float = 0f,
        val memUsed: Float = 0f,
        val memTotal: Float = 0f,
        val diskUsagePercent: Float = 0f,
        val netRxMb: Float = 0f,
        val netTxMb: Float = 0f,
        val dockerContainers: List<DockerContainer> = emptyList(),
        val isDockerInstalled: Boolean = false,
        val lastUpdate: Long = System.currentTimeMillis()
    )

    data class DockerContainer(
        val name: String,
        val status: String,
        val image: String,
        val isRunning: Boolean
    )

    // Run remote monitoring command on SSH Server
    suspend fun fetchMetrics(server: Server): ServerMetrics = withContext(Dispatchers.IO) {
        if (server.id == -1) {
            // Simulated server metrics
            return@withContext getSimulatedMetrics()
        }

        var session: Session? = null
        var channel: ChannelExec? = null
        try {
            val jsch = JSch()
            session = jsch.getSession(server.username, server.host, server.port)
            
            if (server.authType == "PASSWORD") {
                session.setPassword(server.passwordOrKey)
            } else {
                // If it is Key auth
                jsch.addIdentity("server_key", server.passwordOrKey.toByteArray(), null, null)
            }

            val config = Properties()
            config["StrictHostKeyChecking"] = "no"
            session.setConfig(config)
            session.connect(10000) // 10s connection timeout

            channel = session.openChannel("exec") as ChannelExec
            
            // Compiled script to query metrics in a single pass to optimize network latency
            val metricsCmd = """
                echo "===OS===" && (uname -s; cat /etc/os-release 2>/dev/null | grep "PRETTY_NAME" | cut -d'"' -f2 || echo "Linux")
                echo "===UPTIME===" && (uptime -p; uptime -s)
                echo "===CPU===" && (top -bn1 | grep "Cpu(s)" | sed "s/.*, *\([0-9.]*\)%* id.*/\1/" | awk '{print 100 - ${'$'}1}' 2>/dev/null || mpstat 1 1 | awk '/Average:/ {print 100 - ${'$'}NF}' || echo "0")
                echo "===MEM===" && free -m | awk 'NR==2{printf "%.1f/%.1f", ${'$'}3/1024, ${'$'}2/1024}'
                echo "===DISK===" && df -h / | awk 'NR==2{print ${'$'}5}' | sed 's/%//'
                echo "===NET===" && (cat /proc/net/dev | grep -E 'eth|en' | awk 'NR==1{printf "%.2f/%.2f", ${'$'}2/1024/1024, ${'$'}10/1024/1024}' || echo "0/0")
                echo "===DOCKER===" && (docker ps --format "{{.Names}}|{{.Status}}|{{.Image}}" 2>/dev/null || echo "not_installed")
            """.trimIndent()

            channel.setCommand(metricsCmd)
            channel.inputStream = null
            val inputStream = channel.inputStream
            channel.connect(5000)

            val reader = BufferedReader(InputStreamReader(inputStream))
            val lines = mutableListOf<String>()
            var line: String? = reader.readLine()
            while (line != null) {
                lines.add(line)
                line = reader.readLine()
            }

            return@withContext parseMetricsOutput(lines)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch remote metrics: ${e.message}", e)
            throw e
        } finally {
            try {
                channel?.disconnect()
                session?.disconnect()
            } catch (ex: Exception) {
                Log.e(TAG, "Error disconnecting ssh", ex)
            }
        }
    }

    private fun parseMetricsOutput(lines: List<String>): ServerMetrics {
        var currentSection = ""
        var osName = "Linux"
        var osVersion = ""
        var uptimeStr = ""
        var cpuUsage = 0f
        var memUsed = 0f
        var memTotal = 0f
        var diskUsage = 0f
        var netRx = 0f
        var netTx = 0f
        val dockerContainers = mutableListOf<DockerContainer>()
        var isDockerInstalled = false

        var index = 0
        while (index < lines.size) {
            val line = lines[index].trim()
            if (line.startsWith("===") && line.endsWith("===")) {
                currentSection = line
                index++
                continue
            }

            when (currentSection) {
                "===OS===" -> {
                    osName = line
                    if (index + 1 < lines.size && !lines[index + 1].startsWith("===")) {
                        osVersion = lines[index + 1].trim()
                        index++
                    }
                }
                "===UPTIME===" -> {
                    uptimeStr = line
                    if (index + 1 < lines.size && !lines[index + 1].startsWith("===")) {
                        val bootTime = lines[index + 1].trim()
                        uptimeStr = "$uptimeStr ($bootTime)"
                        index++
                    }
                }
                "===CPU===" -> {
                    cpuUsage = line.toFloatOrNull() ?: 0f
                }
                "===MEM===" -> {
                    val parts = line.split("/")
                    if (parts.size == 2) {
                        memUsed = parts[0].toFloatOrNull() ?: 0f
                        memTotal = parts[1].toFloatOrNull() ?: 1f
                    }
                }
                "===DISK===" -> {
                    diskUsage = line.toFloatOrNull() ?: 0f
                }
                "===NET===" -> {
                    val parts = line.split("/")
                    if (parts.size == 2) {
                        netRx = parts[0].toFloatOrNull() ?: 0f
                        netTx = parts[1].toFloatOrNull() ?: 0f
                    }
                }
                "===DOCKER===" -> {
                    if (line != "not_installed" && line.isNotEmpty()) {
                        isDockerInstalled = true
                        val parts = line.split("|")
                        if (parts.size >= 3) {
                            val containerName = parts[0]
                            val status = parts[1]
                            val image = parts[2]
                            val isRunning = status.startsWith("Up")
                            dockerContainers.add(DockerContainer(containerName, status, image, isRunning))
                        }
                    } else if (line == "not_installed") {
                        isDockerInstalled = false
                    }
                }
            }
            index++
        }

        return ServerMetrics(
            osName = osName,
            osVersion = osVersion.ifEmpty { "Debian/GNU Linux" },
            uptime = uptimeStr.ifEmpty { "在线中" },
            cpuUsage = cpuUsage.coerceIn(0f, 100f),
            memUsed = memUsed,
            memTotal = memTotal,
            diskUsagePercent = diskUsage.coerceIn(0f, 100f),
            netRxMb = netRx,
            netTxMb = netTx,
            dockerContainers = dockerContainers,
            isDockerInstalled = isDockerInstalled
        )
    }

    // Generate nice simulated metrics for mock environments
    private var simCpu = 12f
    private var simMemUsed = 1.4f
    private val simMemTotal = 8.0f
    private var simNetRx = 512.4f
    private var simNetTx = 128.6f

    private fun getSimulatedMetrics(): ServerMetrics {
        // Vary randomly to make it look active!
        simCpu = (simCpu + (-5..5).random()).coerceIn(4f, 85f)
        val devMem = (-1..1).random() * 0.05f
        simMemUsed = (simMemUsed + devMem).coerceIn(1.2f, 6.5f)
        simNetRx += (0..8).random() * 0.15f
        simNetTx += (0..5).random() * 0.08f

        val containers = listOf(
            DockerContainer("nginx-gateway", "Up 12 days", "nginx:alpine", true),
            DockerContainer("mysql-db-prod", "Up 4 days", "mysql:8.0", true),
            DockerContainer("redis-cache", "Up 2 weeks", "redis:latest", true),
            DockerContainer("express-backend", "Exited (1) 2 hours ago", "node:18", false),
            DockerContainer("prometheus", "Up 3 days", "prom/prometheus:latest", true)
        )

        return ServerMetrics(
            osName = "Linux (演示环境)",
            osVersion = "Ubuntu 24.04 LTS (Liquid Mock)",
            uptime = "up 5 days, 8 hours, 32 minutes",
            cpuUsage = simCpu,
            memUsed = Math.round(simMemUsed * 10f) / 10f,
            memTotal = simMemTotal,
            diskUsagePercent = 42.6f,
            netRxMb = Math.round(simNetRx * 10f) / 10f,
            netTxMb = Math.round(simNetTx * 10f) / 10f,
            dockerContainers = containers,
            isDockerInstalled = true
        )
    }

    // Interactive Terminal session container
    class InteractiveTerminalSession(
        private val server: Server,
        private val outputFlow: MutableSharedFlow<String>
    ) {
        private var session: Session? = null
        private var channel: ChannelShell? = null
        private var inputStream: InputStream? = null
        private var outputStream: OutputStream? = null
        private var isRunning = false
        private var thread: Thread? = null

        suspend fun connect() = withContext(Dispatchers.IO) {
            if (server.id == -1) {
                // Connect to a simulated local shell session
                isRunning = true
                outputFlow.emit("\r\n\u001b[1;36m[液态玻璃 SSH] 连接到本地演示沙箱端口...\u001b[0m\r\n")
                outputFlow.emit("\u001b[1;32m连接成功！\u001b[0m 欢迎来到模拟演示 Shell。在此输入命令，例如 'ls', 'help', 'top', 'docker'。\r\n\r\n")
                outputFlow.emit("ubuntu@liquid-glass-demo:~# ")
                return@withContext
            }

            try {
                val jsch = JSch()
                session = jsch.getSession(server.username, server.host, server.port)

                if (server.authType == "PASSWORD") {
                    session?.setPassword(server.passwordOrKey)
                } else {
                    jsch.addIdentity("terminal_key", server.passwordOrKey.toByteArray(), null, null)
                }

                val config = Properties()
                config["StrictHostKeyChecking"] = "no"
                session?.setConfig(config)
                session?.connect(10000)

                channel = session?.openChannel("shell") as ChannelShell
                inputStream = channel?.inputStream
                outputStream = channel?.outputStream

                // Request pty terminal options to look like standard ssh terminal
                channel?.setPty(true)
                channel?.setPtyType("xterm")
                channel?.connect(5000)

                isRunning = true
                thread = Thread {
                    val buffer = ByteArray(2048)
                    try {
                        while (isRunning) {
                            val available = inputStream?.available() ?: 0
                            if (available > 0) {
                                val read = inputStream?.read(buffer, 0, buffer.size) ?: -1
                                if (read > 0) {
                                    val text = String(buffer, 0, read)
                                    // Emit directly to Kotlin flow
                                    outputFlow.tryEmit(text)
                                }
                            } else {
                                Thread.sleep(30)
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error buffer reading console", e)
                        outputFlow.tryEmit("\r\n\u001b[1;31m[错误] 连接异常断开: ${e.message}\u001b[0m\r\n")
                    }
                }.apply { start() }

            } catch (e: Exception) {
                Log.e(TAG, "Interactive shell connection failure", e)
                outputFlow.emit("\r\n\u001b[1;31m[错误] 无法连接到服务器:\r\n${e.message}\u001b[0m\r\n")
                isRunning = false
                throw e
            }
        }

        suspend fun writeBytes(bytes: ByteArray) = withContext(Dispatchers.IO) {
            if (server.id == -1) {
                // Parse and echo simulated actions
                val commandString = String(bytes).trim()
                if (commandString.isNotEmpty()) {
                    // Quick simulated emulator loop
                    outputFlow.emit("$commandString\r\n")
                    handleSimulatedCommand(commandString)
                } else {
                    // Send newline/return or backspace/char echoing if typing characters
                    val singleChar = String(bytes)
                    if (singleChar == "\r" || singleChar == "\n") {
                        outputFlow.emit("\r\nubuntu@liquid-glass-demo:~# ")
                    } else if (bytes.isNotEmpty()) {
                        outputFlow.emit(singleChar)
                    }
                }
                return@withContext
            }

            try {
                outputStream?.write(bytes)
                outputStream?.flush()
            } catch (e: Exception) {
                Log.e(TAG, "Failed writing command input", e)
            }
        }

        private suspend fun handleSimulatedCommand(cmd: String) {
            when (cmd.lowercase().trim()) {
                "ls" -> {
                    outputFlow.emit("configs/  docker-compose.yml  logs/  nginx/  website/\r\n")
                    outputFlow.emit("-rw-r--r--  1 root root  178 May 12 10:24 README.md\r\n")
                    outputFlow.emit("-rwxr-xr-x  1 root root 1.4K May 18 19:15 deploy.sh\r\n")
                }
                "help" -> {
                    outputFlow.emit("可用模拟命令列表:\r\n")
                    outputFlow.emit("  ls     - 显示当前目录下的虚拟文件与目录\r\n")
                    outputFlow.emit("  top    - 查看实时的模拟进程 CPU 与内存排行\r\n")
                    outputFlow.emit("  free   - 显示当前的虚拟内存状态\r\n")
                    outputFlow.emit("  docker - 查看正在运行的虚拟 Docker 容器集合\r\n")
                    outputFlow.emit("  clear  - 清除终端输出内容\r\n")
                    outputFlow.emit("  help   - 显示本帮助信息\r\n")
                }
                "top", "htop" -> {
                    outputFlow.emit("PID USER      PR  NI    VIRT    RES    SHR S  %CPU  %MEM     TIME+ COMMAND\r\n")
                    outputFlow.emit("  1 root      20   0  114324  12410   8204 S   2.1   0.2   0:04.12 systemd\r\n")
                    outputFlow.emit("412 root      20   0  352120  42110  28410 S   4.5   0.8   1:12.33 nginx\r\n")
                    outputFlow.emit("890 root      20   0 1845120 312100  95110 S   8.2   3.8  24:18.15 mysqld\r\n")
                    outputFlow.emit("1204 user     20   0   14210   2310   1812 R   1.5   0.1   0:00.02 top\r\n")
                }
                "free" -> {
                    outputFlow.emit("               total        used        free      shared  buff/cache   available\r\n")
                    outputFlow.emit("Mem:            7980        3520        1210         180        3250        4280\r\n")
                    outputFlow.emit("Swap:           2048         120        1928\r\n")
                }
                "docker" -> {
                    outputFlow.emit("CONTAINER ID   IMAGE          COMMAND                  CREATED        STATUS         PORTS\r\n")
                    outputFlow.emit("8c9f5e6a12b3   nginx:alpine   \"/docker-entrypoint…\"   12 days ago    Up 12 days     0.0.0.0:80->80/tcp\r\n")
                    outputFlow.emit("3ff5a6e11b22   mysql:8.0      \"docker-entrypoint.s…\"   4 days ago     Up 4 days      127.0.0.1:3306->3306/tcp\r\n")
                    outputFlow.emit("a44b58e22c11   redis:latest   \"docker-entrypoint.s…\"   2 weeks ago    Up 2 weeks     6379/tcp\r\n")
                }
                "clear" -> {
                    outputFlow.emit("\u001b[H\u001b[2J") // ANSI clear screen code
                }
                else -> {
                    outputFlow.emit("bash: $cmd: 未找到此演示命令 (输入 'help' 获取所有模拟命令)\r\n")
                }
            }
            outputFlow.emit("\r\nubuntu@liquid-glass-demo:~# ")
        }

        fun disconnect() {
            isRunning = false
            thread?.interrupt()
            thread = null
            try {
                inputStream?.close()
                outputStream?.close()
                channel?.disconnect()
                session?.disconnect()
            } catch (e: Exception) {
                Log.e(TAG, "Error freeing interactive terminal resources", e)
            }
        }
    }
}
