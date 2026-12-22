package com.miweight.ui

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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.miweight.R
import com.miweight.data.MeasurementEntity
import com.miweight.data.firstCurrent
import com.miweight.data.progress
import com.miweight.data.toCentiKg
import com.miweight.ui.theme.palette
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val todayFormat = DateTimeFormatter.ofPattern("M月d日  EEEE", Locale.CHINA)
private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")
internal val dayFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("MM.dd")

@Composable
internal fun MeasureScreen(
    vm: MeasureViewModel,
    history: List<MeasurementEntity>,
    now: ZonedDateTime,
    onMembers: () -> Unit,
    onAssignments: () -> Unit,
    onDevices: () -> Unit,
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
    val summary by produceState<Pair<Trend, String?>?>(null, history, today, clock, zone) {
        value = withContext(Dispatchers.Default) {
            history.trend(Metric.Weight, Period.Week, today, now = clock, zone = zone) to
                lastWeekLine(history, today, clock, zone)
        }
    }
    val large = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f
    val inset = Modifier.padding(horizontal = 24.dp)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(62.dp), tint = Color.Unspecified)
            Text("轻衡", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 22.sp)
            ScaleButton(vm, onDevices)
        }
        val members by vm.members.collectAsState(initial = emptyList())
        val pending by vm.pendingCount.collectAsState(initial = 0)
        FlowRow(inset.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(today.format(todayFormat), Modifier.padding(vertical = 12.dp), fontSize = 14.sp, color = palette.Muted)
            TextButton(onMembers, Modifier.widthIn(max = 120.dp)) {
                Text(members.find { it.id == vm.currentMemberId }?.displayName ?: "成员", maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            if (pending > 0) TextButton(onAssignments) { Text("待确认 $pending") }
        }
        val greeting = when (now.hour) {
            in 5..11 -> "早上好"
            in 12..17 -> "下午好"
            else -> "晚上好"
        }
        Text(greeting, inset.padding(top = 4.dp), fontSize = 27.sp, fontWeight = FontWeight.SemiBold)
        Text(latest?.let { "${it.weightKg.digits(2)} kg" } ?: "暂无体重",
            inset.clickable(enabled = latest != null) { latest?.let { onRecord(it.id) } }
                .semantics { contentDescription = Metric.Weight.spoken(latest?.weightKg) },
            fontSize = if (large) 32.sp else 48.sp, lineHeight = if (large) 38.sp else 56.sp,
            fontWeight = FontWeight.Light, letterSpacing = (-1).sp)
        if (latest == null) {
            Text("站上体脂秤，或点 ＋ 补录体重", inset, color = palette.Muted)
        } else {
            if (latest.measuredAt.localDay() != today) {
                Text("上次称重  ${latest.measuredAt.asDateTime()}", inset, color = palette.Muted, fontSize = 13.sp)
            }
            if (previous != null && part != null) {
                val delta = latest.weightKg - previous.weightKg
                FlowRow(inset) {
                    Text(Metric.Weight.spoken(delta, true).removePrefix("体重"),
                        color = palette.Selected, fontWeight = FontWeight.Medium, fontSize = 18.sp)
                    Text("较上次${part.label}", Modifier.padding(start = 12.dp), color = palette.Muted, fontSize = 14.sp)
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
                Text(progress.label, color = palette.Selected, fontWeight = FontWeight.Medium, fontSize = 16.sp)
                Spacer(Modifier.weight(1f))
                Icon(Icons.Outlined.ChevronRight, "查看体重目标", tint = palette.Muted)
            }
        }
        summary?.first?.let { week ->
            Landscape(week, onTrends)
            Row(inset.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(week.start.format(dayFormat), fontSize = 13.sp)
                Text(week.end.format(dayFormat), fontSize = 13.sp)
            }
            if (week.points.isNotEmpty()) {
                var details by remember { mutableStateOf(false) }
                TextButton({ details = !details }, inset) { Text(if (details) "收起明细" else "近七天文字明细") }
                if (details) week.points.asReversed().forEach {
                    Text(it.date.asBirthday() + " " + it.part.label + Metric.Weight.spoken(it.value), inset)
                }
            }
        }
        val weekLine = summary?.second
        if (weekLine != null) {
            Row(
                Modifier.clickable { onReport(ReportPeriod.Week, previousWeekStart(today)) }
                    .padding(horizontal = 24.dp).heightIn(min = 48.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(weekLine, Modifier.weight(1f), fontSize = 16.sp)
                Icon(Icons.Outlined.ChevronRight, "查看周报", tint = palette.Muted)
            }
        }
        Row(Modifier.padding(start = 24.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("今日称重", Modifier.weight(1f), fontSize = 19.sp, fontWeight = FontWeight.Bold)
            IconButton(onClick = onManual) {
                Icon(Icons.Outlined.Add, "手动补录", Modifier.size(29.dp).background(palette.Selected, CircleShape)
                    .padding(3.dp), tint = palette.OnSelected)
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
                        Modifier.size(23.dp), tint = if (morning) palette.Over else palette.Ink)
                    Text(slot.label, Modifier.padding(horizontal = 10.dp))
                    val time = row?.let { Instant.ofEpochMilli(it.measuredAt).atZone(ZoneId.systemDefault()).format(clockFormat) }
                    Text(time.orEmpty(), Modifier.weight(1f), color = palette.Muted, fontSize = 14.sp)
                    Text(row?.let { "${it.weightKg.digits(2)} kg" } ?: "待记录",
                        color = if (row == null) palette.Muted else palette.Ink, fontWeight = FontWeight.Medium)
                }
                HorizontalDivider(color = palette.Line)
            }
            if (latest != null) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onRecord(latest.id) },
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("身体组成", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Icon(Icons.Outlined.ChevronRight, "身体报告")
                }
                val bmi = latest.bmi ?: profile.heightCm?.let { latest.weightKg / (it * it / 10000) }
                FlowRow(Modifier.fillMaxWidth().clickable { onRecord(latest.id) }, horizontalArrangement = Arrangement.SpaceBetween) {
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
        Text(title, fontSize = 13.sp, color = palette.Muted)
        Text(value ?: "暂无", Modifier.padding(top = 4.dp), fontSize = 19.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Landscape(week: Trend, onTrends: () -> Unit) {
    val tones = palette
    Canvas(Modifier.fillMaxWidth().height(148.dp)
        .semantics { contentDescription = "近七天体重曲线，" + week.points.joinToString("，") {
            it.date.asBirthday() + it.part.label + Metric.Weight.spoken(it.value)
        }.ifEmpty { "暂无" } }
        .clickable(onClickLabel = "查看身体趋势", onClick = onTrends)) {
        val w = size.width
        val h = size.height
        drawCircle(tones.Apricot, h * .24f, Offset(w * .8f, h * .31f))
        drawPath(Path().apply {
            moveTo(0f, h * .72f)
            cubicTo(w * .37f, h * .66f, w * .65f, h * .13f, w, h * .29f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }, tones.Hill)
        drawPath(Path().apply {
            moveTo(0f, h * .52f)
            cubicTo(w * .32f, h * .29f, w * .59f, h * .92f, w, h * .81f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }, tones.Ridge)
        val low = week.low ?: return@Canvas
        val high = week.high ?: return@Canvas
        val span = (high - low).coerceAtLeast(0.6)
        val points = week.points.map { point ->
            val day = point.date.toEpochDay() - week.start.toEpochDay()
            val x = (day + if (point.part == DayPart.Morning) .3f else .7f) / 7f
            val y = .5f - ((point.value - (high + low) / 2) / span).toFloat() * .48f
            Offset(w * (.04f + x * .92f), y * h)
        }
        points.zipWithNext { a, b -> drawLine(tones.Selected, a, b, 2.5.dp.toPx()) }
        points.forEachIndexed { index, point ->
            val last = index == points.lastIndex
            drawCircle(if (last) tones.Page else tones.Selected, if (last) 7.dp.toPx() else 5.dp.toPx(), point)
            drawCircle(if (last) tones.Apricot else tones.Page, if (last) 5.dp.toPx() else 3.dp.toPx(), point)
        }
    }
}

@Composable
internal fun ScaleButton(vm: MeasureViewModel, onDevices: () -> Unit, showLabel: Boolean = false) {
    val status by vm.status.collectAsState()
    val sync by vm.sync.collectAsState()
    val devices by vm.devices.collectAsState()
    val choice by vm.choice.collectAsState()
    val icon = when {
        !status.bluetoothOn -> Icons.Outlined.BluetoothDisabled
        sync.running -> Icons.Outlined.Sync
        else -> Icons.Outlined.Bluetooth
    }
    val hint = when {
        sync.running -> "同步中"
        !choice.loaded -> "检查设置"
        choice.preferred != null -> if (devices.any { it.address == choice.preferred }) "常用秤在线" else "常用秤离线"
        devices.size > 1 -> "请选择设备"
        devices.isEmpty() -> "未发现"
        else -> "附近 1 台"
    }
    if (showLabel) {
        MenuLine(icon, "我的体脂秤", hint, onDevices)
    } else {
        if (choice.preferred == null && devices.size > 1) {
            TextButton(onClick = onDevices) { Text("请选择秤") }
        }
        IconButton(onClick = onDevices) {
            Icon(icon, "我的体脂秤，$hint", tint = if (status.listening) palette.Selected else palette.Ink)
        }
    }
}
