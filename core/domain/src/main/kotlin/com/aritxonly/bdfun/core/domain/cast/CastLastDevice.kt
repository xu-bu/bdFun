package com.aritxonly.bdfun.core.domain.cast

import com.aritxonly.bdfun.core.model.cast.CastDevice

/** 上次投屏用的设备：扫描页一打开就能直接点它，不必等搜索结束。 */
interface CastLastDeviceStorage {
    fun read(): CastDevice?
    fun write(device: CastDevice)
}

/**
 * 扫描页列表：上次设备单独置顶，搜索结果里不再重复出现它。
 * 搜到同一台（UDN 相同）时改用刚搜到的实例：电视重新联网后 IP 可能变了，旧地址会连不上。
 * @return 置顶的上次设备（已搜到时为新实例）、是否已在本次搜索中找到、去掉它之后的其它设备
 */
data class CastDeviceList(val last: CastDevice?, val lastFound: Boolean, val others: List<CastDevice>)

fun castDeviceList(last: CastDevice?, discovered: List<CastDevice>): CastDeviceList {
    if (last == null) return CastDeviceList(null, false, discovered)
    val fresh = discovered.firstOrNull { it.udn == last.udn }
    return CastDeviceList(fresh ?: last, fresh != null, discovered.filterNot { it.udn == last.udn })
}
