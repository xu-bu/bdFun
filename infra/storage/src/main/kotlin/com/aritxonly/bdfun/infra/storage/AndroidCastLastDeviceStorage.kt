package com.aritxonly.bdfun.infra.storage

import android.content.Context
import com.aritxonly.bdfun.core.domain.cast.CastLastDeviceStorage
import com.aritxonly.bdfun.core.model.cast.CastDevice
import org.json.JSONObject

/** 独立 cast_last_device 文件，只存一台设备的 JSON。 */
class AndroidCastLastDeviceStorage(context: Context) : CastLastDeviceStorage {
    private val prefs = context.applicationContext.getSharedPreferences("cast_last_device", Context.MODE_PRIVATE)
    override fun read(): CastDevice? = prefs.getString("device", null)?.let(::decodeCastDevice)
    override fun write(device: CastDevice) { prefs.edit().putString("device", encodeCastDevice(device)).apply() }
}

internal fun encodeCastDevice(device: CastDevice): String = JSONObject().apply {
    put("udn", device.udn); put("name", device.name); put("location", device.location)
    put("deviceType", device.deviceType); put("manufacturer", device.manufacturer); put("modelName", device.modelName)
    put("nvaHost", device.nvaHost); put("nvaPort", device.nvaPort); put("isNva", device.isNva)
}.toString()

/** 损坏或缺少关键字段（UDN、主机）时当作没有上次设备。 */
internal fun decodeCastDevice(text: String): CastDevice? = runCatching {
    val json = JSONObject(text)
    CastDevice(
        udn = json.getString("udn"), name = json.optString("name"), location = json.optString("location"),
        deviceType = json.optString("deviceType"), manufacturer = json.optString("manufacturer"),
        modelName = json.optString("modelName"), nvaHost = json.optString("nvaHost"),
        nvaPort = json.optInt("nvaPort", CastDevice.DEFAULT_NVA_PORT), isNva = json.optBoolean("isNva"),
    ).takeIf { it.udn.isNotBlank() && it.nvaHost.isNotBlank() }
}.getOrNull()
