package com.privagpt.mobile.features.directchat

import org.junit.Assert.assertEquals
import org.junit.Test

class FormalArabicDirectChatCopyTest {
    @Test fun formalArabicExamplesInTheInterfaceAreAcceptedByTheExistingParser() {
        val message = DirectChatEngine.parseNaturalCommand("أرسل رسالة إلى محمود: أنا في الطريق")
        assertEquals("محمود", message?.recipientQuery)
        assertEquals("أنا في الطريق", message?.messageBody)
        assertEquals(null, message?.delayMinutes)

        val scheduled = DirectChatEngine.parseNaturalCommand("أرسل إلى أحمد بعد ١٥ دقيقة، وصلتُ")
        assertEquals("أحمد", scheduled?.recipientQuery)
        assertEquals("وصلتُ", scheduled?.messageBody)
        assertEquals(15, scheduled?.delayMinutes)
    }
}
