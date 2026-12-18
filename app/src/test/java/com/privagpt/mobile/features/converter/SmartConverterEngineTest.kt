package com.privagpt.mobile.features.converter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class SmartConverterEngineTest {

    @Test
    fun `evaluates bilingual natural queries across units temperature and currencies`() {
        val fx = SmartConverterEngine.evaluateQuery("100 usd to egp")
        assertNotNull(fx)
        assertEquals(4950.0, fx!!.outputValue, 0.01)

        val temp = SmartConverterEngine.evaluateQuery("37 c to f")
        assertNotNull(temp)
        assertEquals(98.6, temp!!.outputValue, 0.1)

        val arDist = SmartConverterEngine.evaluateQuery("5 كم إلى متر")
        assertNotNull(arDist)
        assertEquals(5000.0, arDist!!.outputValue, 0.01)
    }

    @Test
    fun `discount and vat calculation is exact`() {
        val vat = SmartConverterEngine.computeDiscountAndVat(originalPrice = 1000.0, discountPct = 20.0, vatPct = 14.0)
        assertEquals(200.0, vat.discountAmount, 0.01)
        assertEquals(800.0, vat.discountedPrice, 0.01)
        assertEquals(112.0, vat.vatAmount, 0.01)
        assertEquals(912.0, vat.finalTotal, 0.01)
    }
}
