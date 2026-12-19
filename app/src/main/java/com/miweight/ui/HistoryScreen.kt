package com.miweight.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.miweight.data.ManualMeasurement
import com.miweight.data.MeasurementEntity
import com.miweight.ui.theme.MiPalette
import com.miweight.ui.theme.floatCard
import com.miweight.ui.theme.washBackground

@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    onAddManual: () -> Unit,
    onOpen: (Long) -> Unit,
    vm: HistoryViewModel = viewModel(),
) {
    val history by vm.history.collectAsState()
    val context = LocalContext.current
    Column(
        Modifier
            .fillMaxSize()
            .washBackground()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        PageHeader("历史记录", onBack) {
            TextButton(onClick = onAddManual) { Text("手动补录") }
            if (history.isNotEmpty()) TextButton(onClick = { vm.export(context) }) { Text("导出") }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            vm.message?.let { message ->
                item { Text(message, color = MaterialTheme.colorScheme.error, fontSize = 14.sp) }
            }
            if (history.isEmpty()) {
                item { Text("还没有记录", Modifier.padding(24.dp), color = MiPalette.Muted) }
            }
            if (history.size >= 2) {
                item {
                    val recent = history.take(40)
                    Column(Modifier.fillMaxWidth().floatCard().padding(18.dp)) {
                        Text("最近 ${recent.size} 次称重", color = MiPalette.Muted, fontSize = 14.sp)
                        Text(
                            "${recent.minOf { it.weightKg }.digits(2)} – ${recent.maxOf { it.weightKg }.digits(2)} kg",
                            fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
                        )
                        WeightChart(recent, Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 5.dp).height(84.dp))
                        Row {
                            Text(recent.last().measuredAt.asDateTime(), Modifier.weight(1f), fontSize = 12.sp, color = MiPalette.Muted)
                            Text(recent.first().measuredAt.asDateTime(), fontSize = 12.sp, color = MiPalette.Muted)
                        }
                    }
                }
            }
            if (history.isNotEmpty()) {
                item {
                    Text("全部记录  ·  ${history.size} 条", Modifier.padding(vertical = 16.dp, horizontal = 4.dp),
                        fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            }
            items(history, key = { it.id }) { item ->
                HistoryRow(item, onClick = { onOpen(item.id) })
            }
        }
    }
}

@Composable
private fun WeightChart(history: List<MeasurementEntity>, modifier: Modifier = Modifier) {
    val points = history.asReversed()
    val color = MiPalette.Selected
    val min = points.minOf { it.weightKg }
    val max = points.maxOf { it.weightKg }
    Canvas(modifier) {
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
        drawCircle(MiPalette.Apricot, radius = 4.dp.toPx(), center = Offset(x, y))
    }
}

@Composable
private fun HistoryRow(item: MeasurementEntity, onClick: () -> Unit) {
    val detail = item.source.takeIf { it == ManualMeasurement.SOURCE }
        ?: item.bodyFat?.let { "体脂 ${it.digits(1)}%" }
        ?: item.impedance?.let { "阻抗 $it Ω" }
        ?: item.bmi?.let { "BMI ${it.digits(1)}" }
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 4.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(item.measuredAt.asDateTime(), color = MiPalette.Ink, fontSize = 15.sp)
                if (detail != null) {
                    Text(
                        detail,
                        modifier = Modifier.padding(top = 2.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                    )
                }
            }
            Text("${item.weightKg.digits(2)} kg", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
    }
}
