package com.aritxonly.bdfun.di

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.os.Bundle
import android.os.PowerManager
import com.aritxonly.bdfun.core.application.AppVisibilityTracker
import com.aritxonly.bdfun.core.domain.shouldPauseWhenAppHidden
import com.aritxonly.bdfun.data.LogCollector

/**
 * 不留「看不见的后台播放」：App 没有任何可见页面（小窗也没有）且屏幕亮着时，暂停所有播放。
 * 覆盖回桌面没进小窗、小窗被快速划走、切到别的应用、唱片在后台继续等情况；锁屏听视频不受影响。
 * 回到 App 时，页面播放器按暂停注册表记下的状态自动续播。
 */
internal fun AppContainer.configureHiddenPlaybackGuard(context: Context?) {
    val app = context?.applicationContext as? Application ?: return
    val tracker = AppVisibilityTracker()
    app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
        override fun onActivityStarted(activity: Activity) = tracker.started()
        override fun onActivityStopped(activity: Activity) {
            if (!tracker.stopped(activity.isChangingConfigurations)) return
            val power = app.getSystemService(PowerManager::class.java)
            val keyguard = app.getSystemService(KeyguardManager::class.java)
            if (!shouldPauseWhenAppHidden(power?.isInteractive != false, keyguard?.isKeyguardLocked == true)) return
            LogCollector.record("BGP", "app hidden without small window: pause all playback")
            playbackPauses.pauseAll(allowResume = true)
            backgroundPlayback.pauseForHiddenApp()
        }
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    })
}
