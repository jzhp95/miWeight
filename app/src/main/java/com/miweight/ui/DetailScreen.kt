package com.miweight.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.miweight.data.ManualMeasurement
import com.miweight.data.MeasurementEntity
import com.miweight.data.unitLabel
import com.miweight.protocol.Sex
import com.miweight.ui.theme.MiPalette
import com.miweight.ui.theme.washBackground

@Composable
fun DetailScreen(onBack: () -> Unit, vm: DetailViewModel = viewModel()) {
    val entity by vm.entity.collectAsState()
    val context = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    var showRaw by remember { mutableStateOf(false) }
    val item = entity
    Column(
        Modifier
            .fillMaxSize()
            .washBackground()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
    ) {
        Box(
            Modifier
                .padding(top = 8.dp)
                .size(36.dp)
                .clip(CircleShape)
                .background(MiPalette.Track)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", modifier = Modifier.size(18.dp))
        }
        if (item == null) {
            Text("这条记录不存在", color = MaterialTheme.colorScheme.onSurfaceVariant)
            return
        }
        val manual = item.source == ManualMeasurement.SOURCE
        Row(
            Modifier.padding(top = 18.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(item.weightKg.digits(if (manual) 2 else 1), fontSize = 40.sp, fontWeight = FontWeight.Bold, color = MiPalette.Ink)
            Text(
                "公斤",
                modifier = Modifier.padding(start = 3.dp, bottom = 6.dp),
                color = MiPalette.Ink,
                fontSize = 16.sp,
            )
        }
        Text(
            item.measuredAt.asDateTime(withSeconds = true),
            modifier = Modifier.padding(top = 6.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
        )
        Text(
            listOfNotNull(
                if (manual) null else if (item.scaleTimeValid) "时间来自秤" else "时间来自手机",
                item.source,
                if (item.unit != "KG" && item.unit != "kg") "${item.weightNative.digits(2)} ${item.unitLabel()}" else null,
            ).joinToString("  ·  "),
            modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
        )
        MetricList(item.detailRows())
        if (!manual) {
            Text(
                if (showRaw) "收起原始数据" else "原始数据",
                modifier = Modifier
                    .clickable { showRaw = !showRaw }
                    .padding(top = 22.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
            )
            if (showRaw) {
                Text(
                    item.rawHex,
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .clickable {
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard.setPrimaryClip(ClipData.newPlainText("scale", item.rawHex))
                        },
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 13.sp,
                )
                Text(
                    "控制字 %02X %02X".format(item.control0, item.control1),
                    modifier = Modifier.padding(top = 4.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                )
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(top = 28.dp),
            color = MaterialTheme.colorScheme.outline,
            thickness = 0.5.dp,
        )
        Text(
            "删除这条记录",
            modifier = Modifier
                .clickable { confirm = true }
                .padding(vertical = 18.dp),
            color = MaterialTheme.colorScheme.error,
            fontSize = 15.sp,
        )
    }
    if (confirm && item != null) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            containerColor = MaterialTheme.colorScheme.background,
            title = { Text("删除这条记录") },
            text = { Text("${item.weightKg.digits(2)} kg，删了就不能恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    vm.delete(onBack)
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("留下") } },
        )
    }
}

private fun MeasurementEntity.detailRows(): List<Pair<String, String>> {
    val rows = mutableListOf<Pair<String, String>>()
    fun add(label: String, value: String?) {
        if (!value.isNullOrBlank()) rows += label to value
    }
    add("阻抗", impedance?.let { "$it Ω" })
    add("BMI", bmi?.let { "${it.digits(1)}  ${bmiLabel.orEmpty()}".trim() })
    add("体脂率", bodyFat?.let { "${it.digits(1)}%  ${bodyFatLabel.orEmpty()}".trim() })
    add("脂肪量", fatMassKg?.let { "${it.digits(2)} kg" })
    add("相对标准脂肪", fatVsIdealKg?.let { signedKg(it) })
    add("水分", water?.let { "${it.digits(1)}%  ${waterLabel.orEmpty()}".trim() })
    add("肌肉", muscleKg?.let { "${it.digits(1)} kg" })
    add("肌肉率", musclePercent?.let { "${it.digits(1)}%" })
    add("骨量", boneKg?.let { "${it.digits(2)} kg  ${boneLabel.orEmpty()}".trim() })
    add("去脂体重", lbmKg?.let { "${it.digits(1)} kg" })
    add("内脏脂肪", visceralFat?.let { "${it.digits(1)}  ${visceralLabel.orEmpty()}".trim() })
    add("基础代谢", bmr?.let { "${it.digits(0)} kcal" })
    add("蛋白质", protein?.let { "${it.digits(1)}%  ${proteinLabel.orEmpty()}".trim() })
    add("理想体重", idealWeightKg?.let { "${it.digits(1)} kg" })
    add("体年龄", metabolicAge?.let { "$it 岁" })
    add("体型", bodyType)
    add("性别", sex?.let { if (it == Sex.MALE.name) "男" else "女" })
    add("年龄", ageYears?.let { "$it 岁" })
    add("身高", heightCm?.let { "${it.digits(1)} cm" })
    add("设备", deviceName)
    return rows
}

private fun signedKg(value: Double): String {
    val sign = if (value > 0) "+" else ""
    return "$sign${value.digits(2)} kg"
}
