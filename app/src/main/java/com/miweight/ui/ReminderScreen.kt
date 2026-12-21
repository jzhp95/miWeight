package com.miweight.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.miweight.MiWeightApplication
import com.miweight.data.ReminderSchedule
import com.miweight.data.nextOccurrence
import com.miweight.ui.theme.MiPalette
import com.miweight.ui.theme.washBackground
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal class ReminderViewModel(app: Application) : AndroidViewModel(app) {
    private val reminders = (app as MiWeightApplication).reminders
    private val opened = (app as MiWeightApplication).repository.selection.value
    var otherPlan by mutableStateOf(false)
        private set
    var saved by mutableStateOf<ReminderSchedule?>(null)
        private set
    var loaded by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var days by mutableStateOf(emptySet<DayOfWeek>())
        private set
    var time by mutableStateOf(LocalTime.of(8, 0))
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var denied by mutableStateOf(false)
        private set

    init { load() }

    fun load() = perform {
        val state = reminders.read()
        otherPlan = state.plan != null && state.memberId != opened.id
        saved = state.plan.takeUnless { otherPlan }
        days = saved?.days.orEmpty()
        time = saved?.time ?: LocalTime.of(8, 0)
        loaded = true
        denied = saved != null && !reminders.permitted()
    }

    fun toggle(day: DayOfWeek) {
        days = if (day in days) days - day else days + day
        message = null
    }

    fun changeTime(value: LocalTime) {
        time = value
        message = null
    }

    fun save() = perform {
        val plan = ReminderSchedule(days, time)
        saved = reminders.save(plan, opened).plan
        otherPlan = false
        denied = false
        message = "提醒已保存"
    }

    fun remove() = perform {
        reminders.save(null, opened)
        saved = null
        days = emptySet()
        denied = false
        message = "提醒已删除"
    }

    fun permissionResult(allowed: Boolean) {
        if (allowed) save() else {
            denied = true
            message = null
        }
    }

    private fun perform(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = null
        viewModelScope.launch {
            try {
                action()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: SecurityException) {
                denied = true
            } catch (_: Exception) {
                message = "提醒操作失败，请重试"
            } finally {
                busy = false
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReminderScreen(onBack: () -> Unit, vm: ReminderViewModel = viewModel()) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), vm::permissionResult)
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var settingsFailed by remember { mutableStateOf(false) }
    val saved = vm.saved
    Column(Modifier.fillMaxSize().washBackground().statusBarsPadding().navigationBarsPadding()) {
        PageHeader("称重提醒", onBack)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (!vm.loaded) {
                if (vm.busy) Text("正在读取提醒…")
                else TextButton(onClick = vm::load) { Text("读取失败，点此重试") }
                return@Column
            }
            if (vm.otherPlan) Text("本机已有其他成员的提醒。保存后将替换为当前成员的提醒。", color = MiPalette.Obese)
            Text("提醒时间", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            TextButton(onClick = { editing = true }, enabled = !vm.busy) {
                Text(vm.time.toString(), fontSize = 38.sp, color = MiPalette.Selected)
                Text("   修改", color = MiPalette.Muted)
            }
            HorizontalDivider(color = MiPalette.Line)
            Text("每周重复", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DayOfWeek.entries.forEach { day ->
                    FilterChip(selected = day in vm.days, onClick = { vm.toggle(day) }, enabled = !vm.busy,
                        label = { Text("周" + "一二三四五六日"[day.ordinal]) },
                        modifier = Modifier.heightIn(min = 48.dp))
                }
            }
            if (vm.days.isEmpty()) Text("请至少选择一天", color = MiPalette.Muted)
            Text("按手机本地时间提醒，系统可能延迟。当天已有记录时会跳过。此计划仅保存在本机。",
                color = MiPalette.Muted, fontSize = 14.sp)
            if (vm.denied) {
                Text("通知未获允许，提醒未生效。请在系统设置中允许通知，返回后再次保存。", color = MiPalette.Obese)
                TextButton(onClick = {
                    try {
                        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    } catch (_: RuntimeException) { settingsFailed = true }
                }) { Text("打开通知设置") }
                if (settingsFailed) Text("请手动打开系统设置中的轻衡通知权限。")
            } else if (saved != null) {
                val zone = ZoneId.systemDefault()
                val next = nextOccurrence(saved, Instant.now(), zone).atZone(zone)
                Text("已保存计划的下次提醒 · " + next.format(DateTimeFormatter.ofPattern("M月d日 HH:mm")),
                    color = MiPalette.Selected)
            }
            vm.message?.let { Text(it) }
            Button(onClick = {
                if (Build.VERSION.SDK_INT >= 33 &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else vm.save()
            }, enabled = !vm.busy && vm.days.isNotEmpty(), modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                Text(if (vm.busy) "正在处理…" else "保存提醒")
            }
            if (saved != null) TextButton(onClick = { deleting = true }, enabled = !vm.busy) {
                Text("删除提醒", color = MiPalette.Obese)
            }
        }
    }
    if (editing) {
        val picker = rememberTimePickerState(vm.time.hour, vm.time.minute, is24Hour = true)
        AlertDialog(onDismissRequest = { editing = false }, title = { Text("提醒时间 · 24 小时制") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) { TimeInput(picker) } },
            confirmButton = { TextButton(onClick = {
                vm.changeTime(LocalTime.of(picker.hour, picker.minute))
                editing = false
            }) { Text("确定") } },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("取消") } })
    }
    if (deleting && saved != null) {
        AlertDialog(onDismissRequest = { deleting = false }, title = { Text("删除称重提醒？") },
            text = { Text("将取消后续提醒，称重记录会保留。") },
            confirmButton = { TextButton(onClick = { deleting = false; vm.remove() }) { Text("删除") } },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("取消") } })
    }
}
