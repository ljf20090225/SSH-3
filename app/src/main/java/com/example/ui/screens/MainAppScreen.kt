package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.database.Server
import com.example.data.database.ShortcutScript
import com.example.network.SshManager
import com.example.ui.viewmodel.ServerViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

// Beautiful Theme Colors for Our Fluid Liquid Glass Atmosphere
val GlassBg = Color(0x330A0A14)
val NeonCyan = Color(0xFF00FFF0)
val NeonOrchid = Color(0xFFFF00D4)
val NeonLime = Color(0xFF00FF87)
val SoftPink = Color(0xFFFF82D7)
val GlassBorder = Color(0x44FFFFFF)
val GlassTextDisabled = Color(0x88EEEEFF)

@Composable
fun MainAppScreen(
    viewModel: ServerViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var currentTab by remember { mutableStateOf(0) } // 0: Servers, 1: Monitor, 2: Terminal
    val selectedServer by viewModel.selectedServer.collectAsStateWithLifecycle()
    val servers by viewModel.serversList.collectAsStateWithLifecycle()
    val defaultMockServer = remember {
        Server(
            id = -1,
            name = "模拟演示服务器 (点击体验)",
            host = "demo.liquid-glass.box",
            port = 2222,
            username = "ubuntu",
            authType = "PASSWORD",
            passwordOrKey = "demo"
        )
    }

    // Modal Sheet / Dialog triggers
    var showAddServerDialog by remember { mutableStateOf(false) }
    var showEditServerDialog by remember { mutableStateOf(false) }
    var serverToEdit by remember { mutableStateOf<Server?>(null) }
    var showAddScriptDialog by remember { mutableStateOf(false) }

    val coroutineScope = rememberCoroutineScope()

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("main_container")
    ) {
        // 1. Beautiful Liquid Fluid Background Canvas with animated drifting circles
        LiquidGlassBackground()

        // 2. Main Scaffold Structure
        Scaffold(
            containerColor = Color.Transparent, // Flow background through scaffold
            topBar = {
                GlassTopAppBar(
                    title = {
                        Text(
                            text = "液态玻璃 SSH",
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.SansSerif,
                            fontSize = 20.sp,
                            color = Color.White
                        )
                    },
                    selectedServer = selectedServer,
                    onDeselect = {
                        viewModel.selectServer(null)
                    }
                )
            },
            bottomBar = {
                GlassNavigationBar(
                    currentTab = currentTab,
                    onTabSelected = { tab ->
                        if ((tab == 1 || tab == 2) && selectedServer == null) {
                            // If user tries to transition to monitor or terminal without a server
                            // auto-select the mock demo server to showcase capabilities.
                            viewModel.selectServer(defaultMockServer)
                            Toast.makeText(context, "已自动开启 模拟演示服务器 以展示高保真监控与终端", Toast.LENGTH_SHORT).show()
                        }
                        currentTab = tab
                        
                        // Handle starting console terminal instantly
                        if (tab == 2 && selectedServer != null) {
                            viewModel.startTerminalSession(selectedServer!!)
                        }
                    }
                )
            }
        ) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                Crossfade(targetState = currentTab, label = "tab_fade") { tab ->
                    when (tab) {
                        0 -> ServerDashboardScreen(
                            servers = listOf(defaultMockServer) + servers,
                            selectedServer = selectedServer,
                            onServerSelect = { server ->
                                viewModel.selectServer(server)
                                // Jump directly to metrics monitoring view on tap
                                currentTab = 1
                            },
                            onAddServerClick = { showAddServerDialog = true },
                            onEditServerClick = { server ->
                                serverToEdit = server
                                showEditServerDialog = true
                            },
                            onDeleteServerClick = { server ->
                                viewModel.deleteServer(server)
                                Toast.makeText(context, "${server.name} 已移除", Toast.LENGTH_SHORT).show()
                            },
                            viewModel = viewModel,
                            onAddScriptClick = { showAddScriptDialog = true }
                        )
                        1 -> LiveMonitorScreen(viewModel = viewModel)
                        2 -> InteractiveTerminalScreen(viewModel = viewModel)
                    }
                }
            }
        }

        // Add/Edit Dialog overlays
        if (showAddServerDialog) {
            ServerConfigDialog(
                title = "添加 SSH 虚拟或真实服务器",
                onDismiss = { showAddServerDialog = false },
                onSave = { name, host, port, user, auth, secret ->
                    viewModel.addServer(Server(name = name, host = host, port = port, username = user, authType = auth, passwordOrKey = secret))
                    showAddServerDialog = false
                    Toast.makeText(context, "远程主机 '$name' 已添加", Toast.LENGTH_SHORT).show()
                }
            )
        }

        if (showEditServerDialog && serverToEdit != null) {
            ServerConfigDialog(
                title = "修改服务器配置",
                server = serverToEdit,
                onDismiss = {
                    showEditServerDialog = false
                    serverToEdit = null
                },
                onSave = { name, host, port, user, auth, secret ->
                    viewModel.updateServer(serverToEdit!!.copy(name = name, host = host, port = port, username = user, authType = auth, passwordOrKey = secret))
                    showEditServerDialog = false
                    serverToEdit = null
                    Toast.makeText(context, "配置更新完成", Toast.LENGTH_SHORT).show()
                }
            )
        }

        if (showAddScriptDialog) {
            AddScriptDialog(
                onDismiss = { showAddScriptDialog = false },
                onSave = { name, script ->
                    viewModel.addScript(ShortcutScript(name = name, script = script))
                    showAddScriptDialog = false
                    Toast.makeText(context, "快捷脚本 '$name' 已创置", Toast.LENGTH_SHORT).show()
                }
            )
        }
    }
}

// --- Background Flowing Glowing Canvas ---
@Composable
fun LiquidGlassBackground() {
    val infiniteTransition = rememberInfiniteTransition(label = "liquid_flow")
    
    // Animate coordinates for multiple abstract organic orbs
    val cx1 by infiniteTransition.animateFloat(
        initialValue = 0.1f, targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(12000, easing = LinearOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ), label = "cx1"
    )
    val cy1 by infiniteTransition.animateFloat(
        initialValue = 0.2f, targetValue = 0.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(14000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ), label = "cy1"
    )

    val cx2 by infiniteTransition.animateFloat(
        initialValue = 0.8f, targetValue = 0.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(16000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ), label = "cx2"
    )
    val cy2 by infiniteTransition.animateFloat(
        initialValue = 0.9f, targetValue = 0.1f,
        animationSpec = infiniteRepeatable(
            animation = tween(10000, easing = LinearOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ), label = "cy2"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF040209)) // Space darkness base
            .drawBehind {
                // Drawing liquid glowing orbs on raw canvas
                val w = size.width
                val h = size.height

                // Orb 1: Indigo-Teal
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(NeonCyan.copy(alpha = 0.25f), Color.Transparent),
                        center = Offset(w * cx1, h * cy1),
                        radius = w * 0.6f
                    ),
                    radius = w * 0.6f,
                    center = Offset(w * cx1, h * cy1)
                )

                // Orb 2: Magenta-Pink
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(NeonOrchid.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(w * cx2, h * cy2),
                        radius = w * 0.65f
                    ),
                    radius = w * 0.65f,
                    center = Offset(w * cx2, h * cy2)
                )

                // Orb 3: Bottom ambient glow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(NeonLime.copy(alpha = 0.15f), Color.Transparent),
                        center = Offset(w * 0.5f, h * 0.9f),
                        radius = w * 0.5f
                    ),
                    radius = w * 0.5f,
                    center = Offset(w * 0.5f, h * 0.9f)
                )
            }
    )
}

// --- Glassmorphism Container Card ---
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    borderStrokeColor: Color = GlassBorder,
    backgroundAlpha: Float = 0.22f,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick)
                else Modifier
            ),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF0F0B21).copy(alpha = backgroundAlpha)
        ),
        border = BorderStroke(
            1.dp,
            Brush.linearGradient(
                colors = listOf(
                    borderStrokeColor,
                    borderStrokeColor.copy(alpha = 0.05f)
                )
            )
        ),
        content = content
    )
}

// --- Glass Top App Bar ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassTopAppBar(
    title: @Composable () -> Unit,
    selectedServer: Server?,
    onDeselect: () -> Unit
) {
    Surface(
        color = Color(0x3E0A0915),
        border = BorderStroke(
            0.dp,
            Brush.verticalGradient(
                colors = listOf(Color(0x22FFFFFF), Color.Transparent)
            )
        )
    ) {
        TopAppBar(
            modifier = Modifier.statusBarsPadding(),
            title = title,
            actions = {
                if (selectedServer != null) {
                    AssistChip(
                        onClick = onDeselect,
                        label = {
                            Text(
                                text = selectedServer.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = NeonCyan
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Computer,
                                contentDescription = "Active Server",
                                tint = NeonCyan,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Disconnect",
                                tint = Color.LightGray,
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = Color(0x5500FFEA),
                            labelColor = NeonCyan
                        ),
                        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                titleContentColor = Color.White
            )
        )
    }
}

// --- Glass Navigation Bar ---
@Composable
fun GlassNavigationBar(
    currentTab: Int,
    onTabSelected: (Int) -> Unit
) {
    Surface(
        color = Color(0x360A0A17),
        border = BorderStroke(1.dp, Brush.linearGradient(listOf(Color(0x1FEEEEFF), Color.Transparent)))
    ) {
        NavigationBar(
            containerColor = Color.Transparent,
            tonalElevation = 0.dp,
            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            NavigationBarItem(
                selected = currentTab == 0,
                onClick = { onTabSelected(0) },
                icon = { Icon(Icons.Rounded.Home, contentDescription = "主机仪表盘") },
                label = { Text("服务器", fontWeight = FontWeight.Medium) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = NeonCyan,
                    selectedTextColor = NeonCyan,
                    indicatorColor = Color(0x3500FFF0),
                    unselectedIconColor = GlassTextDisabled,
                    unselectedTextColor = GlassTextDisabled
                )
            )

            NavigationBarItem(
                selected = currentTab == 1,
                onClick = { onTabSelected(1) },
                icon = { Icon(Icons.Rounded.Leaderboard, contentDescription = "资源监控中心") },
                label = { Text("监控大盘", fontWeight = FontWeight.Medium) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = NeonOrchid,
                    selectedTextColor = NeonOrchid,
                    indicatorColor = Color(0x35FF00D4),
                    unselectedIconColor = GlassTextDisabled,
                    unselectedTextColor = GlassTextDisabled
                )
            )

            NavigationBarItem(
                selected = currentTab == 2,
                onClick = { onTabSelected(2) },
                icon = { Icon(Icons.Rounded.Terminal, contentDescription = "交互式虚拟终端") },
                label = { Text("快捷终端", fontWeight = FontWeight.Medium) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = NeonLime,
                    selectedTextColor = NeonLime,
                    indicatorColor = Color(0x3500FF87),
                    unselectedIconColor = GlassTextDisabled,
                    unselectedTextColor = GlassTextDisabled
                )
            )
        }
    }
}

// ==========================================
// SCREEN 1: SERVERS & DASHBOARD & SCRIPTS
// ==========================================
@Composable
fun ServerDashboardScreen(
    servers: List<Server>,
    selectedServer: Server?,
    onServerSelect: (Server) -> Unit,
    onAddServerClick: () -> Unit,
    onEditServerClick: (Server) -> Unit,
    onDeleteServerClick: (Server) -> Unit,
    viewModel: ServerViewModel,
    onAddScriptClick: () -> Unit
) {
    val scripts by viewModel.scriptsList.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Welcoming Card
        item {
            GlassCard(backgroundAlpha = 0.28f) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "玻璃质感监控终端 ✨",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "基于 ServerBox 极简拟物哲学。在液体磨砂玻璃面板下，流淌着实时的服务器遥测状态与快速 shell 操作，一击即达。",
                        fontSize = 13.sp,
                        color = Color.White.copy(alpha = 0.7f),
                        lineHeight = 18.sp
                    )
                }
            }
        }

        // Host Connection Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Computer,
                        contentDescription = "Server Settings",
                        tint = NeonCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "服务器连接集",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = Color.White
                    )
                }

                Button(
                    onClick = onAddServerClick,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0x5500FFEA),
                        contentColor = NeonCyan
                    ),
                    border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.5f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("add_server_btn")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("新增", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Host list items
        items(
            items = servers,
            key = { it.id }
        ) { server ->
            val isActive = selectedServer?.id == server.id
            val glowColor = if (server.id == -1) SoftPink else NeonCyan

            GlassCard(
                borderStrokeColor = if (isActive) glowColor else GlassBorder,
                backgroundAlpha = if (isActive) 0.35f else 0.16f,
                onClick = { onServerSelect(server) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (server.id == -1) SoftPink else NeonLime)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = server.name,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${server.username}@${server.host}:${server.port}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.55f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (server.id != -1) { // Cannot edit/delete the static mock visual sandbox
                            IconButton(
                                onClick = { onEditServerClick(server) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Edit Host",
                                    tint = Color.LightGray.copy(alpha = 0.8f),
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            IconButton(
                                onClick = { onDeleteServerClick(server) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = "Remove Host",
                                    tint = NeonOrchid.copy(alpha = 0.8f),
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        } else {
                            Text(
                                text = "免配置体验",
                                fontSize = 11.sp,
                                color = SoftPink,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .background(SoftPink.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }

        // Script snippet headers
        item {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.List,
                        contentDescription = "Snippets List",
                        tint = NeonOrchid,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "快捷脚本（随手测）",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = Color.White
                    )
                }

                Button(
                    onClick = onAddScriptClick,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0x44FF00D4),
                        contentColor = NeonOrchid
                    ),
                    border = BorderStroke(1.dp, NeonOrchid.copy(alpha = 0.5f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add Script", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("创置", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Script listings
        if (scripts.isEmpty()) {
            item {
                Text(
                    text = "暂无自定义脚本，点击右上角创置您的第一个快捷脚本。",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.5f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                )
            }
        } else {
            items(
                items = scripts,
                key = { it.id }
            ) { scriptItem ->
                GlassCard(
                    backgroundAlpha = 0.12f
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1.0f)) {
                            Text(
                                text = scriptItem.name,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = scriptItem.script,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = GlassTextDisabled,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        IconButton(
                            onClick = { viewModel.deleteScript(scriptItem) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = "Delete snippet",
                                tint = NeonOrchid.copy(alpha = 0.6f),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// ==========================================
// SCREEN 2: MONITOR AGENT STATUS (METER VIEWS)
// ==========================================
@Composable
fun LiveMonitorScreen(viewModel: ServerViewModel) {
    val server by viewModel.selectedServer.collectAsStateWithLifecycle()
    val metrics by viewModel.metrics.collectAsStateWithLifecycle()
    val isLoading by viewModel.isMonitoringLoading.collectAsStateWithLifecycle()
    val error by viewModel.monitoringError.collectAsStateWithLifecycle()

    if (server == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Rounded.DeveloperBoard,
                contentDescription = "Empty",
                tint = NeonCyan.copy(alpha = 0.4f),
                modifier = Modifier.size(64.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "未选中监控主机",
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "请先在服务器主页添加或选择一台服务器连接，即可开始观察实时的液态磨砂遥测视图。",
                fontSize = 13.sp,
                color = GlassTextDisabled,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    if (isLoading && metrics == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = NeonCyan)
                Spacer(modifier = Modifier.height(16.dp))
                Text("正在唤醒探针, 建立通信通道...", color = Color.White, fontSize = 13.sp)
            }
        }
        return
    }

    if (error != null && metrics == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            GlassCard(borderStrokeColor = NeonOrchid) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = "Error",
                        tint = NeonOrchid,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "SSH 监测连接失败",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = error ?: "无法获取详细信息",
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 16.sp
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { viewModel.refreshMetricsManually() },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0x3EFFFFFF)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("重新连接刷新", color = Color.White, fontSize = 12.sp)
                    }
                }
            }
        }
        return
    }

    metrics?.let { m ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Server Identity
            item {
                GlassCard(backgroundAlpha = 0.28f) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = "Server type",
                            tint = NeonCyan,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1.0f)) {
                            Text(
                                text = m.osVersion,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.AccessTime,
                                    contentDescription = "Uptime",
                                    tint = NeonLime,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "运行时间: ${m.uptime}",
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.6f)
                                )
                            }
                        }

                        IconButton(onClick = { viewModel.refreshMetricsManually() }) {
                            Icon(
                                imageVector = Icons.Rounded.Sync,
                                contentDescription = "Manual Refresh",
                                tint = NeonCyan
                            )
                        }
                    }
                }
            }

            // Ring Progress Gauges (CPU and Memory Side by Side)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        CircularProgressGauge(
                            percentage = m.cpuUsage / 100f,
                            title = "CPU 使用率",
                            info = "${m.cpuUsage.toInt()}%",
                            color = NeonCyan
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        val percentage = if (m.memTotal > 0) m.memUsed / m.memTotal else 0f
                        CircularProgressGauge(
                            percentage = percentage,
                            title = "内存状态",
                            info = "${m.memUsed}/${m.memTotal}G",
                            color = NeonOrchid
                        )
                    }
                }
            }

            // Disk Usage Linear Bar
            item {
                GlassCard(backgroundAlpha = 0.16f) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Storage,
                                    contentDescription = "Disk",
                                    tint = NeonLime,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("磁盘卷主目录 (/) 使用率", fontSize = 13.sp, color = Color.White)
                            }
                            Text(
                                text = "${m.diskUsagePercent.toInt()}%",
                                fontSize = 13.sp,
                                color = NeonLime,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF231C3C))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(m.diskUsagePercent / 100f)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(NeonLime.copy(alpha = 0.5f), NeonLime)
                                        )
                                    )
                            )
                        }
                    }
                }
            }

            // Realtime Network
            item {
                GlassCard(backgroundAlpha = 0.16f) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.SwapVert,
                                contentDescription = "Network",
                                tint = SoftPink,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("总网络吞吐流量统计 (RX/TX)", fontSize = 13.sp, color = Color.White)
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(horizontalAlignment = Alignment.End) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowDownward,
                                        contentDescription = "Down",
                                        tint = SoftPink,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Text(
                                        text = "${m.netRxMb} MB",
                                        fontSize = 12.sp,
                                        color = SoftPink,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowUpward,
                                        contentDescription = "Up",
                                        tint = Color.LightGray,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Text(
                                        text = "${m.netTxMb} MB",
                                        fontSize = 12.sp,
                                        color = Color.LightGray,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Docker monitoring containers list
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Apps,
                        contentDescription = "Docker Containers",
                        tint = NeonCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Docker 运行中容器 (${m.dockerContainers.size})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = Color.White
                    )
                }
            }

            if (!m.isDockerInstalled) {
                item {
                    GlassCard(backgroundAlpha = 0.12f) {
                        Text(
                            text = "未在服务器中检测到 Docker 程序或无权限通信守护进程。",
                            fontSize = 12.sp,
                            color = Color.LightGray.copy(alpha = 0.6f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        )
                    }
                }
            } else {
                items(
                    items = m.dockerContainers,
                    key = { it.name }
                ) { cont ->
                    GlassCard(
                        borderStrokeColor = if (cont.isRunning) NeonLime.copy(alpha = 0.3f) else Color(0x22FFFFFF),
                        backgroundAlpha = 0.1f
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1.0f)) {
                                Text(
                                    text = cont.name,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "镜像: ${cont.image}",
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.5f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (cont.isRunning) NeonLime.copy(alpha = 0.12f)
                                        else OrangeRed.copy(alpha = 0.15f)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (cont.isRunning) "已启动" else "已退出",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (cont.isRunning) NeonLime else OrangeRed
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

val OrangeRed = Color(0xFFFF5252)

// --- Custom Circular Dial Gauge Drawing on Canvas ---
@Composable
fun CircularProgressGauge(
    percentage: Float,
    title: String,
    info: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    // Elegant floating dial gauge using brush transitions
    val animatedPercent by animateFloatAsState(
        targetValue = percentage,
        animationSpec = tween(1200, easing = LinearOutSlowInEasing),
        label = "percentage_wheel"
    )

    GlassCard(
        modifier = modifier.aspectRatio(1.0f),
        backgroundAlpha = 0.16f
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val canvasSize = size.width.coerceAtMost(size.height)
                    val strokeWidth = 10.dp.toPx()
                    val radius = (canvasSize - strokeWidth) / 2f
                    
                    // Main Background Ring Track
                    drawCircle(
                        color = Color(0xFF1E173C),
                        radius = radius,
                        style = Stroke(width = strokeWidth)
                    )

                    // Glow effect arc layered on top
                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(color.copy(alpha = 0.3f), color, color.copy(alpha = 0.3f))
                        ),
                        startAngle = -90f,
                        sweepAngle = animatedPercent * 360f,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }

                // Inner Stats Label
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = info,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White
                    )
                }
            }
            
            Text(
                text = title,
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.7f),
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }
    }
}

// ==========================================
// SCREEN 3: HIGH FIDELITY INTERACTIVE TERMINAL
// ==========================================
@Composable
fun InteractiveTerminalScreen(viewModel: ServerViewModel) {
    val server by viewModel.selectedServer.collectAsStateWithLifecycle()
    val isConnected by viewModel.isTerminalConnected.collectAsStateWithLifecycle()
    val scripts by viewModel.scriptsList.collectAsStateWithLifecycle()

    var inputTxt by remember { mutableStateOf("") }
    val terminalOutputLines = remember { mutableStateListOf<String>() }
    val coroutineScope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    // Listening into terminal connection stream flow
    LaunchedEffect(server) {
        terminalOutputLines.clear()
        if (server != null) {
            viewModel.terminalOutput.collectLatest { text ->
                // Clean and split lines for list displaying or simple flow display
                terminalOutputLines.add(text)
                // Always scroll to end as new logs land
                scrollState.animateScrollTo(scrollState.maxValue)
            }
        }
    }

    if (server == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Rounded.Terminal,
                contentDescription = "Empty Console",
                tint = NeonLime.copy(alpha = 0.4f),
                modifier = Modifier.size(64.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "未选中连接终端",
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "请在服务器页签选择对应的远端环境或一键体验本地的演示模拟终端沙盒。",
                fontSize = 13.sp,
                color = GlassTextDisabled,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        // Quick Shell Snippets Row
        Text(
            text = "✨ 快捷指令一击即发:",
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.7f),
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 6.dp)
        )
        
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Include automatic general commands
            val commonShortcuts = listOf(
                "ls" to "ls",
                "df -h" to "df -h",
                "htop" to "top",
                "内存" to "free",
                "Docker" to "docker",
                "Clear" to "clear"
            )

            // Combine saved snippets database with standard terminal shortcuts
            val combined = commonShortcuts.map { ShortcutScript(name = it.first, script = it.second) } + scripts
            
            combined.forEach { scriptItem ->
                AssistChip(
                    onClick = {
                        if (scriptItem.script.equals("clear", ignoreCase = true)) {
                            terminalOutputLines.clear()
                            if (server?.id == -1) {
                                viewModel.sendTerminalInput("clear")
                            }
                        } else {
                            viewModel.sendTerminalInput(scriptItem.script + "\r")
                        }
                    },
                    label = { Text(scriptItem.name, fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = Color(0x3B3AE47C),
                        labelColor = NeonLime
                    ),
                    border = BorderStroke(1.dp, NeonLime.copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(10.dp)
                )
            }
        }

        // Frosted terminal monitor screen
        GlassCard(
            modifier = Modifier
                .weight(1.0f)
                .fillMaxWidth(),
            backgroundAlpha = 0.32f
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp)
            ) {
                // Header showing connection status bar
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (isConnected || server?.id == -1) NeonLime else SoftPink)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${server?.name} (交互Shell Console)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.LightGray
                        )
                    }

                    Row {
                        IconButton(
                            onClick = {
                                terminalOutputLines.clear()
                                viewModel.startTerminalSession(server!!)
                            },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Restart Shell",
                                tint = NeonCyan,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                // Terminal scroll panel
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                ) {
                    val terminalOutputText = terminalOutputLines.joinToString("")
                    
                    Text(
                        text = buildAnnotatedAnsiString(terminalOutputText),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = Color(0xFF00FF66), // Retro matrix terminal green
                        lineHeight = 16.sp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Custom keyboard overlay row for mobile developers
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val quickKeys = listOf(
                        "Tab" to byteArrayOf(9),
                        "Ctrl+C" to byteArrayOf(3),
                        "ESC" to byteArrayOf(27),
                        "↑" to byteArrayOf(27, 91, 65), // Esc[A
                        "↓" to byteArrayOf(27, 91, 66), // Esc[B
                        "Reboot" to "reboot\r".toByteArray()
                    )

                    quickKeys.forEach { key ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF2C2556))
                                .clickable {
                                    if (key.first == "Ctrl+C" && server?.id == -1) {
                                        terminalOutputLines.add("^C\r\nubuntu@liquid-glass-demo:~# ")
                                    } else {
                                        viewModel.sendTerminalBytes(key.second)
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = key.first,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Input console text box
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextField(
                        value = inputTxt,
                        onValueChange = { inputTxt = it },
                        modifier = Modifier
                            .weight(1.0f)
                            .testTag("terminal_input"),
                        placeholder = { Text("输入 shell 命令...", fontSize = 13.sp, color = Color.Gray) },
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            color = Color.White
                        ),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color(0x3B0E091D),
                            unfocusedContainerColor = Color(0x3B0E091D),
                            focusedIndicatorColor = NeonLime,
                            unfocusedIndicatorColor = Color.Transparent,
                            cursorColor = NeonLime
                        ),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text)
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    IconButton(
                        onClick = {
                            if (inputTxt.isNotEmpty()) {
                                viewModel.sendTerminalInput(inputTxt + "\r")
                                inputTxt = ""
                            }
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF3AE47C))
                            .size(46.dp)
                            .testTag("terminal_send_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Send,
                            contentDescription = "Send command",
                            tint = Color.Black,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

// Simple ANSI color parsing utility for elegant terminal logs representation
fun buildAnnotatedAnsiString(text: String): androidx.compose.ui.text.AnnotatedString {
    val cleanText = text.replace("\r", "") // Purge cr
    
    return buildAnnotatedString {
        var index = 0
        while (index < cleanText.length) {
            val nextEsc = cleanText.indexOf("\u001b[", index)
            if (nextEsc == -1) {
                append(cleanText.substring(index))
                break
            }
            append(cleanText.substring(index, nextEsc))
            
            val mIndex = cleanText.indexOf('m', nextEsc)
            if (mIndex == -1) {
                append(cleanText.substring(nextEsc))
                break
            }
            
            val params = cleanText.substring(nextEsc + 2, mIndex)
            val style = parseAnsiParams(params)
            
            val nextReset = cleanText.indexOf("\u001b[0m", mIndex)
            if (nextReset == -1) {
                withStyle(style) {
                    append(cleanText.substring(mIndex + 1))
                }
                break
            }
            
            withStyle(style) {
                append(cleanText.substring(mIndex + 1, nextReset))
            }
            
            index = nextReset + 4
        }
    }
}

private fun parseAnsiParams(params: String): SpanStyle {
    // 1;36m, 1;32m, 1;31m, etc.
    val codes = params.split(';')
    var color = Color(0xFF00FF66) // Default terminal matrix green
    var fontWeight = FontWeight.Normal

    for (code in codes) {
        when (code.trim()) {
            "1" -> fontWeight = FontWeight.Bold
            "31" -> color = Color(0xFFFF5252) // Red
            "32" -> color = Color(0xFF00FF87) // neon green
            "33" -> color = Color(0xFFFFC107) // Amber/Yellow
            "34" -> color = Color(0xFF536DFE) // Blue
            "35" -> color = Color(0xFFFF4081) // Pink/Magenta
            "36" -> color = Color(0xFF00FFF0) // Cyan
            "37" -> color = Color.White
        }
    }
    return SpanStyle(color = color, fontWeight = fontWeight)
}

// ==========================================
// CONFIG OVERLAYS & SHEETS
// ==========================================
@Composable
fun ServerConfigDialog(
    title: String,
    server: Server? = null,
    onDismiss: () -> Unit,
    onSave: (name: String, host: String, port: Int, user: String, auth: String, secret: String) -> Unit
) {
    var name by remember { mutableStateOf(server?.name ?: "") }
    var host by remember { mutableStateOf(server?.host ?: "") }
    var portTxt by remember { mutableStateOf(server?.port?.toString() ?: "22") }
    var user by remember { mutableStateOf(server?.username ?: "root") }
    var authType by remember { mutableStateOf(server?.authType ?: "PASSWORD") } // "PASSWORD" or "KEY"
    var passwordOrKey by remember { mutableStateOf(server?.passwordOrKey ?: "") }

    var passwordVisible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = Color(0xFF14112E),
        modifier = Modifier.border(1.dp, GlassBorder, RoundedCornerShape(24.dp)),
        title = {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("连接别名称 (例如: 业务节点)") },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color(0x23FFFFFF),
                        unfocusedContainerColor = Color(0x23FFFFFF),
                        focusedLabelColor = NeonCyan,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("config_name_input")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("主机地址/IP") },
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color(0x23FFFFFF),
                            unfocusedContainerColor = Color(0x23FFFFFF),
                            focusedLabelColor = NeonCyan,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.weight(1f).testTag("config_host_input")
                    )

                    OutlinedTextField(
                        value = portTxt,
                        onValueChange = { portTxt = it },
                        label = { Text("端口") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color(0x23FFFFFF),
                            unfocusedContainerColor = Color(0x23FFFFFF),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.width(80.dp).testTag("config_port_input")
                    )
                }

                OutlinedTextField(
                    value = user,
                    onValueChange = { user = it },
                    label = { Text("登入账户) 用户名") },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color(0x23FFFFFF),
                        unfocusedContainerColor = Color(0x23FFFFFF),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("config_user_input")
                )

                // Authentication Select Toggle Buttons
                Text("验证登陆凭据方式:", fontSize = 11.sp, color = GlassTextDisabled)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { authType = "PASSWORD" },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (authType == "PASSWORD") Color(0xFF00FFEA).copy(alpha = 0.3f) else Color(0x23FFFFFF)
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("基于账户/暗号密码", fontSize = 11.sp, color = if (authType == "PASSWORD") NeonCyan else Color.White)
                    }

                    Button(
                        onClick = { authType = "KEY" },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (authType == "KEY") Color(0xFF00FFEA).copy(alpha = 0.3f) else Color(0x23FFFFFF)
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("基于 SSH 私钥密钥", fontSize = 11.sp, color = if (authType == "KEY") NeonCyan else Color.White)
                    }
                }

                OutlinedTextField(
                    value = passwordOrKey,
                    onValueChange = { passwordOrKey = it },
                    label = { Text(if (authType == "PASSWORD") "连接密码密码" else "PEM/RSA 私钥文本") },
                    visualTransformation = if (authType == "PASSWORD" && !passwordVisible) PasswordVisualTransformation() else VisualTransformation.None,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color(0x23FFFFFF),
                        unfocusedContainerColor = Color(0x23FFFFFF),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    trailingIcon = {
                        if (authType == "PASSWORD") {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Toggle password visibility",
                                    tint = Color.LightGray
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (authType == "PASSWORD") 56.dp else 120.dp)
                        .testTag("config_secret_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotEmpty() && host.isNotEmpty() && user.isNotEmpty()) {
                        val finalPort = portTxt.toIntOrNull() ?: 22
                        onSave(name, host, finalPort, user, authType, passwordOrKey)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("save_config_btn")
            ) {
                Text("完成创置保存", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭", color = Color.White.copy(alpha = 0.6f))
            }
        }
    )
}

@Composable
fun AddScriptDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, script: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var script by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = Color(0xFF14112E),
        modifier = Modifier.border(1.dp, GlassBorder, RoundedCornerShape(24.dp)),
        title = {
            Text("新建常用指令快捷脚本", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("脚本别名称 (一击即发键)") },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color(0x23FFFFFF),
                        unfocusedContainerColor = Color(0x23FFFFFF),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = script,
                    onValueChange = { script = it },
                    label = { Text("指令文本/脚本") },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color(0x23FFFFFF),
                        unfocusedContainerColor = Color(0x23FFFFFF),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotEmpty() && script.isNotEmpty()) {
                        onSave(name, script)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonOrchid, contentColor = Color.White),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("确定保存", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = Color.White.copy(alpha = 0.6f))
            }
        }
    )
}
