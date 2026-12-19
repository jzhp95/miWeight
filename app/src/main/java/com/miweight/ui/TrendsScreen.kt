package com.miweight.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.miweight.data.MeasurementEntity
import com.miweight.ui.theme.MiPalette
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.round

@Composable
internal fun TrendsScreen(
    history: List<MeasurementEntity>,
    today: LocalDate,
    onHistory: () -> Unit,
    onRecord: (Long) -> Unit,
) {
    var metric by rememberSaveable { mutableStateOf(Metric.Weight) }
    var period by rememberSaveable { mutableStateOf(Period.Month) }
    var filter by rememberSaveable { mutableStateOf<DayPart?>(null) }
    val trend = remember(metric, period, history, today, filter) { history.trend(metric, period, today, filter) }
    val byDate = remember(history) { history.groupBy { it.measuredAt.localDay() } }
    var selectedDate by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("身体趋势", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 24.sp)
            IconButton(onClick = onHistory) { Icon(Icons.Outlined.CalendarToday, "历史记录") }
        }
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.SpaceBetween) {
            Metric.entries.forEach { choice ->
                val active = choice == metric
                Column(Modifier.selectable(active, role = Role.Tab) { metric = choice }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(choice.title, fontSize = 16.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        color = if (active) MiPalette.Ink else MiPalette.Muted)
                    Spacer(Modifier.padding(top = 7.dp).size(38.dp, 3.dp)
                        .background(if (active) MiPalette.Selected else Color.Transparent, CircleShape))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(CircleShape).background(MiPalette.Track)
            .selectableGroup().padding(3.dp)) {
            Period.entries.forEach { choice ->
                val active = period == choice
                Text(choice.title, Modifier.weight(1f).clip(CircleShape)
                    .background(if (active) MiPalette.Selected else Color.Transparent)
                    .selectable(active, role = Role.Tab) { period = choice }.padding(vertical = 7.dp),
                    textAlign = TextAlign.Center, fontSize = 14.sp, color = if (active) Color.White else MiPalette.Ink)
            }
        }
        val change = trend.change
        val value = if (change == null) "—" else (if (change > 0) "+" else "") + change.digits(metric.decimals)
        Row(Modifier.padding(top = 10.dp)) {
            Text(value, Modifier.alignByBaseline(), fontSize = 41.sp, fontWeight = FontWeight.Light)
            Text(if (metric.unit == "%") "百分点" else metric.unit, Modifier.alignByBaseline().padding(start = 6.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val range = if (period == Period.All) "全部" else "近${period.title}"
            Text("${range}变化", Modifier.weight(1f), fontSize = 13.sp)
            DayPart.entries.forEach { part ->
                val active = filter == null || part == filter
                Row(Modifier.semantics { stateDescription = if (active) "已显示" else "已隐藏" }
                    .clickable { filter = if (filter == part) null else part }.padding(start = 14.dp, top = 9.dp, bottom = 9.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).background(if (active) part.tint else MiPalette.Line, CircleShape))
                    Text(part.label, Modifier.padding(start = 5.dp), color = if (active) MiPalette.Ink else MiPalette.Muted, fontSize = 13.sp)
                }
            }
        }
        if (trend.points.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(170.dp), contentAlignment = Alignment.Center) {
                Text("这段时间没有${filter?.label.orEmpty()}${metric.title}记录", color = MiPalette.Muted)
            }
        } else {
            TrendGraph(trend, metric) { selectedDate = it }
            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween) {
                SummaryValue("最高", trend.high?.digits(metric.decimals))
                SummaryValue("最低", trend.low?.digits(metric.decimals))
                SummaryValue("平均", trend.average?.digits(metric.decimals))
            }
        }
        HorizontalDivider(color = MiPalette.Line)
        Calendar(today, byDate.keys) { selectedDate = it }
    }
    selectedDate?.let { date ->
        AlertDialog(
            onDismissRequest = { selectedDate = null },
            title = { Text(date.asBirthday() + " · 称重记录", fontSize = 18.sp) },
            text = {
                LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    items(byDate[date].orEmpty(), key = { it.id }) { row ->
                        Row(Modifier.fillMaxWidth().clickable {
                            selectedDate = null
                            onRecord(row.id)
                        }.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(row.measuredAt.asDateTime(true).takeLast(8), Modifier.weight(1f))
                            Text(metric.read(row)?.let { "${it.digits(metric.decimals)} ${metric.unit}" } ?: "—")
                            Icon(Icons.Outlined.ChevronRight, "身体报告")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selectedDate = null }) { Text("关闭") } },
        )
    }
}

private val DayPart.tint get() = if (this == DayPart.Morning) MiPalette.Selected else Color(0xFFE48321)

@Composable
private fun TrendGraph(trend: Trend, metric: Metric, onDay: (LocalDate) -> Unit) {
    val low = requireNotNull(trend.low)
    val high = requireNotNull(trend.high)
    val step = ceil((high - low).coerceAtLeast(.12) / 3 * 10) / 10
    val bottom = round(((high + low) / 2 - 2 * step) * 10) / 10
    val days = ChronoUnit.DAYS.between(trend.start, trend.end)
    val points = remember(trend) {
        trend.points.map { r ->
            val x = if (days == 0L) .5f else ChronoUnit.DAYS.between(trend.start, r.date).toFloat() / days
            r to Offset(.02f + .96f * x, (.95 - .9 * (r.value - bottom) / (4 * step)).toFloat())
        }
    }
    var focus by remember(trend) { mutableStateOf<Pair<Reading, Offset>?>(null) }
    fun closest(p: Offset) = points.minWithOrNull(
        compareBy<Pair<Reading, Offset>> { abs(it.second.x - p.x) }.thenBy { abs(it.second.y - p.y) },
    )
    Column {
        val current = focus ?: points.last()
        val r = current.first
        Row(Modifier.fillMaxWidth().clickable { onDay(r.date) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("${r.date.format(dayFormat)}  ${r.part.label}", Modifier.weight(1f), fontSize = 13.sp, color = MiPalette.Muted)
            Text("${r.value.digits(metric.decimals)} ${metric.unit}", color = MiPalette.Selected,
                fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Icon(Icons.Outlined.ChevronRight, "当天记录", Modifier.size(16.dp))
        }
        Row(Modifier.fillMaxWidth().height(138.dp)) {
            Column(Modifier.fillMaxHeight().padding(end = 5.dp), verticalArrangement = Arrangement.SpaceBetween) {
                for (index in 4 downTo 0) Text((bottom + index * step).digits(1).trimEnd('0').trimEnd('.', ','),
                    fontSize = 11.sp, color = MiPalette.Muted)
            }
            val open by rememberUpdatedState(onDay)
            Canvas(Modifier.weight(1f).fillMaxHeight()
                .semantics { contentDescription = "${metric.title}走势，点按查看当日记录，横向滑动查看数值" }
                .pointerInput(points) {
                    detectTapGestures { pos ->
                        closest(Offset(pos.x / size.width, pos.y / size.height))?.let { open(it.first.date) }
                    }
                }
                .pointerInput(points) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        focus = closest(Offset(change.position.x / size.width, change.position.y / size.height))
                    }
                }) {
                fun position(p: Offset) = Offset(p.x * size.width, p.y * size.height)
                val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
                for (i in 0..4) {
                    val y = (.05f + i * .225f) * size.height
                    drawLine(MiPalette.Line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = dash)
                }
                DayPart.entries.forEach { part ->
                    var previous: Offset? = null
                    points.forEach { (row, p) ->
                        if (row.part == part) {
                            val at = position(p)
                            previous?.let { drawLine(part.tint, it, at, 1.8.dp.toPx()) }
                            if (points.size <= 85 || previous == null) {
                                drawCircle(part.tint, 3.4.dp.toPx(), at)
                                drawCircle(MiPalette.Page, 1.9.dp.toPx(), at)
                            }
                            previous = at
                        }
                    }
                    previous?.let { drawCircle(part.tint, 4.dp.toPx(), it) }
                }
                current.let { (selected, p) ->
                    val at = position(p)
                    drawLine(MiPalette.Muted, Offset(at.x, 0f), Offset(at.x, size.height), 1.dp.toPx(), pathEffect = dash)
                    drawCircle(selected.part.tint, 6.dp.toPx(), at)
                    drawCircle(MiPalette.Page, 3.dp.toPx(), at)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 22.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            val divisions = minOf(days.toInt(), 4)
            val format = if (days > 180) DateTimeFormatter.ofPattern("yy.MM") else dayFormat
            for (i in 0..divisions) {
                Text(trend.start.plusDays(days * i / divisions.coerceAtLeast(1)).format(format),
                    color = MiPalette.Muted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun Calendar(today: LocalDate, dates: Set<LocalDate>, onDay: (LocalDate) -> Unit) {
    var shift by rememberSaveable { mutableIntStateOf(0) }
    val month = YearMonth.from(today).plusMonths(shift.toLong())
    val first = month.atDay(1).dayOfWeek.value % 7
    val earliest = remember(dates) { dates.minOrNull() ?: today }
    Text("称重日历", Modifier.padding(top = 14.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        IconButton(onClick = { shift-- }, enabled = month > YearMonth.from(earliest)) {
            Icon(Icons.Outlined.ChevronLeft, "上个月")
        }
        Text("${month.year}年${month.monthValue}月", Modifier.width(128.dp), textAlign = TextAlign.Center)
        IconButton(onClick = { shift++ }, enabled = shift < 0) { Icon(Icons.Outlined.ChevronRight, "下个月") }
    }
    Row {
        "日一二三四五六".forEach {
            Text(it.toString(), Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 12.sp, color = MiPalette.Muted)
        }
    }
    repeat((first + month.lengthOfMonth() + 6) / 7) { row ->
        Row {
            repeat(7) { col ->
                val day = row * 7 + col - first + 1
                if (day !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f))
                else {
                    val date = month.atDay(day)
                    val marked = date in dates
                    val active = date == today
                    Box(Modifier.weight(1f).height(38.dp).semantics {
                        contentDescription = date.asBirthday() + if (marked) "，有记录" else "，无记录"
                    }.clickable(enabled = marked) { onDay(date) },
                        contentAlignment = Alignment.Center) {
                        Box(Modifier.size(31.dp).background(if (active) MiPalette.Selected else Color.Transparent, CircleShape),
                            contentAlignment = Alignment.Center) {
                            Text(day.toString(), color = if (active) Color.White else MiPalette.Ink, fontSize = 14.sp)
                        }
                        if (marked) Box(Modifier.align(Alignment.BottomCenter).size(4.dp).background(MiPalette.Selected, CircleShape))
                    }
                }
            }
        }
    }
}
