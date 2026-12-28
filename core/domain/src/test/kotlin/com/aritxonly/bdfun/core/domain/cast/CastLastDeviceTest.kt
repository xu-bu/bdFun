package com.aritxonly.bdfun.core.domain.cast

import com.aritxonly.bdfun.core.model.cast.CastDevice
import org.junit.Assert.*
import org.junit.Test

class CastLastDeviceTest {
    private fun tv(udn: String, host: String) = CastDevice(udn, "客厅电视", "http://$host:49152/d.xml", "MediaRenderer:1",
        nvaHost = host, isNva = true)

    @Test fun lastDeviceIsPinnedBeforeSearchFindsIt() {
        val last = tv("uuid:1", "192.168.1.10")
        val list = castDeviceList(last, emptyList())
        assertEquals(last, list.last); assertFalse(list.lastFound); assertTrue(list.others.isEmpty())
    }

    @Test fun foundAgainUsesFreshAddressAndIsNotListedTwice() {
        val last = tv("uuid:1", "192.168.1.10")
        val fresh = tv("uuid:1", "192.168.1.23") // 电视重新联网换了 IP
        val other = tv("uuid:2", "192.168.1.30")
        val list = castDeviceList(last, listOf(other, fresh))
        assertEquals("192.168.1.23", list.last?.nvaHost)
        assertTrue(list.lastFound)
        assertEquals(listOf(other), list.others)
    }

    @Test fun noLastDeviceKeepsSearchResults() {
        val other = tv("uuid:2", "192.168.1.30")
        assertEquals(CastDeviceList(null, false, listOf(other)), castDeviceList(null, listOf(other)))
    }
}
