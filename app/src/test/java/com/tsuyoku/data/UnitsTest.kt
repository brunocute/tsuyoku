package com.tsuyoku.data

import com.tsuyoku.ui.components.waveSnap
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class UnitsTest {
    @After fun reset() { Units.system = UnitSystem.METRIC }

    @Test
    fun metricShowsWhatIsStored() {
        assertEquals("250 ml", Units.water(250))
        assertEquals("2,500 ml", Units.water(2500))
        assertEquals("5.00", Units.distText(5000.0))
        assertEquals("21°C", Units.temp(21.4))
        assertEquals("180 cm", Units.height(180))
        assertEquals("72.5 kg", Units.weight(72.5))
        assertEquals("70 kg", Units.weight(70.0))
    }

    @Test
    fun imperialConvertsForDisplay() {
        Units.system = UnitSystem.IMPERIAL
        assertEquals("8.5 fl oz", Units.water(250))
        assertEquals("1.7 fl oz", Units.water(50))
        assertEquals("34 fl oz", Units.water(1000))
        assertEquals("3.11", Units.distText(5000.0))
        assertEquals(482.8, Units.pace(300.0), 0.1)
        assertEquals("70°F", Units.temp(21.0))
        assertEquals("5′ 11″", Units.height(180))
        assertEquals("154 lb", Units.weight(70.0))
    }

    @Test
    fun switchingBackAndForthNeverChangesStoredValues() {
        repeat(5) {
            Units.system = UnitSystem.IMPERIAL; assertEquals("8.5 fl oz", Units.water(250))
            Units.system = UnitSystem.METRIC; assertEquals("250 ml", Units.water(250))
        }
        val s = AppJson.decodeFromString(AppSettings.serializer(), "{}")
        assertEquals(UnitSystem.METRIC, s.units)
        assertEquals(250, s.waterAmountMl)
    }

    @Test
    fun sliderSnapsToStepsInsideLimits() {
        assertEquals(50, waveSnap(-500f, 50, 1000, 50))
        assertEquals(1000, waveSnap(5000f, 50, 1000, 50))
        assertEquals(250, waveSnap(260f, 50, 1000, 50))
        assertEquals(300, waveSnap(276f, 50, 1000, 50))
    }
}
