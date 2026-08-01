package dev.local.notes.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The loading indicator: a pen scribbling a line across a sheet of paper, back
 * and forth. Drawn with Canvas paths rather than shipped as an SVG asset — it
 * has to animate, and a vector drawable would only be the still frame.
 */
@Composable
fun WritingNote(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    val transition = rememberInfiniteTransition(label = "writing")
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "sweep",
    )

    Canvas(modifier.size(size)) {
        // The pen sweeps and leans, so the drawing needs slack on both sides;
        // without it the art crowds one edge and reads as badly centred.
        val inset = this.size.width * 0.1f
        val w = this.size.width - inset * 2
        val h = this.size.height
        val stroke = w * 0.05f
        val paper = Size(w * 0.62f, h * 0.78f)
        // The pen leans out to the right of the sheet, so the sheet sits left
        // of centre by that overhang — otherwise the whole drawing reads offset.
        val left = inset + w * 0.05f
        val top = h * 0.13f

        // The sheet: filled, or at small sizes the outline alone reads as a box.
        val corner = androidx.compose.ui.geometry.CornerRadius(w * 0.07f)
        drawRoundRect(color.copy(alpha = 0.14f), Offset(left, top), paper, corner)
        drawRoundRect(color.copy(alpha = 0.5f), Offset(left, top), paper, corner, style = Stroke(stroke))

        val lineLeft = left + paper.width * 0.16f
        val lineRight = left + paper.width * 0.84f
        // Two lines already written, one being written now.
        listOf(0.26f, 0.45f).forEach { fraction ->
            drawLine(
                color.copy(alpha = 0.5f),
                Offset(lineLeft, top + paper.height * fraction),
                Offset(lineRight, top + paper.height * fraction),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
        val penY = top + paper.height * 0.66f
        val penX = lineLeft + (lineRight - lineLeft) * sweep
        drawLine(color, Offset(lineLeft, penY), Offset(penX, penY), stroke, StrokeCap.Round)

        // The pen: barrel, then a nib narrowing onto the end of that line.
        rotate(degrees = 26f, pivot = Offset(penX, penY)) {
            val halfWidth = w * 0.055f
            val nibTop = penY - h * 0.12f
            drawRoundRect(
                color = color,
                topLeft = Offset(penX - halfWidth, penY - h * 0.42f),
                size = Size(halfWidth * 2, h * 0.30f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(halfWidth),
            )
            val nib = Path().apply {
                moveTo(penX - halfWidth, nibTop)
                lineTo(penX + halfWidth, nibTop)
                lineTo(penX, penY)
                close()
            }
            drawPath(nib, color)
        }
    }
}
