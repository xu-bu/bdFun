package com.aritxonly.bdfun

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import com.aritxonly.bdfun.core.navigation.Route
import com.aritxonly.bdfun.navigation.createRouteIntent

/**
 * 视频进小窗后再打开 UP 主空间。
 * 视频页进画中画时，系统把它挪进单独的小窗任务，原来的任务（主界面及更下层页面）保留原 taskId。
 * 必须等小窗真正生效后把空间页放进原任务：在视频页上直接 startActivity 会落进小窗任务，把小窗撑回全屏。
 */
internal class VideoPipSpaceHandOff(private val activity: Activity) {
    private var pendingMid = 0L
    private var homeTaskId = -1

    /** 进小窗前记下要打开的空间和视频页当前所在的任务。 */
    fun arm(mid: Long, taskId: Int) { pendingMid = mid; homeTaskId = taskId }

    fun cancel() { pendingMid = 0L; homeTaskId = -1 }

    /** 小窗已生效：在原任务里打开空间页；原任务不在了才退回新任务启动。 */
    fun launchPending() {
        val mid = pendingMid
        val taskId = homeTaskId
        cancel()
        if (mid <= 0) return
        val intent = createRouteIntent(activity, Route.Space(mid))
        val home = runCatching {
            activity.getSystemService(ActivityManager::class.java)?.appTasks
                ?.firstOrNull { taskId != activity.taskId && it.taskInfo?.taskId == taskId }
        }.getOrNull()
        val opened = home != null && runCatching { home.startActivity(activity, intent, null) }.isSuccess
        if (!opened) activity.applicationContext.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
