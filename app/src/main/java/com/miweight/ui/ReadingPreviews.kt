package com.miweight.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.miweight.ui.theme.MiWeightTheme
import java.time.LocalDate

@Preview(name = "浅色 360", widthDp = 360, heightDp = 720, fontScale = 1f)
@Preview(name = "深色 320", widthDp = 320, heightDp = 640, fontScale = 1.3f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "大字 320", widthDp = 320, heightDp = 640, fontScale = 2f)
@Preview(name = "大字 360", widthDp = 360, heightDp = 720, fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "浅色 320", widthDp = 320, heightDp = 640, fontScale = 1f)
@Preview(name = "深色 360", widthDp = 360, heightDp = 720, fontScale = 1.3f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ReadingPreviews() {
    val start = LocalDate.of(2026, 12, 1)
    val points = listOf(70.0, 70.5, 69.8, 70.1, 69.6, 69.8, 69.4).mapIndexed { i, kg ->
        DailyPoint(start.plusDays(i.toLong()), kg, 1, if (i < 2) null else 70.2 - i * .05)
    }
    MiWeightTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text("身体趋势", style = MaterialTheme.typography.headlineMedium)
                Text(Metric.Weight.spoken(-.6, true))
                DailyCurve(points, Metric.Weight) {}
                Text(LEGEND_DAILY)
                Text(LEGEND_SMOOTH)
                MetricList(listOf("体重" to "69.40 kg", "体脂率" to "—", "肌肉量" to "50.32 kg"))
            }
        }
    }
}
