package com.miweight.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.miweight.data.FAMILY_VERSION
import com.miweight.data.ImportPlan
import com.miweight.data.REPLACE_CONFIRM
import com.miweight.data.goalTransferNote
import com.miweight.data.profile
import com.miweight.data.label
import com.miweight.data.originLabel
import com.miweight.data.MeasurementEntity
import com.miweight.ui.theme.MiPalette
import java.time.LocalDate

@Composable
fun SettingsScreen(onBack: () -> Unit, vm: DataViewModel = viewModel()) {
    val members by vm.members.collectAsState(initial = emptyList())
    var target by rememberSaveable { mutableLongStateOf(vm.currentId) }
    var chooseTarget by remember { mutableStateOf<((Long) -> Unit)?>(null) }
    val trash by vm.trash.collectAsState()
    var showBin by rememberSaveable { mutableStateOf(false) }
    var compare by rememberSaveable { mutableStateOf(false) }
    var candidate by remember { mutableStateOf<MeasurementEntity?>(null) }
    var purge by remember { mutableStateOf<MeasurementEntity?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream"), vm::destination)
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        vm.openBackup(uri, BackupMode.Import, target)
    }
    val inspect = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        vm.openBackup(uri, BackupMode.CheckOnly)
    }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.loadCsv(it, target) }
    }
    val owner = LocalLifecycleOwner.current
    var fieldGeneration by remember { mutableIntStateOf(0) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                fieldGeneration++
                vm.clearSensitive()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            vm.clearSensitive()
        }
    }
    LaunchedEffect(vm.launchPicker) {
        if (vm.launchPicker) {
            vm.beginPicker()
            try {
                save.launch("轻衡-${LocalDate.now()}.qhe")
            } catch (_: RuntimeException) {
                vm.pickerFailed()
            }
        }
    }
    fun choose(mode: BackupMode) {
        if (vm.busy) return
        vm.beginPicker()
        try {
            (if (mode == BackupMode.Import) open else inspect).launch(arrayOf("*/*"))
        } catch (_: RuntimeException) {
            vm.pickerFailed()
        }
    }
    fun back() {
        if (!vm.busy) {
            if (showBin) showBin = false else if (compare) compare = false else onBack()
        }
    }
    BackHandler { back() }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        PageHeader(if (showBin) "回收站" else if (compare) "检查重复记录" else "数据管理", ::back)
        if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        vm.message?.let { Text(it, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = MiPalette.Selected) }
        if (compare) {
            val pairs by vm.pairs.collectAsState()
            LazyColumn(Modifier.padding(horizontal = 20.dp)) {
                item { Hint("发现 ${pairs.size} 组疑似重复。比较两分钟内相同或不同来源下读数接近的记录，不会自动删除。") }
                items(pairs) { pair ->
                    listOf(pair.first, pair.second).forEach { row ->
                        Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${row.weightKg.digits(2)} kg  ·  ${row.originLabel()}")
                                Hint(row.measuredAt.asDateTime(true) + (row.bodyFat?.let { " · 体脂 ${it.digits(1)}%" } ?: ""))
                                row.note?.let { Text(it, fontSize = 13.sp) }
                            }
                            TextButton(enabled = !vm.busy, onClick = { candidate = row }) { Text("移入回收站") }
                        }
                    }
                    HorizontalDivider(color = MiPalette.Line)
                }
            }
        } else LazyColumn(Modifier.padding(horizontal = 20.dp)) {
            if (showBin) {
                item { Hint(if (trash.isEmpty()) "回收站为空" else "记录不会自动清除。恢复后将重新计入趋势。") }
                items(trash, key = { it.id }) { row ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${row.weightKg.digits(2)} kg", fontSize = 18.sp)
                            Hint(row.measuredAt.asDateTime())
                        }
                        TextButton(onClick = { vm.restore(row) }, enabled = !vm.busy) { Text("恢复") }
                        TextButton(onClick = { purge = row }, enabled = !vm.busy) {
                            Text("永久删除", color = MiPalette.Obese)
                        }
                    }
                    HorizontalDivider(color = MiPalette.Line)
                }
            } else {
                item {
                    MenuLine(Icons.Outlined.SaveAlt, "全部成员备份", ".qhe", vm::beginBackup)
                    MenuLine(Icons.Outlined.Restore, "从备份恢复", "先预览") { if (!vm.busy) chooseTarget = { choose(BackupMode.Import) } }
                    MenuLine(Icons.AutoMirrored.Outlined.FactCheck, "仅检查备份", "只读") { choose(BackupMode.CheckOnly) }
                    Hint("新备份用口令保护，包含全部成员（含归档）、待确认记录、身体资料、全部记录、备注、标签、体重目标和回收站。旧 .qh 文件未加密，仍可打开。")
                    MenuLine(Icons.Outlined.UploadFile, "导入 CSV", "合并") {
                        if (!vm.busy) chooseTarget = { csv.launch(arrayOf("*/*")) }
                    }
                    Hint("使用 UTF-8，表头需含「测量时间」「体重kg」。时间例如 2026-12-18 08:17。支持体脂率、肌肉量、水分率、备注和标签。多个标签用 | 分隔。")
                    MenuLine(Icons.Outlined.ContentCopy, "检查重复记录", "逐条核对") {
                        if (!vm.busy) compare = true
                    }
                    MenuLine(Icons.Outlined.DeleteOutline, "回收站", "${trash.size} 条") {
                        if (!vm.busy) showBin = true
                    }
                    Text("自动快照", Modifier.padding(top = 24.dp), fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Hint("数据库升级、批量导入、恢复和资料更新前保存，最多保留 5 份。本机私有快照未加密，不受导出口令保护，卸载会清除。")
                }
                items(vm.snapshots, key = { it.name }) { file ->
                    MenuLine(Icons.Outlined.History, file.nameWithoutExtension.substringAfter('-'),
                        file.lastModified().asDateTime()) { if (!vm.busy) chooseTarget = { vm.loadSnapshot(file, it) } }
                }
            }
        }
    }
    chooseTarget?.let { proceed ->
        AlertDialog(onDismissRequest = { chooseTarget = null }, title = { Text("选择合并到的成员") },
            text = {
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    item { Hint("仅用于 CSV 和旧版单人备份合并。家庭备份只能完整替换，所选成员不影响完整恢复。") }
                    items(members.filter { it.archivedAt == null }, key = { it.id }) { member ->
                        TextButton({
                            target = member.id
                            chooseTarget = null
                            proceed(member.id)
                        }) { Text(member.displayName) }
                    }
                }
            }, confirmButton = { TextButton({ chooseTarget = null }) { Text("取消") } })
    }
    vm.request?.let { prompt -> key(prompt, fieldGeneration) { PasswordDialog(prompt, vm) } }
    vm.checked?.let { CheckDialog(it, vm::dismiss) }
    vm.preview?.let { ImportDialog(it, vm.encrypted, vm.busy, vm::dismiss, vm::apply) }
    candidate?.let { row ->
        AlertDialog(
            onDismissRequest = { candidate = null },
            title = { Text("将这条记录移入回收站？") },
            text = { Text("${row.measuredAt.asDateTime(true)} · ${row.originLabel()} · ${row.weightKg.digits(2)} kg") },
            confirmButton = { TextButton(onClick = { candidate = null; vm.trashOne(row) }) { Text("移入回收站") } },
            dismissButton = { TextButton(onClick = { candidate = null }) { Text("取消") } },
        )
    }
    purge?.let { row ->
        AlertDialog(
            onDismissRequest = { purge = null },
            title = { Text("永久删除该记录？") },
            text = { Text("${row.measuredAt.asDateTime()}，${row.weightKg.digits(2)} kg。删除后无法从回收站恢复。") },
            confirmButton = { TextButton(onClick = { purge = null; vm.purge(row) }) { Text("永久删除", color = MiPalette.Obese) } },
            dismissButton = { TextButton(onClick = { purge = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, Modifier.padding(vertical = 8.dp), fontSize = 13.sp, color = MiPalette.Muted)
}

@Composable
private fun ImportDialog(plan: ImportPlan, encrypted: Boolean, busy: Boolean, dismiss: () -> Unit, apply: (Boolean) -> Unit) {
    var overwrite by remember { mutableStateOf(false) }
    val backup = plan.backup
    val family = backup?.format == FAMILY_VERSION
    val target = plan.original.members.firstOrNull { it.member.id == plan.target }?.member
    val scope = if (family) {
        "全部成员 ${backup.members.size} 人（归档 ${backup.members.count { it.member.archivedAt != null }} 人），" +
            "待确认 ${backup.rows.count { it.memberId == null }} 条，目标 ${backup.members.count { it.goal != null }} 个。仅支持完整替换。"
    } else "完整恢复会替换为单一主人，移除其他成员。"

    val active = backup?.rows?.count { it.deletedAt == null } ?: plan.additions.count { it.deletedAt == null }
    val trash = backup?.rows?.count { it.deletedAt != null } ?: 0
    val skipped = plan.duplicates + plan.conflicts.size + plan.errors.size
    AlertDialog(
        onDismissRequest = { if (!busy) if (overwrite) overwrite = false else dismiss() },
        title = { Text(if (overwrite) "确认完整恢复？" else "导入预览") },
        text = {
            if (overwrite && backup != null) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(REPLACE_CONFIRM)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "覆盖范围包括身体资料、全部记录、备注、标签、回收站和体重目标。文件 ${backup.format}，有效 $active 条，回收站 $trash 条。将清除本机 ${plan.original.rows.size} 条。",
                        fontSize = 14.sp,
                    )
                    Hint(scope + "完整恢复会清除旧提醒并返回主人。")
                    if (!family && backup.format != com.miweight.data.ARCHIVE_VERSION) {
                        Hint("旧版备份不含标签，完整恢复将清除本机标签。接近容量上限时会沿用可无损保存的旧格式，添加标签前可能需要清理空间。")
                    }
                    if (!family) Hint(goalTransferNote(replace = true, incoming = backup.goal))
                }
            } else {
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    item {
                        Text(if (backup == null) "CSV · 未加密" else
                            "${backup.format} · " + if (encrypted) "QHE1 已加密" else "未加密")
                        Text("有效 $active · 回收站 $trash")
                        if (backup != null) Hint(scope)
                        if (!family) {
                            Text("合并到 ${target?.displayName}")
                            Text("将新增 ${plan.additions.size} · 跳过 $skipped（重复 ${plan.duplicates} · 冲突 ${plan.conflicts.size} · 异常 ${plan.errors.size}）")
                            profileDelta(target?.profile ?: plan.original.profile, backup?.profile)?.let { Hint(it) }
                            Hint(goalTransferNote(replace = false, incoming = backup?.goal))
                            if (plan.ignoredColumns.isNotEmpty()) {
                                Hint("未参与比对的列：${plan.ignoredColumns.joinToString("、")}")
                            }
                            Hint("合并只新增记录，保留本机资料，跳过重复、冲突和异常行。")
                        }
                        if (backup != null) {
                            TextButton(onClick = { overwrite = true }, enabled = !busy) {
                                Text("完整恢复并覆盖本机数据…", color = MiPalette.Obese)
                            }
                        }
                    }
                    items(plan.errors) { Text(it, color = MiPalette.Obese, fontSize = 13.sp) }
                    items(plan.conflicts) { Hint(it) }
                    items(plan.additions) {
                        Text("＋ ${it.measuredAt.asDateTime()}  ${it.weightKg.digits(2)} kg" +
                            if (it.deletedAt != null) "（回收站）" else "", Modifier.padding(vertical = 4.dp), fontSize = 14.sp)
                    }
                }
            }
        },
        confirmButton = {
            if (!family || overwrite) TextButton(
                enabled = !busy && (overwrite || plan.additions.isNotEmpty()),
                onClick = { apply(overwrite) },
            ) {
                Text(if (overwrite) REPLACE_CONFIRM else "合并新增")
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = { if (overwrite) overwrite = false else dismiss() }) {
                Text(if (overwrite) "返回预览" else "取消")
            }
        },
    )
}

private fun profileDelta(before: com.miweight.data.UserProfile, after: com.miweight.data.UserProfile?): String? {
    if (after == null || before == after) return null
    return "资料差异：${before.sex?.label ?: "—"}/${before.heightCm ?: "—"}/${before.birthday ?: "—"} → ${after.sex?.label ?: "—"}/${after.heightCm ?: "—"}/${after.birthday ?: "—"}"
}
