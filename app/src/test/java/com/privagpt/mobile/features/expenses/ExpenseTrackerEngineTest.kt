package com.privagpt.mobile.features.expenses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ExpenseTrackerEngineTest {

    @Test
    fun `parses arabic and english expenses and categorizes automatically`() {
        val coffee = ExpenseTrackerEngine.parseQuickExpense("قهوة ٨٥ جنيه", 100L)
        assertNotNull(coffee)
        assertEquals(85.0, coffee!!.amount, 0.01)
        assertEquals("EGP", coffee.currency)
        assertEquals(ExpenseCategory.FOOD, coffee.category)

        val ride = ExpenseTrackerEngine.parseQuickExpense("Uber 140 USD", 200L)
        assertNotNull(ride)
        assertEquals(140.0, ride!!.amount, 0.01)
        assertEquals("USD", ride.currency)
        assertEquals(ExpenseCategory.TRANSPORT, ride.category)

        assertNull(ExpenseTrackerEngine.parseQuickExpense("no number here", 300L))
    }

    @Test
    fun `computes split bill and roundtrips JSON accurately`() {
        val split = ExpenseTrackerEngine.computeSplitBill(subtotal = 1000.0, taxPercent = 14.0, servicePercent = 12.0, people = 4)
        assertEquals(1260.0, split.total, 0.01)
        assertEquals(315.0, split.perPerson, 0.01)

        val item = ExpenseTrackerEngine.parseQuickExpense("كتاب الخوارزميات 320", 500L)!!
        val restored = ExpenseTrackerEngine.decodeList(ExpenseTrackerEngine.encodeList(listOf(item)))
        assertEquals(1, restored.size)
        assertEquals(ExpenseCategory.STUDY, restored.first().category)
    }
}
