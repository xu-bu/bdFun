package com.aritxonly.bdfun.infra.cast

import com.aritxonly.bdfun.core.model.cast.CastDevice
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

/** 设备描述为按 UPnP 结构构造的样本，非抓包。 */
class CastDescriptionFetcherTest {
    @Test fun `B 站电视的描述转成可投屏设备，主机取自地址`() {
        val device = fetchCastDevice(respond(200, description(NIRVANA)), LOCATION)
        assertEquals(
            CastDevice(
                udn = "uuid:tv-1", name = "客厅电视", location = LOCATION, deviceType = RENDERER,
                manufacturer = "Example", modelName = "TV-1", nvaHost = "192.168.1.20", isNva = true,
            ),
            device,
        )
        assertEquals(true, device?.canCast)
    }

    @Test fun `普通 DLNA 电视能列出但不能投屏`() {
        assertFalse(fetchCastDevice(respond(200, description("")), LOCATION)!!.canCast)
    }

    @Test fun `描述拉取失败、为空或不是渲染设备都跳过`() {
        assertNull(fetchCastDevice(respond(404, description(NIRVANA)), LOCATION))
        assertNull(fetchCastDevice(respond(200, " "), LOCATION))
        assertNull(fetchCastDevice(respond(200, "<root><device><UDN>uuid:router</UDN></device></root>"), LOCATION))
        assertNull(fetchCastDevice(OkHttpClient.Builder().addInterceptor { throw IOException("超时") }.build(), LOCATION))
    }

    @Test fun `设备广播的地址格式不合法时只跳过这一台`() {
        listOf("192.168.1.9/desc.xml", "http://", "").forEach {
            assertNull(it, fetchCastDevice(respond(200, description(NIRVANA)), it))
        }
    }

    private fun respond(code: Int, body: String) = OkHttpClient.Builder().addInterceptor { chain ->
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
            .code(code).message("test").body(body.toResponseBody()).build()
    }.build()

    private fun description(service: String) = "<root><device><deviceType>$RENDERER</deviceType>" +
        "<friendlyName>客厅电视</friendlyName><manufacturer>Example</manufacturer><modelName>TV-1</modelName>" +
        "<UDN>uuid:tv-1</UDN><serviceList><service><serviceType>$service</serviceType></service></serviceList>" +
        "</device></root>"

    private companion object {
        const val LOCATION = "http://192.168.1.20:8200/desc.xml"
        const val RENDERER = "urn:schemas-upnp-org:device:MediaRenderer:1"
        const val NIRVANA = "urn:app-bilibili-com:service:NirvanaControl:3"
    }
}
