package com.reclack.walletkit

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke

/**
 * The five glyphs the picker needs, drawn rather than imported.
 *
 * `material-icons-core` stopped at 1.7.8 while the rest of Compose is at
 * 1.13, so pulling it in would pin a frozen artifact into every app that
 * takes this library for the sake of a magnifier and a tick. Five paths cost
 * less than that, and they scale and recolour with the palette.
 */
@Composable
internal fun CheckGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawLineStroke(
            color,
            Offset(w * 0.22f, h * 0.52f),
            Offset(w * 0.42f, h * 0.72f),
            w * 0.14f,
        )
        drawLineStroke(
            color,
            Offset(w * 0.42f, h * 0.72f),
            Offset(w * 0.78f, h * 0.30f),
            w * 0.14f,
        )
    }
}

@Composable
internal fun SearchGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val stroke = w * 0.09f
        drawCircle(
            color = color,
            radius = w * 0.30f,
            center = Offset(w * 0.42f, w * 0.42f),
            style = Stroke(width = stroke),
        )
        drawLineStroke(
            color,
            Offset(w * 0.64f, w * 0.64f),
            Offset(w * 0.88f, w * 0.88f),
            stroke,
        )
    }
}

@Composable
internal fun ChevronGlyph(
    color: Color,
    modifier: Modifier = Modifier,
    pointsLeft: Boolean = false,
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val near = if (pointsLeft) w * 0.64f else w * 0.36f
        val far = if (pointsLeft) w * 0.36f else w * 0.64f
        drawLineStroke(color, Offset(near, h * 0.24f), Offset(far, h * 0.5f), w * 0.12f)
        drawLineStroke(color, Offset(far, h * 0.5f), Offset(near, h * 0.76f), w * 0.12f)
    }
}

@Composable
internal fun CloseGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawLineStroke(color, Offset(w * 0.26f, h * 0.26f), Offset(w * 0.74f, h * 0.74f), w * 0.11f)
        drawLineStroke(color, Offset(w * 0.74f, h * 0.26f), Offset(w * 0.26f, h * 0.74f), w * 0.11f)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLineStroke(
    color: Color,
    from: Offset,
    to: Offset,
    width: Float,
) {
    drawLine(color = color, start = from, end = to, strokeWidth = width, cap = StrokeCap.Round)
}
