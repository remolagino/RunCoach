package com.fitbitruncoach.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun CoachSplashScreen(
    onFinished: () -> Unit
) {
    val ringProgress = remember { Animatable(0f) }
    val pulseProgress = remember { Animatable(0f) }
    val titleAlpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch {
            ringProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing)
            )
        }
        launch {
            delay(180L)
            pulseProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 680, easing = FastOutSlowInEasing)
            )
        }
        launch {
            delay(320L)
            titleAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 480)
            )
        }
        delay(1500L)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        CoachPalette.VoltGreen.copy(alpha = 0.14f),
                        CoachPalette.ObsidianBg
                    ),
                    radius = 700f
                )
            )
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onFinished
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Animated emblem mirroring the app launcher icon
            Canvas(modifier = Modifier.size(144.dp)) {
                val w = size.width
                val h = size.height
                val strokeRing = w * 0.036f
                val inset = w * 0.12f
                val arcSize = Size(w - inset * 2, h - inset * 2)

                // Base subtle ring
                drawArc(
                    color = Color(0xFF1D3A4C),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokeRing)
                )

                // Animated VoltGreen progress arc
                drawArc(
                    color = CoachPalette.VoltGreen,
                    startAngle = -90f,
                    sweepAngle = 270f * ringProgress.value,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokeRing * 1.25f, cap = StrokeCap.Round)
                )

                // Heart silhouette (scaled smoothly with ringProgress)
                val s = w / 108f
                val heartAlpha = ringProgress.value.coerceIn(0f, 1f)
                val heartPath = Path().apply {
                    moveTo(54f * s, 75f * s)
                    cubicTo(54f * s, 75f * s, 31f * s, 61f * s, 31f * s, 45.5f * s)
                    cubicTo(31f * s, 37.5f * s, 37.2f * s, 32f * s, 44.2f * s, 32f * s)
                    cubicTo(48.5f * s, 32f * s, 52.1f * s, 34.2f * s, 54f * s, 37.5f * s)
                    cubicTo(55.9f * s, 34.2f * s, 59.5f * s, 32f * s, 63.8f * s, 32f * s)
                    cubicTo(70.8f * s, 32f * s, 77f * s, 37.5f * s, 77f * s, 45.5f * s)
                    cubicTo(77f * s, 61f * s, 54f * s, 75f * s, 54f * s, 75f * s)
                    close()
                }
                drawPath(
                    path = heartPath,
                    color = CoachPalette.CrimsonPulse.copy(alpha = 0.92f * heartAlpha)
                )

                // Animated ECG pulse wave drawing across the heart
                val fullPulse = Path().apply {
                    moveTo(23f * s, 54f * s)
                    lineTo(39f * s, 54f * s)
                    lineTo(45f * s, 41f * s)
                    lineTo(52f * s, 66f * s)
                    lineTo(59f * s, 46f * s)
                    lineTo(64f * s, 54f * s)
                    lineTo(80f * s, 54f * s)
                }
                val measure = PathMeasure().apply { setPath(fullPulse, false) }
                val drawnPulse = Path()
                measure.getSegment(0f, measure.length * pulseProgress.value, drawnPulse, true)
                drawPath(
                    path = drawnPulse,
                    color = Color.White,
                    style = Stroke(
                        width = 4.4f * s,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )

                // Forward momentum chevron appearing at the tip of the pulse
                if (pulseProgress.value > 0.82f) {
                    val chevronAlpha = ((pulseProgress.value - 0.82f) / 0.18f).coerceIn(0f, 1f)
                    val chevron = Path().apply {
                        moveTo(75f * s, 48.5f * s)
                        lineTo(82f * s, 54f * s)
                        lineTo(75f * s, 59.5f * s)
                    }
                    drawPath(
                        path = chevron,
                        color = CoachPalette.VoltGreen.copy(alpha = chevronAlpha),
                        style = Stroke(
                            width = 4.4f * s,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }

            Spacer(Modifier.height(26.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.alpha(titleAlpha.value)
            ) {
                Text(
                    text = "FITBIT RUN COACH",
                    color = CoachPalette.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 3.sp
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "COACH CARDIO PROGRESSIF",
                    style = MaterialTheme.typography.labelMedium,
                    color = CoachPalette.VoltGreen,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 2.sp
                )
            }
        }
    }
}
