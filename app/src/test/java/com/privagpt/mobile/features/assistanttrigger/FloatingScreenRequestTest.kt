package com.privagpt.mobile.features.assistanttrigger

import com.privagpt.mobile.core.perception.PrivacyRedactor
import com.privagpt.mobile.core.perception.ScreenNode
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.core.perception.ScreenSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingScreenRequestTest {
    @Test fun explicitEgyptianArabicAndEnglishScreenTurnsRouteConsistently() {
        assertEquals(FloatingScreenRequest.READ, FloatingScreenRequest.infer("اقرأ الشَّاشة"))
        assertEquals(FloatingScreenRequest.TRANSLATE, FloatingScreenRequest.infer("ممكن تترجم؟ ترجمة الشاشة للفرنساوي"))
        assertEquals(FloatingScreenRequest.QUESTION, FloatingScreenRequest.infer("بص على الشاشة وقولي المكتوب"))
        assertEquals(FloatingScreenRequest.QUESTION, FloatingScreenRequest.infer("What's on screen?"))
        assertEquals(FloatingScreenRequest.TRANSLATE, FloatingScreenRequest.infer("Translate my screen into French"))
        assertEquals(FloatingScreenRequest.ACTIONS, FloatingScreenRequest.infer("اضغط على الزر في الشاشة"))
    }

    @Test fun ordinarySettingsAndNegatedTurnsDoNotAttachScreen() {
        for (input in listOf("الشاشة كبيرة", "ارفع سطوع الشاشة", "اقفل الشاشة", "سلام عليكم", "ترجم كلمة الشاشة إلى الإنجليزية",
            "من غير قراءة الشاشة، اشرح الخبر", "ماتترجمش الشاشة", "لا تقرأ الشاشة", "Don't read the screen")) {
            assertNull(input, FloatingScreenRequest.infer(input))
        }
        assertTrue(FloatingScreenRequest.declinesScreen("متقراش الشاشة"))
        assertTrue(FloatingScreenRequest.declinesScreen("Do not translate the screen"))
        assertFalse(FloatingScreenRequest.declinesScreen("ممكن تترجم الشاشة؟"))
    }

    @Test fun onlyExactSimpleScrollCommandsCanMoveTheForegroundWindow() {
        assertEquals(true, FloatingScreenRequest.scrollDirection("مرّر الشاشة لأسفل"))
        assertEquals(false, FloatingScreenRequest.scrollDirection("اسحب الشاشة لأعلى"))
        assertEquals(false, FloatingScreenRequest.scrollDirection("Scroll the screen up"))
        assertNull(FloatingScreenRequest.scrollDirection("مرّر الشاشة لأسفل وافتح الرابط"))
        assertNull(FloatingScreenRequest.scrollDirection("لا تمرّر الشاشة لأسفل"))
        assertNull(FloatingScreenRequest.scrollDirection("اضغط على الزر في الشاشة"))
    }

    @Test fun freshVerifiedPayloadNeverContainsEditableOrSensitiveOrImageData() {
        val original = ScreenSnapshot(
            pkg = "sample.app", title = "private title", ts = 1, extractionMs = 2,
            source = ScreenSource.ASSIST_STRUCTURE, screenshotPath = "old.png", verifiedWindows = true,
            nodes = listOf(
                ScreenNode(text = "رصيد", center = listOf(1, 2), id = "title", clickable = true),
                ScreenNode(text = "رصيد", center = emptyList()),
                ScreenNode(text = "typed secret", editable = true, center = emptyList()),
                ScreenNode(text = "password", isPassword = true, center = emptyList()),
                ScreenNode(text = PrivacyRedactor.REDACTED_TOKEN, center = emptyList()),
                ScreenNode(desc = "القائمة", center = emptyList())
            ) + (1..30).map { ScreenNode(text = "عنصر $it", center = emptyList()) }
        )
        val clean = requireNotNull(FloatingScreenText.sanitize(original, "owner"))
        assertEquals(24, clean.nodes.size)
        assertEquals(ScreenNode(text = "رصيد", center = emptyList()), clean.nodes[0])
        assertEquals(ScreenNode(text = "القائمة", center = emptyList()), clean.nodes[1])
        assertEquals("", clean.title)
        assertNull(clean.screenshotPath)
        assertNull(FloatingScreenText.sanitize(original.copy(verifiedWindows = false), "owner"))
        assertNull(FloatingScreenText.sanitize(original.copy(source = ScreenSource.SHIZUKU_UI_DUMP), "owner"))
        assertNull(FloatingScreenText.sanitize(original.copy(pkg = "owner"), "owner"))
        assertNull(FloatingScreenText.sanitize(original.copy(pkg = "com.android.systemui"), "owner"))
        assertNull(FloatingScreenText.sanitize(original.copy(blockedApp = true), "owner"))
        assertNull(FloatingScreenText.sanitize(original.copy(nodes = original.nodes.slice(2..4)), "owner"))
    }
}
