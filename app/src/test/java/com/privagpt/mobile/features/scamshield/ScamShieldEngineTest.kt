package com.privagpt.mobile.features.scamshield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScamShieldEngineTest {

    @Test
    fun `detects phishing sms with risky tld and arabic urgency`() {
        val res = ScamShieldEngine.analyze(
            "تم إيقاف حسابك البنكي! ارسل كود التحقق الآن عبر http://paypa1-verify.xyz/login"
        )
        assertEquals(ScamVerdict.DANGEROUS, res.verdict)
        assertTrue(res.riskScore >= 60)
        assertTrue(res.hosts.contains("paypa1-verify.xyz"))
    }

    @Test
    fun `detects ip spoofing punycode and @ credential abuse`() {
        val puny = ScamShieldEngine.analyze("https://xn--80ak6aa92e.com/signin")
        assertTrue(puny.riskScore >= 35)

        val credTrick = ScamShieldEngine.analyze("https://google.com@192.168.10.2/bank")
        assertEquals(ScamVerdict.DANGEROUS, credTrick.verdict)
    }

    @Test
    fun `safe conversation yields SAFE verdict`() {
        val res = ScamShieldEngine.analyze("Meeting moved to 3pm tomorrow https://developer.android.com/docs")
        assertEquals(ScamVerdict.SAFE, res.verdict)
        assertEquals(0, res.riskScore)
    }
}
