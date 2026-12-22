package com.miweight.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.miweight.ui.theme.palette
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun ReportScreen(
    onBack: () -> Unit,
    onRecord: (Long) -> Unit,
    vm: ReportViewModel = viewModel(),
) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    var metric by rememberSaveable { mutableStateOf(Metric.Weight) }
    val window = vm.window
    val bundle = vm.bundle?.takeIf { it.window == window }
    var reportPreview by remember(bundle, metric) { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回") }
            Text(if (window?.period == ReportPeriod.Month) "月报" else "周报", fontWeight = FontWeight.Bold, fontSize = 24.sp)
            if (bundle != null && window != null) {
                TextButton(onClick = {
                    reportPreview = bundle.shareText(metric)
                }) { Text("分享") }
            }
        }
        when {
            window == null -> {
            Text(vm.error ?: REPORT_DATE_INVALID, Modifier.padding(top = 12.dp), color = palette.Ink, fontSize = 16.sp)
            TextButton(onClick = onBack, Modifier.heightIn(min = 48.dp)) { Text("返回") }
            }
            vm.failed -> {
                Text(vm.error ?: REPORT_READ_FAILED, Modifier.padding(top = 12.dp), color = palette.Ink, fontSize = 16.sp)
                TextButton(onClick = { vm.retry() }, Modifier.heightIn(min = 48.dp)) { Text("重试") }
            }
            bundle == null -> {
                Text(REPORT_LOADING, Modifier.padding(top = 12.dp), color = palette.Muted, fontSize = 16.sp)
            }
            else -> {
            val report = bundle.reports.getValue(metric)
            val label = periodLabel(window)
            Text(
                window.start.asBirthday() + " – " + window.through.asBirthday() + (label?.let { " · $it" } ?: ""),
                Modifier.padding(top = 8.dp), fontSize = 16.sp,
            )
            Text(DAY_BASIS, color = palette.Muted, fontSize = 13.sp)
            Text(periodSampleLine(report), Modifier.padding(top = 12.dp), fontSize = 16.sp)
            Text(
                report.dayAverage?.let { "${it.roundedPlain(metric.decimals)} ${metric.unit}" } ?: "—",
                fontSize = 32.sp, fontWeight = FontWeight.Light,
            )
            Text(comparisonLine(report), fontSize = 16.sp)
            Text(
                "对照期 ${report.comparison.start.asBirthday()} – ${report.comparison.through.asBirthday()}",
                color = palette.Muted, fontSize = 13.sp,
            )
            androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                SummaryValue("最高", report.high?.roundedPlain(metric.decimals))
                SummaryValue("最低", report.low?.roundedPlain(metric.decimals))
                SummaryValue("日均", report.dayAverage?.roundedPlain(metric.decimals))
            }
            val series = bundle.series.getValue(metric)
            if (series.points.isEmpty()) {
                Text(missingMetricCaption(metric), Modifier.padding(vertical = 24.dp), color = palette.Muted)
            } else {
                DailyCurve(series.points, metric) { vm.openDay(it) }
                Text(LEGEND_DAILY, color = palette.Muted, fontSize = 13.sp)
                Text(LEGEND_SMOOTH, color = palette.Muted, fontSize = 13.sp)
            }
            Text("其他指标", Modifier.padding(top = 16.dp), fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Metric.entries.filter { it != metric }.forEach { other ->
                val otherReport = bundle.reports.getValue(other)
                val value = if (otherReport.validCount == 0) {
                    missingMetricCaption(other)
                } else {
                    "${otherReport.dayAverage!!.roundedPlain(other.decimals)} ${other.unit}"
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(other.title, Modifier.weight(1f))
                    Text(value, color = if (otherReport.validCount == 0) palette.Muted else palette.Ink)
                }
            }
            TextButton(
                onClick = { vm.openDetails() },
                enabled = series.points.isNotEmpty(),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("查看明细") }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { vm.page(-1) }, Modifier.heightIn(min = 48.dp)) { Text("上一期") }
                TextButton(
                    onClick = { vm.page(1) },
                    enabled = pageWindow(window, 1, today) != null,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("下一期") }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Metric.entries.forEach { choice ->
                    TextButton(onClick = { metric = choice }, Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text(choice.title, fontWeight = if (choice == metric) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
    }
    val openSeries = bundle?.series?.get(metric)
    if (vm.browsing && window != null && openSeries != null) {
        val date = vm.selectedDate
        if (date == null) {
            AlertDialog(
                onDismissRequest = { vm.closeDetails() },
                title = { Text("全部记录日", fontSize = 18.sp) },
                text = {
                    LazyColumn(Modifier.heightIn(max = 340.dp)) {
                        items(openSeries.points, key = { it.date.toEpochDay() }) { point ->
                            Row(Modifier.fillMaxWidth().clickable { vm.select(point.date) }.heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(point.date.asBirthday(), Modifier.weight(1f))
                                Text("${point.average.roundedPlain(metric.decimals)} ${metric.unit}")
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { vm.closeDetails() }) { Text("关闭") } },
            )
        } else {
            val request = remember(bundle, date, metric) { Any() }
            val shown by androidx.compose.runtime.key(request) {
                androidx.compose.runtime.produceState<List<com.miweight.data.MeasurementEntity>?>(null) {
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        participating(bundle.rows, date, metric, null, bundle.now, bundle.zone)
                    }
                }
            }
            AlertDialog(
                onDismissRequest = { vm.select(null) },
                title = { Text(date.asBirthday() + " · 参与日均的记录", fontSize = 18.sp) },
                text = {
                    val records = shown
                    if (records == null) Text("正在读取…")
                    else if (records.isEmpty()) {
                        Text(missingMetricCaption(metric), color = palette.Muted)
                    } else {
                        LazyColumn(Modifier.heightIn(max = 340.dp)) {
                            items(records, key = { it.id }) { row ->
                                Row(Modifier.fillMaxWidth().clickable {
                                    onRecord(row.id)
                                }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(row.measuredAt.asDateTime(true).takeLast(8), Modifier.weight(1f))
                                    Text(metric.read(row)?.let { "${it.roundedPlain(metric.decimals)} ${metric.unit}" } ?: "—")
                                    Icon(Icons.Outlined.ChevronRight, "查看记录")
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { vm.select(null) }) { Text("返回") } },
            )
        }
    }
    }
    reportPreview?.let { text ->
        SharePreview("分享报告", text) { reportPreview = null }
    }
}
