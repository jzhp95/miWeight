package com.miweight.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.miweight.protocol.Sex
import com.miweight.ui.theme.MiPalette
import com.miweight.ui.theme.washBackground
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    vm: ProfileViewModel = viewModel(),
) {
    var pickingBirthday by rememberSaveable { mutableStateOf(false) }
    val ink = MaterialTheme.colorScheme.onBackground
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier
            .fillMaxSize()
            .washBackground()
            .statusBarsPadding(),
    ) {
        PageBack(onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 20.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("身体资料", modifier = Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                Text(
                    "设置",
                    modifier = Modifier.clickable(onClick = onOpenSettings),
                    color = muted,
                    fontSize = 15.sp,
                )
            }
            Text(
                "用来把阻抗换算成体脂",
                modifier = Modifier.padding(top = 6.dp, bottom = 28.dp),
                color = muted,
                fontSize = 14.sp,
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                SexHalf("男", vm.sex == Sex.MALE, Modifier.weight(1f)) { vm.sex = Sex.MALE }
                SexHalf("女", vm.sex == Sex.FEMALE, Modifier.weight(1f)) { vm.sex = Sex.FEMALE }
            }
            Text("身高", modifier = Modifier.padding(top = 28.dp), color = muted, fontSize = 13.sp)
            BasicTextField(
                value = vm.heightText,
                onValueChange = { next ->
                    vm.heightText = next.filter { it.isDigit() || it == '.' }.take(5)
                },
                textStyle = TextStyle(color = ink, fontSize = 28.sp, fontWeight = FontWeight.Medium),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 8.dp),
                decorationBox = { inner ->
                    Box {
                        if (vm.heightText.isEmpty()) {
                            Text("厘米", color = muted, fontSize = 28.sp)
                        }
                        inner()
                    }
                },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { pickingBirthday = true }
                    .padding(top = 22.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("生日", modifier = Modifier.weight(1f), color = muted, fontSize = 15.sp)
                Text(
                    vm.birthday?.asBirthday() ?: "选择",
                    color = if (vm.birthday == null) muted else ink,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
            vm.message?.let {
                Text(
                    it,
                    modifier = Modifier.padding(top = 16.dp),
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 14.sp,
                )
            }
            Button(
                onClick = { vm.save(onBack) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 28.dp)
                    .height(52.dp),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MiPalette.Thin,
                    contentColor = Color.White,
                ),
            ) {
                Text("完成")
            }
        }
    }
    if (pickingBirthday) {
        val initial = vm.birthday?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
        val state = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { pickingBirthday = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { millis ->
                        vm.birthday = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    pickingBirthday = false
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { pickingBirthday = false }) { Text("取消") } },
        ) {
            DatePicker(state = state)
        }
    }
}

@Composable
fun PageBack(onBack: () -> Unit) {
    Box(
        Modifier
            .padding(start = 16.dp, top = 8.dp)
            .size(36.dp)
            .clip(CircleShape)
            .background(MiPalette.Track)
            .clickable(onClick = onBack),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SexHalf(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .padding(4.dp)
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) MiPalette.Thin else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) Color.White else MaterialTheme.colorScheme.onBackground,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
