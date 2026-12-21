package com.ytdost.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ytdost.app.Phase
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val TAU = (2.0 * PI).toFloat()

@Composable
fun NeonOrb(
    phase: Phase,
    levelFlow: StateFlow<Float>,
    orbSize: Dp,
    onClick: () -> Unit
) {
    val rawLevel by levelFlow.collectAsState()
    val level by animateFloatAsState(targetValue = rawLevel, animationSpec = tween(90), label = "lvl")
    val color by animateColorAsState(
        targetValue = when (phase) {
            Phase.IDLE -> Neon.Cyan.copy(alpha = 0.75f)
            Phase.CONNECTING -> Neon.Purple
            Phase.LISTENING -> Neon.Cyan
            Phase.SPEAKING -> Neon.Magenta
        },
        animationSpec = tween(450),
        label = "col"
    )
    val inf = rememberInfiniteTransition(label = "orb")
    val t by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing)),
        label = "t"
    )
    val rot by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing)),
        label = "rot"
    )

    Canvas(
        modifier = Modifier
            .size(orbSize)
            .semantics { contentDescription = "माइक का बटन" }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
    ) {
        val c = center
        val base = size.minDimension / 2f
        val lv = level
        val breathe = sin((t * TAU).toDouble()).toFloat() * 0.035f
        val pulse = 1f + breathe + lv * 0.20f
        val r = base * 0.56f * pulse
        val second = if (phase == Phase.SPEAKING) Neon.Cyan else Neon.Magenta

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = 0.38f), color.copy(alpha = 0.10f), Color.Transparent),
                center = c,
                radius = base
            ),
            radius = base,
            center = c
        )
        drawWobble(c, r * 1.30f, lv, t, 5, -1f, second.copy(alpha = 0.55f), 2.dp.toPx())
        drawWobble(c, r * 1.14f, lv, t, 6, 1f, color.copy(alpha = 0.95f), 3.dp.toPx())
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = 0.60f), Color(0xFF0B0F2A)),
                center = c,
                radius = r
            ),
            radius = r,
            center = c
        )
        drawCircle(color = color, radius = r, center = c, style = Stroke(width = 2.dp.toPx()))
        if (phase == Phase.CONNECTING) {
            drawArc(
                color = Color.White.copy(alpha = 0.9f),
                startAngle = rot,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = Offset(c.x - r * 1.45f, c.y - r * 1.45f),
                size = Size(r * 2.9f, r * 2.9f),
                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
            )
        }
        drawMic(c, r * 0.62f, Color.White)
    }
}

private fun DrawScope.drawWobble(
    c: Offset,
    radius: Float,
    level: Float,
    t: Float,
    lobes: Int,
    dir: Float,
    color: Color,
    stroke: Float
) {
    val path = Path()
    val n = 96
    for (i in 0..n) {
        val a = i.toFloat() / n * TAU
        val wob = 1f + level * 0.11f * sin((a * lobes + dir * t * TAU * 2f).toDouble()).toFloat() +
                0.02f * sin((a * 3f - dir * t * TAU).toDouble()).toFloat()
        val rr = radius * wob
        val x = c.x + rr * cos(a.toDouble()).toFloat()
        val y = c.y + rr * sin(a.toDouble()).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun DrawScope.drawMic(c: Offset, s: Float, color: Color) {
    val w = s * 0.55f
    val h = s * 1.0f
    drawRoundRect(
        color = color,
        topLeft = Offset(c.x - w / 2f, c.y - s * 0.75f),
        size = Size(w, h),
        cornerRadius = CornerRadius(w / 2f, w / 2f)
    )
    val sw = s * 0.12f
    val ar = s * 0.5f
    val cy = c.y - s * 0.05f
    drawArc(
        color = color,
        startAngle = 0f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(c.x - ar, cy - ar),
        size = Size(ar * 2f, ar * 2f),
        style = Stroke(width = sw, cap = StrokeCap.Round)
    )
    drawLine(
        color = color,
        start = Offset(c.x, cy + ar),
        end = Offset(c.x, cy + ar + s * 0.2f),
        strokeWidth = sw,
        cap = StrokeCap.Round
    )
    drawLine(
        color = color,
        start = Offset(c.x - s * 0.28f, cy + ar + s * 0.2f),
        end = Offset(c.x + s * 0.28f, cy + ar + s * 0.2f),
        strokeWidth = sw,
        cap = StrokeCap.Round
    )
}
