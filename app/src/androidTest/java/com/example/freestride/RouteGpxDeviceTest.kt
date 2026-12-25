package com.example.freestride

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.freestride.util.RouteGpx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** Android ships its own XML parser, so the round trip is checked on a device as well as in the unit tests. */
@RunWith(AndroidJUnit4::class)
class RouteGpxDeviceTest {
    @Test
    fun gpxRoundTripOnDevice() {
        val points = listOf(46.6 to 7.9, 46.61 to 7.91, 46.62 to 7.92)
        val xml = RouteGpx.build("Tom & Jerry's <loop> é", "hiking", points, listOf(800.0, 850.5, 900.0))
        val back = RouteGpx.parse(xml.byteInputStream())
        assertNotNull(back)
        assertEquals("Tom & Jerry's <loop> é", back!!.name)
        assertEquals("hiking", back.type)
        assertEquals(points, back.points)
        assertEquals(listOf<Double?>(800.0, 850.5, 900.0), back.altitudes)
    }
}
