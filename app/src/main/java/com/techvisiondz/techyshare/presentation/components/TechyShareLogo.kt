package com.techvisiondz.techyshare.presentation.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * In-app Techy Share brand mark. Mirrors the launcher icon motif: two device
 * nodes exchanging files (send arrow, accent receive arrow) on the dark
 * emerald brand disc.
 */
@Composable
fun TechyShareLogo(
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    primaryColor: Color = MaterialTheme.colorScheme.primary,
    accentColor: Color = MaterialTheme.colorScheme.secondary
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size * 0.62f)) {
            val unit = minOf(this.size.width, this.size.height) // maps to the 36dp motif viewBox

            // Reference geometry (viewBox 36x36, motif centre at 18,18):
            //   left node (9,18) r=3, right node (27,18) r=3
            //   top arrow y=14.25, bottom arrow y=21.75
            fun x(v: Float) = unit * v / 36f
            fun y(v: Float) = unit * v / 36f
            fun s(v: Float) = unit * v / 36f

            val sendColor = Color.White
            val receiveColor = accentColor

            // Left device node (sender)
            drawCircle(
                color = sendColor,
                radius = s(3f),
                center = Offset(x(9f), y(18f))
            )
            // Right device node (receiver, accent)
            drawCircle(
                color = receiveColor,
                radius = s(3f),
                center = Offset(x(27f), y(18f))
            )

            // Top arrow: sending rightwards (shaft + head)
            drawLine(
                color = sendColor,
                start = Offset(x(12.5f), y(14.25f)),
                end = Offset(x(21.5f), y(14.25f)),
                strokeWidth = s(2.2f),
                cap = StrokeCap.Round
            )
            drawPath(
                path = Path().apply {
                    moveTo(x(20.75f), y(12f))
                    lineTo(x(25.25f), y(14.25f))
                    lineTo(x(20.75f), y(16.5f))
                    close()
                },
                color = sendColor
            )

            // Bottom arrow: receiving leftwards (shaft + head)
            drawLine(
                color = receiveColor,
                start = Offset(x(24.5f), y(21.75f)),
                end = Offset(x(15.5f), y(21.75f)),
                strokeWidth = s(2.2f),
                cap = StrokeCap.Round
            )
            drawPath(
                path = Path().apply {
                    moveTo(x(15.25f), y(19.5f))
                    lineTo(x(10.75f), y(21.75f))
                    lineTo(x(15.25f), y(24f))
                    close()
                },
                color = receiveColor
            )

            // Subtle outer ring hint (brand disc)
            drawCircle(
                color = primaryColor.copy(alpha = 0.25f),
                radius = unit / 2f - s(0.6f),
                center = Offset(unit / 2f, unit / 2f),
                style = Stroke(width = s(0.6f))
            )
        }
    }
}
