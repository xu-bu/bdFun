package com.aritxonly.bdfun.infra.storage

import com.aritxonly.bdfun.core.model.cast.CastDevice
import org.junit.Assert.*
import org.junit.Test

class CastLastDeviceCodecTest {
    @Test fun roundTripsAndRejectsBrokenData() {
        val tv = CastDevice("uuid:1", "客厅电视", "http://192.168.1.10:49152/d.xml", "MediaRenderer:1",
            "Xiaomi", "MiTV", "192.168.1.10", 9958, true)
        assertEquals(tv, decodeCastDevice(encodeCastDevice(tv)))
        assertNull(decodeCastDevice("not json"))
        assertNull(decodeCastDevice(encodeCastDevice(tv.copy(nvaHost = ""))))
    }
}
