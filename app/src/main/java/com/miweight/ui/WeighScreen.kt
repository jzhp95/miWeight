package com.miweight.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.miweight.ble.WeighPhase
import com.miweight.protocol.BodyComposition
import com.miweight.ui.theme.palette
import com.miweight.ui.theme.floatCard
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun WeighScreen(
    onClose: () -> Unit,
    onAssignments: () -> Unit,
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
    val saved = current?.savedId?.let { id -> history.find { it.id == id } }
    val part = (saved?.measuredAt ?: System.currentTimeMillis()).dayPart()
    val prior = history.firstOrNull { it.id != saved?.id && it.measuredAt.dayPart() == part }
    val delta = if (done && current?.duplicate != true && saved != null && prior != null) {
        saved.weightKg - prior.weightKg
    } else {
        null
    }

    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val oldStatus = controller?.isAppearanceLightStatusBars
        val oldNavigation = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            if (oldStatus != null) controller.isAppearanceLightStatusBars = oldStatus
            if (oldNavigation != null) controller.isAppearanceLightNavigationBars = oldNavigation
        }
    }
    if (current == null) return
    Column(
        Modifier.fillMaxSize().background(palette.Night).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = vm::dismissWeigh) {
                Icon(Icons.Outlined.Close, "关闭", tint = Color.White)
            }
            Text(if (current.saveError != null) "未保存" else if (done) "称重完成" else "正在称重", Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = Color.White, fontSize = 21.sp)
            Spacer(Modifier.width(48.dp))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            ReadingDial(current.weightKg, !done, current.waitingForImpedance,
                Modifier.widthIn(max = if (done) 235.dp else 360.dp).fillMaxWidth().aspectRatio(1f))
            Text(
                when {
                    current.saveError != null -> current.saveError
                    done && current.pendingAssignment -> "已保存到待确认，请选择家庭成员"
                    done && current.duplicate -> "与上次相同，未重复记录"
                    done && current.invalidImpedance -> "已记录体重，阻抗异常，请赤脚重新测量"
                    done && current.impedance == null -> "已记录体重，未收到阻抗，请赤脚站稳至测量完成"
                    done && !profile.complete -> "已记录体重和阻抗，请完善个人资料"
                    done && current.metrics?.bodyFatPercent == null -> "已记录体重和阻抗，暂无体脂率"
                    done -> "测量完成，可以下秤了"
                    current.waitingForImpedance -> "正在测量体脂，请保持站立"
                    else -> "请保持站立"
                },
                Modifier.padding(vertical = if (done) 12.dp else 40.dp),
                color = Color.White, fontSize = 18.sp,
            )
            if (done) {
                if (delta != null || current.metrics != null) {
                    Column(Modifier.floatCard().padding(horizontal = 18.dp, vertical = 8.dp)) {
                        delta?.let { DeltaLine(it, part.label) }
                        current.metrics?.let { ResultLines(it) }
                    }
                }
                if (!current.pendingAssignment && current.saveError == null && !profile.complete && current.impedance != null && current.metrics?.bodyFatPercent == null) {
                    Text("完善资料后计算体脂", Modifier.clickable(onClick = onOpenProfile).padding(14.dp),
                        color = palette.Mint)
                }
            }
        }
        if (done) {
            Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (current.pendingAssignment) {
                    Text("选择成员", Modifier.clickable { vm.dismissWeigh(); onAssignments() }.padding(14.dp), color = Color.White)
                }
                current.savedId?.let { id ->
                    Text("身体报告", Modifier.clickable { onOpenRecord(id) }.padding(14.dp), color = Color.White)
                }
                Box(Modifier.weight(1f).heightIn(min = 50.dp).clip(CircleShape).background(palette.Mint)
                    .clickable { vm.dismissWeigh() }, contentAlignment = Alignment.Center) {
                    Text("完成", color = palette.OnWarm, fontWeight = FontWeight.Medium)
                }
            }
        } else {
            Row(Modifier.padding(bottom = 30.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Bluetooth, null, tint = palette.Mint)
                Text("正在接收体脂秤数据", color = palette.Mint, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun ReadingDial(weight: Double, moving: Boolean, settling: Boolean, modifier: Modifier) {
    val rotation = if (moving) {
        rememberInfiniteTransition(label = "称重").animateFloat(
            initialValue = 0f, targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(if (settling) 3200 else 2300, easing = LinearEasing)),
            label = "轨迹",
        )
    } else null
    Box(modifier, contentAlignment = Alignment.Center) {
        val tones = palette
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension * .44f
            listOf(.82f, 1f, 1.11f).forEach { scale ->
                drawCircle(Color(0xFF538E78), radius * scale, style = Stroke(1.dp.toPx()))
            }
            val angle = (rotation?.value ?: 0f) - 40f
            drawArc(tones.Mint, angle - 44f, 44f, false,
                Offset(center.x - radius, center.y - radius), Size(radius * 2, radius * 2),
                style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
            val radians = Math.toRadians(angle.toDouble())
            drawCircle(tones.Apricot, 6.dp.toPx(), center + Offset(cos(radians).toFloat(), sin(radians).toFloat()) * radius)
        }
        val large = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f
        Text("${weight.digits(2)} kg", color = Color.White,
            fontSize = if (large) 21.sp else if (moving) 40.sp else 32.sp, fontWeight = FontWeight.Light)
    }
}

@Composable
private fun DeltaLine(delta: Double, period: String) {
    val down = delta < -0.005
    val up = delta > 0.005
    val color = if (down) palette.Mint else if (up) palette.Apricot else Color.White
    val text = "比上次$period " + Metric.Weight.spoken(delta, true)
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
    val tones = palette
    val rows = buildList {
        add("BMI" to metrics.bmi.digits(1) to tones.bandColor(metrics.bmi))
        metrics.bodyFatPercent?.let { add("体脂" to "${it.digits(1)}%" to tones.Obese) }
        metrics.waterPercent?.let { add("水分" to "${it.digits(1)}%" to tones.Thin) }
        metrics.muscleKg?.let { add("肌肉" to "${it.digits(1)} 公斤" to tones.Normal) }
        metrics.boneKg?.let { add("骨量" to "${it.digits(2)} 公斤" to tones.Over) }
        metrics.visceralFat?.let { add("内脏脂肪" to it.digits(1) to tones.Obese) }
        metrics.bmrKcal?.let { add("基础代谢" to "${it.digits(0)} 千卡" to tones.Thin) }
        metrics.bodyType?.let { add("体型" to it to tones.Normal) }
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
                    color = Color.White.copy(alpha = .8f),
                    fontSize = 15.sp,
                )
                Text(value, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}
