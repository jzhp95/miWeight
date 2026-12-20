package com.miweight.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.miweight.R
import com.miweight.data.MeasurementEntity
import com.miweight.data.firstCurrent
import com.miweight.data.progress
import com.miweight.data.toCentiKg
import com.miweight.ui.theme.MiPalette
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private val todayFormat = DateTimeFormatter.ofPattern("M月d日  EEEE", Locale.CHINA)
private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")
internal val dayFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("MM.dd")

@Composable
internal fun MeasureScreen(
    vm: MeasureViewModel,
    history: List<MeasurementEntity>,
    now: ZonedDateTime,
    onManual: () -> Unit,
    onProfile: () -> Unit,
    onRecord: (Long) -> Unit,
    onGoal: () -> Unit,
    onReport: (ReportPeriod, LocalDate) -> Unit,
    onTrends: () -> Unit,
) {
    val zone = now.zone
    val today = now.toLocalDate()
    val clock = now.toInstant()
    val profile by vm.profile.collectAsState()
    val goal by vm.goal.collectAsState()
    val latest = firstCurrent(history, clock.toEpochMilli())
    val part = latest?.measuredAt?.dayPart(zone)
    val previous = remember(history, zone, latest) {
        history.firstOrNull { it !== latest && it.measuredAt <= clock.toEpochMilli() && it.measuredAt.dayPart(zone) == part }
    }
    val week = remember(history, today, clock, zone) { history.trend(Metric.Weight, Period.Week, today, now = clock, zone = zone) }
    val inset = Modifier.padding(horizontal = 24.dp)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(62.dp), tint = Color.Unspecified)
            Text("轻衡", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 22.sp)
            ScaleButton(vm)
        }
        Text(today.format(todayFormat), inset, fontSize = 14.sp, color = MiPalette.Muted)
        val greeting = when (now.hour) {
            in 5..11 -> "早上好"
            in 12..17 -> "下午好"
            else -> "晚上好"
        }
        Text(greeting, inset.padding(top = 4.dp), fontSize = 27.sp, fontWeight = FontWeight.SemiBold)
        Row(
            Modifier.clickable(enabled = latest != null) { latest?.let { onRecord(it.id) } }.then(inset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(latest?.weightKg?.digits(2) ?: "—", Modifier.alignByBaseline(), fontSize = 72.sp,
                fontWeight = FontWeight.Light, letterSpacing = (-3).sp)
            Text("kg", Modifier.alignByBaseline().padding(start = 8.dp), fontSize = 23.sp)
        }
        if (latest == null) {
            Text("站上体脂秤，或点 ＋ 补录体重", inset, color = MiPalette.Muted)
        } else {
            if (latest.measuredAt.localDay() != today) {
                Text("上次称重  ${latest.measuredAt.asDateTime()}", inset, color = MiPalette.Muted, fontSize = 13.sp)
            }
            if (previous != null && part != null) {
                val delta = latest.weightKg - previous.weightKg
                Row(inset, verticalAlignment = Alignment.CenterVertically) {
                    val direction = if (delta < 0) "↓" else "↑"
                    Text(if (abs(delta) < 0.005) "持平" else "$direction ${abs(delta).digits(2)} kg",
                        color = MiPalette.Selected, fontWeight = FontWeight.Medium, fontSize = 18.sp)
                    Text("较上次${part.label}", Modifier.padding(start = 12.dp), color = MiPalette.Muted, fontSize = 14.sp)
                }
            }
        }
        val activeGoal = goal
        if (activeGoal != null) {
            val progress = activeGoal.progress(latest?.weightKg?.toCentiKg(), today)
            Row(
                Modifier.clickable { onGoal() }.then(inset).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(progress.label, color = MiPalette.Selected, fontWeight = FontWeight.Medium, fontSize = 16.sp)
                Spacer(Modifier.weight(1f))
                Icon(Icons.Outlined.ChevronRight, "查看体重目标", tint = MiPalette.Muted)
            }
        }
        Landscape(week, onTrends)
        Row(inset.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(week.start.format(dayFormat), fontSize = 13.sp)
            Text(week.end.format(dayFormat), fontSize = 13.sp)
        }
        val weekLine = remember(history, today, clock, zone) {
            lastWeekLine(history, today, clock, zone)
        }
        if (weekLine != null) {
            Row(
                Modifier.clickable { onReport(ReportPeriod.Week, previousWeekStart(today)) }
                    .padding(horizontal = 24.dp).heightIn(min = 48.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(weekLine, Modifier.weight(1f), fontSize = 16.sp)
                Icon(Icons.Outlined.ChevronRight, "查看周报", tint = MiPalette.Muted)
            }
        }
        Row(Modifier.padding(start = 24.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("今日称重", Modifier.weight(1f), fontSize = 19.sp, fontWeight = FontWeight.Bold)
            IconButton(onClick = onManual) {
                Icon(Icons.Outlined.Add, "手动补录", Modifier.size(29.dp).background(MiPalette.Selected, CircleShape)
                    .padding(3.dp), tint = Color.White)
            }
        }
        Column(inset) {
            val todays = remember(today, history, clock, zone) {
                val nowMillis = clock.toEpochMilli()
                history.asSequence().filter { it.measuredAt <= nowMillis }
                    .map { it to it.measuredAt.localDay(zone) }
                    .takeWhile { it.second >= today }.filter { it.second == today }.map { it.first }.toList()
            }
            DayPart.entries.forEach { slot ->
                val row = todays.firstOrNull { it.measuredAt.dayPart(zone) == slot }
                Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).clickable(enabled = row != null) {
                    row?.let { onRecord(it.id) }
                }, verticalAlignment = Alignment.CenterVertically) {
                    val morning = slot == DayPart.Morning
                    Icon(if (morning) Icons.Outlined.WbSunny else Icons.Outlined.DarkMode, null,
                        Modifier.size(23.dp), tint = if (morning) Color(0xFFDC7814) else MiPalette.Ink)
                    Text(slot.label, Modifier.padding(horizontal = 10.dp))
                    val time = row?.let { Instant.ofEpochMilli(it.measuredAt).atZone(ZoneId.systemDefault()).format(clockFormat) }
                    Text(time.orEmpty(), Modifier.weight(1f), color = MiPalette.Muted, fontSize = 14.sp)
                    Text(row?.let { "${it.weightKg.digits(2)} kg" } ?: "待记录",
                        color = if (row == null) MiPalette.Muted else MiPalette.Ink, fontWeight = FontWeight.Medium)
                }
                HorizontalDivider(color = MiPalette.Line)
            }
            if (latest != null) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onRecord(latest.id) },
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("身体组成", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Icon(Icons.Outlined.ChevronRight, "身体报告")
                }
                val bmi = latest.bmi ?: profile.heightCm?.let { latest.weightKg / (it * it / 10000) }
                Row(Modifier.fillMaxWidth().clickable { onRecord(latest.id) }, horizontalArrangement = Arrangement.SpaceBetween) {
                    SummaryValue("体脂率", latest.bodyFat?.let { "${it.digits(1)}%" })
                    SummaryValue("肌肉量", latest.muscleKg?.let { "${it.digits(2)} kg" })
                    SummaryValue("BMI", bmi?.digits(1))
                }
                if (latest.impedance != null && !profile.complete) {
                    TextButton(onClick = onProfile) { Text("填写资料，计算体脂") }
                }
            }
        }
    }
}

@Composable
internal fun SummaryValue(title: String, value: String?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, fontSize = 13.sp, color = MiPalette.Muted)
        Text(value ?: "—", Modifier.padding(top = 4.dp), fontSize = 19.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Landscape(week: Trend, onTrends: () -> Unit) {
    Canvas(Modifier.fillMaxWidth().height(148.dp)
        .semantics { contentDescription = "近七天体重曲线，${week.points.size} 个数据点" }
        .clickable(onClickLabel = "查看身体趋势", onClick = onTrends)) {
        val w = size.width
        val h = size.height
        drawCircle(MiPalette.Apricot, h * .24f, Offset(w * .8f, h * .31f))
        drawPath(Path().apply {
            moveTo(0f, h * .72f)
            cubicTo(w * .37f, h * .66f, w * .65f, h * .13f, w, h * .29f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }, Color(0xFFD9E8D9))
        drawPath(Path().apply {
            moveTo(0f, h * .52f)
            cubicTo(w * .32f, h * .29f, w * .59f, h * .92f, w, h * .81f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }, Color(0xFFB7D6BF))
        val low = week.low ?: return@Canvas
        val high = week.high ?: return@Canvas
        val span = (high - low).coerceAtLeast(0.6)
        val points = week.points.map { point ->
            val day = point.date.toEpochDay() - week.start.toEpochDay()
            val x = (day + if (point.part == DayPart.Morning) .3f else .7f) / 7f
            val y = .5f - ((point.value - (high + low) / 2) / span).toFloat() * .48f
            Offset(w * (.04f + x * .92f), y * h)
        }
        points.zipWithNext { a, b -> drawLine(MiPalette.Selected, a, b, 2.5.dp.toPx()) }
        points.forEachIndexed { index, point ->
            val last = index == points.lastIndex
            drawCircle(if (last) MiPalette.Page else MiPalette.Selected, if (last) 7.dp.toPx() else 5.dp.toPx(), point)
            drawCircle(if (last) MiPalette.Apricot else MiPalette.Page, if (last) 5.dp.toPx() else 3.dp.toPx(), point)
        }
    }
}

@Composable
internal fun ScaleButton(vm: MeasureViewModel, showLabel: Boolean = false) {
    val context = LocalContext.current
    val status by vm.status.collectAsState()
    val sync by vm.sync.collectAsState()
    val devices by vm.devices.collectAsState()
    val nearest = devices.maxByOrNull { it.rssi }
    var open by remember { mutableStateOf(false) }
    val permissions = if (Build.VERSION.SDK_INT >= 31) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.start()
    }
    val enable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { vm.start() }
    val icon = when {
        !status.bluetoothOn -> Icons.Outlined.BluetoothDisabled
        sync.running -> Icons.Outlined.Sync
        else -> Icons.Outlined.Bluetooth
    }
    if (showLabel) {
        MenuLine(icon, "我的体脂秤", nearest?.name ?: if (status.bluetoothOn) "未发现" else "蓝牙已关闭") { open = true }
    } else {
        IconButton(onClick = { open = true }) { Icon(icon, "我的体脂秤", tint = if (status.listening) MiPalette.Selected else MiPalette.Ink) }
    }
    if (!open) return
    val missing = permissions.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("我的体脂秤") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(when {
                    missing.isNotEmpty() -> "请允许蓝牙扫描和连接，以接收称重记录。"
                    !status.bluetoothOn -> "请打开手机蓝牙。"
                    sync.running -> "正在与体脂秤通信，请保持应用在前台"
                    nearest != null -> nearest.name
                    status.listening -> "正在扫描附近的体脂秤。轻踩秤面唤醒，赤脚站稳即可记录。"
                    else -> status.message
                })
                if (sync.running) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (sync.message.isNotBlank()) Text(sync.message, color = MiPalette.Selected)
            }
        },
        confirmButton = {
            when {
                sync.running -> TextButton(onClick = vm::cancelSync) { Text("停止同步") }
                missing.isNotEmpty() -> TextButton(onClick = {
                    open = false
                    permissionLauncher.launch(missing.toTypedArray())
                }) { Text("允许访问") }
                !status.bluetoothOn -> TextButton(onClick = {
                    open = false
                    enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                }) { Text("打开蓝牙") }
                nearest != null -> TextButton(onClick = { vm.sync(nearest.address) }) { Text("同步秤中记录") }
                !status.listening -> TextButton(onClick = vm::start) { Text("重新扫描") }
                else -> Unit
            }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("关闭") } },
    )
}
