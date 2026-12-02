package com.aritxonly.bdfun

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.aritxonly.bdfun.feature.settings.presentation.SettingsBindings
import com.aritxonly.bdfun.ui.UiSwapDurationMs
import com.aritxonly.bdfun.ui.rememberManualProgress

internal data class MainBottomNavigationVisual(
    val tabBarCovered: Boolean, val tabBarAlpha: Float, val barSelectedColor: Color,
)

@Composable
internal fun rememberMainBottomNavigationVisual(
    settings: SettingsBindings, dark: Boolean, wideNavigation: Boolean, searchVisible: Boolean, itemCount: Int,
): MainBottomNavigationVisual {
    // 视频详情页隐藏底栏，避免遮挡播放器控件
    val tabBarCovered = searchVisible
    val tabBarAlpha = rememberManualProgress(
        if (tabBarCovered) 0f else 1f,
        UiSwapDurationMs,
    )
    val barSelectedColor = if (settings.colorStyle == 1) {
        if (dark) Color.White else Color(0xFF1B1C1F)
    } else {
        BrandPink
    }

    return MainBottomNavigationVisual(tabBarCovered, tabBarAlpha, barSelectedColor)
}
