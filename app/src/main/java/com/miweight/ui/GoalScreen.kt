package com.miweight.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.miweight.data.GOAL_EMPTY_HISTORY
import com.miweight.data.GOAL_NO_CURRENT
import com.miweight.data.GOAL_YEARS
import com.miweight.data.epochDayOrNull
import com.miweight.data.formatCentiKg
import com.miweight.data.formatEpochDay
import com.miweight.data.reviewActionLabel
import com.miweight.data.toCentiKg
import com.miweight.ui.theme.palette
import com.miweight.ui.theme.washBackground
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
internal fun GoalScreen(
    onBack: () -> Unit,
    onManual: () -> Unit,
    vm: GoalViewModel = viewModel(),
) {
    val state = vm.state
    var editing by rememberSaveable { mutableStateOf(false) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var confirmingEnd by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.saveState) {
        if (vm.consumeSaved()) onBack()
    }
    LaunchedEffect(state.bound, state.original) {
        if (state.bound && state.original == null) editing = true
    }
    Column(
        Modifier.fillMaxSize().washBackground().statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
    ) {
        PageHeader("体重目标", onBack)
        Spacer(Modifier.height(12.dp))
        when {
            !state.bound -> Text("正在读取目标…")
            state.original == null && state.latest == null -> {
                Text(GOAL_EMPTY_HISTORY, fontSize = 16.sp, color = palette.Ink)
                Spacer(Modifier.height(24.dp))
                Button(onClick = onManual, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("去补录") }
            }
            state.original != null && !editing -> GoalDetail(state, onEdit = {
                vm.startEdit()
                editing = true
            }, onEnd = { confirmingEnd = true }, onAcknowledge = vm::acknowledgeLatest)
            else -> GoalEditor(state, vm, onPickDate = { pickingDate = true }, onCancel = {
                vm.cancelEdit()
                if (state.original != null) editing = false
            })
        }
    }
    if (confirmingEnd) {
        AlertDialog(
            onDismissRequest = { confirmingEnd = false },
            title = { Text("结束目标") },
            text = { Text("结束并删除这个目标？称重记录会保留。") },
            confirmButton = {
                TextButton(onClick = { confirmingEnd = false; vm.end() }) { Text("结束目标") }
            },
            dismissButton = { TextButton(onClick = { confirmingEnd = false }) { Text("留下") } },
        )
    }
    if (pickingDate) {
        val initial = state.draft.deadlineEpochDay?.let { day ->
            epochDayOrNull(day)?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
        }
        val picker = rememberDatePickerState(initialSelectedDateMillis = initial, yearRange = GOAL_YEARS)
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { millis ->
                        vm.editDeadline(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay())
                    }
                    pickingDate = false
                }) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = {
                    vm.editDeadline(null)
                    pickingDate = false
                }) { Text("清除") }
            },
        ) { DatePicker(state = picker) }
    }
}

@Composable
private fun GoalDetail(
    state: GoalUiState,
    onEdit: () -> Unit,
    onEnd: () -> Unit,
    onAcknowledge: () -> Unit,
) {
    val goal = state.original ?: return
    GoalLine("起点", formatCentiKg(goal.startCentiKg) + " kg")
    GoalLine("当前", state.latest?.let { formatCentiKg(it.weightKg.toCentiKg()) + " kg" } ?: GOAL_NO_CURRENT)
    GoalLine("目标", formatCentiKg(goal.targetCentiKg) + " kg")
    Spacer(Modifier.height(12.dp))
    val progress = state.progress
    LinearProgressIndicator(
        progress = { progress?.fraction?.toFloat() ?: 0f },
        modifier = Modifier.fillMaxWidth().height(8.dp).semantics {
            contentDescription = progress?.barDescription ?: GOAL_NO_CURRENT
        },
        color = palette.Selected,
        trackColor = palette.Track,
    )
    Text(progress?.label ?: GOAL_NO_CURRENT, Modifier.padding(top = 8.dp), fontSize = 16.sp, color = palette.Ink)
    Text("目标日期  ${formatEpochDay(goal.deadlineEpochDay)}", Modifier.padding(top = 8.dp), fontSize = 14.sp, color = palette.Muted)
    progress?.deadlineHint?.let { Text(it, Modifier.padding(top = 8.dp), fontSize = 14.sp, color = palette.Obese) }
    state.operationError?.let { Text(it, Modifier.padding(top = 12.dp), fontSize = 14.sp, color = palette.Obese) }
    if (state.needsReview) {
        Text(state.fieldError.orEmpty(), Modifier.padding(top = 12.dp), fontSize = 14.sp, color = palette.Obese)
        OutlinedButton(onClick = onAcknowledge, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(reviewActionLabel(state.latest?.weightKg?.toCentiKg()))
        }
    }
    Spacer(Modifier.height(24.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = onEdit, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("编辑") }
        OutlinedButton(onClick = onEnd, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("结束") }
    }
}

@Composable
private fun GoalEditor(state: GoalUiState, vm: GoalViewModel, onPickDate: () -> Unit, onCancel: () -> Unit) {
    OutlinedTextField(
        value = state.draft.targetText,
        onValueChange = vm::editTarget,
        label = { Text("目标体重（公斤）") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    val date = state.draft.deadlineEpochDay?.let { epochDayOrNull(it)?.toString() ?: "日期无效" } ?: "不设置日期"
    OutlinedButton(onClick = onPickDate, Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp)) {
        Text("目标日期  $date")
    }
    state.fieldError?.let { Text(it, Modifier.padding(top = 12.dp), fontSize = 14.sp, color = palette.Obese) }
    state.operationError?.let { Text(it, Modifier.padding(top = 12.dp), fontSize = 14.sp, color = palette.Obese) }
    if (state.goalChanged) {
        OutlinedButton(onClick = vm::cancelEdit, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("放弃草稿，载入最新目标")
        }
    } else if (state.needsReview) {
        OutlinedButton(onClick = vm::acknowledgeLatest, Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp)) {
            Text(reviewActionLabel(state.latest?.weightKg?.toCentiKg()))
        }
    }
    Spacer(Modifier.height(24.dp))
    Button(
        onClick = vm::save,
        enabled = state.canSave,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) { Text(if (state.saveState == GoalSaveState.Saving) "正在保存" else "保存") }
    if (state.original != null) {
        TextButton(onClick = onCancel, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("取消") }
    }
}

@Composable
private fun GoalLine(title: String, value: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 16.sp, color = palette.Muted)
        Spacer(Modifier.weight(1f))
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = palette.Ink)
    }
    HorizontalDivider(color = palette.Line)
}
