package com.aritxonly.bdfun.ui

import com.aritxonly.bdfun.feature.settings.presentation.SettingsBindings
import com.aritxonly.bdfun.feature.settings.application.CdnSettingsStateHolder
import com.aritxonly.bdfun.feature.settings.application.CdnSettingsUiState

internal enum class SettingsDestination { Update, Discussion, Changelog, Help, Onboarding, Donation, Credits, Project, Logs, LivePreview }
internal class SettingsNavigation(
    val onBack: () -> Unit, val onLogout: () -> Unit,
    val onAbout: (SettingsDestination) -> Unit, val onDeveloper: (String) -> Unit, val onNotify: (String) -> Unit,
    /** 关于页进入时主动检查新版本；状态由装配层持有，展示层不建仓储。 */
    val checkUpdate: () -> Unit,
    val updateState: kotlinx.coroutines.flow.StateFlow<com.aritxonly.bdfun.feature.update.application.UpdateUiState>,
)
internal class SettingsDependencies(val createCdn: () -> CdnSettingsStateHolder,
    val mineLayout: com.aritxonly.bdfun.core.application.MineLayoutStateHolder,
    val recommendation: com.aritxonly.bdfun.core.application.RecommendationOptimizer)
internal class SettingsPageRuntime(
    val settings: SettingsBindings, val cdn: CdnSettingsStateHolder, val cdnState: CdnSettingsUiState,
    val navigation: SettingsNavigation, val scope: kotlinx.coroutines.CoroutineScope, val onPickWallpaper: () -> Unit,
    val mineLayout: com.aritxonly.bdfun.core.application.MineLayoutStateHolder,
    val extensions: Map<String, @androidx.compose.runtime.Composable (com.aritxonly.bdfun.core.model.settings.Setting) -> Unit> = emptyMap(),
)
