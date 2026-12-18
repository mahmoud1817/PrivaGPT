package com.privagpt.mobile.features.finance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoanZakatEngineTest {

    @Test
    fun `computes loan amortization zakat nisab and compound savings accurately`() {
        val zeroInterest = LoanZakatEngine.computeLoan(12_000.0, 0.0, 12)
        assertEquals(1000.0, zeroInterest.monthlyPayment, 0.01)

        val withRate = LoanZakatEngine.computeLoan(100_000.0, 12.0, 12)
        assertEquals(8884.88, withRate.monthlyPayment, 0.5)

        val eligibleZakat = LoanZakatEngine.computeZakat(
            cashAndBank = 400_000.0,
            stocksOrTrade = 0.0,
            goldGrams = 24.0,
            goldKarat = 21,
            price24kPerGram = 4000.0,
            shortTermDebts = 20_000.0
        )
        assertEquals(21.0, eligibleZakat.pureGold24kGrams, 0.01)
        assertTrue(eligibleZakat.meetsNisab)
        assertTrue(eligibleZakat.zakatDue > 10_000.0)

        val belowNisab = LoanZakatEngine.computeZakat(10_000.0, 0.0, 0.0, 21, 4000.0, 0.0)
        assertFalse(belowNisab.meetsNisab)
        assertEquals(0.0, belowNisab.zakatDue, 0.01)

        val savings = LoanZakatEngine.computeCompoundSavings(10_000.0, 1_000.0, 12.0, 2)
        assertTrue(savings.finalBalance > savings.totalContributed)
    }
}
