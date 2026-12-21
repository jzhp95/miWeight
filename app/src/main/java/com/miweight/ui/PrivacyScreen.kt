package com.miweight.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.miweight.ui.theme.MiPalette

internal val privacyCopy = linkedMapOf(
    "本机数据" to "身体资料、体重目标、称重记录、备注和标签保存在应用内。蓝牙秤可提供设备标识、阻抗和原始测量数据。手动补录和 CSV 导入也会写入本机。家庭成员仅用于分组，使用本机的人都能切换和查看。",
    "CSV 与分享" to "CSV 未加密。摘要含测量时间、体重、体脂率、肌肉量和水分率。完整 CSV 还含设备地址、原始数据、身体资料、备注和标签。报告和两次对比会分享预览中的日期、指标与统计。分享前请确认接收方。",
    "加密备份" to "新建的 .qhe 文件用口令保护，包含所有成员（含归档）的资料、记录、备注、标签、目标、待确认记录和回收站。口令遗忘后无法找回。旧 .qh 未加密。请自行保管导出的文件，保存到云盘时文件会交由所选服务存储。",
    "自动快照" to "升级数据库、导入、恢复或更新资料前可能生成本机私有快照，最多保留 5 份。快照未加密，不受导出口令保护。卸载会清除应用本地数据和快照，不会删除已另存或分享的文件。",
    "系统备份" to "当前允许 Android 系统备份和设备迁移。根据设备和系统设置，资料和记录可能备份到云端或转移到其他设备。应用的导出口令不保护系统备份。常用秤、提醒和自动快照存放在应用的不备份目录。",
)

@Composable
internal fun PrivacyScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        PageHeader("数据与隐私", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            privacyCopy.forEach { (title, content) ->
                Text(title, Modifier.padding(top = 20.dp), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(content, Modifier.padding(top = 8.dp, bottom = 20.dp), color = MiPalette.Muted,
                    fontSize = 16.sp, lineHeight = 25.sp)
                HorizontalDivider(color = MiPalette.Line)
            }
        }
    }
}
