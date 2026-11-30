package com.miweight.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.miweight.ui.theme.washBackground
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val hourMinute = DateTimeFormatter.ofPattern("HH:mm")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualMeasurementScreen(
    onBack: () -> Unit,
    onSaved: (Long) -> Unit,
    vm: ManualMeasurementViewModel = viewModel(),
) {
    val initial = remember { LocalDateTime.now() }
    var weight by rememberSaveable { mutableStateOf("") }
    var epochDay by rememberSaveable { mutableLongStateOf(initial.toLocalDate().toEpochDay()) }
    var minuteOfDay by rememberSaveable { mutableIntStateOf(initial.hour * 60 + initial.minute) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    val date = LocalDate.ofEpochDay(epochDay)
    val time = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
    val canEdit = !vm.saving && vm.savedId == null

    BackHandler(enabled = !canEdit) {}
    LaunchedEffect(vm.savedId) { vm.savedId?.let(onSaved) }

    Column(
        Modifier
            .fillMaxSize()
            .washBackground()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState()),
    ) {
        PageBack { if (canEdit) onBack() }
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("手动补录", style = MaterialTheme.typography.headlineMedium)
            OutlinedTextField(
                value = weight,
                onValueChange = {
                    weight = it
                    vm.clearError()
                },
                label = { Text("体重（公斤）") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                enabled = canEdit,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { pickingDate = true },
                    enabled = canEdit,
                    modifier = Modifier.weight(1f),
                ) { Text(date.asBirthday()) }
                OutlinedButton(
                    onClick = { pickingTime = true },
                    enabled = canEdit,
                    modifier = Modifier.weight(1f),
                ) { Text(time.format(hourMinute)) }
            }
            vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = { vm.save(weight, date.atTime(time)) },
                enabled = canEdit,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (vm.saving) "正在保存" else "保存记录") }
        }
    }

    if (pickingDate) {
        val selectedMillis = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = selectedMillis,
            yearRange = 1900..LocalDate.now().year,
        )
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { millis ->
                        epochDay = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
                    }
                    vm.clearError()
                    pickingDate = false
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text("取消") } },
        ) { DatePicker(state = picker) }
    }

    if (pickingTime) {
        var hourText by rememberSaveable { mutableStateOf(time.hour.toString().padStart(2, '0')) }
        var minuteText by rememberSaveable { mutableStateOf(time.minute.toString().padStart(2, '0')) }
        val hour = hourText.toIntOrNull()?.takeIf { it in 0..23 }
        val minute = minuteText.toIntOrNull()?.takeIf { it in 0..59 }
        AlertDialog(
            onDismissRequest = { pickingTime = false },
            title = { Text("测量时间（24 小时制）") },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ClockField("小时", hourText, hour, Modifier.weight(1f)) { hourText = it }
                    ClockField("分钟", minuteText, minute, Modifier.weight(1f)) { minuteText = it }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = hour != null && minute != null,
                    onClick = {
                        if (hour != null && minute != null) {
                            minuteOfDay = hour * 60 + minute
                            vm.clearError()
                            pickingTime = false
                        }
                    },
                ) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { pickingTime = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun ClockField(
    label: String,
    text: String,
    value: Int?,
    modifier: Modifier,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = text,
        onValueChange = { candidate ->
            if (candidate.length <= 2 && candidate.all { it in '0'..'9' }) onChange(candidate)
        },
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        isError = text.isNotEmpty() && value == null,
        modifier = modifier,
    )
}
