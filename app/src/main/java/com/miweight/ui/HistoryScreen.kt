package com.miweight.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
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
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        PageBack(onBack)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 18.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("记录", modifier = Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
            TextButton(onClick = onAddManual) { Text("手动补录") }
            if (history.isNotEmpty()) {
                Text(
                    "导出",
                    modifier = Modifier.clickable { vm.export(context) },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp,
                )
            }
        }
        vm.message?.let {
            Text(it, color = MaterialTheme.colorScheme.error, fontSize = 14.sp)
        }
        if (history.isEmpty()) {
            Spacer(Modifier.height(48.dp))
            Text("还没有记录", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp)
            return
        }
        if (history.size >= 2) {
            WeightChart(
                history,
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 8.dp)
                    .height(96.dp),
            )
        }
        LazyColumn(Modifier.weight(1f)) {
            items(history, key = { it.id }) { item ->
                HistoryRow(item, onClick = { onOpen(item.id) })
            }
        }
    }
}

@Composable
private fun WeightChart(history: List<MeasurementEntity>, modifier: Modifier = Modifier) {
    val points = history.take(40).asReversed()
    val color = MaterialTheme.colorScheme.onBackground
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
        drawPath(path, color, style = Stroke(width = 2.5f, cap = StrokeCap.Round))
        val last = points.last()
        val x = size.width
        val y = size.height - ((last.weightKg - min) / span * (size.height - 8f)).toFloat() - 4f
        drawCircle(color, radius = 3.5f, center = Offset(x, y))
    }
}

@Composable
private fun HistoryRow(item: MeasurementEntity, onClick: () -> Unit) {
    val detail = item.source.takeIf { it == ManualMeasurement.SOURCE }
        ?: item.bodyFat?.let { "体脂 ${it.digits(1)}%" }
        ?: item.impedance?.let { "阻抗 $it Ω" }
        ?: item.bmi?.let { "BMI ${it.digits(1)}" }
    Column(Modifier.clickable(onClick = onClick)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(item.measuredAt.asDateTime(), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                if (detail != null) {
                    Text(
                        detail,
                        modifier = Modifier.padding(top = 2.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                    )
                }
            }
            Text("${item.weightKg.digits(2)}", fontSize = 22.sp, fontWeight = FontWeight.Medium)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
    }
}
