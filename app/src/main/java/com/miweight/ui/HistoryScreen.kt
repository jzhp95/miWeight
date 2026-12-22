package com.miweight.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.miweight.data.RecordOrigin
import com.miweight.data.RecordTag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.miweight.data.CsvScope
import com.miweight.data.MeasurementEntity
import com.miweight.data.describeExport
import com.miweight.ui.theme.palette
import com.miweight.ui.theme.floatCard
import com.miweight.ui.theme.washBackground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    onAddManual: () -> Unit,
    onOpen: (Long) -> Unit,
    onCompare: (Long, Long) -> Unit = { _, _ -> },
    vm: HistoryViewModel = viewModel(),
) {
    val history by vm.history.collectAsState()
    val ready = vm.isReady(history)
    LaunchedEffect(vm) {
        while (true) {
            vm.refreshZone()
            delay(60_000L)
        }
    }
    LaunchedEffect(history, ready) {
        if (ready && vm.selecting) {
            val visible = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                history.mapTo(HashSet()) { it.id }
            }
            vm.retainVisible(visible)
        }
    }
    BackHandler(enabled = vm.selecting, onBack = vm::exitCompare)
    val leave = {
        if (vm.selecting) vm.exitCompare() else onBack()
    }
    Column(
        Modifier
            .fillMaxSize()
            .washBackground()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        PageHeader("历史记录", leave)
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            item {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(enabled = ready, onClick = vm::beginCompare) { Text("对比") }
                    TextButton(onClick = onAddManual) { Text("手动补录") }
                    if (history.isNotEmpty()) {
                        TextButton(enabled = ready, onClick = { vm.requestExport(history) }) { Text("导出") }
                    }
                }
            }
            item { HistoryFilters(vm) }
            vm.message?.let { message ->
                item { Text(message, color = MaterialTheme.colorScheme.error, fontSize = 14.sp) }
            }
            vm.rangeError?.let { message ->
                item { Text(message, color = MaterialTheme.colorScheme.error, fontSize = 14.sp) }
            }
            if (vm.failed) {
                item { TextButton(onClick = vm::retry) { Text("读取失败，点此重试") } }
            } else if (!ready) {
                item { Text("正在筛选…", color = palette.Muted) }
            } else if (history.isEmpty()) {
                item {
                    Column(Modifier.padding(24.dp)) {
                        Text(if (vm.query == HistoryQuery()) "还没有记录" else "没有符合筛选的记录", color = palette.Muted)
                        if (vm.query != HistoryQuery()) {
                            TextButton(onClick = vm::resetQuery) { Text("清空筛选") }
                        }
                    }
                }
            }
            if (ready && history.size >= 2) {
                item {
                    val recent = history.take(40)
                    Column(Modifier.fillMaxWidth().floatCard().padding(18.dp)) {
                        Text("最近 ${recent.size} 次称重", color = palette.Muted, fontSize = 14.sp)
                        Text(
                            "${recent.minOf { it.weightKg }.digits(2)} – ${recent.maxOf { it.weightKg }.digits(2)} kg",
                            fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
                        )
                        var chart by rememberSaveable { mutableStateOf(true) }
                        TextButton({ chart = !chart }) { Text(if (chart) "仅看下方文字明细" else "显示曲线") }
                        if (chart) WeightChart(recent, Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 5.dp).height(84.dp))
                        Row {
                            Text(recent.last().measuredAt.asDateTime(), Modifier.weight(1f), fontSize = 12.sp, color = palette.Muted)
                            Text(recent.first().measuredAt.asDateTime(), fontSize = 12.sp, color = palette.Muted)
                        }
                    }
                }
            }
            if (ready && history.isNotEmpty()) {
                item {
                    Text(
                        "${if (vm.query == HistoryQuery()) "全部记录" else "筛选结果"}  ·  ${exportCountLine(history.size)}",
                        Modifier.padding(vertical = 16.dp, horizontal = 4.dp),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (ready) items(history, key = { it.id }) { item ->
                HistoryRow(
                    item,
                    selected = item.id in vm.compareIds,
                    onClick = {
                        if (vm.selecting) vm.pressCompare(item.id) else onOpen(item.id)
                    },
                    onLongClick = { vm.pressCompare(item.id) },
                )
            }
        }
        if (vm.selecting) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("已选 ${vm.compareIds.size} 条", fontSize = 16.sp)
                vm.compareMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 14.sp) }
                TextButton(
                    onClick = {
                        val ids = vm.compareIds
                        if (ids.size == 2) onCompare(ids[0], ids[1])
                    },
                    enabled = ready && vm.compareIds.size == 2,
                ) { Text("开始对比") }
            }
        }
    }
    ExportConsentDialog(vm)
}

@Composable
internal fun ExportConsentDialog(vm: HistoryViewModel) {
    val count = vm.exportCount ?: return
    val context = LocalContext.current
    val described = describeExport(vm.exportScope)
    AlertDialog(
        onDismissRequest = vm::cancelExport,
        title = { Text(if (vm.exportScope == CsvScope.Summary) "导出摘要" else "导出完整记录") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    if (vm.filteredExport) "筛选结果 ${exportCountLine(count)}" else exportCountLine(count),
                    fontSize = 16.sp,
                )
                Text(described.fields.joinToString("、"), Modifier.padding(top = 8.dp), fontSize = 14.sp, color = palette.Muted)
                described.privacy?.let { Text(it, Modifier.padding(top = 8.dp), fontSize = 14.sp, color = palette.Ink) }
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = { vm.chooseScope(CsvScope.Summary) }, Modifier.heightIn(min = 48.dp)) {
                    Text(if (vm.exportScope == CsvScope.Summary) "摘要（当前）" else "改为摘要")
                }
                TextButton(onClick = { vm.chooseScope(CsvScope.Full) }, Modifier.heightIn(min = 48.dp)) {
                    Text(if (vm.exportScope == CsvScope.Full) "完整记录（当前）" else "改为完整记录")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.confirmExport(context) }) { Text("分享") }
        },
        dismissButton = {
            TextButton(onClick = vm::cancelExport) { Text("取消") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistoryFilters(vm: HistoryViewModel) {
    val from = vm.query.from
    val to = vm.query.to
    var pickingFrom by rememberSaveable { mutableStateOf(false) }
    var pickingTo by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = vm.keyword,
            onValueChange = { vm.keyword = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("搜索备注") },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { pickingFrom = true }) { Text(from?.toString() ?: "开始日期") }
            TextButton(onClick = { pickingTo = true }) { Text(to?.toString() ?: "结束日期") }
            TextButton(onClick = {
                vm.setRange(null, null)
            }) { Text("清除日期") }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Choice("全部时段", vm.query.part == null) { vm.setPart(null) }
            Choice("早晨", vm.query.part == DayPart.Morning) { vm.setPart(DayPart.Morning) }
            Choice("晚上", vm.query.part == DayPart.Evening) { vm.setPart(DayPart.Evening) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Choice("全部来源", vm.query.origin == null) { vm.setOrigin(null) }
            Choice("手动", vm.query.origin == RecordOrigin.Manual) { vm.setOrigin(RecordOrigin.Manual) }
            Choice("导入", vm.query.origin == RecordOrigin.Csv) { vm.setOrigin(RecordOrigin.Csv) }
            Choice("秤", vm.query.origin == RecordOrigin.ScaleOrOther) { vm.setOrigin(RecordOrigin.ScaleOrOther) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Choice("体脂不限", vm.query.hasFat == null) { vm.setHasFat(null) }
            Choice("有体脂", vm.query.hasFat == true) { vm.setHasFat(true) }
            Choice("无体脂", vm.query.hasFat == false) { vm.setHasFat(false) }
        }
        RecordTag.entries.chunked(3).forEach { group ->
            FlowRow {
                group.forEach { tag ->
                    val selected = vm.query.requiredMask and tag.mask != 0
                    TextButton(onClick = { vm.toggleRequiredTag(tag) }, Modifier.semantics { this.selected = selected }) {
                        Text(
                            tag.label,
                            color = if (selected) palette.Selected else palette.Muted,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
        if (vm.query != HistoryQuery()) TextButton(onClick = vm::resetQuery) { Text("重置筛选") }
    }
    if (pickingFrom) {
        HistoryDatePicker(from, onDismiss = { pickingFrom = false }) { picked ->
            vm.setRange(LocalDate.ofEpochDay(picked), to)
            pickingFrom = false
        }
    }
    if (pickingTo) {
        HistoryDatePicker(to, onDismiss = { pickingTo = false }) { picked ->
            vm.setRange(from, LocalDate.ofEpochDay(picked))
            pickingTo = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistoryDatePicker(current: LocalDate?, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val initial = (current ?: LocalDate.now()).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    val picker = rememberDatePickerState(initialSelectedDateMillis = initial, yearRange = 1900..LocalDate.now().year)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val picked = picker.selectedDateMillis?.let {
                    Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
                }
                if (picked != null) onPick(picked)
                onDismiss()
            }) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    ) { DatePicker(state = picker) }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, Modifier.semantics { this.selected = selected }) {
        Text(
            label,
            color = if (selected) palette.Selected else palette.Muted,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun WeightChart(history: List<MeasurementEntity>, modifier: Modifier = Modifier) {
    val points = history.asReversed()
    val color = palette.Selected
    val min = points.minOf { it.weightKg }
    val max = points.maxOf { it.weightKg }
    val tones = palette
    Canvas(modifier.semantics {
        contentDescription = "最近${points.size}次称重，最低${Metric.Weight.spoken(min)}，最高${Metric.Weight.spoken(max)}，下方逐条列出"
    }) {
        val span = (max - min).coerceAtLeast(0.4)
        val path = Path()
        points.forEachIndexed { index, item ->
            val x = if (points.size == 1) size.width / 2 else index / (points.size - 1f) * size.width
            val y = size.height - ((item.weightKg - min) / span * (size.height - 8f)).toFloat() - 4f
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        val last = points.last()
        val x = size.width
        val y = size.height - ((last.weightKg - min) / span * (size.height - 8f)).toFloat() - 4f
        drawCircle(tones.Apricot, radius = 4.dp.toPx(), center = Offset(x, y))
    }
}

@Composable
private fun HistoryRow(
    item: MeasurementEntity,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().semantics { this.selected = selected }.combinedClickable(onClick = onClick, onLongClickLabel = "选择记录进行对比", onLongClick = onLongClick).padding(horizontal = 4.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(item.measuredAt.asDateTime(), color = palette.Ink, fontSize = 15.sp)
                Text(
                    item.measurementStatus(),
                    modifier = Modifier.padding(top = 2.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                )
            }
            Text(
                "${item.weightKg.digits(2)} kg",
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) palette.Selected else palette.Ink,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
    }
}
