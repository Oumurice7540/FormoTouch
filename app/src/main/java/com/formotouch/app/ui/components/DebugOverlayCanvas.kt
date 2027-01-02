package com.formotouch.app.ui.components

import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.formotouch.app.model.FormoTouchUiState
import com.formotouch.app.model.GateStatus
import com.formotouch.app.model.GuidanceZone
import com.formotouch.app.ui.theme.FormoColors
import com.formotouch.app.vision.CoordinateMapper
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Judges & competition-proposal visual overlay (one-click toggleable):
 *  - Accurate PreviewView(FILL_CENTER) -> Canvas projection via CoordinateMapper
 *  - OCR button bounding boxes & Traditional Chinese labels
 *  - Highlighted target box + dynamic 1 cm lock target circle & hold progress arc
 *  - Index finger #6 -> #7 -> #8 skeleton + fingertip-to-target vector arrow & distance label
 *  - Translucent hand tint, independent of debugging and guidance eligibility
 */
@Composable
fun DebugOverlayCanvas(
    uiState: FormoTouchUiState,
    modifier: Modifier = Modifier,
    onDisplay: ((Long,Boolean)->Unit)? = null
) {
    val tint = remember { HandTint() }
    val outlinePath = remember { Path() }
    val labelBgRect = remember { RectF() }
    val labelTextPaint = remember {
        Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.WHITE
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }
    val labelBgPaint = remember {
        Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.argb(210, 10, 14, 20)
            style = Paint.Style.FILL
        }
    }
    val landmarkTextPaint = remember {
        Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.YELLOW
            textSize = 28f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }

    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val mapper = CoordinateMapper(
                imageWidth = uiState.telemetry.uprightWidth,
                imageHeight = uiState.telemetry.uprightHeight,
                canvasWidth = size.width,
                canvasHeight = size.height,
                scaleMode = CoordinateMapper.ScaleMode.FILL_CENTER
            )

            val selectedId = uiState.selectedTargetId
            val guidance = uiState.guidance
            val measured=uiState.previewFinger ?: uiState.telemetry.finger
            // Extrapolation affects only the preview. Render exact observations
            // near a target and while holding. Never feed the offset into guidance.
            val delta=measured.displayOffset?.takeIf {
                !uiState.waiting && guidance.zone !in listOf(GuidanceZone.NEAR,GuidanceZone.LOCK_HOLDING,GuidanceZone.LOCKED)
            }
            val finger=if(delta==null) measured else {
                fun move(p:com.formotouch.app.model.NormalizedPoint)=p.copy(x=p.x+delta.x,y=p.y+delta.y)
                measured.copy(tipLandmark8=measured.tipLandmark8?.let(::move),
                    dipLandmark7=measured.dipLandmark7?.let(::move),pipLandmark6=measured.pipLandmark6?.let(::move),
                    landmarks=measured.landmarks.map(::move))
            }

            if (!uiState.demo) onDisplay?.invoke(measured.timestampMs,delta!=null)
            if (!uiState.demo) tint.draw(drawContext.canvas.nativeCanvas, mapper, finger.landmarks)

            // 1. Draw OCR button bounding boxes
            if (uiState.telemetry.alignment?.let { it.issue == null } == true) for (target in uiState.detectedTargets) {
                val isSelected = target.id == selectedId
                if (!uiState.isDebugOverlayEnabled && !isSelected) continue

                val rect = mapper.toCanvas(target.boundingBox)
                val borderColor = when {
                    isSelected && guidance.zone == GuidanceZone.LOCKED -> FormoColors.GateGreen
                    isSelected -> FormoColors.HighContrastYellow
                    target.isHighRisk -> FormoColors.GateRed
                    else -> FormoColors.ElectricCyan
                }
                val fillAlpha = if (isSelected) 0.24f else 0.12f
                val strokePx = if (isSelected) 7f else 3.5f

                if (target.outline.size>=3) {
                    outlinePath.reset()
                    for((i,p) in target.outline.withIndex()) {
                        val q=mapper.toCanvas(p)
                        if(i==0) outlinePath.moveTo(q.x,q.y) else outlinePath.lineTo(q.x,q.y)
                    }
                    outlinePath.close()
                    drawPath(outlinePath,borderColor.copy(alpha=fillAlpha))
                    drawPath(outlinePath,borderColor,style=Stroke(strokePx))
                } else {
                drawRoundRect(
                    color = borderColor.copy(alpha = fillAlpha),
                    topLeft = Offset(rect.left, rect.top),
                    size = Size(rect.width, rect.height),
                    cornerRadius = CornerRadius(12f, 12f)
                )
                drawRoundRect(
                    color = borderColor,
                    topLeft = Offset(rect.left, rect.top),
                    size = Size(rect.width, rect.height),
                    cornerRadius = CornerRadius(12f, 12f),
                    style = Stroke(width = strokePx)
                )

                }

                // Draw OCR Chinese label badge above bounding box
                if (uiState.isDebugOverlayEnabled || isSelected) {
                    val tagText = if (target.isHighRisk) "⚠ ${target.label}" else target.label
                    drawLabelTag(
                        text = tagText,
                        anchorX = rect.left,
                        anchorY = (rect.top - 10f).coerceAtLeast(36f),
                        textPaint = labelTextPaint,
                        bgPaint = labelBgPaint,
                        bgRect = labelBgRect
                    )
                }

                // Draw crosshair + dynamic 1 cm lock ring & dwell progress arc on selected target
                if (isSelected) {
                    val centerPt = mapper.toCanvas(target.center)
                    val center = Offset(centerPt.x, centerPt.y)

                    // Crosshair
                    val cross = 18f
                    drawLine(borderColor, Offset(center.x - cross, center.y), Offset(center.x + cross, center.y), 4f)
                    drawLine(borderColor, Offset(center.x, center.y - cross), Offset(center.x, center.y + cross), 4f)

                    // Dynamic 1 cm lock radius circle (when dynamic scale is active)
                    val cmPerPx = guidance.cmPerPx
                    if (uiState.isDebugOverlayEnabled && cmPerPx != null && cmPerPx > 0f) {
                        val lockRadiusCanvasPx = mapper.imagePxToCanvasPx(guidance.radiusPx)
                        drawCircle(
                            color = borderColor.copy(alpha = 0.7f),
                            radius = lockRadiusCanvasPx,
                            center = center,
                            style = Stroke(
                                width = 3f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))
                            )
                        )

                        // Dwell progress ring while holding < 1 cm toward 0.4 s
                        if (guidance.lockProgress > 0f) {
                            drawArc(
                                color = FormoColors.GateGreen,
                                startAngle = -90f,
                                sweepAngle = 360f * guidance.lockProgress,
                                useCenter = false,
                                topLeft = Offset(center.x - lockRadiusCanvasPx, center.y - lockRadiusCanvasPx),
                                size = Size(lockRadiusCanvasPx * 2f, lockRadiusCanvasPx * 2f),
                                style = Stroke(width = 8f, cap = StrokeCap.Round)
                            )
                        }
                    }
                }
            }

            // 2. Draw index finger skeleton (#6 -> #7 -> #8) and directional vector to target
            if (finger.isDetected && finger.tipLandmark8 != null) {
                val tipCanvas = mapper.toCanvas(finger.tipLandmark8)
                val tipOffset = Offset(tipCanvas.x, tipCanvas.y)

                val dipOffset = finger.dipLandmark7?.let {
                    val p = mapper.toCanvas(it)
                    Offset(p.x, p.y)
                }
                val pipOffset = finger.pipLandmark6?.let {
                    val p = mapper.toCanvas(it)
                    Offset(p.x, p.y)
                }

                // Draw #6 -> #7 -> #8 finger skeleton in Debug mode
                if (uiState.isDebugOverlayEnabled) {
                    for (pt in finger.landmarks) {
                        val p = mapper.toCanvas(pt)
                        drawCircle(FormoColors.ElectricCyan, 5f, Offset(p.x,p.y))
                    }
                    if (pipOffset != null && dipOffset != null) {
                        drawLine(
                            color = FormoColors.ElectricCyan.copy(alpha = 0.75f),
                            start = pipOffset,
                            end = dipOffset,
                            strokeWidth = 6f,
                            cap = StrokeCap.Round
                        )
                        drawCircle(FormoColors.ElectricCyan, radius = 8f, center = pipOffset)
                    }
                    if (dipOffset != null) {
                        // #7 -> #8 dynamic scale phalanx segment (1.6 cm reference)
                        drawLine(
                            color = Color(0xFFFF4081),
                            start = dipOffset,
                            end = tipOffset,
                            strokeWidth = 9f,
                            cap = StrokeCap.Round
                        )
                        drawCircle(Color(0xFFFF4081), radius = 11f, center = dipOffset)
                        drawContext.canvas.nativeCanvas.drawText(
                            "#7",
                            dipOffset.x + 14f,
                            dipOffset.y + 8f,
                            landmarkTextPaint
                        )
                    }
                }

                // Always draw crisp fingertip #8 reticle
                val tipColor = if(uiState.previewFinger!=null && finger.timestampMs-uiState.telemetry.finger.timestampMs>80L) FormoColors.ElectricCyan else when (guidance.gateStatus) {
                    GateStatus.GREEN -> FormoColors.GateGreen
                    GateStatus.YELLOW -> FormoColors.GateYellow
                    GateStatus.RED -> FormoColors.GateRed
                }
                drawCircle(color = FormoColors.PureBlack, radius = 18f, center = tipOffset)
                drawCircle(color = tipColor, radius = 13f, center = tipOffset)
                drawCircle(color = FormoColors.PureWhite, radius = 5f, center = tipOffset)

                if (uiState.isDebugOverlayEnabled) {
                    drawContext.canvas.nativeCanvas.drawText(
                        "#8",
                        tipOffset.x + 18f,
                        tipOffset.y - 12f,
                        landmarkTextPaint
                    )
                }

                // Directional guidance vector line from #8 fingertip to selected target center
                val selectedTarget = uiState.selectedTarget
                if (uiState.previewFinger==null && uiState.isDebugOverlayEnabled && selectedTarget != null && guidance.gateStatus == GateStatus.GREEN) {
                    val aim=guidance.projectedTip?.let {
                        val p=mapper.toCanvas(it)
                        val pos=Offset(p.x,p.y)
                        drawLine(Color.White,tipOffset,pos,2f)
                        drawCircle(Color.White,10f,pos,style=Stroke(3f))
                        pos
                    } ?: tipOffset
                    val targetCanvas = mapper.toCanvas(selectedTarget.center)
                    val targetOffset = Offset(targetCanvas.x, targetCanvas.y)
                    drawVectorArrow(
                        start = aim,
                        end = targetOffset,
                        color = tipColor
                    )

                    val dist = guidance.distanceCm
                    if (dist != null && dist > 0.1f) {
                        val midX = (tipOffset.x + targetOffset.x) * 0.5f
                        val midY = (tipOffset.y + targetOffset.y) * 0.5f
                        drawLabelTag(
                            text = String.format(Locale.US, "%.1f cm %s", dist, guidance.direction.arrowSymbol),
                            anchorX = midX - 55f,
                            anchorY = midY - 12f,
                            textPaint = labelTextPaint,
                            bgPaint = labelBgPaint,
                            bgRect = labelBgRect
                        )
                    }
                }
            }
        }


    }
}

private fun DrawScope.drawLabelTag(
    text: String,
    anchorX: Float,
    anchorY: Float,
    textPaint: Paint,
    bgPaint: Paint,
    bgRect: RectF
) {
    val textW = textPaint.measureText(text)
    val fm = textPaint.fontMetrics
    val textH = fm.descent - fm.ascent
    val padX = 12f
    val padY = 6f

    val left = anchorX.coerceIn(8f, (size.width - textW - padX * 2f - 8f).coerceAtLeast(8f))
    val bottom = anchorY.coerceIn(textH + padY * 2f + 4f, (size.height - 8f).coerceAtLeast(textH + padY * 2f + 4f))
    val top = bottom - textH - padY * 2f
    val right = left + textW + padX * 2f

    bgRect.set(left, top, right, bottom)
    drawContext.canvas.nativeCanvas.drawRoundRect(
        bgRect,
        10f,
        10f,
        bgPaint
    )
    drawContext.canvas.nativeCanvas.drawText(
        text,
        left + padX,
        bottom - padY - fm.descent,
        textPaint
    )
}

private fun DrawScope.drawVectorArrow(
    start: Offset,
    end: Offset,
    color: Color
) {
    drawLine(
        color = color,
        start = start,
        end = end,
        strokeWidth = 6f,
        cap = StrokeCap.Round
    )
    val angle = atan2((end.y - start.y).toDouble(), (end.x - start.x).toDouble())
    val arrowLen = 26f
    val spread = Math.toRadians(28.0)

    val p1 = Offset(
        x = end.x - (arrowLen * cos(angle - spread)).toFloat(),
        y = end.y - (arrowLen * sin(angle - spread)).toFloat()
    )
    val p2 = Offset(
        x = end.x - (arrowLen * cos(angle + spread)).toFloat(),
        y = end.y - (arrowLen * sin(angle + spread)).toFloat()
    )
    drawLine(color = color, start = end, end = p1, strokeWidth = 6f, cap = StrokeCap.Round)
    drawLine(color = color, start = end, end = p2, strokeWidth = 6f, cap = StrokeCap.Round)
}

@Composable
internal fun DebugTelemetryHud(
    uiState: FormoTouchUiState,
    modifier: Modifier = Modifier
) {
    val telemetry = uiState.telemetry
    val tilt = uiState.tiltState
    val guidance = uiState.guidance

    val gateColor = when (guidance.gateStatus) {
        GateStatus.GREEN -> FormoColors.GateGreen
        GateStatus.YELLOW -> FormoColors.GateYellow
        GateStatus.RED -> FormoColors.GateRed
    }

    val distText = guidance.distanceCm?.let { d ->
        val dx = guidance.dxCm ?: 0f
        val dy = guidance.dyCm ?: 0f
        String.format(Locale.US, "%.1f cm (dx:%+.1f dy:%+.1f)", d, dx, dy)
    } ?: "-- cm"

    val phalanxText = if (telemetry.finger.isDetected) {
        String.format(Locale.US, "%.0f px", telemetry.finger.phalanxPx)
    } else {
        "未偵測"
    }

    Column(
        modifier = modifier
            .background(Color(0xCC090D14), RoundedCornerShape(12.dp))
            .border(1.5.dp, gateColor.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .background(gateColor, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "GATE: ${guidance.gateStatus.name}",
                    color = FormoColors.PureBlack,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace
                )
            }
            Text(
                text = "${guidance.zone.labelZh}｜${guidance.gateReason}",
                color = FormoColors.PureWhite,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        HudMonoLine(
            "FPS: ${String.format(Locale.US, "%.1f", telemetry.fps)} | " +
                "幀耗時: ${String.format(Locale.US, "%.1f", telemetry.frameTimeMs)} ms " +
                "(${telemetry.finger.backend} ${String.format(Locale.US, "%.1f", telemetry.finger.inferenceTimeMs)} ms)"
        )
        HudMonoLine(String.format(Locale.US, "面板 %.1f FPS · %.1f ms  |  手部輸入 %d px",
            telemetry.panelFps,telemetry.panelMs,telemetry.finger.inputWidth))
        HudMonoLine(
            "距離: $distText | 指節#7-#8: $phalanxText"
        )
        HudMonoLine(
            "傾角: ${String.format(Locale.US, "%.1f°", tilt.tiltAngleDeg)} " +
                "(${if (tilt.isTooTilted) "過斜!" else "正常"}) " +
                "20mm 參考偏移≈${String.format(Locale.US, "%.1f", tilt.estimatedParallaxMm)} mm | " +
                "穩定度: ${(telemetry.finger.confidence * 100).toInt()}%"
        )
        HudMonoLine(
            "特徵點 ${telemetry.alignment?.inliers ?: 0}" +
                " | ${telemetry.uprightWidth}x${telemetry.uprightHeight} (rot ${telemetry.rotationDegrees}°) | " +
                "候選: ${uiState.detectedTargets.size} 鍵" +
                (uiState.lastOcrLatencyMs?.let { " (${it}ms)" } ?: "")
        )
    }
}

@Composable
private fun HudMonoLine(text: String) {
    Text(
        text = text,
        color = FormoColors.MutedLight,
        fontSize = 11.sp,
        fontFamily = FontFamily.Monospace,
        lineHeight = 15.sp
    )
}
