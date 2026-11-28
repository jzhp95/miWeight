package com.miweight.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.miweight.ui.theme.floatCard
import com.miweight.ui.theme.washBackground

@Composable
fun SettingsScreen(onBack: () -> Unit, vm: HistoryViewModel = viewModel()) {
    val context = LocalContext.current
    Column(
        Modifier
            .fillMaxSize()
            .washBackground()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        PageBack(onBack)
        Text(
            "设置",
            modifier = Modifier.padding(start = 24.dp, top = 18.dp, end = 24.dp),
            style = MaterialTheme.typography.headlineMedium,
        )
        Column(
            Modifier
                .padding(start = 16.dp, top = 20.dp, end = 16.dp)
                .floatCard(),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { vm.export(context) }
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("导出记录", modifier = Modifier.weight(1f), fontSize = 16.sp)
                Text("CSV", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            }
        }
        vm.message?.let {
            Text(
                it,
                modifier = Modifier.padding(start = 24.dp, top = 16.dp, end = 24.dp),
                color = MaterialTheme.colorScheme.error,
                fontSize = 14.sp,
            )
        }
    }
}
