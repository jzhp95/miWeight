package com.miweight.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.input.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.miweight.data.validatePassword
import com.miweight.ui.theme.MiPalette

@Composable
private fun PasswordField(label: String, field: TextFieldState, enabled: Boolean) {
    Text(label, Modifier.padding(top = 12.dp, bottom = 4.dp), fontSize = 14.sp)
    BasicSecureTextField(
        state = field,
        enabled = enabled,
        textObfuscationMode = TextObfuscationMode.Hidden,
        inputTransformation = InputTransformation.maxLength(256),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MiPalette.Ink),
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).semantics { contentDescription = label }
            .border(1.dp, MiPalette.Muted, MaterialTheme.shapes.small).padding(14.dp),
    )
}

private fun TextFieldState.characters() = CharArray(text.length) { text[it] }

@Composable
internal fun PasswordDialog(prompt: PasswordRequest, vm: DataViewModel) {
    val create = prompt is PasswordRequest.Create
    // Do not use rememberTextFieldState: its saver would persist the text.
    val first = remember { TextFieldState() }
    val second = remember { TextFieldState() }
    var error by remember { mutableStateOf<String?>(null) }
    fun clear() {
        first.clearText()
        second.clearText()
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) clear()
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            clear()
        }
    }
    AlertDialog(
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        onDismissRequest = { if (!vm.busy) vm.cancelPassword() },
        title = { Text(if (create) "创建加密备份" else "解锁备份") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(if (create) "使用 12 至 128 个字符，首尾空格会保留。请妥善保存口令，遗忘后无法找回。"
                    else "请输入创建此备份时设置的口令。")
                PasswordField("备份口令", first, !vm.busy)
                if (create) PasswordField("确认口令", second, !vm.busy)
                if (vm.busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
                    Text("正在处理备份，请保持应用在前台。")
                }
                (error ?: vm.message)?.let { Text(it, color = MiPalette.Obese) }
            }
        },
        confirmButton = {
            TextButton(enabled = !vm.busy, onClick = {
                val secret = first.characters()
                val confirmation = if (create) second.characters() else null
                try {
                    validatePassword(secret, confirmation)
                    error = null
                    clear()
                    vm.answer(secret)
                } catch (invalid: IllegalArgumentException) {
                    secret.fill('\u0000')
                    error = invalid.message
                } finally {
                    confirmation?.fill('\u0000')
                }
            }) {
                Text(when {
                    prompt is PasswordRequest.Create && prompt.destination == null -> "加密并选择位置"
                    create -> "加密并保存"
                    prompt is PasswordRequest.Unlock && prompt.mode == BackupMode.CheckOnly -> "仅检查"
                    else -> "解锁并预览"
                })
            }
        },
        dismissButton = { TextButton(onClick = vm::cancelPassword) { Text("取消") } },
    )
}

@Composable
internal fun CheckDialog(check: BackupResult.Checked, dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("备份检查结果") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text((if (check.encrypted) "QHE1 · 已加密" else "未加密") + " · " + check.format)
                Text("共 ${check.active + check.trash} 条 · 有效 ${check.active} 条 · 回收站 ${check.trash} 条")
                Text("成员 ${check.memberCount} 人 · 归档 ${check.archived} 人 · 待确认 ${check.pending} 条")
                Text("体重目标 ${check.goalCount} 个")
                Text(if (check.restorable) "文件和容量检查通过，可用于恢复。实际写入仍需足够空间。"
                    else "记录数量或容量超限，无法完整恢复。")
                Text("本次仅检查文件，未写入本机记录。", color = MiPalette.Muted)
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("完成") } },
    )
}
