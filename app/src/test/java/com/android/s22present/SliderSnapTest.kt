package com.android.s22present

import com.android.s22present.ui.CarouselSheets
import org.junit.Assert.assertEquals
import org.junit.Test

class SliderSnapTest {

    @Test
    fun snapsProblematicLegacyFloatToExactStep() {
        val snapped = CarouselSheets.snapToStep(0.8181818f, 0.6f, 1.8f, 0.1f)
        assertEquals(0.8f, snapped, 0.0001f)
    }

    @Test
    fun clampsOutOfRangeValuesToBounds() {
        assertEquals(0.6f, CarouselSheets.snapToStep(-99f, 0.6f, 1.8f, 0.1f), 0.0001f)
        assertEquals(1.8f, CarouselSheets.snapToStep(5.0f, 0.6f, 1.8f, 0.1f), 0.0001f)
        assertEquals(1.25f, CarouselSheets.snapToStep(1.2f, 0.5f, 2.0f, 0.25f), 0.0001f)
        assertEquals(15f, CarouselSheets.snapToStep(13f, 5f, 60f, 5f), 0.0001f)
    }
}
