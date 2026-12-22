package com.miweight.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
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
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.ensureActive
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
import com.miweight.ui.theme.palette
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.round

private data class TrendResult(
    val trend: Trend, val series: DailySeries, val byDate: Map<LocalDate, List<MeasurementEntity>>,
)

@Composable
internal fun TrendsScreen(
    history: List<MeasurementEntity>,
    today: LocalDate,
    now: Instant,
    onHistory: () -> Unit,
    onRecord: (Long) -> Unit,
    onReport: (ReportPeriod, LocalDate) -> Unit,
) {
    var metric by rememberSaveable { mutableStateOf(Metric.Weight) }
    var period by rememberSaveable { mutableStateOf(Period.Month) }
    var filter by rememberSaveable { mutableStateOf<DayPart?>(null) }
    var daily by rememberSaveable { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val clock = now
    // Only a change to the query invalidates the visible result. Keep the
    // current calendar, dialogs and scroll position mounted during a clock tick.
    val query = remember(metric, period, filter, zone, daily) { Any() }
    val result by key(query) {
        produceState<TrendResult?>(null, history, today, clock) {
            value = withContext(Dispatchers.Default) {
                val trend = history.trend(metric, period, today, filter, clock, zone) { ensureActive() }
                val series = if (daily) dailyStats(history, metric, filter, trend.start, trend.end, clock, zone)
                    else DailySeries(emptyList(), 0, null, null)
                ensureActive()
                val byDate = history.asSequence().filter { it.deletedAt == null && it.measuredAt <= clock.toEpochMilli() }
                    .groupBy { it.measuredAt.localDay(zone) }
                TrendResult(trend, series, byDate)
            }
        }
    }
    var selectedEpoch by rememberSaveable { mutableLongStateOf(Long.MIN_VALUE) }
    val selectedDate = if (selectedEpoch == Long.MIN_VALUE) null else runCatching { LocalDate.ofEpochDay(selectedEpoch) }.getOrNull()
    fun select(date: LocalDate?) { selectedEpoch = date?.toEpochDay() ?: Long.MIN_VALUE }
    val scroll = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("身体趋势", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 24.sp)
            TextButton(onClick = { onReport(ReportPeriod.Week, defaultWindow(ReportPeriod.Week, today).start) },
                Modifier.heightIn(min = 48.dp)) { Text("周报") }
            TextButton(onClick = { onReport(ReportPeriod.Month, defaultWindow(ReportPeriod.Month, today).start) },
                Modifier.heightIn(min = 48.dp)) { Text("月报") }
            IconButton(onClick = onHistory) { Icon(Icons.Outlined.CalendarToday, "历史记录") }
        }
        FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.SpaceBetween) {
            Metric.entries.forEach { choice ->
                val active = choice == metric
                Column(Modifier.selectable(active, role = Role.Tab) { metric = choice }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(choice.title, fontSize = 16.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        color = if (active) palette.Ink else palette.Muted)
                    Spacer(Modifier.padding(top = 7.dp).size(38.dp, 3.dp)
                        .background(if (active) palette.Selected else Color.Transparent, CircleShape))
                }
            }
        }
        FlowRow(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(20.dp)).background(palette.Track)
            .selectableGroup().padding(3.dp)) {
            Period.entries.forEach { choice ->
                val active = period == choice
                Text(choice.title, Modifier.widthIn(min = 52.dp).weight(1f).clip(CircleShape)
                    .background(if (active) palette.Selected else Color.Transparent)
                    .selectable(active, role = Role.Tab) { period = choice }.padding(vertical = 7.dp),
                    textAlign = TextAlign.Center, fontSize = 14.sp, color = if (active) palette.OnSelected else palette.Ink)
            }
        }
        if (!daily) {
            val change = result?.trend?.change
            val value = change?.let { metric.spoken(it, true).removePrefix(metric.title) } ?: "暂无"
            FlowRow(Modifier.padding(top = 10.dp)) {
                Text(value, fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Light)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val range = if (daily) DAY_BASIS else if (period == Period.All) "全部" else "近${period.title}"
            Text(if (daily) range else "${range}变化", Modifier.weight(1f), fontSize = 13.sp)
            DayPart.entries.forEach { part ->
                val active = filter == null || part == filter
                Row(Modifier.semantics { stateDescription = if (active) "已显示" else "已隐藏" }
                    .clickable { filter = if (filter == part) null else part }.padding(start = 14.dp, top = 9.dp, bottom = 9.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).background(if (active) part.tint else palette.Line, CircleShape))
                    Text(part.label, Modifier.padding(start = 5.dp), color = if (active) palette.Ink else palette.Muted, fontSize = 13.sp)
                }
            }
        }
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            listOf(false to "原始记录", true to "日均趋势").forEach { (mode, title) ->
                val active = daily == mode
                Text(title, Modifier.weight(1f).heightIn(min = 48.dp).wrapContentHeight(Alignment.CenterVertically)
                    .selectable(active, role = Role.Tab) { daily = mode },
                    textAlign = TextAlign.Center, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    color = if (active) palette.Ink else palette.Muted)
            }
        }
        val (trend, series, byDate) = result ?: run {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            return@Column
        }
        if (daily) {
            if (series.points.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(170.dp), contentAlignment = Alignment.Center) {
                    Text(missingMetricCaption(metric).let { "这段时间$it" }, color = palette.Muted)
                }
            } else {
                DailyCurve(series.points, metric) { select(it) }
                Text(LEGEND_DAILY, fontSize = 13.sp, color = palette.Muted)
                Text(LEGEND_SMOOTH, fontSize = 13.sp, color = palette.Muted)
                FlowRow(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("$RECORD_BASIS ${series.recordAverage!!.roundedPlain(metric.decimals)} ${metric.unit}", fontSize = 14.sp)
                        Text("$DAY_BASIS ${series.dayAverage!!.roundedPlain(metric.decimals)} ${metric.unit}", fontSize = 14.sp)
                        Text("${series.points.size} 天，${series.recordCount} 条", fontSize = 13.sp, color = palette.Muted)
                    }
                    TextButton(onClick = { select(series.points.last().date) }, Modifier.heightIn(min = 48.dp)) {
                        Text("查看明细")
                    }
                }
            }
        } else if (trend.points.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(170.dp), contentAlignment = Alignment.Center) {
                Text("这段时间没有${filter?.label.orEmpty()}${metric.title}记录", color = palette.Muted)
            }
        } else {
            TrendGraph(trend, metric) { select(it) }
            FlowRow(Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween) {
                SummaryValue("最高", trend.high?.digits(metric.decimals))
                SummaryValue("最低", trend.low?.digits(metric.decimals))
                SummaryValue(RECORD_BASIS, trend.average?.roundedPlain(metric.decimals))
            }
        }
        HorizontalDivider(color = palette.Line)
        Calendar(today, byDate.keys) { select(it) }
    }
    val byDate = result?.byDate ?: return
    selectedDate?.let { date ->
        AlertDialog(
            onDismissRequest = { select(null) },
            title = { Text(date.asBirthday() + " · 称重记录", fontSize = 18.sp) },
            text = {
                val shown = remember(byDate, date, daily, metric, filter, zone) {
                    val records = byDate[date].orEmpty()
                    if (daily) records.asReversed().filter {
                        metric.read(it)?.isFinite() == true && (filter == null || it.measuredAt.dayPart(zone) == filter)
                    } else records
                }
                if (shown.isEmpty()) {
                    Text(missingMetricCaption(metric), color = palette.Muted)
                } else LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    items(shown, key = { it.id }) { row ->
                        Row(Modifier.fillMaxWidth().clickable {
                            onRecord(row.id)
                        }.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(row.measuredAt.asDateTime(true).takeLast(8), Modifier.weight(1f))
                            Text(metric.read(row)?.let { "${it.digits(metric.decimals)} ${metric.unit}" } ?: "—")
                            Icon(Icons.Outlined.ChevronRight, "身体报告")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { select(null) }) { Text("关闭") } },
        )
    }
}

private val DayPart.tint @Composable get() = if (this == DayPart.Morning) palette.Selected else Color(0xFFE48321)

@Composable
private fun ChartDetails(count: Int, date: (Int) -> LocalDate, description: (Int) -> String, onDay: (LocalDate) -> Unit) {
    var show by rememberSaveable { mutableStateOf(false) }
    TextButton({ show = true }) { Text("文字明细 · $count") }
    if (show) AlertDialog(onDismissRequest = { show = false }, title = { Text("趋势明细") },
        text = {
            LazyColumn(Modifier.heightIn(max = 400.dp)) {
                items(count) { index ->
                    val i = count - 1 - index
                    Text(date(i).asBirthday() + " · " + description(i),
                        Modifier.fillMaxWidth().clickable { show = false; onDay(date(i)) }.padding(vertical = 14.dp))
                }
            }
        }, confirmButton = { TextButton({ show = false }) { Text("关闭") } })
}

@Composable
internal fun DailyCurve(points: List<DailyPoint>, metric: Metric, onDay: (LocalDate) -> Unit) {
    if (points.isEmpty()) return
    val open by rememberUpdatedState(onDay)
    val tones = palette
    var width by remember { mutableIntStateOf(1) }
    val request = remember(points, width) { Any() }
    fun project(): Triple<List<DailyPoint>, List<DailyPoint>, Pair<Double, Double>> {
        val averages = dailyPlot(points, width, false)
        val means = dailyPlot(points, width, true)
        val values = averages.map { it.average } + means.mapNotNull { it.smooth }
        return Triple(averages, means, values.min() to values.max())
    }
    val bounds = if (points.size < 500) remember(request) { project() } else key(request) {
        produceState<Triple<List<DailyPoint>, List<DailyPoint>, Pair<Double, Double>>?>(null) {
            value = withContext(Dispatchers.Default) { project() }
        }.value
    }
    fun label(i: Int): String {
        val p = points[i]
        return metric.spoken(p.average) + "，7 日均线" + metric.spoken(p.smooth)
    }
    Canvas(Modifier.fillMaxWidth().height(170.dp).onSizeChanged { width = it.width }
        .semantics { contentDescription = "日均趋势，${points.last().date.asBirthday()}，${label(points.lastIndex)}" }
        .pointerInput(points) {
            detectTapGestures { pos ->
                val position = pos.x / size.width
                points.minByOrNull { abs(fraction(it.date, points.first().date, points.last().date) - position) }
                    ?.let { open(it.date) }
            }
        }) {
        val (averages, means, range) = bounds ?: return@Canvas
        val (low, high) = range
        val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
        fun stroke(line: List<DailyPoint>, color: Color, smooth: Boolean) {
            var previous: Offset? = null
            for (p in line) {
                val value = if (smooth) p.smooth!! else p.average
                val y = if (high == low) .5f else ((high - value) / (high - low)).toFloat()
                val pos = Offset(fraction(p.date, points.first().date, points.last().date) * size.width, y * size.height)
                if (p.joined) previous?.let {
                    drawLine(color, it, pos, 1.8.dp.toPx(), pathEffect = if (smooth) dash else null)
                }
                if (!smooth || !p.joined) drawCircle(color, if (line.size < 90) 3.dp.toPx() else 1.dp.toPx(), pos)
                previous = pos
            }
        }
        stroke(means, tones.Muted, true)
        stroke(averages, tones.Selected, false)
    }
    ChartDetails(points.size, { points[it].date }, ::label, onDay)
}

@Composable
private fun TrendGraph(trend: Trend, metric: Metric, onDay: (LocalDate) -> Unit) {
    val low = requireNotNull(trend.low)
    val high = requireNotNull(trend.high)
    val step = ceil((high - low).coerceAtLeast(.12) / 3 * 10) / 10
    val bottom = round(((high + low) / 2 - 2 * step) * 10) / 10
    val days = ChronoUnit.DAYS.between(trend.start, trend.end)
    var width by remember { mutableIntStateOf(1) }
    fun location(r: Reading) = Offset(.02f + .96f * fraction(r.date, trend.start, trend.end),
        (.95 - .9 * (r.value - bottom) / (4 * step)).toFloat())
    val request = remember(trend, width) { Any() }
    val points by key(request) {
        produceState<List<Pair<Reading, Offset>>>(emptyList()) {
            value = withContext(Dispatchers.Default) {
                trend.sampledReadings(width).map { it to location(it) }
            }
        }
    }
    val full = trend.points
    var focusedDay by rememberSaveable(metric) { mutableStateOf<Long?>(null) }
    var focusedPart by rememberSaveable(metric) { mutableStateOf<DayPart?>(null) }
    val focus = full.focusIndex(focusedDay, focusedPart)
    fun selectPoint(index: Int) {
        focusedDay = full[index].date.toEpochDay()
        focusedPart = full[index].part
    }
    fun closest(p: Offset): Int {
        val insertion = full.binarySearch { location(it).x.compareTo(p.x) }
        val mid = if (insertion >= 0) insertion else -insertion - 1
        return (maxOf(0, mid - 2)..minOf(full.lastIndex, mid + 2)).minWith(
            compareBy<Int> { abs(location(full[it]).x - p.x) }.thenBy { abs(location(full[it]).y - p.y) })
    }
    Column {
        val r = full[focus]
        val current = r to location(r)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton({
                var index = focus
                while (index > 0 && full[index].date == r.date) index--
                selectPoint(index)
            }, enabled = r.date != full.first().date) { Text("上一天") }
            ChartDetails(full.size, { full[it].date }, { full[it].part.label + metric.spoken(full[it].value) }, onDay)
            TextButton({
                var index = focus
                while (index < full.lastIndex && full[index].date == r.date) index++
                selectPoint(index)
            }, enabled = r.date != full.last().date) { Text("下一天") }
        }
        Row(Modifier.fillMaxWidth().clickable { onDay(r.date) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("${r.date.format(dayFormat)}  ${r.part.label}", Modifier.weight(1f), fontSize = 13.sp, color = palette.Muted)
            Text("${r.value.digits(metric.decimals)} ${metric.unit}", color = palette.Selected,
                fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Icon(Icons.Outlined.ChevronRight, "当天记录", Modifier.size(16.dp))
        }
        Row(Modifier.fillMaxWidth().height(if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) 210.dp else 138.dp)) {
            Column(Modifier.fillMaxHeight().padding(end = 5.dp), verticalArrangement = Arrangement.SpaceBetween) {
                for (index in 4 downTo 0) Text((bottom + index * step).digits(1).trimEnd('0').trimEnd('.', ','),
                    fontSize = 11.sp, color = palette.Muted)
            }
            val open by rememberUpdatedState(onDay)
            val tones = palette
            val tints = DayPart.entries.associateWith { it.tint }
            Canvas(Modifier.weight(1f).fillMaxHeight().onSizeChanged { width = it.width }
                .semantics { contentDescription = "${r.date.asBirthday()}，${r.part.label}，${metric.spoken(r.value)}，可切换前后有记录的日期" }
                .pointerInput(trend) {
                    detectTapGestures { pos ->
                        open(full[closest(Offset(pos.x / size.width, pos.y / size.height))].date)
                    }
                }
                .pointerInput(trend) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        selectPoint(closest(Offset(change.position.x / size.width, change.position.y / size.height)))
                    }
                }) {
                fun position(p: Offset) = Offset(p.x * size.width, p.y * size.height)
                val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
                for (i in 0..4) {
                    val y = (.05f + i * .225f) * size.height
                    drawLine(tones.Line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = dash)
                }
                DayPart.entries.forEach { part ->
                    var previous: Offset? = null
                    points.forEach { (row, p) ->
                        if (row.part == part) {
                            val at = position(p)
                            previous?.let { drawLine(tints.getValue(part), it, at, 1.8.dp.toPx()) }
                            if (points.size <= 85 || previous == null) {
                                drawCircle(tints.getValue(part), 3.4.dp.toPx(), at)
                                drawCircle(tones.Page, 1.9.dp.toPx(), at)
                            }
                            previous = at
                        }
                    }
                    previous?.let { drawCircle(tints.getValue(part), 4.dp.toPx(), it) }
                }
                current.let { (selected, p) ->
                    val at = position(p)
                    drawLine(tones.Muted, Offset(at.x, 0f), Offset(at.x, size.height), 1.dp.toPx(), pathEffect = dash)
                    drawCircle(tints.getValue(selected.part), 6.dp.toPx(), at)
                    drawCircle(tones.Page, 3.dp.toPx(), at)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 22.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            val divisions = minOf(days.toInt(), if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f) 1 else 4)
            val format = if (days > 180) DateTimeFormatter.ofPattern("yy.MM") else dayFormat
            for (i in 0..divisions) {
                Text(trend.start.plusDays(days * i / divisions.coerceAtLeast(1)).format(format),
                    color = palette.Muted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun Calendar(today: LocalDate, dates: Set<LocalDate>, onDay: (LocalDate) -> Unit) {
    var shift by rememberSaveable { mutableIntStateOf(0) }
    val month = YearMonth.from(today).plusMonths(shift.toLong())
    val first = month.atDay(1).dayOfWeek.value % 7
    val earliest = remember(dates, today) { dates.minOrNull() ?: today }
    Text("称重日历", Modifier.padding(top = 14.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        IconButton(onClick = { shift-- }, enabled = month > YearMonth.from(earliest)) {
            Icon(Icons.Outlined.ChevronLeft, "上个月")
        }
        Text("${month.year}年${month.monthValue}月", Modifier.width(128.dp), textAlign = TextAlign.Center)
        IconButton(onClick = { shift++ }, enabled = shift < 0) { Icon(Icons.Outlined.ChevronRight, "下个月") }
    }
    val stats by key(dates, today, month) {
        produceState<Streak?>(null) {
            value = withContext(Dispatchers.Default) { streak(dates, today, month) }
        }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        listOf(
            (if (shift == 0) "本月记录" else "当月记录") to stats?.monthDays,
            "当前连续" to stats?.current,
            "最长连续" to stats?.longest,
        ).forEach { (label, count) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(count?.let { "$it 天" } ?: "—", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = palette.Selected)
                Text(label, fontSize = 13.sp, color = palette.Muted)
            }
        }
    }
    Row {
        "日一二三四五六".forEach {
            Text(it.toString(), Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 12.sp, color = palette.Muted)
        }
    }
    val large = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    repeat((first + month.lengthOfMonth() + 6) / 7) { row ->
        Row {
            repeat(7) { col ->
                val day = row * 7 + col - first + 1
                if (day !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f))
                else {
                    val date = month.atDay(day)
                    val marked = date in dates
                    val active = date == today
                    Box(Modifier.weight(1f).height(48.dp).semantics {
                        contentDescription = date.asBirthday() + if (marked) "，有记录" else "，无记录"
                    }.clickable(enabled = marked) { onDay(date) },
                        contentAlignment = Alignment.Center) {
                        Box(Modifier.size(if (large) 39.dp else 31.dp).background(if (active) palette.Selected else Color.Transparent, CircleShape),
                            contentAlignment = Alignment.Center) {
                            Text(day.toString(), color = if (active) palette.OnSelected else palette.Ink,
                                fontSize = if (large) 12.sp else 14.sp)
                        }
                        if (marked) Box(Modifier.align(Alignment.BottomCenter).size(4.dp).background(palette.Selected, CircleShape))
                    }
                }
            }
        }
    }
}
