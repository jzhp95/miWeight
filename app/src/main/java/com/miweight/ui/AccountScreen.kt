package com.miweight.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.miweight.data.firstCurrent
import com.miweight.data.progress
import com.miweight.data.toCentiKg
import com.miweight.ui.theme.palette

@Composable
internal fun AccountScreen(
    vm: MeasureViewModel,
    history: List<com.miweight.data.MeasurementEntity>,
    now: java.time.ZonedDateTime,
    onPrivacy: () -> Unit,
    onMembers: () -> Unit,
    onReminders: () -> Unit,
    onDevices: () -> Unit,
    onHistory: () -> Unit,
    onProfile: () -> Unit,
    onSettings: () -> Unit,
    onGoal: () -> Unit,
    exportVm: HistoryViewModel = viewModel(),
) {
    val members by vm.members.collectAsState(initial = emptyList())
    val name = members.find { it.id == vm.currentMemberId }?.displayName
    val profile by vm.profile.collectAsState()
    val goal by vm.goal.collectAsState()
    val context = LocalContext.current
    val version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Text(name?.let { "我的 · $it" } ?: "我的", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(28.dp))
        MenuLine(Icons.Outlined.Person, "家庭成员", "管理与切换", onMembers)
        MenuLine(Icons.Outlined.Person, "身体资料", if (profile.complete) "" else "待完善", onProfile)
        val current = firstCurrent(history, now.toInstant().toEpochMilli())
        val goalNote = goal?.progress(current?.weightKg?.toCentiKg(), now.toLocalDate())?.label.orEmpty()
        MenuLine(Icons.Outlined.Flag, "体重目标", goalNote, onGoal)
        ScaleButton(vm, onDevices, showLabel = true)
        MenuLine(Icons.Outlined.History, "称重记录", "${history.size} 条", onHistory)
        MenuLine(Icons.Outlined.FileDownload, "导出记录", "CSV") { exportVm.requestAll(history) }
        MenuLine(Icons.Outlined.Folder, "数据管理", "备份与回收站", onSettings)
        MenuLine(Icons.Outlined.Notifications, "称重提醒", "", onReminders)
        MenuLine(Icons.Outlined.Lock, "数据与隐私", "", onPrivacy)
        exportVm.message?.let { Text(it, color = palette.Obese) }
        ExportConsentDialog(exportVm)
        Text("轻衡  $version", Modifier.padding(top = 36.dp).align(Alignment.CenterHorizontally), color = palette.Muted)
    }
}

@Composable
internal fun MenuLine(icon: ImageVector, title: String, note: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 19.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = palette.Selected)
        FlowRow(Modifier.weight(1f).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, fontSize = 17.sp)
            if (note.isNotEmpty()) Text(note, color = palette.Muted, fontSize = 14.sp)
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = palette.Muted)
    }
    HorizontalDivider(color = palette.Line)
}
