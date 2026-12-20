package com.aritxonly.bdfun

import android.content.ClipboardManager
import android.content.Context
import com.aritxonly.bdfun.core.application.clipboardVideoLink
import com.aritxonly.bdfun.navigation.createRouteIntent
import com.aritxonly.bdfun.ui.showToast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 从剪贴板主动打开视频链接。微信等 App 禁止第三方深链，用户复制链接后从搜索页点一下即可进 bdFun。
 * 解析走进程级 holder，和 Intent / 自动识别共用同一份去重状态。
 */
internal fun openClipboardVideoLink(context: Context) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
    val link = clipboardVideoLink(text)
    if (link == null) {
        context.showToast("剪贴板里没有视频链接")
        return
    }
    val holder = AppGraph.incomingVideoLinks()
    val pending = holder.begin(link) ?: return
    CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
        val route = holder.resolve(pending) ?: run {
            context.showToast("无法打开这个链接")
            return@launch
        }
        context.startActivity(createRouteIntent(context, route))
    }
}
