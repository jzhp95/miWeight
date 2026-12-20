package com.miweight.ui

import android.app.Application
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.miweight.MiWeightApplication
import com.miweight.ui.theme.MiPalette
import com.miweight.ui.theme.washBackground
import java.time.ZoneId
import com.miweight.data.MeasurementEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal sealed interface CompareState {
    data object Loading : CompareState
    data object Missing : CompareState
    data object Failed : CompareState
    data class Ready(val comparison: Comparison) : CompareState
}

internal fun comparisonStates(rows: Flow<List<MeasurementEntity>>): Flow<CompareState> =
    rows.map { pair ->
        if (pair.size == 2) CompareState.Ready(compareRecords(pair[0], pair[1]))
        else CompareState.Missing
    }.catch { error ->
        if (error is CancellationException) throw error
        emit(CompareState.Failed)
    }

internal class CompareViewModel(app: Application, saved: SavedStateHandle) : AndroidViewModel(app) {
    private val repository = (app as MiWeightApplication).repository
    private val left = saved.get<String>("leftId")?.toLongOrNull()
    private val right = saved.get<String>("rightId")?.toLongOrNull()
    private var job: Job? = null
    var state by mutableStateOf<CompareState>(CompareState.Loading)
        private set

    init { retry() }

    fun retry() {
        if (left == null || right == null || left == right) {
            state = CompareState.Missing
            return
        }
        job?.cancel()
        state = CompareState.Loading
        job = viewModelScope.launch {
            comparisonStates(repository.observePair(left, right)).collect { state = it }
        }
    }
}

@Composable
internal fun CompareScreen(onBack: () -> Unit, vm: CompareViewModel = viewModel()) {
    val state = vm.state
    var preview by remember(state) { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxSize().washBackground().statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
    ) {
        PageHeader("两次对比", onBack)
        val shown = when (state) {
            CompareState.Loading -> { Text("正在读取记录…"); return }
            CompareState.Missing -> { Text("记录已变化，请返回重选"); return }
            CompareState.Failed -> {
                Text("无法读取记录")
                TextButton(onClick = vm::retry) { Text("重试") }
                return
            }
            is CompareState.Ready -> state.comparison
        }
        Text(
            "${shown.earlier.measuredAt.asDateTime()}  →  ${shown.later.measuredAt.asDateTime()}",
            Modifier.padding(top = 8.dp),
            color = MiPalette.Muted,
            fontSize = 14.sp,
        )
        shown.lines.forEach { line ->
            Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                Text(line.caption(), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Text(line.earlier, Modifier.weight(1f), fontSize = 16.sp)
                    Text(line.later, Modifier.weight(1f), fontSize = 16.sp)
                    Text(line.delta, Modifier.weight(1.2f), fontSize = 16.sp)
                }
                HorizontalDivider(Modifier.padding(top = 12.dp), color = MiPalette.Line)
            }
        }
        TextButton(
            onClick = { preview = comparisonShare(shown, ZoneId.systemDefault()).text },
            modifier = Modifier.padding(top = 12.dp),
        ) { Text("预览分享") }
    }
    preview?.let { text -> SharePreview("分享对比", text) { preview = null } }
}

@Composable
internal fun SharePreview(title: String, text: String, onClose: () -> Unit) {
    val context = LocalContext.current
    var failed by remember(text) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(text)
                if (failed) Text("无法打开分享面板，请重试")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                try {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                    context.startActivity(Intent.createChooser(send, "分享"))
                    onClose()
                } catch (_: Exception) {
                    failed = true
                }
            }) { Text(if (failed) "重试" else "分享") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("取消") } },
    )
}
