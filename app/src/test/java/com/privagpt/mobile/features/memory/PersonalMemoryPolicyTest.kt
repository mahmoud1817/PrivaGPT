package com.privagpt.mobile.features.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PersonalMemoryPolicyTest {
    @Test fun trimsButPreservesUserAuthoredText() {
        assertEquals("ملاحظتي الأولى", PersonalMemoryPolicy.validText("  ملاحظتي الأولى \n"))
    }

    @Test fun rejectsBlankAndOversizedWithoutSilentlyTruncating() {
        assertNull(PersonalMemoryPolicy.validText("  \t"))
        assertNull(PersonalMemoryPolicy.validText("س".repeat(281)))
        assertEquals(280, PersonalMemoryPolicy.validText("س".repeat(280))?.length)
    }
}
