package com.aritxonly.bdfun

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.aritxonly.bdfun.core.common.Outcome
import com.aritxonly.bdfun.core.domain.update.UpdatePromptPolicy
import com.aritxonly.bdfun.infra.bili.update.ManifestUpdateRepository
import kotlinx.coroutines.launch

/**
 * 每次回到前台都检查更新：冷启动、从后台切回、从视频页返回都会走 onResume。
 * 请求用短节流挡高频切屏，提示按版本去重——同一版本只提示一次，升级后不再提示。
 * 失败不写检查时间，下次回前台可重试。
 */
internal fun ComponentActivity.checkUpdateOnStartup() {
    if (BuildConfig.DEBUG) return
    val prefs = getSharedPreferences("app_updates", Context.MODE_PRIVATE)
    val now = System.currentTimeMillis()
    if (!UpdatePromptPolicy.shouldRequest(now, prefs.getLong("last_check", 0L))) return
    lifecycleScope.launch {
        val result = ManifestUpdateRepository().latest(BuildConfig.VERSION_NAME.startsWith("preview-"))
        if (result is Outcome.Success) {
            prefs.edit().putLong("last_check", System.currentTimeMillis()).apply()
            val release = result.value ?: return@launch
            val announced = prefs.getLong("last_announced_code", 0L)
            if (UpdatePromptPolicy.shouldAnnounce(
                    BuildConfig.VERSION_CODE, release.version.code, announced,
                ) && !isFinishing && !isDestroyed) {
                prefs.edit().putLong("last_announced_code", release.version.code.toLong()).apply()
                android.app.AlertDialog.Builder(this@checkUpdateOnStartup)
                    .setTitle("发现新版本 ${release.version.name}")
                    .setMessage("前往 GitHub 发布页下载安装？")
                    .setNegativeButton("稍后", null)
                    .setPositiveButton("前往发布页") { _, _ ->
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.page)))
                        } catch (_: Exception) {
                            Toast.makeText(this@checkUpdateOnStartup, "无法打开浏览器", Toast.LENGTH_SHORT).show()
                        }
                    }.show()
            }
        }
    }
}
