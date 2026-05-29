package com.example.ui.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.database.AppDatabase
import com.example.data.database.Server
import com.example.data.database.ServerRepository
import com.example.data.database.ShortcutScript
import com.example.data.database.ShortcutScriptRepository
import com.example.network.SshManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class ServerViewModel(application: Application) : AndroidViewModel(application) {
    private val TAG = "ServerViewModel"

    private val db = AppDatabase.getDatabase(application)
    private val serverRepo = ServerRepository(db.serverDao())
    private val scriptRepo = ShortcutScriptRepository(db.shortcutScriptDao())

    // UI observables for servers and script snippets
    val serversList: StateFlow<List<Server>> = serverRepo.allServers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val scriptsList: StateFlow<List<ShortcutScript>> = scriptRepo.allScripts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Selected active server
    private val _selectedServer = MutableStateFlow<Server?>(null)
    val selectedServer: StateFlow<Server?> = _selectedServer.asStateFlow()

    // Real-time server monitoring metrics flow
    private val _metrics = MutableStateFlow<SshManager.ServerMetrics?>(null)
    val metrics: StateFlow<SshManager.ServerMetrics?> = _metrics.asStateFlow()

    // Monitoring status
    private val _isMonitoringLoading = MutableStateFlow(false)
    val isMonitoringLoading: StateFlow<Boolean> = _isMonitoringLoading.asStateFlow()

    private val _monitoringError = MutableStateFlow<String?>(null)
    val monitoringError: StateFlow<String?> = _monitoringError.asStateFlow()

    // Interactive terminal session states
    private var terminalSession: SshManager.InteractiveTerminalSession? = null
    private val _terminalOutput = MutableSharedFlow<String>(replay = 500, extraBufferCapacity = 1000)
    val terminalOutput: SharedFlow<String> = _terminalOutput.asSharedFlow()

    private val _isTerminalConnected = MutableStateFlow(false)
    val isTerminalConnected: StateFlow<Boolean> = _isTerminalConnected.asStateFlow()

    // Background metric polling job
    private var pollingJob: Job? = null

    init {
        // Populate default demo data and scripting shortcuts if empty on start
        populateDefaultDataIfEmpty()
    }

    private fun populateDefaultDataIfEmpty() {
        viewModelScope.launch(Dispatchers.IO) {
            // Check if scripts are empty, prepopulate useful ones
            scriptRepo.allScripts.first().let { currentList ->
                if (currentList.isEmpty()) {
                    val defaults = listOf(
                        ShortcutScript(name = "查看系统信息", script = "uname -a && cat /etc/os-release"),
                        ShortcutScript(name = "运行 Docker 状态", script = "docker ps -a --no-trunc"),
                        ShortcutScript(name = "查看磁盘空间", script = "df -h"),
                        ShortcutScript(name = "查看系统资源排行", script = "top -b -n 1 | head -n 20"),
                        ShortcutScript(name = "内存使用明细", script = "free -h"),
                        ShortcutScript(name = "测试公网延迟", script = "ping -c 4 baidu.com")
                    )
                    defaults.forEach { scriptRepo.insert(it) }
                }
            }
        }
    }

    // --- Database Operations ---
    fun addServer(server: Server) {
        viewModelScope.launch(Dispatchers.IO) {
            serverRepo.insert(server)
        }
    }

    fun updateServer(server: Server) {
        viewModelScope.launch(Dispatchers.IO) {
            serverRepo.update(server)
        }
    }

    fun deleteServer(server: Server) {
        viewModelScope.launch(Dispatchers.IO) {
            if (_selectedServer.value?.id == server.id) {
                stopMonitoring()
                _selectedServer.value = null
            }
            serverRepo.delete(server)
        }
    }

    fun addScript(script: ShortcutScript) {
        viewModelScope.launch(Dispatchers.IO) {
            scriptRepo.insert(script)
        }
    }

    fun deleteScript(script: ShortcutScript) {
        viewModelScope.launch(Dispatchers.IO) {
            scriptRepo.delete(script)
        }
    }

    // --- Active Server Selection & Real-Time Monitoring ---
    fun selectServer(server: Server?) {
        _selectedServer.value = server
        if (server != null) {
            startPollingMetrics(server)
        } else {
            stopMonitoring()
        }
    }

    private fun startPollingMetrics(server: Server) {
        pollingJob?.cancel()
        _metrics.value = null
        _monitoringError.value = null
        _isMonitoringLoading.value = true

        pollingJob = viewModelScope.launch(Dispatchers.IO) {
            while (selectedServer.value?.id == server.id) {
                try {
                    val freshMetrics = SshManager.fetchMetrics(server)
                    _metrics.value = freshMetrics
                    _monitoringError.value = null
                    _isMonitoringLoading.value = false
                } catch (e: Exception) {
                    Log.e(TAG, "Error fetching metrics for server: ${server.name}", e)
                    _monitoringError.value = "无法连接至服务器，请检查 SSH 配置与网络 (错误: ${e.localizedMessage ?: "连接超时"})"
                    _isMonitoringLoading.value = false
                }
                // Poll every 4 seconds to maintain smooth fluid glassmorphism widgets update
                delay(4000)
            }
        }
    }

    fun refreshMetricsManually() {
        val server = _selectedServer.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            _isMonitoringLoading.value = true
            try {
                val freshMetrics = SshManager.fetchMetrics(server)
                _metrics.value = freshMetrics
                _monitoringError.value = null
            } catch (e: Exception) {
                _monitoringError.value = "刷新失败: ${e.localizedMessage ?: "未知错误"}"
            } finally {
                _isMonitoringLoading.value = false
            }
        }
    }

    private fun stopMonitoring() {
        pollingJob?.cancel()
        pollingJob = null
        _metrics.value = null
        _isMonitoringLoading.value = false
    }

    // --- SSH Terminal Session Operations ---
    fun startTerminalSession(server: Server) {
        viewModelScope.launch(Dispatchers.IO) {
            // Disconnect old session if exists
            terminalSession?.disconnect()
            _isTerminalConnected.value = false

            _terminalOutput.emit("\r\n\u001b[1;33m正在初始化 SSH 连接到 ${server.name}...\u001b[0m\r\n")
            
            try {
                val session = SshManager.InteractiveTerminalSession(server, _terminalOutput)
                terminalSession = session
                session.connect()
                _isTerminalConnected.value = true
            } catch (e: Exception) {
                _isTerminalConnected.value = false
                _terminalOutput.emit("\r\n\u001b[1;31m[错误] SSH 终端连接失败。请稍后重试。\u001b[0m\r\n")
            }
        }
    }

    fun sendTerminalInput(input: String) {
        viewModelScope.launch(Dispatchers.IO) {
            terminalSession?.writeBytes(input.toByteArray())
        }
    }

    fun sendTerminalBytes(bytes: ByteArray) {
        viewModelScope.launch(Dispatchers.IO) {
            terminalSession?.writeBytes(bytes)
        }
    }

    fun closeTerminalSession() {
        terminalSession?.disconnect()
        terminalSession = null
        _isTerminalConnected.value = false
    }

    override fun onCleared() {
        super.onCleared()
        stopMonitoring()
        closeTerminalSession()
    }
}
