package com.example.secmon

import com.example.secmon.core.Geo
import com.example.secmon.core.Signal
import com.example.secmon.core.Source
import org.junit.Assert.*
import org.junit.Test

class PureLogicTest {
    @Test fun imeiLuhn() {
        assertTrue(Geo.imeiLuhnValid("490154203237518"))
        assertFalse(Geo.imeiLuhnValid("490154203237519"))
        assertFalse(Geo.imeiLuhnValid("123"))
    }
    @Test fun tacAndCarrier() {
        assertEquals("49015420", Geo.tacOf("490154203237518"))
        assertEquals("T-Mobile US", Geo.carrierOf("310260"))
        assertEquals("unknown carrier", Geo.carrierOf("999999"))
    }
    @Test fun bearingAndSpread() {
        assertEquals("N", Geo.bearingLabel(0.0)); assertEquals("E", Geo.bearingLabel(90.0))
        assertEquals(Geo.spreadAngle("wifi:aa"), Geo.spreadAngle("wifi:aa"), 0.001)
    }
    @Test fun rangeEstimate() {
        assertEquals(5.0, Signal("a", Source.WIFI, "x", "", -40).estRangeM, 0.01)
        assertEquals(140.0, Signal("a", Source.WIFI, "x", "", -95).estRangeM, 0.01)
    }
    @Test fun mgrsShape() { assertTrue(Geo.mgrsApprox(32.9, -96.9).matches(Regex("\\d{2}[A-Z] \\d{5} \\d{5}"))) }
}
