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
        if (!isWifi(app)) return@setOnLoaded
        val started = cache.retryAllFailed()
        if (started > 0) LogCollector.record("CACHE", "WiFi 下自动重试 $started 个失败任务")
    }
}

private fun isWifi(context: Context): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}
