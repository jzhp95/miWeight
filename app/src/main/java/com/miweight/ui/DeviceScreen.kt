package com.miweight.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.miweight.ble.*
import com.miweight.ui.theme.MiPalette
import com.miweight.ui.theme.washBackground
import kotlinx.coroutines.delay

private fun missingPermissions(context: Context): List<String> {
    val required = if (Build.VERSION.SDK_INT >= 31) {
        listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    return required.filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
}

@Composable
internal fun DeviceScreen(vm: MeasureViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) {
        generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<ComponentActivity>().first()
    }
    val status by vm.status.collectAsState()
    val choice by vm.choice.collectAsState()
    val devices by vm.devices.collectAsState()
    val sync by vm.sync.collectAsState()
    val target by vm.syncTarget.collectAsState()
    val result by vm.syncResult.collectAsState()
    var detail by remember { mutableStateOf(target.takeIf { sync.running }) }
    var missing by remember { mutableStateOf(missingPermissions(context)) }
    var blocked by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var scanStart by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var now by remember { mutableLongStateOf(scanStart) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            now = SystemClock.elapsedRealtime()
        }
    }
    fun refresh() {
        missing = missingPermissions(context)
        if (missing.isEmpty()) {
            blocked = false
            scanStart = SystemClock.elapsedRealtime()
            vm.start()
        }
    }
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh() }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refresh()
        blocked = missing.any { !activity.shouldShowRequestPermissionRationale(it) }
    }
    val enable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh() }
    val address = detail?.address
    val online = devices.firstOrNull { it.address == address }
    val last = result.takeIf { target?.address == address }
    val preferred = choice.preferred
    val action = deviceAction(missing.isEmpty(), blocked, status.bluetoothOn, sync.running, online != null, last)
    val back = { if (detail != null) detail = null else onBack() }
    BackHandler(enabled = detail != null) { detail = null }
    val ready = missing.isEmpty() && status.bluetoothOn
    val scanning = status.listening && now - scanStart < 8_000
    val help = when {
        missing.isNotEmpty() -> if (blocked) "请在应用设置中允许蓝牙访问，再返回本页。" else
            if (Build.VERSION.SDK_INT >= 31) "允许查找和连接附近设备，才能接收称重记录。" else "此系统需要位置权限才能扫描附近的体脂秤。"
        !status.bluetoothOn -> "请打开手机蓝牙，再轻踩秤面唤醒设备。"
        !choice.loaded -> if (choice.busy) "正在读取常用秤…" else "无法读取常用秤，已暂停接收称重记录。"
        sync.running -> sync.message + "，请保持应用在前台。"
        address != null && online == null -> "设备已离线。轻踩秤面唤醒后再同步。"
        address != null -> "同步只读取这台秤的历史记录，重复记录会自动跳过。"
        !status.listening -> status.message
        preferred != null && devices.none { it.address == preferred } -> "常用秤离线。不会自动接收其他秤的称重记录。"
        devices.isEmpty() -> if (scanning) "正在扫描附近的体脂秤…" else "未发现体脂秤。请靠近设备，轻踩秤面唤醒。"
        preferred == null && devices.size > 1 -> "发现多台秤。请选择一台设为常用，再开始称重。"
        else -> "轻踩秤面唤醒，赤脚站稳即可记录。点选设备可同步秤内历史。"
    }
    Column(Modifier.fillMaxSize().washBackground().statusBarsPadding().navigationBarsPadding()) {
        PageHeader(if (detail == null) "我的体脂秤" else "设备详情", back)
        key(address) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val selected = online ?: detail
                if (selected != null) DeviceLabel(selected, now, preferred == address, online != null && ready)
                Text(help, color = MiPalette.Muted, fontSize = 15.sp)
                if (ready && (sync.running || scanning && devices.isEmpty())) LinearProgressIndicator(Modifier.fillMaxWidth())
                (error ?: choice.error)?.let { Text(it, color = MiPalette.Obese) }
                if (ready && !choice.loaded) {
                    if (!choice.busy) Button(onClick = vm::loadChoice) { Text("重试读取") }
                } else if (!ready || sync.running || selected != null || !status.listening || devices.isEmpty() && !scanning) {
                    Button(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                        enabled = !choice.busy || !ready || sync.running,
                        onClick = {
                            error = null
                            try {
                                when (action) {
                                    DeviceAction.Allow -> permission.launch(missing.toTypedArray())
                                    DeviceAction.Settings -> context.startActivity(Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri(),
                                    ))
                                    DeviceAction.Enable -> enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                                    DeviceAction.Cancel -> vm.cancelSync()
                                    DeviceAction.Scan -> {
                                        scanStart = SystemClock.elapsedRealtime()
                                        vm.rescan()
                                    }
                                    DeviceAction.Sync, DeviceAction.Retry -> online?.let { vm.sync(it.address) }
                                }
                            } catch (_: RuntimeException) {
                                error = "无法打开系统面板，请在系统设置中检查蓝牙和应用权限。"
                            }
                        },
                    ) { Text(action.label) }
                }
                if (selected == null) {
                    val rows = buildList {
                        if (preferred != null && devices.none { it.address == preferred }) {
                            add(ScaleDevice(preferred, "常用体脂秤", 0, 0))
                        }
                        addAll(devices)
                        target?.let { if (none { row -> row.address == it.address }) add(it) }
                    }
                    rows.forEach { device ->
                        val isTarget = device.address == target?.address
                        HorizontalDivider(color = MiPalette.Line)
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = !sync.running || isTarget) { detail = device }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                DeviceLabel(device, now, preferred == device.address, ready && device in devices)
                                if (isTarget) result?.let { Text("本次 · ${it.phase.label}", color = MiPalette.Selected) }
                            }
                            Icon(Icons.Outlined.ChevronRight, "设备详情")
                        }
                    }
                } else {
                    val isPreferred = preferred == address
                    if (choice.loaded && (isPreferred || online != null && ready)) {
                        TextButton(
                            enabled = !sync.running && !choice.busy,
                            onClick = { vm.prefer(if (isPreferred) null else selected.address) },
                        ) { Text(if (isPreferred) "取消常用" else "设为常用秤") }
                        Text("常用秤只保存在本机。取消常用会保留已有记录。", color = MiPalette.Muted, fontSize = 14.sp)
                    }
                    HorizontalDivider(color = MiPalette.Line)
                    if (last == null) Text("本次打开应用后，这台秤还没有同步摘要。摘要仅保留最近一次，应用重启后清空。", color = MiPalette.Muted)
                    else SyncResultPanel(last)
                }
            }
        }
    }
}

@Composable
private fun DeviceLabel(device: ScaleDevice, now: Long, preferred: Boolean, online: Boolean) {
    val suffix = device.address.replace(":", "").takeLast(4)
    val age = ((now - device.lastSeenElapsedMs) / 1000).coerceAtLeast(0)
    val name = device.name.takeUnless { normalAddress(it) != null } ?: "体脂秤"
    Text(if (preferred) "$name · 常用" else name, fontSize = 19.sp, fontWeight = FontWeight.Bold)
    val seen = if (online) "$age 秒前 · ${device.rssi} dBm" else "离线"
    Text("尾号 $suffix · $seen", color = MiPalette.Muted, fontSize = 14.sp)
}

@Composable
private fun SyncResultPanel(summary: SyncSummary) {
    val context = LocalContext.current
    var preview by remember { mutableStateOf<String?>(null) }
    var copied by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    Text(summary.phase.label, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    Text(summary.progress.summary(), lineHeight = 25.sp)
    if (summary.error != SyncError.None) {
        Text("原因 · ${summary.error.label}。已写入的记录会保留，可重新同步。", color = MiPalette.Muted)
    }
    TextButton(onClick = {
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        preview = diagnosticText(version, Build.VERSION.SDK_INT, summary)
        failed = false
    }) { Text(if (copied) "已复制 · 再次预览" else "复制诊断摘要") }
    preview?.let { text ->
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text("诊断摘要预览") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(text)
                    if (failed) Text("复制失败，请重试", color = MiPalette.Obese)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        checkNotNull(context.getSystemService(ClipboardManager::class.java))
                            .setPrimaryClip(ClipData.newPlainText("轻衡诊断", text))
                        copied = true
                        preview = null
                    } catch (_: RuntimeException) {
                        failed = true
                    }
                }) { Text("确认复制") }
            },
            dismissButton = { TextButton(onClick = { preview = null }) { Text("取消") } },
        )
    }
}
