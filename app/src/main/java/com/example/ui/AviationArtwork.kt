package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import com.example.data.AircraftCategory
import com.example.data.AircraftSpec
import com.example.ui.theme.AvionicsCyan
import com.example.ui.theme.CautionAmber
import com.example.ui.theme.HorizonGround
import com.example.ui.theme.HorizonSky
import com.example.ui.theme.SafeEmerald
import com.example.ui.theme.StallCrimson

/**
 * Top-down stylized technical blueprint silhouette for each of the 5 aircraft categories.
 */
@Composable
fun AircraftSilhouette(
    spec: AircraftSpec,
    modifier: Modifier = Modifier
) {
    val primary = Color(spec.primaryColorHex)
    val accent = Color(spec.accentColorHex)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f

        // Subtle radar crosshair rings
        drawCircle(AvionicsCyan.copy(alpha = 0.14f), radius = h * 0.44f, center = Offset(cx, cy), style = Stroke(1.2f))
        drawLine(AvionicsCyan.copy(alpha = 0.10f), Offset(0f, cy), Offset(w, cy), strokeWidth = 1f)
        drawLine(AvionicsCyan.copy(alpha = 0.10f), Offset(cx, 0f), Offset(cx, h), strokeWidth = 1f)

        val wing = Path()
        val tail = Path()

        when (spec.category) {
            AircraftCategory.SMALL, AircraftCategory.TRAINER -> {
                val spanScale = if (spec.category == AircraftCategory.TRAINER) 0.36f else 0.34f
                wing.moveTo(cx - w * spanScale, cy - h * 0.08f)
                wing.lineTo(cx + w * spanScale, cy - h * 0.08f)
                wing.lineTo(cx + w * (spanScale - 0.04f), cy + h * 0.07f)
                wing.lineTo(cx - w * (spanScale - 0.04f), cy + h * 0.07f)
                wing.close()
                tail.moveTo(cx - w * 0.15f, cy + h * 0.25f)
                tail.lineTo(cx + w * 0.15f, cy + h * 0.25f)
                tail.lineTo(cx + w * 0.12f, cy + h * 0.34f)
                tail.lineTo(cx - w * 0.12f, cy + h * 0.34f)
                tail.close()
                drawPath(wing, primary)
                drawPath(tail, accent)
                drawRoundRect(primary, Offset(cx - w * 0.055f, cy - h * 0.35f), Size(w * 0.11f, h * 0.70f), CornerRadius(14f, 14f))
                if (spec.category == AircraftCategory.TRAINER) {
                    drawRoundRect(AvionicsCyan.copy(alpha = 0.7f), Offset(cx - w * 0.032f, cy - h * 0.18f), Size(w * 0.064f, h * 0.24f), CornerRadius(12f, 12f))
                }
                // Prop arc
                drawLine(CautionAmber, Offset(cx - w * 0.13f, cy - h * 0.37f), Offset(cx + w * 0.13f, cy - h * 0.37f), 3.5f, StrokeCap.Round)
            }
            AircraftCategory.PASSENGER -> {
                wing.moveTo(cx - w * 0.42f, cy - h * 0.06f)
                wing.lineTo(cx + w * 0.42f, cy - h * 0.06f)
                wing.lineTo(cx + w * 0.40f, cy + h * 0.06f)
                wing.lineTo(cx - w * 0.40f, cy + h * 0.06f)
                wing.close()
                tail.moveTo(cx - w * 0.18f, cy + h * 0.29f)
                tail.lineTo(cx + w * 0.18f, cy + h * 0.29f)
                tail.lineTo(cx + w * 0.15f, cy + h * 0.37f)
                tail.lineTo(cx - w * 0.15f, cy + h * 0.37f)
                tail.close()
                drawPath(wing, primary)
                drawPath(tail, accent)
                drawRoundRect(accent, Offset(cx - w * 0.17f, cy - h * 0.14f), Size(w * 0.045f, h * 0.16f), CornerRadius(6f, 6f))
                drawRoundRect(accent, Offset(cx + w * 0.125f, cy - h * 0.14f), Size(w * 0.045f, h * 0.16f), CornerRadius(6f, 6f))
                drawRoundRect(primary, Offset(cx - w * 0.052f, cy - h * 0.38f), Size(w * 0.104f, h * 0.76f), CornerRadius(20f, 20f))
            }
            AircraftCategory.PRIVATE -> {
                wing.moveTo(cx, cy - h * 0.10f)
                wing.lineTo(cx + w * 0.39f, cy + h * 0.14f)
                wing.lineTo(cx + w * 0.36f, cy + h * 0.20f)
                wing.lineTo(cx, cy + h * 0.06f)
                wing.lineTo(cx - w * 0.36f, cy + h * 0.20f)
                wing.lineTo(cx - w * 0.39f, cy + h * 0.14f)
                wing.close()
                tail.moveTo(cx, cy + h * 0.24f)
                tail.lineTo(cx + w * 0.16f, cy + h * 0.36f)
                tail.lineTo(cx + w * 0.14f, cy + h * 0.41f)
                tail.lineTo(cx - w * 0.14f, cy + h * 0.41f)
                tail.lineTo(cx - w * 0.16f, cy + h * 0.36f)
                tail.close()
                drawPath(wing, primary)
                drawPath(tail, accent)
                drawRoundRect(accent, Offset(cx - w * 0.11f, cy + h * 0.12f), Size(w * 0.04f, h * 0.16f), CornerRadius(6f, 6f))
                drawRoundRect(accent, Offset(cx + w * 0.07f, cy + h * 0.12f), Size(w * 0.04f, h * 0.16f), CornerRadius(6f, 6f))
                drawRoundRect(primary, Offset(cx - w * 0.048f, cy - h * 0.40f), Size(w * 0.096f, h * 0.80f), CornerRadius(24f, 24f))
            }
            AircraftCategory.CARGO -> {
                wing.moveTo(cx, cy - h * 0.14f)
                wing.lineTo(cx + w * 0.46f, cy + h * 0.16f)
                wing.lineTo(cx + w * 0.44f, cy + h * 0.24f)
                wing.lineTo(cx, cy + h * 0.08f)
                wing.lineTo(cx - w * 0.44f, cy + h * 0.24f)
                wing.lineTo(cx - w * 0.46f, cy + h * 0.16f)
                wing.close()
                tail.moveTo(cx, cy + h * 0.24f)
                tail.lineTo(cx + w * 0.20f, cy + h * 0.37f)
                tail.lineTo(cx + w * 0.18f, cy + h * 0.42f)
                tail.lineTo(cx - w * 0.18f, cy + h * 0.42f)
                tail.lineTo(cx - w * 0.20f, cy + h * 0.37f)
                tail.close()
                drawPath(wing, primary)
                drawPath(tail, accent)
                for (ex in listOf(-0.27f, -0.14f, 0.14f, 0.27f)) {
                    drawRoundRect(accent, Offset(cx + w * ex - 5f, cy - h * 0.03f), Size(10f, h * 0.12f), CornerRadius(5f, 5f))
                }
                drawRoundRect(primary, Offset(cx - w * 0.07f, cy - h * 0.41f), Size(w * 0.14f, h * 0.82f), CornerRadius(26f, 26f))
            }
            AircraftCategory.COMMERCIAL -> {
                wing.moveTo(cx, cy - h * 0.10f)
                wing.lineTo(cx + w * 0.42f, cy + h * 0.13f)
                wing.lineTo(cx + w * 0.40f, cy + h * 0.20f)
                wing.lineTo(cx, cy + h * 0.06f)
                wing.lineTo(cx - w * 0.40f, cy + h * 0.20f)
                wing.lineTo(cx - w * 0.42f, cy + h * 0.13f)
                wing.close()
                tail.moveTo(cx, cy + h * 0.24f)
                tail.lineTo(cx + w * 0.18f, cy + h * 0.37f)
                tail.lineTo(cx + w * 0.16f, cy + h * 0.41f)
                tail.lineTo(cx - w * 0.16f, cy + h * 0.41f)
                tail.lineTo(cx - w * 0.18f, cy + h * 0.37f)
                tail.close()
                drawPath(wing, primary)
                drawPath(tail, accent)
                drawRoundRect(accent, Offset(cx - w * 0.17f, cy - h * 0.04f), Size(w * 0.05f, h * 0.13f), CornerRadius(6f, 6f))
                drawRoundRect(accent, Offset(cx + w * 0.12f, cy - h * 0.04f), Size(w * 0.05f, h * 0.13f), CornerRadius(6f, 6f))
                drawRoundRect(primary, Offset(cx - w * 0.056f, cy - h * 0.39f), Size(w * 0.112f, h * 0.78f), CornerRadius(24f, 24f))
            }
        }
    }
}

/**
 * Glass-cockpit Primary Flight Display (PFD) artificial horizon with pitch ladder, roll arc, and ILS needles.
 */
@Composable
fun AttitudeIndicatorPfd(
    pitchDeg: Float,
    rollDeg: Float,
    localizerOffset: Float,
    papiRatio: Float,
    isStalling: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = (minOf(w, h) * 0.48f).coerceAtLeast(10f)

        val clip = Path().apply {
            addOval(androidx.compose.ui.geometry.Rect(cx - r, cy - r, cx + r, cy + r))
        }

        clipPath(clip) {
            rotate(degrees = -rollDeg, pivot = Offset(cx, cy)) {
                val pxPerDeg = r / 26f
                val yOffset = pitchDeg * pxPerDeg
                // Sky half
                drawRect(HorizonSky, topLeft = Offset(cx - r * 2f, cy - r * 3f + yOffset), size = Size(r * 4f, r * 3f))
                // Ground half
                drawRect(HorizonGround, topLeft = Offset(cx - r * 2f, cy + yOffset), size = Size(r * 4f, r * 3f))
                // Horizon bar
                drawLine(Color.White, Offset(cx - r * 1.4f, cy + yOffset), Offset(cx + r * 1.4f, cy + yOffset), strokeWidth = 2.4f)
                // Pitch ladder (-20..+20)
                for (deg in listOf(-20, -10, 10, 20)) {
                    val ly = cy + yOffset - deg * pxPerDeg
                    val halfLen = if (kotlin.math.abs(deg) == 20) r * 0.34f else r * 0.22f
                    drawLine(Color.White.copy(alpha = 0.85f), Offset(cx - halfLen, ly), Offset(cx + halfLen, ly), strokeWidth = 1.6f)
                }
            }

            // ILS Localizer & Glideslope guidance dots
            val locX = cx + localizerOffset.coerceIn(-1f, 1f) * (r * 0.65f)
            val gsY = cy + (papiRatio - 0.5f).coerceIn(-0.5f, 0.5f) * (r * 1.1f)
            drawCircle(AvionicsCyan, radius = 4f, center = Offset(locX, cy + r * 0.72f))
            drawCircle(CautionAmber, radius = 4f, center = Offset(cx + r * 0.72f, gsY))
        }

        // Fixed aircraft reference reticle
        val reticleCol = if (isStalling) StallCrimson else CautionAmber
        drawLine(reticleCol, Offset(cx - r * 0.36f, cy), Offset(cx - r * 0.12f, cy), strokeWidth = 3.2f, cap = StrokeCap.Round)
        drawLine(reticleCol, Offset(cx + r * 0.12f, cy), Offset(cx + r * 0.36f, cy), strokeWidth = 3.2f, cap = StrokeCap.Round)
        drawCircle(reticleCol, radius = 3.5f, center = Offset(cx, cy))

        // Outer bezel ring
        drawCircle(
            color = if (isStalling) StallCrimson else SafeEmerald.copy(alpha = 0.75f),
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = 2.6f)
        )
    }
}
