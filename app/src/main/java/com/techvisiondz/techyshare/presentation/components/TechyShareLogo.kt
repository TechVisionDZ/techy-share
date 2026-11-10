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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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
        Canvas(modifier = Modifier.size(size * 0.65f)) {
            val width = this.size.width
            val height = this.size.height

            // Signal Arch 1
            drawArc(
                color = primaryColor,
                startAngle = 210f,
                sweepAngle = 120f,
                useCenter = false,
                style = Stroke(width = width * 0.12f)
            )

            // Signal Arch 2 (Outer Accent)
            drawArc(
                color = accentColor,
                startAngle = 30f,
                sweepAngle = 120f,
                useCenter = false,
                style = Stroke(width = width * 0.12f)
            )

            // Center Node
            drawCircle(
                color = primaryColor,
                radius = width * 0.18f
            )
        }
    }
}
