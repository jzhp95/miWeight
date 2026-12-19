package com.miweight.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.miweight.data.MeasurementEntity
import com.miweight.protocol.BodyMetrics
import com.miweight.protocol.Sex
import com.miweight.ui.theme.MiPalette
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun CompositionRing(item: MeasurementEntity) {
    val fat = item.bodyFat?.takeIf { it in 0.0..100.0 }
    Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(if (fat == null) 180.dp else 254.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                if (fat == null) {
                    drawCircle(MiPalette.Line, radius = size.minDimension / 2 - 3.dp.toPx(), style = Stroke(4.dp.toPx()))
                } else {
                    val stroke = size.minDimension * .16f
                    val radius = (size.minDimension - stroke) / 2
                    val sweep = (fat * 3.6).toFloat()
                    fun segment(start: Float, extent: Float, color: Color) {
                        val gap = minOf(1.6f, extent / 3)
                        drawArc(color, start + gap / 2, extent - gap, false, Offset(stroke / 2, stroke / 2),
                            Size(radius * 2, radius * 2), style = Stroke(stroke))
                    }
                    segment(-90f, sweep, MiPalette.Apricot)
                    segment(-90f + sweep, 360f - sweep, MiPalette.Selected)
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(item.weightKg.digits(2), fontSize = 39.sp, fontWeight = FontWeight.Light, letterSpacing = (-1).sp)
                Text("kg", fontSize = 17.sp)
            }
            if (fat != null) {
                val angle = Math.toRadians(fat * 1.8 - 90)
                val x = (cos(angle) * 106).dp
                val y = (sin(angle) * 106).dp
                if (fat >= 12) Text("${fat.digits(1)}%", Modifier.offset(x, y), color = MiPalette.Ink, fontSize = 14.sp)
                if (fat <= 88) Text("${(100 - fat).digits(1)}%", Modifier.offset(-x, -y), color = Color.White, fontSize = 14.sp)
            }
        }
        if (fat != null) {
            val mass = item.fatMassKg ?: item.weightKg * fat / 100
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                LegendValue("脂肪量", mass, MiPalette.Apricot)
                LegendValue("去脂体重", item.lbmKg ?: (item.weightKg - mass), MiPalette.Selected)
            }
        }
    }
}

@Composable
private fun LegendValue(label: String, value: Double, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).background(color, CircleShape))
        Text("$label  ${value.digits(2)} kg", Modifier.padding(start = 5.dp), fontSize = 13.sp)
    }
}

@Composable
internal fun ReportMetrics(item: MeasurementEntity) {
    val sex = Sex.entries.find { it.name == item.sex }
    if (item.bodyFat == null && item.muscleKg == null && item.water == null) {
        Text(item.measurementStatus(), Modifier.padding(vertical = 16.dp), color = MiPalette.Muted)
        item.bmi?.let { Text("BMI   ${it.digits(1)}   ${item.bmiLabel.orEmpty()}") }
        return
    }
    item.bodyFat?.let {
        MetricBar("体脂率", it, "%", if (sex != null && item.ageYears != null) BodyMetrics.fatRange(sex, item.ageYears) else null)
    }
    item.muscleKg?.let {
        MetricBar("肌肉量", it, " kg", if (sex != null && item.heightCm != null) BodyMetrics.muscleRange(sex, item.heightCm) else null)
    }
    item.water?.let { MetricBar("水分", it, "%", sex?.let(BodyMetrics::waterRange)) }
}

@Composable
private fun MetricBar(title: String, value: Double, unit: String, range: ClosedFloatingPointRange<Double>?) {
    var expanded by remember { mutableStateOf(false) }
    val dpCount = if (unit == "%") 1 else 2
    Column(Modifier.fillMaxWidth().clickable(enabled = range != null) { expanded = !expanded }
        .padding(top = 15.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f))
            Text("${value.digits(dpCount)}$unit", fontSize = 18.sp, fontWeight = FontWeight.Medium)
            if (range != null) Icon(if (expanded) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight,
                "查看参考区间", tint = MiPalette.Muted)
        }
        if (range != null) {
            val fraction = ((value - range.start) / (range.endInclusive - range.start)).toFloat()
            Canvas(Modifier.fillMaxWidth().padding(end = 24.dp, top = 4.dp, start = 6.dp).height(16.dp)) {
                val colors = listOf(Color(0xFFD6DEBF), Color(0xFF9FCEAA), Color(0xFFFFD5A0))
                colors.forEachIndexed { index, color ->
                    drawLine(color, Offset(size.width * index / 3, center.y), Offset(size.width * (index + 1) / 3, center.y),
                        8.dp.toPx(), StrokeCap.Round)
                }
                val marker = Offset(size.width * ((1 + fraction) / 3).coerceIn(0f, 1f), center.y)
                drawCircle(MiPalette.Ink, 6.dp.toPx(), marker)
                drawCircle(MiPalette.Page, 4.dp.toPx(), marker)
            }
            if (expanded) Text("参考区间  ${range.start.digits(1)} – ${range.endInclusive.digits(1)}$unit",
                color = MiPalette.Muted, fontSize = 13.sp)
        }
    }
}
