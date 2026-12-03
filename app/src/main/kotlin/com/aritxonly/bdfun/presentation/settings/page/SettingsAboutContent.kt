package com.aritxonly.bdfun.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aritxonly.bdfun.core.domain.update.UpdateRelease
import com.aritxonly.bdfun.core.model.settings.SettingValue
import com.aritxonly.bdfun.feature.update.application.UpdateUiState
import com.aritxonly.teak.common.theme.LocalTeakContentColors
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.aritxonly.bdfun.feature.settings.application.IndexedSettingsStateHolder
import com.aritxonly.teak.common.chrome.TrackTeakPageScroll
import com.aritxonly.teak.common.chrome.TeakLargeTitle
import com.aritxonly.teak.common.chrome.centeredListWidth

@Composable
internal fun SettingsAboutContent(session: SettingsBrowserSession, values: Map<String, SettingValue>,
    runtime: SettingsPageRuntime, controller: IndexedSettingsStateHolder, modifier: Modifier) {
    val category = session.selected ?: return
    // 只有还没拿到新版本结果时才主动查一次：已发现新版本后不再重查，避免返回本页时
    // 因一次网络失败把 banner 冲掉，也避免反复进入关于页消耗 GitHub 匿名配额。
    LaunchedEffect(Unit) {
        if (runtime.navigation.updateState.value.release == null) runtime.navigation.checkUpdate()
    }
    val update by runtime.navigation.updateState.collectAsState()
    val scroll = rememberScrollState()
    if (!session.navigation.searching) TrackTeakPageScroll(scroll)
    val distance = with(LocalDensity.current) { 320.dp.toPx() }
    val progress by remember(scroll, distance) { derivedStateOf { (scroll.value / distance).coerceIn(0f, 1f) } }
    Box(modifier) {
        if (com.aritxonly.teak.common.theme.TeakUiStyle.isClassic) {
            // 经典样式不铺动态光晕背景，保持平面底色。
            Box(Modifier.matchParentSize().background(top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.background))
        } else {
            SettingsAboutFloatingBackground(Modifier.matchParentSize(), { 1f - progress }, runtime.settings.animationsEnabled)
        }
        Column(Modifier.fillMaxSize().centeredListWidth().verticalScroll(scroll).padding(settingsListPadding())) {
            TeakLargeTitle(category.name)
            // 点击只跳发布页，不进应用内更新页，避免误触「下载更新」。
            SettingsAboutUpdateStatus(update) { release -> runtime.navigation.onDeveloper(release.page) }
            category.groups.forEach { group ->
                SettingsIndexedGroup(group, session, values, runtime, controller, progress)
            }
        }
    }
}

/** 关于页只在发现新版本时浮一条入口，检查中和不检查结果都不占位。 */
@Composable
private fun SettingsAboutUpdateStatus(state: UpdateUiState, onOpen: (UpdateRelease) -> Unit) {
    val release = state.release ?: return
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(LocalTeakContentColors.current.groupedBackground)
            .clickable(interactionSource = null, indication = null, onClick = { onOpen(release) })
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "发现新版本 ${release.version.name}",
            color = colors.onBackground,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f),
        )
        Text(text = "前往发布页", color = colors.primary, fontSize = 12.sp)
    }
}
