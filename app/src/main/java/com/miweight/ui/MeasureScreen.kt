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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.miweight.data.MeasurementEntity
import com.miweight.protocol.BmiBand
import com.miweight.ui.theme.MiPalette
import com.miweight.ui.theme.floatCard
import com.miweight.ui.theme.washBackground
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class Span { Latest, Week, Month, Year }

private enum class ChartKind { Weight, Fat }

private data class Band(val label: String, val color: Color)

private data class Dot(val id: Long?, val at: Long, val value: Double, val color: Color)

private val zone: ZoneId = ZoneId.systemDefault()
private val fullDate: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日")

@Composable
fun MeasureScreen(
    onOpenHistory: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenRecord: (Long) -> Unit,
    vm: MeasureViewModel = viewModel(),
) {
    val context = LocalContext.current
    val status by vm.status.collectAsState()
    val sync by vm.sync.collectAsState()
    val devices by vm.devices.collectAsState()
    val history by vm.history.collectAsState()
    val profile by vm.profile.collectAsState()
    var permissionVersion by remember { mutableStateOf(0) }
    val missingBluetooth = remember(permissionVersion) { missingBluetoothPermissions(context) }
    val canListen = missingBluetooth.isEmpty() && status.bluetoothOn
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { permissionVersion++ }
    val enableBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        permissionVersion++
    }
    var span by rememberSaveable { mutableStateOf(Span.Latest) }
    var kind by rememberSaveable { mutableStateOf(ChartKind.Weight) }
    var slotChoice by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(canListen) {
        if (canListen) vm.start()
    }
    val slot = when (slotChoice) {
        "morning" -> DayPart.Morning
        "evening" -> DayPart.Evening
        else -> history.firstOrNull()?.measuredAt?.dayPart() ?: DayPart.Morning
    }
    val sameSlot = history.filter { it.measuredAt.dayPart() == slot }
    val latest = sameSlot.firstOrNull()
    val previous = sameSlot.getOrNull(1)
    val displayWeight = latest?.weightKg
    val heightCm = profile.heightCm
    val displayBmi = when {
        latest?.bmi != null -> latest.bmi
        heightCm != null && displayWeight != null -> {
            val meters = heightCm / 100.0
            displayWeight / (meters * meters)
        }
        else -> null
    }
    val displayFat = latest?.bodyFat
    val today = LocalDate.now()
    val (rangeStart, rangeEnd) = when (span) {
        Span.Latest -> today to today
        Span.Week -> today.minusDays(6) to today
        Span.Month -> today.minusMonths(1).plusDays(1) to today
        Span.Year -> LocalDate.of(today.year, 1, 1) to LocalDate.of(today.year, 12, 31)
    }
    val inSpan = sameSlot.filter { it.measuredAt.toLocalDate() in rangeStart..rangeEnd }
    val nearest = devices.maxByOrNull { it.rssi }

    Column(
        Modifier
            .fillMaxSize()
            .washBackground()
            .statusBarsPadding(),
    ) {
        Header(
            onOpenHistory = onOpenHistory,
            onOpenProfile = onOpenProfile,
            syncing = sync.running,
            canSync = sync.running || (canListen && nearest != null),
            onSync = {
                if (sync.running) vm.cancelSync()
                else nearest?.let { vm.sync(it.address) }
            },
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            SpanSwitch(span) { span = it }
            DayPartSwitch(slot) {
                slotChoice = if (it == DayPart.Morning) "morning" else "evening"
            }
            if (missingBluetooth.isNotEmpty() || !status.bluetoothOn) {
                ActionChip(
                    text = if (missingBluetooth.isNotEmpty()) "允许蓝牙，站上秤就能记" else "打开蓝牙",
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp),
                    onClick = {
                        if (missingBluetooth.isNotEmpty()) {
                            permissionLauncher.launch(missingBluetooth.toTypedArray())
                        } else {
                            enableBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                        }
                    },
                )
            }
            if (canListen && nearest == null && !sync.running) {
                Text(
                    "轻踩秤面唤醒后即可同步",
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
                    color = MiPalette.Muted,
                    fontSize = 13.sp,
                )
            }
            if (sync.message.isNotBlank()) {
                Text(
                    sync.message,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
                    color = MiPalette.Muted,
                    fontSize = 13.sp,
                )
            }
            if (span == Span.Latest) {
                LatestBody(
                    weight = displayWeight,
                    bmi = displayBmi,
                    fat = displayFat,
                    date = latest?.measuredAt,
                    period = slot.label,
                    delta = if (latest != null && previous != null) latest.weightKg - previous.weightKg else null,
                    extras = latest.extraRows(),
                    needsProfile = !profile.complete && latest?.impedance != null && displayFat == null,
                    onOpenProfile = onOpenProfile,
                    onOpenRecord = latest?.let { { onOpenRecord(it.id) } },
                )
            } else {
                TrendBody(
                    span = span,
                    kind = kind,
                    period = slot.label,
                    onKind = { kind = it },
                    items = inSpan,
                    start = rangeStart,
                    end = rangeEnd,
                    onOpen = onOpenRecord,
                )
            }
        }
    }
}

@Composable
private fun DayPartSwitch(selected: DayPart, onSelect: (DayPart) -> Unit) {
    val items = listOf(DayPart.Morning to "早晨", DayPart.Evening to "晚上")
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 72.dp, end = 72.dp, top = 10.dp)
            .height(32.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.72f))
            .padding(3.dp),
    ) {
        items.forEach { (part, label) ->
            val on = part == selected
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(if (on) MiPalette.Ink else Color.Transparent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelect(part) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    fontSize = 13.sp,
                    fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                    color = if (on) Color.White else MiPalette.Muted,
                )
            }
        }
    }
}

@Composable
private fun Header(
    onOpenHistory: () -> Unit,
    onOpenProfile: () -> Unit,
    syncing: Boolean,
    canSync: Boolean,
    onSync: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .padding(horizontal = 16.dp),
    ) {
        Box(Modifier.align(Alignment.CenterStart)) {
            HeaderIcon(Icons.Outlined.History, "历史记录", MiPalette.Thin, onOpenHistory)
        }
        Text(
            "体重",
            modifier = Modifier.align(Alignment.Center),
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
            color = MiPalette.Ink,
        )
        Row(
            Modifier.align(Alignment.CenterEnd),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeaderIcon(Icons.Outlined.Person, "资料", MiPalette.Thin, onOpenProfile)
            HeaderIcon(
                Icons.Outlined.Sync,
                if (syncing) "停止同步" else "同步秤里的记录",
                MiPalette.Normal,
                onSync,
                enabled = canSync,
            )
        }
    }
}

@Composable
private fun HeaderIcon(
    image: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    tint: Color,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Box(
        Modifier
            .size(36.dp)
            .shadow(6.dp, CircleShape, ambientColor = tint.copy(alpha = 0.25f), spotColor = tint.copy(alpha = 0.2f))
            .clip(CircleShape)
            .background(Color.White)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            image,
            contentDescription = description,
            modifier = Modifier.size(18.dp),
            tint = if (enabled) tint else MiPalette.Muted.copy(alpha = 0.45f),
        )
    }
}

@Composable
private fun SpanSwitch(selected: Span, onSelect: (Span) -> Unit) {
    val items = listOf(Span.Latest to "最近", Span.Week to "周", Span.Month to "月", Span.Year to "年")
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 36.dp, end = 36.dp, top = 6.dp)
            .height(36.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.72f))
            .padding(3.dp),
    ) {
        items.forEach { (span, label) ->
            val on = span == selected
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(if (on) Modifier.shadow(2.dp, RoundedCornerShape(50)) else Modifier)
                    .clip(RoundedCornerShape(50))
                    .background(if (on) MiPalette.Thin else Color.Transparent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelect(span) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    fontSize = 14.sp,
                    fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                    color = if (on) Color.White else MiPalette.Muted,
                )
            }
        }
    }
}

@Composable
private fun LatestBody(
    weight: Double?,
    bmi: Double?,
    fat: Double?,
    date: Long?,
    period: String,
    delta: Double?,
    extras: List<Pair<String, String>>,
    needsProfile: Boolean,
    onOpenProfile: () -> Unit,
    onOpenRecord: (() -> Unit)?,
) {
    Column(
        Modifier
            .padding(start = 16.dp, end = 16.dp, top = 16.dp)
            .floatCard()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(Modifier.padding(top = 22.dp)) {
            SummaryStat("体重", weight?.digits(1) ?: "--", "公斤", Modifier.weight(1.15f))
            SummaryStat("BMI", bmi?.digits(1) ?: "--", null, Modifier.weight(0.9f))
            SummaryStat("体脂率", fat?.digits(1) ?: "--", if (fat == null) null else "%", Modifier.weight(1f))
        }
        Text(
            when {
                date != null -> "$period · ${date.toLocalDate().format(fullDate)}"
                else -> "还没有${period}的记录"
            },
            modifier = Modifier.padding(top = 6.dp),
            color = MiPalette.Muted,
            fontSize = 13.sp,
        )
        BmiGauge(
            bmi = bmi,
            weight = weight,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .height(248.dp),
        )
        if (delta != null) {
            DeltaPill(delta, period, Modifier.align(Alignment.CenterHorizontally))
        }
        Legend(Modifier.padding(top = 18.dp))
        if (needsProfile) {
            ActionChip(
                text = "填写资料，计算体脂",
                modifier = Modifier.padding(top = 18.dp),
                onClick = onOpenProfile,
            )
        }
        if (extras.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            val swatches = listOf(MiPalette.Thin, MiPalette.Normal, MiPalette.Over, MiPalette.Obese)
            extras.chunked(2).forEachIndexed { rowIndex, row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEachIndexed { index, (label, value) ->
                        Row(
                            Modifier
                                .weight(1f)
                                .padding(top = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(swatches[(rowIndex * 2 + index) % swatches.size]),
                            )
                            Column(Modifier.padding(start = 8.dp)) {
                                Text(label, color = MiPalette.Muted, fontSize = 12.sp)
                                Text(value, color = MiPalette.Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        if (onOpenRecord != null) {
            Text(
                "这次的详细数据",
                modifier = Modifier
                    .clickable(onClick = onOpenRecord)
                    .padding(top = 22.dp),
                color = MiPalette.Thin,
                fontSize = 14.sp,
            )
        }
    }
}

@Composable
private fun SummaryStat(label: String, value: String, unit: String?, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, color = MiPalette.Muted, fontSize = 13.sp)
        Row(
            modifier = Modifier.padding(top = 4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(value, color = MiPalette.Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            if (unit != null) {
                Text(
                    unit,
                    modifier = Modifier.padding(start = 2.dp, bottom = 2.dp),
                    color = MiPalette.Ink,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun DeltaPill(delta: Double, period: String, modifier: Modifier = Modifier) {
    val down = delta < -0.05
    val up = delta > 0.05
    val color = if (down) MiPalette.Down else if (up) MiPalette.Over else MiPalette.Muted
    val text = when {
        down -> "相比上次$period ▼ ${abs(delta).digits(1)}公斤"
        up -> "相比上次$period ▲ ${delta.digits(1)}公斤"
        else -> "相比上次$period 持平"
    }
    Text(
        text,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 14.dp, vertical = 7.dp),
        color = color,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
private fun Legend(modifier: Modifier = Modifier, fat: Boolean = false) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        val bands = if (fat) {
            listOf("偏低", "标准", "偏高", "过高").map { Band(it, fatColor(it)) }
        } else {
            BmiBand.entries.map { Band(it.label, MiPalette.bandColor(it)) }
        }
        bands.forEach { band ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(band.color),
                )
                Text(
                    band.label,
                    modifier = Modifier.padding(start = 5.dp),
                    color = MiPalette.Muted,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun BmiGauge(
    bmi: Double?,
    weight: Double?,
    modifier: Modifier = Modifier,
) {
    val band = bmi?.let(BmiBand::fromBmi)
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val glow = band?.let { MiPalette.bandColor(it) } ?: MiPalette.Thin
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glow.copy(alpha = 0.28f), glow.copy(alpha = 0f)),
                    center = Offset(size.width / 2f, size.height / 2f),
                    radius = size.minDimension * 0.46f,
                ),
            )
            val stroke = 22.dp.toPx()
            val diameter = size.minDimension - stroke - 18.dp.toPx()
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            val arcSize = Size(diameter, diameter)
            val start = 135f
            val sweep = 270f
            val gap = 5f
            val count = BmiBand.entries.size
            val seg = (sweep - gap * (count - 1)) / count
            val colors = BmiBand.entries.map { MiPalette.bandColor(it) }
            colors.forEachIndexed { index, color ->
                drawArc(
                    color = color,
                    startAngle = start + index * (seg + gap),
                    sweepAngle = seg,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Butt),
                )
            }
            if (bmi != null && band != null) {
                val angle = pointerAngle(bmi, band, start, seg, gap)
                val radius = diameter / 2f
                val center = Offset(topLeft.x + radius, topLeft.y + radius)
                val tip = polar(center, angle, radius + stroke / 2f + 8.dp.toPx())
                val left = polar(center, angle - 8f, radius + stroke / 2f - 4.dp.toPx())
                val right = polar(center, angle + 8f, radius + stroke / 2f - 4.dp.toPx())
                drawPath(
                    Path().apply {
                        moveTo(tip.x, tip.y)
                        lineTo(left.x, left.y)
                        lineTo(right.x, right.y)
                        close()
                    },
                    color = MiPalette.Ink,
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    weight?.digits(1) ?: "--",
                    color = MiPalette.Ink,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "公斤",
                    modifier = Modifier.padding(start = 2.dp, bottom = 6.dp),
                    color = MiPalette.Ink,
                    fontSize = 14.sp,
                )
            }
            if (band != null) {
                Text(
                    band.label,
                    color = MiPalette.bandColor(band),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun TrendBody(
    span: Span,
    kind: ChartKind,
    period: String,
    onKind: (ChartKind) -> Unit,
    items: List<MeasurementEntity>,
    start: LocalDate,
    end: LocalDate,
    onOpen: (Long) -> Unit,
) {
    var selectedMonth by rememberSaveable(kind, period, start.year) { mutableStateOf<Int?>(null) }
    val weightDots = items.map { item ->
        Dot(item.id, item.measuredAt, item.weightKg, MiPalette.bandColor(item.bmiValue()))
    }
    val fatDots = items.mapNotNull { item ->
        val fat = item.bodyFat ?: return@mapNotNull null
        Dot(item.id, item.measuredAt, fat, fatColor(item.bodyFatLabel))
    }
    val dots = if (kind == ChartKind.Weight) weightDots else fatDots
    val values = dots.map { it.value }
    val average = values.takeIf { it.isNotEmpty() }?.average()
    Column(
        Modifier
            .padding(start = 16.dp, end = 16.dp, top = 16.dp)
            .floatCard()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            if (kind == ChartKind.Weight) "平均体重" else "平均体脂率",
            modifier = Modifier.padding(top = 22.dp),
            color = MiPalette.Muted,
            fontSize = 14.sp,
        )
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 4.dp)) {
            Text(
                average?.digits(1) ?: "--",
                color = MiPalette.Ink,
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                if (kind == ChartKind.Weight) "公斤" else "%",
                modifier = Modifier.padding(start = 3.dp, bottom = 6.dp),
                color = MiPalette.Ink,
                fontSize = 16.sp,
            )
        }
        Text(
            period + " · " + if (span == Span.Year) "${start.year}年" else compactRange(start, end),
            modifier = Modifier.padding(top = 2.dp),
            color = MiPalette.Muted,
            fontSize = 13.sp,
        )
        if (dots.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (kind == ChartKind.Fat) "这段时间没有${period}的体脂" else "这段时间没有${period}的记录",
                    color = MiPalette.Muted,
                    fontSize = 14.sp,
                )
            }
        } else {
            TrendChart(
                dots = if (span == Span.Year) monthly(dots, start.year) else dots,
                start = start,
                end = end,
                span = span,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                onPointSelected = { dot ->
                    if (span == Span.Year) selectedMonth = dot.at.toLocalDate().monthValue
                    else dot.id?.let(onOpen)
                },
            )
        }
        if (span == Span.Year) {
            if (dots.isNotEmpty()) {
                Text(
                    "点击月平均值查看该月记录",
                    modifier = Modifier.padding(top = 8.dp),
                    color = MiPalette.Muted,
                    fontSize = 13.sp,
                )
            }
        } else {
            Legend(Modifier.padding(top = 8.dp), fat = kind == ChartKind.Fat)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            KindButton("体重", kind == ChartKind.Weight, Modifier.weight(1f)) { onKind(ChartKind.Weight) }
            KindButton("体脂率", kind == ChartKind.Fat, Modifier.weight(1f)) { onKind(ChartKind.Fat) }
        }
    }
    selectedMonth?.takeIf { span == Span.Year }?.let { month ->
        val monthRecords = dots.filter { it.at.toLocalDate().monthValue == month }
        if (monthRecords.isNotEmpty()) {
            val unit = if (kind == ChartKind.Weight) "公斤" else "%"
            AlertDialog(
                onDismissRequest = { selectedMonth = null },
                title = { Text("${start.year}年${month}月 · $period") },
                text = {
                    Column {
                        Text("月平均 ${monthRecords.map { it.value }.average().digits(1)}$unit")
                        LazyColumn(Modifier.heightIn(max = 280.dp)) {
                            items(monthRecords, key = { checkNotNull(it.id) }) { record ->
                                ListItem(
                                    headlineContent = { Text("${record.value.digits(1)}$unit") },
                                    supportingContent = { Text(record.at.asDateTime()) },
                                    modifier = Modifier.clickable {
                                        selectedMonth = null
                                        record.id?.let(onOpen)
                                    },
                                )
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { selectedMonth = null }) { Text("关闭") } },
            )
        }
    }
}

@Composable
private fun KindButton(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) MiPalette.Thin else Color.White)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) Color.White else MiPalette.Ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun TrendChart(
    dots: List<Dot>,
    start: LocalDate,
    end: LocalDate,
    span: Span,
    modifier: Modifier,
    onPointSelected: (Dot) -> Unit,
) {
    val currentOnPointSelected by rememberUpdatedState(onPointSelected)
    val minValue = dots.minOf { it.value }
    val maxValue = dots.maxOf { it.value }
    val (yMin, yMax) = axisRange(minValue, maxValue)
    val yLabels = (0..4).map { index -> yMax - (yMax - yMin) * index / 4.0 }
    val xLabels = xLabels(span, start, end)
    Column(modifier) {
        Row {
            Canvas(
                Modifier
                    .weight(1f)
                    .height(188.dp)
                    .pointerInput(dots, yMin, yMax, span, start, end) {
                        detectTapGestures { tap ->
                            val width = size.width.toFloat()
                            val height = size.height.toFloat()
                            val hit = dots.minByOrNull { dot ->
                                val point = chartPoint(dot, width, height, yMin, yMax, start, end, span)
                                val dx = point.x - tap.x
                                val dy = point.y - tap.y
                                dx * dx + dy * dy
                            }
                            if (hit != null) {
                                val point = chartPoint(hit, width, height, yMin, yMax, start, end, span)
                                val dx = point.x - tap.x
                                val dy = point.y - tap.y
                                if (dx * dx + dy * dy < 28.dp.toPx() * 28.dp.toPx()) currentOnPointSelected(hit)
                            }
                        }
                    },
            ) {
                val plot = Size(size.width, size.height)
                yLabels.forEachIndexed { index, _ ->
                    val y = plot.height * index / 4f
                    drawLine(MiPalette.Grid, Offset(0f, y), Offset(plot.width, y), strokeWidth = 1.dp.toPx())
                }
                xLabels.indices.forEach { index ->
                    val x = if (xLabels.size == 1) plot.width / 2 else index / (xLabels.size - 1f) * plot.width
                    drawLine(MiPalette.Grid, Offset(x, 0f), Offset(x, plot.height), strokeWidth = 1.dp.toPx())
                }
                val ordered = dots.sortedBy { it.at }
                val points = ordered.map { chartPoint(it, plot.width, plot.height, yMin, yMax, start, end, span) }
                if (points.size >= 2) {
                    val path = Path()
                    points.forEachIndexed { index, point ->
                        if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
                    }
                    drawPath(path, MiPalette.ChartLine, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
                }
                ordered.zip(points).forEach { (dot, point) ->
                    drawCircle(dot.color, radius = 4.5.dp.toPx(), center = point)
                }
            }
            Column(
                Modifier
                    .width(34.dp)
                    .height(188.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                yLabels.forEach { value ->
                    Text(
                        value.roundToInt().toString(),
                        modifier = Modifier.fillMaxWidth(),
                        color = MiPalette.Muted,
                        fontSize = 11.sp,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, end = 34.dp),
        ) {
            xLabels.forEach { label ->
                Text(
                    label,
                    modifier = Modifier.weight(1f),
                    color = MiPalette.Muted,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ActionChip(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MiPalette.Thin)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

private fun MeasurementEntity?.extraRows(): List<Pair<String, String>> {
    val item = this ?: return emptyList()
    val rows = mutableListOf<Pair<String, String>>()
    item.water?.let { rows += "水分" to "${it.digits(1)}%" }
    item.muscleKg?.let { rows += "肌肉" to "${it.digits(1)}公斤" }
    item.boneKg?.let { rows += "骨量" to "${it.digits(2)}公斤" }
    item.protein?.let { rows += "蛋白质" to "${it.digits(1)}%" }
    item.visceralFat?.let { rows += "内脏脂肪" to it.digits(1) }
    item.bmr?.let { rows += "基础代谢" to "${it.digits(0)}千卡" }
    item.metabolicAge?.let { rows += "体年龄" to "$it 岁" }
    item.bodyType?.let { rows += "体型" to it }
    item.idealWeightKg?.let { rows += "理想体重" to "${it.digits(1)}公斤" }
    return rows
}

private fun MeasurementEntity.bmiValue(): Double? {
    bmi?.let { return it }
    val height = heightCm ?: return null
    val meters = height / 100.0
    return weightKg / (meters * meters)
}

private fun fatColor(label: String?): Color = when (label) {
    "偏低" -> MiPalette.Thin
    "标准" -> MiPalette.Normal
    "偏高" -> MiPalette.Over
    "过高" -> MiPalette.Obese
    else -> MiPalette.ChartLine
}

private fun pointerAngle(bmi: Double, band: BmiBand, start: Float, seg: Float, gap: Float): Float {
    val index = band.ordinal
    val lower = BmiBand.entries.getOrNull(index - 1)?.upperExclusive ?: 15.0
    val upper = band.upperExclusive.takeIf { it.isFinite() } ?: 40.0
    val local = ((bmi - lower) / (upper - lower)).coerceIn(0.0, 1.0)
    return start + index * (seg + gap) + (local * seg).toFloat()
}

private fun polar(center: Offset, angle: Float, radius: Float): Offset {
    val rad = Math.toRadians(angle.toDouble())
    return Offset(
        center.x + cos(rad).toFloat() * radius,
        center.y + sin(rad).toFloat() * radius,
    )
}

private fun axisRange(min: Double, max: Double): Pair<Double, Double> {
    val pad = ((max - min).coerceAtLeast(4.0)) * 0.35
    val rawMin = min - pad
    val rawMax = max + pad
    val step = when {
        rawMax - rawMin > 30 -> 10.0
        rawMax - rawMin > 12 -> 5.0
        else -> 2.0
    }
    val lo = kotlin.math.floor(rawMin / step) * step
    val hi = kotlin.math.ceil(rawMax / step) * step
    return lo to if (hi <= lo) lo + step * 4 else hi
}

private fun xLabels(span: Span, start: LocalDate, end: LocalDate): List<String> {
    return when (span) {
        Span.Week -> (0..6).map { offset ->
            val names = listOf("一", "二", "三", "四", "五", "六", "日")
            names[start.plusDays(offset.toLong()).dayOfWeek.value - 1]
        }
        Span.Year -> (1..12).map { it.toString() }
        else -> {
            val days = ChronoUnit.DAYS.between(start, end).coerceAtLeast(1)
            (0..4).map { index ->
                start.plusDays(days * index / 4).dayOfMonth.toString() + "日"
            }
        }
    }
}

private fun chartPoint(
    dot: Dot,
    width: Float,
    height: Float,
    yMin: Double,
    yMax: Double,
    start: LocalDate,
    end: LocalDate,
    span: Span,
): Offset {
    val xFraction = xFraction(dot.at, start, end, span)
    val yFraction = ((dot.value - yMin) / (yMax - yMin)).toFloat().coerceIn(0f, 1f)
    val inset = width * 0.03f
    val x = inset + xFraction * (width - inset * 2)
    val y = height - yFraction * (height * 0.92f) - height * 0.04f
    return Offset(x, y)
}

private fun xFraction(at: Long, start: LocalDate, end: LocalDate, span: Span): Float {
    if (span == Span.Year) {
        val month = at.toLocalDate().monthValue
        return ((month - 0.5) / 12.0).toFloat().coerceIn(0f, 1f)
    }
    val from = start.atStartOfDay(zone).toInstant().toEpochMilli()
    val to = end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    if (to <= from) return 0.5f
    return ((at - from).toFloat() / (to - from)).coerceIn(0f, 1f)
}

private fun monthly(dots: List<Dot>, year: Int): List<Dot> {
    return dots
        .filter { it.at.toLocalDate().year == year }
        .groupBy { it.at.toLocalDate().monthValue }
        .toSortedMap()
        .map { (month, group) ->
            val at = LocalDate.of(year, month, 15).atStartOfDay(zone).toInstant().toEpochMilli()
            Dot(
                id = null,
                at = at,
                value = group.map { it.value }.average(),
                color = MiPalette.ChartLine,
            )
        }
}

private fun compactRange(start: LocalDate, end: LocalDate): String {
    return if (start.year == end.year && start.month == end.month) {
        "${start.year}年${start.monthValue}月${start.dayOfMonth}日 - ${end.dayOfMonth}日"
    } else if (start.year == end.year) {
        "${start.year}年${start.monthValue}月${start.dayOfMonth}日 - ${end.monthValue}月${end.dayOfMonth}日"
    } else {
        "${start.format(fullDate)} - ${end.format(fullDate)}"
    }
}

private fun Long.toLocalDate(): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()

private fun missingBluetoothPermissions(context: android.content.Context): List<String> {
    val needed = if (Build.VERSION.SDK_INT >= 31) {
        listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
    return needed.filter {
        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
    }
}
