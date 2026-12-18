package com.privagpt.mobile.features.qrstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QrStudioEngineTest {

    private fun evalPolyGf256(coeffs: IntArray, x: Int): Int {
        var acc = 0
        for (c in coeffs) {
            acc = QrStudioEngine.gfMul(acc, x) xor c
        }
        return acc
    }

    @Test
    fun `reed solomon codewords satisfy generator polynomial roots in GF256`() {
        val data = intArrayOf(0x40, 0xD2, 0x75, 0x47, 0x76, 0x17, 0x32, 0x06, 0x27, 0x26, 0x96, 0xC6, 0xC6, 0x96, 0x70, 0xEC, 0x11, 0xEC, 0x11)
        val ec = QrStudioEngine.computeReedSolomonEc(data, 7)
        assertEquals(7, ec.size)
        val fullCodeword = data + ec
        for (rootExp in 0 until 7) {
            val remainder = evalPolyGf256(fullCodeword, QrStudioEngine.gfPow(rootExp))
            assertEquals("Syndrome root alpha^$rootExp must be zero", 0, remainder)
        }
    }

    @Test
    fun `encode generates valid finder and dark modules for versions 1 through 8`() {
        val v1 = QrStudioEngine.encode("Hi")
        assertEquals(1, v1.version)
        assertEquals(21, v1.size)
        // Top-left finder corners and center
        assertTrue(v1.get(0, 0))
        assertTrue(v1.get(3, 3))
        assertFalse(v1.get(1, 1))
        assertFalse(v1.get(7, 7))
        // Timing pattern
        assertTrue(v1.get(8, 6))
        assertFalse(v1.get(9, 6))
        // Mandatory dark module
        assertTrue(v1.get(8, 13))

        val v7 = QrStudioEngine.encode("A".repeat(145))
        assertEquals(7, v7.version)
        assertEquals(45, v7.size)
        assertTrue(v7.get(8, 4 * 7 + 9))
    }

    @Test
    fun `wifi and vcard builders roundtrip cleanly through payload parser`() {
        val wifi = QrStudioEngine.buildWifiPayload("Priva;Net", "Pass:123", "WPA", hidden = true)
        assertEquals("WIFI:T:WPA;S:Priva\\;Net;P:Pass\\:123;H:true;;", wifi)

        val parsedWifi = QrStudioEngine.parseQrPayload("WIFI:T:WPA;S:Office5G;P:secret99;;")
        assertEquals(QrPayloadKind.WIFI, parsedWifi.kind)
        assertEquals("Office5G", parsedWifi.details["الشبكة (SSID)"])
        assertEquals("secret99", parsedWifi.details["كلمة السر"])

        val vcard = QrStudioEngine.buildVCardPayload("Ahmed", "+201012345678", "a@b.com", "Studio")
        val parsedCard = QrStudioEngine.parseQrPayload(vcard)
        assertEquals(QrPayloadKind.VCARD, parsedCard.kind)
        assertEquals("Ahmed", parsedCard.details["الاسم"])
        assertEquals("+201012345678", parsedCard.details["الهاتف"])
    }
}
