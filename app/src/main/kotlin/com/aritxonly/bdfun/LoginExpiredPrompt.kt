package com.aritxonly.bdfun

import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * App 端登录（扫码拿到的 access_key，约半年有效）过期时提示一次重新扫码。
 * 过期的 key 已被丢掉，首页推荐自动改用网页推荐（凭网页登录认账号），不会因为没点「重新登录」就变成泛推荐。
 */
internal fun ComponentActivity.promptWhenAppLoginExpires() {
    lifecycleScope.launch {
        repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                AppGraph.api.appLoginExpired.first { it }
                AppGraph.api.acknowledgeAppLoginExpired()
                if (isFinishing || isDestroyed) return@repeatOnLifecycle
                android.app.AlertDialog.Builder(this@promptWhenAppLoginExpires)
                    .setTitle("登录已过期")
                    .setMessage("App 端登录已过期，首页推荐暂时改用网页推荐。重新扫码登录即可恢复完整的账号推荐。")
                    .setNegativeButton("稍后", null)
                    .setPositiveButton("重新登录") { _, _ -> navigateToLogin(this@promptWhenAppLoginExpires) }
                    .show()
            }
        }
    }
}
