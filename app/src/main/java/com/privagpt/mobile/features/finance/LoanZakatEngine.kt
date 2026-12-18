package com.privagpt.mobile.features.finance

import kotlin.math.pow
import kotlin.math.round

data class LoanResult(
    val monthlyPayment: Double,
    val totalPayment: Double,
    val totalInterest: Double
)

data class ZakatResult(
    val pureGold24kGrams: Double,
    val goldMarketValue: Double,
    val netZakatableWealth: Double,
    val nisabValue: Double,
    val meetsNisab: Boolean,
    val zakatDue: Double
)

data class SavingsProjection(
    val totalContributed: Double,
    val interestEarned: Double,
    val finalBalance: Double
)

/** Pure Kotlin financial suite: Loan amortization, Zakat + Gold Nisab, and Compound Savings. */
object LoanZakatEngine {

    fun computeLoan(principal: Double, annualRatePct: Double, months: Int): LoanResult {
        val p = principal.coerceAtLeast(0.0)
        val n = months.coerceAtLeast(1)
        val r = (annualRatePct.coerceAtLeast(0.0) / 100.0) / 12.0
        val monthly = if (r <= 1e-12) {
            p / n
        } else {
            val factor = (1.0 + r).pow(n)
            p * (r * factor) / (factor - 1.0)
        }
        val total = monthly * n
        val interest = (total - p).coerceAtLeast(0.0)
        return LoanResult(round2(monthly), round2(total), round2(interest))
    }

    fun computeZakat(
        cashAndBank: Double,
        stocksOrTrade: Double,
        goldGrams: Double,
        goldKarat: Int,
        price24kPerGram: Double,
        shortTermDebts: Double
    ): ZakatResult {
        val safeKarat = goldKarat.coerceIn(10, 24)
        val pureGold = round2(goldGrams.coerceAtLeast(0.0) * (safeKarat / 24.0))
        val goldVal = round2(pureGold * price24kPerGram.coerceAtLeast(0.0))
        val gross = cashAndBank.coerceAtLeast(0.0) + stocksOrTrade.coerceAtLeast(0.0) + goldVal
        val net = round2((gross - shortTermDebts.coerceAtLeast(0.0)).coerceAtLeast(0.0))
        val nisabVal = round2(85.0 * price24kPerGram.coerceAtLeast(0.0))
        val eligible = nisabVal > 0.0 && net >= nisabVal
        val due = if (eligible) round2(net * 0.025) else 0.0
        return ZakatResult(
            pureGold24kGrams = pureGold,
            goldMarketValue = goldVal,
            netZakatableWealth = net,
            nisabValue = nisabVal,
            meetsNisab = eligible,
            zakatDue = due
        )
    }

    fun computeCompoundSavings(
        initialDeposit: Double,
        monthlyAddition: Double,
        annualReturnPct: Double,
        years: Int
    ): SavingsProjection {
        val start = initialDeposit.coerceAtLeast(0.0)
        val monthly = monthlyAddition.coerceAtLeast(0.0)
        val months = years.coerceIn(1, 50) * 12
        val monthlyRate = (annualReturnPct.coerceAtLeast(0.0) / 100.0) / 12.0

        var balance = start
        repeat(months) {
            balance = balance * (1.0 + monthlyRate) + monthly
        }
        val contributed = round2(start + monthly * months)
        val finalBal = round2(balance)
        return SavingsProjection(
            totalContributed = contributed,
            interestEarned = round2((finalBal - contributed).coerceAtLeast(0.0)),
            finalBalance = finalBal
        )
    }

    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
}
