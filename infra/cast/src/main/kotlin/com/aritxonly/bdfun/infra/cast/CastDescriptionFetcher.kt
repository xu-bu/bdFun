package com.aritxonly.bdfun.infra.cast

import com.aritxonly.bdfun.core.domain.cast.extractHost
import com.aritxonly.bdfun.core.domain.cast.parseCastDescription
import com.aritxonly.bdfun.core.model.cast.CastDevice
import okhttp3.OkHttpClient
import okhttp3.Request

/** 拉一台设备的描述文档并确认是渲染设备；拉不到或不是渲染设备返回 null。不依赖 Android，便于单测。 */
internal fun fetchCastDevice(http: OkHttpClient, location: String): CastDevice? {
    val xml = try {
        // 地址来自局域网广播，格式不合法时 url() 会抛异常；放在 try 内，只跳过这一台。
        val request = Request.Builder().url(location).get().build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body?.string().orEmpty()
        }
    } catch (_: Exception) {
        return null
    }
    if (xml.isBlank()) return null
    val parsed = parseCastDescription(xml) ?: return null
    val host = extractHost(location) ?: return null
    return CastDevice(
        udn = parsed.udn,
        name = parsed.name,
        location = location,
        deviceType = parsed.deviceType,
        manufacturer = parsed.manufacturer,
        modelName = parsed.modelName,
        nvaHost = host,
        isNva = parsed.isNva,
    )
}
