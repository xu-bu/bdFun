package com.aritxonly.bdfun.infra.cast

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.PowerManager

/**
 * 投屏期间的链路保活：锁屏后系统进入 Doze，WiFi 可能休眠、TCP 被回收，
 * 表现为电视还在播但手机端收到 disconnected。持有低功耗 WakeLock + WifiLock
 * 让 NVA 长连接（TV 每秒 ping）在锁屏时继续工作。
 *
 * 只在投屏会话期间 acquire，disconnect / cleanup 时 release，幂等。
 */
class CastKeepAlive(context: Context) {
    private val app = context.applicationContext
    private val powerManager = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val wifiManager = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val permitted = app.checkSelfPermission(Manifest.permission.WAKE_LOCK) == PackageManager.PERMISSION_GRANTED

    private val wakeLock: PowerManager.WakeLock? = powerManager
        ?.takeIf { permitted }
        ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$TAG:wake")
        ?.apply { setReferenceCounted(false) }

    private val wifiLock: WifiManager.WifiLock? = wifiManager
        ?.takeIf { permitted }
        ?.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "$TAG:wifi")
        ?.apply { setReferenceCounted(false) }

    @Volatile
    private var held = false

    fun acquire() {
        if (held) return
        held = true
        runCatching { wakeLock?.acquire(WAKE_LOCK_TIMEOUT_MS) }
        runCatching { wifiLock?.acquire() }
    }

    fun release() {
        if (!held) return
        held = false
        runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
        runCatching { if (wifiLock?.isHeld == true) wifiLock.release() }
    }

    private companion object {
        const val TAG = "bdfun:cast"
        /** 超时兜底：异常退出也不会永久持有唤醒锁。 */
        const val WAKE_LOCK_TIMEOUT_MS = 6 * 60 * 60 * 1000L
    }
}
