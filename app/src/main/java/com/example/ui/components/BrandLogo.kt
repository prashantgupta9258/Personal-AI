package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R

/**
 * Original Personal AI emblem: symmetric four-pointed compass star inside an orbital ring.
 */
@Composable
fun BrandLogo(
  modifier: Modifier = Modifier,
  size: Dp = 32.dp,
  showBadgeBackground: Boolean = true,
) {
  val desc = stringResource(R.string.cd_app_logo)
  val bgColor = MaterialTheme.colorScheme.primary
  val fgColor = MaterialTheme.colorScheme.onPrimary
  val accentColor = MaterialTheme.colorScheme.secondary

  Box(
    modifier = modifier
      .size(size)
      .then(
        if (showBadgeBackground) {
          Modifier
            .clip(RoundedCornerShape(size * 0.28f))
            .background(bgColor)
        } else {
          Modifier
        }
      )
      .semantics { contentDescription = desc },
    contentAlignment = Alignment.Center,
  ) {
    val iconFg = if (showBadgeBackground) fgColor else MaterialTheme.colorScheme.primary
    Canvas(modifier = Modifier.size(if (showBadgeBackground) size * 0.68f else size)) {
      val w = this.size.width
      val h = this.size.height
      val cx = w / 2f
      val cy = h / 2f
      val radius = minOf(w, h) * 0.42f

      drawCircle(
        color = accentColor.copy(alpha = 0.85f),
        radius = radius * 0.82f,
        center = Offset(cx, cy),
        style = Stroke(width = minOf(w, h) * 0.065f, cap = StrokeCap.Round),
      )

      val outer = radius * 1.15f
      val inner = radius * 0.28f
      val starPath = Path().apply {
        moveTo(cx, cy - outer)
        quadraticTo(cx + inner * 0.25f, cy - inner * 0.25f, cx + outer, cy)
        quadraticTo(cx + inner * 0.25f, cy + inner * 0.25f, cx, cy + outer)
        quadraticTo(cx - inner * 0.25f, cy + inner * 0.25f, cx - outer, cy)
        quadraticTo(cx - inner * 0.25f, cy - inner * 0.25f, cx, cy - outer)
        close()
      }
      drawPath(path = starPath, color = iconFg)
      drawCircle(
        color = accentColor,
        radius = radius * 0.14f,
        center = Offset(cx, cy),
      )
    }
  }
}
