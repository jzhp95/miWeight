package com.miweight.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.miweight.data.ManualMeasurement
import com.miweight.data.MeasurementEntity
import com.miweight.data.RecordTags
import com.miweight.data.unitLabel
import com.miweight.protocol.Sex
import com.miweight.ui.theme.palette
import com.miweight.ui.theme.washBackground

@Composable
fun DetailScreen(onBack: () -> Unit, vm: DetailViewModel = viewModel()) {
    val entity by vm.entity.collectAsState()
    val context = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    var showRaw by remember { mutableStateOf(false) }
    val item = entity
    var editing by rememberSaveable { mutableStateOf(false) }
    if (editing && item != null) {
        val initial = remember { item }
        ManualMeasurementScreen(
            onBack = { editing = false }, onSaved = { editing = false },
            original = initial, vm = viewModel(key = "edit-${item.id}"),
        )
        return
    }
    Column(
        Modifier
            .fillMaxSize()
            .washBackground()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        PageHeader("身体报告", onBack) {
            if (item != null) TextButton(onClick = { editing = true }) { Text("编辑") }
            if (item != null) IconButton(onClick = {
                val report = buildString {
                    appendLine("轻衡 · ${item.measuredAt.asDateTime()}")
                    appendLine("体重 ${item.weightKg.digits(2)} kg")
                    item.bodyFat?.let { appendLine("体脂率 ${it.digits(1)}%") }
                    item.muscleKg?.let { appendLine("肌肉量 ${it.digits(2)} kg") }
                    item.water?.let { appendLine("水分 ${it.digits(1)}%") }
                }
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
                context.startActivity(Intent.createChooser(send, "分享身体报告"))
            }) { Icon(Icons.Outlined.Share, "分享身体报告") }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            if (item == null) {
                Text("这条记录不存在", color = MaterialTheme.colorScheme.onSurfaceVariant)
                return
            }
            val manual = item.source == ManualMeasurement.SOURCE
            if (!manual) {
                var assigning by remember { mutableStateOf(false) }
                TextButton({ assigning = true }) { Text("重新分配") }
                if (assigning) AssignmentDialog(item, { assigning = false }, onBack)
            }
            var expanded by rememberSaveable(item.id) { mutableStateOf(false) }
            Text(item.measuredAt.asDateTime(true), Modifier.align(Alignment.CenterHorizontally),
                fontSize = 14.sp, color = palette.Muted)
            item.note?.let { Text(it, Modifier.padding(top = 12.dp), color = palette.Muted) }
            Text(
                "标签  ${RecordTags.labels(item.tagsMask).joinToString("、").ifEmpty { "—" }}",
                Modifier.padding(top = 8.dp),
                color = palette.Muted,
                fontSize = 14.sp,
            )
            CompositionRing(item)
            HorizontalDivider(color = palette.Line)
            Text("身体指标", Modifier.padding(top = 16.dp), fontSize = 19.sp, fontWeight = FontWeight.Bold)
            ReportMetrics(item)
            TextButton(onClick = { expanded = !expanded }, Modifier.align(Alignment.CenterHorizontally)) {
                Text(if (expanded) "收起全部指标" else "查看全部指标")
                Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
            }
            if (expanded) {
                MetricList(item.detailRows())
            }
            Text(
                listOfNotNull(
                    if (manual) null else if (item.scaleTimeValid) "时间来自秤" else "时间来自手机",
                    if (manual) item.measurementStatus() else item.source,
                    if (item.unit != "KG" && item.unit != "kg") "${item.weightNative.digits(2)} ${item.unitLabel()}" else null,
                ).joinToString("  ·  "),
                Modifier.padding(top = 12.dp), color = palette.Muted, fontSize = 13.sp,
            )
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
            vm.deleteError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Text(
                "移入回收站",
                modifier = Modifier
                    .clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "确认移入回收站") { confirm = true }
                    .padding(vertical = 18.dp),
                color = MaterialTheme.colorScheme.error,
                fontSize = 15.sp,
            )
        }
    }
    if (confirm && item != null) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            containerColor = MaterialTheme.colorScheme.background,
            title = { Text("移入回收站") },
            text = { Text("${item.weightKg.digits(2)} kg，可在「我的 → 数据管理 → 回收站」恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    vm.delete(onBack)
                }) { Text("移入回收站") }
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
    add("肌肉", muscleKg?.let { "${it.digits(2)} kg" })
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
