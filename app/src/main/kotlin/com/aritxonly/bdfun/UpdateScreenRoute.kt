package com.aritxonly.bdfun

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.aritxonly.bdfun.core.domain.update.AppVersion
import com.aritxonly.bdfun.feature.update.application.UpdateStateHolder
import com.aritxonly.bdfun.infra.bili.update.ManifestUpdateRepository
import com.aritxonly.bdfun.presentation.update.UpdatePage
import kotlinx.coroutines.launch

/** Activity 和设置右栏共用同一页面装配；发现新版本直接跳浏览器发布页，不在应用内下载。 */
@Composable
internal fun UpdateScreenRoute() {
    val context = LocalContext.current
    val controller = remember { UpdateStateHolder(ManifestUpdateRepository(),
        AppVersion(BuildConfig.VERSION_NAME.removeSuffix("-debug"), BuildConfig.VERSION_CODE)) }
    val state by controller.state.collectAsState()
    val scope = rememberCoroutineScope()
    val openBrowser = { url: String ->
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (_: Exception) { Toast.makeText(context, "无法打开浏览器", Toast.LENGTH_SHORT).show() }
    }
    BackHandler(state.history) { controller.showHistory(false) }
    LaunchedEffect(Unit) { controller.check() }
    UpdatePage(BuildConfig.VERSION_NAME, state,
        onCheck = { scope.launch { controller.check() } },
        onOpenRelease = { state.release?.page?.let(openBrowser) },
        onHistory = {
            controller.showHistory(!state.history)
            if (!state.history && state.releases.isEmpty()) scope.launch { controller.check() }
        },
        animationsEnabled = AppGraph.settings.animationsEnabled,
        onBrowser = openBrowser)
}
