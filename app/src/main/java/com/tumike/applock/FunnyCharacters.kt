package com.tumike.applock

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate

@Composable
fun AnimatedSpyMascot(
    isAlert: Boolean = false,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "spyMascot")

    val bob by transition.animateFloat(
        initialValue = -6f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isAlert) 320 else 950, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bob"
    )

    val tilt by transition.animateFloat(
        initialValue = if (isAlert) -7f else -4f,
        targetValue = if (isAlert) 7f else 4f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isAlert) 280 else 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "tilt"
    )

    val lookX by transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 2800
                -1f at 0
                -1f at 800
                1f at 1300
                1f at 2100
                0f at 2500
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "look"
    )

    val blink by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 3200
                1f at 0
                1f at 2850
                0.1f at 2960
                1f at 3080
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "blink"
    )

    val wave by transition.animateFloat(
        initialValue = -18f,
        targetValue = 18f,
        animationSpec = infiniteRepeatable(
            animation = tween(650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "wave"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f + bob

        // Ground shadow
        drawOval(
            color = Color(0x55000000),
            topLeft = Offset(cx - w * 0.24f, h * 0.86f),
            size = Size(w * 0.48f, h * 0.08f)
        )

        rotate(degrees = tilt, pivot = Offset(cx, cy)) {
            val darkRed = Color(0xFFB91C1C)
            val deeperRed = Color(0xFF7F1D1D)
            val glowRed = Color(0x33DC2626)

            // Soft crimson aura
            drawCircle(
                color = glowRed,
                radius = w * 0.36f,
                center = Offset(cx, cy)
            )

            // Wiggling arms
            drawLine(
                color = deeperRed,
                start = Offset(cx - w * 0.23f, cy + h * 0.04f),
                end = Offset(cx - w * 0.37f, cy - h * 0.05f + wave * 0.45f),
                strokeWidth = w * 0.065f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = deeperRed,
                start = Offset(cx + w * 0.23f, cy + h * 0.04f),
                end = Offset(cx + w * 0.37f, cy - h * 0.05f - wave * 0.45f),
                strokeWidth = w * 0.065f,
                cap = StrokeCap.Round
            )

            // Keyhole body
            val bodyPath = Path().apply {
                moveTo(cx - w * 0.14f, cy + h * 0.30f)
                lineTo(cx - w * 0.09f, cy + h * 0.06f)
                lineTo(cx + w * 0.09f, cy + h * 0.06f)
                lineTo(cx + w * 0.14f, cy + h * 0.30f)
                close()
            }
            drawPath(bodyPath, color = darkRed)
            drawCircle(
                color = darkRed,
                radius = w * 0.24f,
                center = Offset(cx, cy - h * 0.06f)
            )

            // Cute dark-red antenna tuft
            drawLine(
                color = darkRed,
                start = Offset(cx, cy - h * 0.28f),
                end = Offset(cx + wave * 0.2f, cy - h * 0.38f),
                strokeWidth = w * 0.045f,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = Color(0xFFEF4444),
                radius = w * 0.04f,
                center = Offset(cx + wave * 0.2f, cy - h * 0.39f)
            )

            // Eyes
            val eyeY = cy - h * 0.08f
            val eyeRadiusW = w * 0.068f
            val eyeRadiusH = w * 0.078f * blink
            val leftEyeX = cx - w * 0.085f
            val rightEyeX = cx + w * 0.085f

            drawOval(
                color = Color(0xFFFFF1F2),
                topLeft = Offset(leftEyeX - eyeRadiusW, eyeY - eyeRadiusH),
                size = Size(eyeRadiusW * 2f, eyeRadiusH * 2f)
            )
            drawOval(
                color = Color(0xFFFFF1F2),
                topLeft = Offset(rightEyeX - eyeRadiusW, eyeY - eyeRadiusH),
                size = Size(eyeRadiusW * 2f, eyeRadiusH * 2f)
            )

            if (blink > 0.35f) {
                val pupilOffset = lookX * w * 0.022f
                drawCircle(
                    color = Color(0xFF1A070A),
                    radius = w * 0.032f,
                    center = Offset(leftEyeX + pupilOffset, eyeY)
                )
                drawCircle(
                    color = Color(0xFF1A070A),
                    radius = w * 0.032f,
                    center = Offset(rightEyeX + pupilOffset, eyeY)
                )
            }

            // Suspicious / Angry eyebrows
            val browLift = if (isAlert) h * 0.03f else 0f
            drawLine(
                color = Color(0xFF1A070A),
                start = Offset(leftEyeX - w * 0.06f, eyeY - h * 0.09f - browLift),
                end = Offset(leftEyeX + w * 0.05f, eyeY - h * 0.06f),
                strokeWidth = w * 0.03f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFF1A070A),
                start = Offset(rightEyeX + w * 0.06f, eyeY - h * 0.09f - browLift),
                end = Offset(rightEyeX - w * 0.05f, eyeY - h * 0.06f),
                strokeWidth = w * 0.03f,
                cap = StrokeCap.Round
            )

            // Funny mouth
            if (isAlert) {
                drawOval(
                    color = Color(0xFF1A070A),
                    topLeft = Offset(cx - w * 0.045f, cy + h * 0.04f),
                    size = Size(w * 0.09f, h * 0.08f)
                )
            } else {
                drawArc(
                    color = Color(0xFF1A070A),
                    startAngle = 15f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = Offset(cx - w * 0.06f, cy + h * 0.02f),
                    size = Size(w * 0.12f, h * 0.06f),
                    style = Stroke(width = w * 0.028f, cap = StrokeCap.Round)
                )
            }
        }
    }
}

@Composable
fun AnimatedNotMePeeker(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "notMePeeker")

    val slideX by transition.animateFloat(
        initialValue = -5f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(
            animation = tween(750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "slide"
    )

    val jumpY by transition.animateFloat(
        initialValue = 0f,
        targetValue = -6f,
        animationSpec = infiniteRepeatable(
            animation = tween(420, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "jump"
    )

    val handWave by transition.animateFloat(
        initialValue = -10f,
        targetValue = 10f,
        animationSpec = infiniteRepeatable(
            animation = tween(260, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hand"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f + slideX
        val cy = h * 0.56f + jumpY

        // Little teasing hand waving
        drawLine(
            color = Color(0xFFDC2626),
            start = Offset(cx + w * 0.22f, cy + h * 0.05f),
            end = Offset(cx + w * 0.38f, cy - h * 0.16f + handWave),
            strokeWidth = w * 0.08f,
            cap = StrokeCap.Round
        )

        // Cute sneaky red blob head
        drawRoundRect(
            color = Color(0xFF991B1B),
            topLeft = Offset(cx - w * 0.27f, cy - h * 0.24f),
            size = Size(w * 0.54f, h * 0.50f),
            cornerRadius = CornerRadius(w * 0.24f, w * 0.24f)
        )

        // Two mischievous eyes
        drawCircle(
            color = Color(0xFFFFF1F2),
            radius = w * 0.075f,
            center = Offset(cx - w * 0.10f, cy - h * 0.05f)
        )
        drawCircle(
            color = Color(0xFFFFF1F2),
            radius = w * 0.075f,
            center = Offset(cx + w * 0.10f, cy - h * 0.05f)
        )
        drawCircle(
            color = Color(0xFF1A070A),
            radius = w * 0.036f,
            center = Offset(cx - w * 0.085f, cy - h * 0.05f)
        )
        drawCircle(
            color = Color(0xFF1A070A),
            radius = w * 0.036f,
            center = Offset(cx + w * 0.115f, cy - h * 0.05f)
        )

        // Cheeky tongue sticking out
        drawOval(
            color = Color(0xFFFCA5A5),
            topLeft = Offset(cx - w * 0.05f, cy + h * 0.08f),
            size = Size(w * 0.10f, h * 0.10f)
        )
    }
}

@Composable
fun AnimatedHideSeekBuddy(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "hideSeekBuddy")

    val peekOffset by transition.animateFloat(
        initialValue = -10f,
        targetValue = 10f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "peek"
    )

    val bounce by transition.animateFloat(
        initialValue = 0f,
        targetValue = -5f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bounce"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f + peekOffset
        val cy = h * 0.45f + bounce

        // Peeking character behind box
        drawCircle(
            color = Color(0xFFB91C1C),
            radius = w * 0.25f,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = Color(0xFFFFF1F2),
            radius = w * 0.055f,
            center = Offset(cx - w * 0.08f, cy - h * 0.03f)
        )
        drawCircle(
            color = Color(0xFFFFF1F2),
            radius = w * 0.055f,
            center = Offset(cx + w * 0.08f, cy - h * 0.03f)
        )
        drawCircle(
            color = Color(0xFF1A070A),
            radius = w * 0.025f,
            center = Offset(cx - w * 0.07f, cy - h * 0.03f)
        )
        drawCircle(
            color = Color(0xFF1A070A),
            radius = w * 0.025f,
            center = Offset(cx + w * 0.09f, cy - h * 0.03f)
        )

        // Front dark-red hiding box
        drawRoundRect(
            color = Color(0xFF450A0A),
            topLeft = Offset(w * 0.14f, h * 0.54f),
            size = Size(w * 0.72f, h * 0.36f),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f)
        )
        drawRoundRect(
            color = Color(0xFFDC2626),
            topLeft = Offset(w * 0.14f, h * 0.54f),
            size = Size(w * 0.72f, h * 0.36f),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
            style = Stroke(width = w * 0.04f)
        )
    }
}
