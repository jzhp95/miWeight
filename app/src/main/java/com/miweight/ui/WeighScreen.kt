package com.miweight.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.miweight.ble.WeighPhase
import com.miweight.protocol.BodyComposition
import com.miweight.ui.theme.MiPalette
import com.miweight.ui.theme.floatCard
import com.miweight.ui.theme.washBackground
import kotlin.math.abs

@Composable
fun WeighScreen(
    onClose: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenRecord: (Long) -> Unit,
    vm: MeasureViewModel = viewModel(),
) {
    val session by vm.weighSession.collectAsState()
    val profile by vm.profile.collectAsState()
    val history by vm.history.collectAsState()
    val current = session

    BackHandler { vm.dismissWeigh() }
    LaunchedEffect(current == null) {
        if (current == null) onClose()
    }

    val done = current?.phase == WeighPhase.Done
    val accent = MiPalette.bandColor(current?.metrics?.bmi)
    val saved = current?.savedId?.let { id -> history.find { it.id == id } }
    val part = (saved?.measuredAt ?: System.currentTimeMillis()).dayPart()
    val prior = history.firstOrNull { it.id != saved?.id && it.measuredAt.dayPart() == part }
    val delta = if (done && current?.duplicate != true && saved != null && prior != null) {
        saved.weightKg - prior.weightKg
    } else {
        null
    }

    Column(
        Modifier
            .fillMaxSize()
            .washBackground()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!done && current != null) {
                Text(
                    "取消",
                    modifier = Modifier.clickable { vm.dismissWeigh() },
                    color = MiPalette.Muted,
                    fontSize = 15.sp,
                )
            }
        }
        if (current == null) return@Column
        Text(
            when {
                done -> "这次"
                current.waitingForImpedance -> "站稳"
                else -> "测量"
            },
            modifier = Modifier.align(Alignment.CenterHorizontally),
            color = accent,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 3.sp,
        )
        ReadingDial(
            weight = current.weightKg,
            moving = !done,
            settling = current.waitingForImpedance,
            accent = accent,
            modifier = Modifier
                .padding(top = 18.dp)
                .size(286.dp)
                .align(Alignment.CenterHorizontally),
        )
        Text(
            when {
                done && current.duplicate -> "和上一条一样"
                done && current.impedance == null -> "只记下了体重"
                current.waitingForImpedance -> "正在读取体脂"
                done -> "可以下秤了"
                else -> "走上秤，站稳"
            },
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 16.dp),
            color = MiPalette.Ink,
            fontSize = 16.sp,
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 20.dp),
        ) {
            if (done) {
                Column(Modifier.floatCard().padding(horizontal = 18.dp, vertical = 8.dp)) {
                    delta?.let { DeltaLine(it, part.label) }
                    current.metrics?.let { ResultLines(it) }
                }
                if (!profile.complete && current.impedance != null && current.metrics?.bodyFatPercent == null) {
                    Text(
                        "完善资料后算出体脂",
                        modifier = Modifier
                            .clickable(onClick = onOpenProfile)
                            .padding(top = 16.dp),
                        color = MiPalette.Thin,
                        fontSize = 15.sp,
                    )
                }
                current.savedId?.let { id ->
                    Text(
                        "原始记录",
                        modifier = Modifier
                            .clickable { onOpenRecord(id) }
                            .padding(top = 12.dp),
                        color = MiPalette.Muted,
                        fontSize = 14.sp,
                    )
                }
            }
        }
        if (done) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 18.dp)
                    .height(54.dp)
                    .background(MiPalette.Track, RoundedCornerShape(27.dp))
                    .clickable { vm.dismissWeigh() },
                contentAlignment = Alignment.Center,
            ) {
                Text("完成", color = MiPalette.Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun ReadingDial(
    weight: Double,
    moving: Boolean,
    settling: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val spin = rememberInfiniteTransition(label = "dial")
    val rotation by spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(if (settling) 2200 else 1200, easing = LinearEasing)),
        label = "spin",
    )
    val colors = listOf(MiPalette.Thin, MiPalette.Normal, MiPalette.Over, MiPalette.Obese)
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 16.dp.toPx()
            val inset = stroke
            val arc = Size(size.width - inset * 2, size.height - inset * 2)
            val origin = Offset(inset, inset)
            val gap = 10f
            val sweep = (360f - gap * colors.size) / colors.size
            colors.forEachIndexed { index, color ->
                drawArc(
                    color = color,
                    startAngle = -90f + index * (sweep + gap),
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = origin,
                    size = arc,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
            drawCircle(Color.White, radius = size.minDimension * 0.34f)
            if (moving) {
                drawArc(
                    color = Color.White,
                    startAngle = rotation - 90f,
                    sweepAngle = if (settling) 48f else 26f,
                    useCenter = false,
                    topLeft = origin,
                    size = arc,
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                weight.digits(2),
                color = MiPalette.Ink,
                fontSize = 46.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1.2).sp,
            )
            Text("公斤", color = accent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun DeltaLine(delta: Double, period: String) {
    val down = delta < -0.05
    val up = delta > 0.05
    val color = if (down) MiPalette.Down else if (up) MiPalette.Over else MiPalette.Muted
    val text = when {
        down -> "比上次$period  −${abs(delta).digits(2)}"
        up -> "比上次$period  +${delta.digits(2)}"
        else -> "和上次${period}一样"
    }
    Text(
        text,
        modifier = Modifier
            .padding(top = 12.dp, bottom = 4.dp)
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        color = color,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
private fun ResultLines(metrics: BodyComposition) {
    val rows = buildList {
        add("BMI" to metrics.bmi.digits(1) to MiPalette.bandColor(metrics.bmi))
        metrics.bodyFatPercent?.let { add("体脂" to "${it.digits(1)}%" to MiPalette.Obese) }
        metrics.waterPercent?.let { add("水分" to "${it.digits(1)}%" to MiPalette.Thin) }
        metrics.muscleKg?.let { add("肌肉" to "${it.digits(1)} 公斤" to MiPalette.Normal) }
        metrics.boneKg?.let { add("骨量" to "${it.digits(2)} 公斤" to MiPalette.Over) }
        metrics.visceralFat?.let { add("内脏脂肪" to it.digits(1) to MiPalette.Obese) }
        metrics.bmrKcal?.let { add("基础代谢" to "${it.digits(0)} 千卡" to MiPalette.Thin) }
        metrics.bodyType?.let { add("体型" to it to MiPalette.Normal) }
    }
    Column(Modifier.padding(top = 4.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        rows.forEach { (pair, dot) ->
            val (label, value) = pair
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dot),
                )
                Text(
                    label,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 10.dp),
                    color = MiPalette.Muted,
                    fontSize = 15.sp,
                )
                Text(value, color = MiPalette.Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}
