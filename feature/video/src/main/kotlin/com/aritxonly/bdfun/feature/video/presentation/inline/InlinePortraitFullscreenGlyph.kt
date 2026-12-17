package com.aritxonly.bdfun.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp

/**
 * 竖屏全屏图标：竖长方向的四角全屏括号，和普通全屏图标区分开（普通全屏会转成横屏）。
 * 外框 11×17dp，和旁边 17dp 的全屏图标等高。
 */
@Composable
internal fun InlinePortraitFullscreenGlyph(tint: Color = Color.White) {
    Canvas(Modifier.size(17.dp)) {
        val stroke = 1.7.dp.toPx()
        val w = 11.dp.toPx()
        val h = size.height
        val left = (size.width - w) / 2f
        val right = left + w
        val arm = 4.dp.toPx()
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            drawLine(tint, Offset(x, y), Offset(x + dx, y), stroke, StrokeCap.Round)
            drawLine(tint, Offset(x, y), Offset(x, y + dy), stroke, StrokeCap.Round)
        }
        val inset = stroke / 2f
        corner(left + inset, inset, arm, arm)
        corner(right - inset, inset, -arm, arm)
        corner(left + inset, h - inset, arm, -arm)
        corner(right - inset, h - inset, -arm, -arm)
    }
}
