package com.miweight.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.miweight.data.MeasurementEntity
import com.miweight.protocol.BodyComposition

fun BodyComposition.metrics(): List<Pair<String, String>> {
    val rows = mutableListOf<Pair<String, String>>()
    rows += "体脂率" to "${bodyFatPercent?.digits(1) ?: "—"}%"
    rows += "水分" to "${waterPercent?.digits(1) ?: "—"}%"
    rows += "肌肉" to (muscleKg?.let { "${it.digits(1)} kg" } ?: "—")
    rows += "骨量" to (boneKg?.let { "${it.digits(2)} kg" } ?: "—")
    rows += "BMI" to "${bmi.digits(1)}  $bmiLabel"
    rows += "内脏脂肪" to (visceralFat?.let { it.digits(1) } ?: "—")
    rows += "基础代谢" to (bmrKcal?.let { "${it.digits(0)} kcal" } ?: "—")
    rows += "蛋白质" to (proteinPercent?.let { "${it.digits(1)}%" } ?: "—")
    metabolicAge?.let { rows += "体年龄" to "$it 岁" }
    bodyType?.let { rows += "体型" to it }
    idealWeightKg.let { rows += "理想体重" to "${it.digits(1)} kg" }
    return rows.filter { it.second != "—%" && it.second != "—" }
}

fun MeasurementEntity.metrics(): List<Pair<String, String>> {
    val rows = mutableListOf<Pair<String, String>>()
    bodyFat?.let { rows += "体脂率" to "${it.digits(1)}%" }
    water?.let { rows += "水分" to "${it.digits(1)}%" }
    muscleKg?.let { rows += "肌肉" to "${it.digits(1)} kg" }
    boneKg?.let { rows += "骨量" to "${it.digits(2)} kg" }
    bmi?.let { rows += "BMI" to "${it.digits(1)}  ${bmiLabel.orEmpty()}".trim() }
    visceralFat?.let { rows += "内脏脂肪" to it.digits(1) }
    bmr?.let { rows += "基础代谢" to "${it.digits(0)} kcal" }
    protein?.let { rows += "蛋白质" to "${it.digits(1)}%" }
    metabolicAge?.let { rows += "体年龄" to "$it 岁" }
    bodyType?.let { rows += "体型" to it }
    idealWeightKg?.let { rows += "理想体重" to "${it.digits(1)} kg" }
    impedance?.let { rows += "阻抗" to "$it Ω" }
    return rows
}

@Composable
fun MetricList(items: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        items.forEach { (label, value) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {}
                    .padding(vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label,
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp,
                )
                Text(if (value == "—") "暂无" else value, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
        }
    }
}
