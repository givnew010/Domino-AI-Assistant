package com.domino.aiassistant.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.domino.aiassistant.ui.theme.PipFiveColor
import com.domino.aiassistant.ui.theme.PipFourColor
import com.domino.aiassistant.ui.theme.PipOneColor
import com.domino.aiassistant.ui.theme.PipSixColor
import com.domino.aiassistant.ui.theme.PipThreeColor
import com.domino.aiassistant.ui.theme.PipTwoColor

fun pipColorFor(value: Int): Color = when (value) {
    1 -> PipOneColor
    2 -> PipTwoColor
    3 -> PipThreeColor
    4 -> PipFourColor
    5 -> PipFiveColor
    6 -> PipSixColor
    else -> Color(0xFF64748B)
}

/**
 * Custom Canvas renderer for Double-Six domino tiles matching WePlay pip colors.
 */
@Composable
fun DominoTileCanvas(
    leftPip: Int,
    rightPip: Int,
    modifier: Modifier = Modifier,
    vertical: Boolean = true,
    tileWidth: Dp = 44.dp,
    highlightBorder: Color? = null
) {
    val width = if (vertical) tileWidth else tileWidth * 2f
    val height = if (vertical) tileWidth * 2f else tileWidth

    Canvas(
        modifier = modifier
            .size(width = width, height = height)
            .semantics {
                contentDescription = "$leftPip|$rightPip"
            }
    ) {
        val corner = size.minDimension * 0.16f
        // Subtle shadow
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.16f),
            topLeft = Offset(2f, 4f),
            size = Size(size.width - 2f, size.height - 2f),
            cornerRadius = CornerRadius(corner, corner)
        )
        // Ivory tile face
        drawRoundRect(
            color = Color(0xFFFAF9F5),
            topLeft = Offset.Zero,
            size = Size(size.width - 2f, size.height - 2f),
            cornerRadius = CornerRadius(corner, corner)
        )
        // Border
        drawRoundRect(
            color = highlightBorder ?: Color(0xFFCBD5E1),
            topLeft = Offset.Zero,
            size = Size(size.width - 2f, size.height - 2f),
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = if (highlightBorder != null) 4f else 2f)
        )

        val bodyW = size.width - 2f
        val bodyH = size.height - 2f

        if (vertical) {
            val midY = bodyH / 2f
            drawLine(
                color = Color(0xFF94A3B8),
                start = Offset(bodyW * 0.14f, midY),
                end = Offset(bodyW * 0.86f, midY),
                strokeWidth = 2.5f
            )
            drawPipsInHalf(leftPip, Offset(0f, 0f), Size(bodyW, midY))
            drawPipsInHalf(rightPip, Offset(0f, midY), Size(bodyW, midY))
        } else {
            val midX = bodyW / 2f
            drawLine(
                color = Color(0xFF94A3B8),
                start = Offset(midX, bodyH * 0.14f),
                end = Offset(midX, bodyH * 0.86f),
                strokeWidth = 2.5f
            )
            drawPipsInHalf(leftPip, Offset(0f, 0f), Size(midX, bodyH))
            drawPipsInHalf(rightPip, Offset(midX, 0f), Size(midX, bodyH))
        }
    }
}

private fun DrawScope.drawPipsInHalf(count: Int, origin: Offset, halfSize: Size) {
    if (count <= 0) return
    val color = pipColorFor(count)
    val radius = halfSize.minDimension * 0.095f
    val left = origin.x + halfSize.width * 0.27f
    val centerX = origin.x + halfSize.width * 0.50f
    val right = origin.x + halfSize.width * 0.73f
    val top = origin.y + halfSize.height * 0.27f
    val centerY = origin.y + halfSize.height * 0.50f
    val bottom = origin.y + halfSize.height * 0.73f

    val positions = when (count) {
        1 -> listOf(Offset(centerX, centerY))
        2 -> listOf(Offset(left, top), Offset(right, bottom))
        3 -> listOf(Offset(left, top), Offset(centerX, centerY), Offset(right, bottom))
        4 -> listOf(Offset(left, top), Offset(right, top), Offset(left, bottom), Offset(right, bottom))
        5 -> listOf(
            Offset(left, top), Offset(right, top),
            Offset(centerX, centerY),
            Offset(left, bottom), Offset(right, bottom)
        )
        6 -> listOf(
            Offset(left, top), Offset(right, top),
            Offset(left, centerY), Offset(right, centerY),
            Offset(left, bottom), Offset(right, bottom)
        )
        else -> emptyList()
    }

    positions.forEach { pos ->
        drawCircle(
            color = color,
            radius = radius,
            center = pos
        )
    }
}
