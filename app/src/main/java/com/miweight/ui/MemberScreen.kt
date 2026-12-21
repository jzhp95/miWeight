package com.miweight.ui

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.miweight.MiWeightApplication
import com.miweight.data.*
import com.miweight.ui.theme.MiPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal class FamilyViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as MiWeightApplication).repository
    private val opened = repo.selection.value
    val current = opened.id
    val members = repo.members
    val pending = repo.pending
    val count = repo.pendingCount
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private fun perform(done: () -> Unit, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            try {
                block()
                done()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = (failure as? IllegalArgumentException)?.message ?: "操作未完成，请刷新后重试"
            } finally {
                busy = false
            }
        }
    }

    fun clearError() { error = null }
    fun save(member: MemberEntity?, name: String, done: () -> Unit) = perform(done) { repo.saveMember(opened, member, name) }
    fun switch(member: MemberEntity) = perform({}) { repo.switchMember(opened, member.id) }
    fun archive(member: MemberEntity, done: () -> Unit) = perform(done) { repo.toggleArchive(opened, member) }
    fun assign(row: MeasurementEntity, target: MemberEntity, done: () -> Unit) = perform(done) { repo.assign(opened, row, target) }
    suspend fun suggest(row: MeasurementEntity) = repo.suggestion(row)
}

private enum class Action { Name, Switch, Archive }

@Composable
internal fun MemberScreen(onBack: () -> Unit, onAssignments: () -> Unit, vm: FamilyViewModel = viewModel()) {
    val members by vm.members.collectAsState(initial = emptyList())
    val count by vm.count.collectAsState(initial = 0)
    var action by remember { mutableStateOf<Action?>(null) }
    var selected by remember { mutableStateOf<MemberEntity?>(null) }
    fun open(next: Action, member: MemberEntity?) {
        vm.clearError()
        selected = member
        action = next
    }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        PageHeader("家庭成员", onBack) {
            TextButton({ open(Action.Name, null) }, enabled = !vm.busy) { Text("添加") }
        }
        LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
            item {
                Text("成员用于分开记录。同一手机上的使用者都可以切换成员。添加成员后，新的秤记录需手动确认归属。", color = MiPalette.Muted)
                TextButton(onAssignments) { Text("待确认 · $count 条") }
            }
            items(members, key = { it.id }) { member ->
                HorizontalDivider(color = MiPalette.Line)
                val current = member.id == vm.current
                val archived = member.archivedAt != null
                Text(member.displayName, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleLarge)
                Text(when {
                    archived -> "已归档"
                    current -> "当前成员"
                    member.id == OWNER -> "本机主人"
                    else -> "家庭成员"
                }, color = MiPalette.Muted)
                FlowRow {
                    if (!current && !archived) TextButton({ open(Action.Switch, member) }) { Text("切换") }
                    TextButton({ open(Action.Name, member) }) { Text("改名") }
                    if (member.id != OWNER) TextButton({ open(Action.Archive, member) }) {
                        Text(if (archived) "取消归档" else "归档")
                    }
                }
            }
        }
    }
    val operation = action ?: return
    val member = selected
    val title = when (operation) {
        Action.Name -> if (member == null) "添加成员" else "修改名称"
        Action.Switch -> "切换到 ${member?.displayName}？"
        Action.Archive -> if (member?.archivedAt == null) "归档 ${member?.displayName}？" else "恢复 ${member.displayName}？"
    }
    var name by remember(member) { mutableStateOf(member?.displayName.orEmpty()) }
    val close = { action = null }
    AlertDialog(onDismissRequest = { if (!vm.busy) close() }, title = { Text(title) }, text = {
        Column {
            when (operation) {
                Action.Name -> OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("名称 · 1 至 20 字") })
                Action.Switch -> Text("会返回今天，放弃尚未保存的输入。")
                Action.Archive -> Text(if (member?.archivedAt == null)
                    "保留历史和目标，取消该成员的提醒。归档当前成员将返回主人并放弃未保存的输入。"
                    else "恢复后可切换到此成员并分配记录，提醒需重新设置。")
            }
            vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = {
        Button(enabled = !vm.busy, onClick = {
            when (operation) {
                Action.Name -> vm.save(member, name, close)
                Action.Switch -> vm.switch(requireNotNull(member))
                Action.Archive -> vm.archive(requireNotNull(member), close)
            }
        }) { Text(if (vm.busy) "处理中…" else "确认") }
    }, dismissButton = { TextButton(close, enabled = !vm.busy) { Text("取消") } })
}
