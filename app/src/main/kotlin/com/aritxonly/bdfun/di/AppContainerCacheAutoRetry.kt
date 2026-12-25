package com.aritxonly.bdfun.di

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.aritxonly.bdfun.data.LogCollector

/**
 * 冷启动时在 WiFi 下自动重试所有失败的缓存任务。
 * 失败项由队列从磁盘恢复，直链有时效必须现取——重试用的是 [configureCacheRetry] 注入的解析器。
 * 只在 WiFi 下发起，避免移动流量被后台自动消耗。
 */
internal fun AppContainer.configureCacheAutoRetryOnWifi(context: Context?) {
    val cache = videoCache ?: return
    val app = context?.applicationContext ?: return
    // 注册晚于磁盘加载完成也能生效：setOnLoaded 在已加载时会立即回调一次。
    cache.setOnLoaded {
        // 等待网络的占位是用户主动要缓存的：任何网络下都开始；失败项只在 WiFi 下自动重试。
        if (hasNetwork(app)) cache.retryWaiting()
        if (!isWifi(app)) return@setOnLoaded
        val started = cache.retryAllFailed()
        if (started > 0) LogCollector.record("CACHE", "WiFi 下自动重试 $started 个失败任务")
    }
    // 联网（含从断网恢复）时把等待网络的条目交给下载队列；注册时若已有网络也会立刻回调一次。
    val main = android.os.Handler(android.os.Looper.getMainLooper())
    runCatching {
        app.getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) {
                    main.post {
                        val started = cache.retryWaiting()
                        if (started > 0) LogCollector.record("CACHE", "联网后开始 $started 个等待网络的缓存")
                    }
                }
            })
    }
}

private fun hasNetwork(context: Context): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
    val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

private fun isWifi(context: Context): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}
