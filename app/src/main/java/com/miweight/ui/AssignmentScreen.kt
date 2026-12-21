package com.miweight.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.miweight.data.*
import com.miweight.ui.theme.MiPalette
import kotlinx.coroutines.CancellationException

@Composable
internal fun AssignmentScreen(onBack: () -> Unit, vm: FamilyViewModel = viewModel()) {
    val rows by vm.pending.collectAsState(initial = emptyList())
    var selected by remember { mutableStateOf<MeasurementEntity?>(null) }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        PageHeader("待确认", onBack)
        LazyColumn(contentPadding = PaddingValues(20.dp)) {
            item {
                Text(if (rows.isEmpty()) "暂无待确认记录" else "点选记录查看建议。确认归属后才计入报告。", color = MiPalette.Muted)
            }
            items(rows, key = { it.id }) { row ->
                Column(Modifier.fillMaxWidth().clickable { selected = row }.padding(vertical = 16.dp)) {
                    Text("${row.weightKg.digits(2)} kg", style = MaterialTheme.typography.titleLarge)
                    Text("${row.measuredAt.asDateTime(true)} · ${row.originLabel()}", color = MiPalette.Muted)
                }
                HorizontalDivider(color = MiPalette.Line)
            }
        }
    }
    selected?.let { AssignmentDialog(it, { selected = null }, { selected = null }, vm) }
}

@Composable
internal fun AssignmentDialog(row: MeasurementEntity, dismiss: () -> Unit, done: () -> Unit,
                              vm: FamilyViewModel = viewModel()) {
    val members by vm.members.collectAsState(initial = emptyList())
    val from = members.find { it.id == row.memberId }?.displayName ?: "待确认"
    var target by remember(row) { mutableStateOf<MemberEntity?>(null) }
    val suggestion by produceState<Long?>(null, row) {
        vm.clearError()
        if (row.memberId == null) try {
            value = vm.suggest(row)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // A suggestion is optional. Manual selection remains available.
        }
    }
    val choices = members.filter { it.archivedAt == null && it.id != row.memberId }
    AlertDialog(onDismissRequest = { if (!vm.busy) dismiss() }, title = { Text("选择归属成员") }, text = {
        LazyColumn(Modifier.heightIn(max = 400.dp)) {
            item {
                Text("${row.weightKg.digits(2)} kg · ${row.measuredAt.asDateTime()}")
                if (choices.isEmpty()) Text("没有其他可用成员，请先添加或恢复成员。")
            }
            items(choices, key = { it.id }) { member ->
                FilterChip(selected = member == target, enabled = !vm.busy, onClick = { target = member },
                    label = { Text(member.displayName + if (member.id == suggestion) " · 建议" else "") })
            }
            item {
                target?.let {
                    Text("$from → ${it.displayName}", style = MaterialTheme.typography.titleMedium)
                    Text("保留原始读数、备注和标签。按新成员测量当天的资料重算，资料不足时清除旧估算。", color = MiPalette.Muted)
                }
                vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
    }, confirmButton = {
        Button({ target?.let { vm.assign(row, it, done) } }, enabled = !vm.busy && target in choices) {
            Text(if (vm.busy) "保存中…" else "确认分配")
        }
    }, dismissButton = { TextButton(dismiss, enabled = !vm.busy) { Text("取消") } })
}
