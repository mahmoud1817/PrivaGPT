package com.privagpt.mobile.features.assistanttrigger

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HardwareShortcutEngineTest {

    @Test
    fun `single volume press never triggers shortcut so normal volume works`() {
        val detector = DoublePressKeyDetector(windowMs = 400L)
        val res = detector.onKeyEvent(
            keyCode = KeyEvent.KEYCODE_VOLUME_UP,
            action = KeyEvent.ACTION_DOWN,
            eventTimeMs = 1000L,
            repeatCount = 0,
            volUpAction = ShortcutTargetAction.ASSISTANT_POPUP,
            volDownAction = ShortcutTargetAction.CIRCLE_TO_SEARCH,
            aiKeyAction = ShortcutTargetAction.ASSISTANT_POPUP
        )
        assertNull(res)
    }

    @Test
    fun `double volume up press within window triggers assigned action`() {
        val detector = DoublePressKeyDetector(windowMs = 400L)
        val first = detector.onKeyEvent(
            keyCode = KeyEvent.KEYCODE_VOLUME_UP,
            action = KeyEvent.ACTION_DOWN,
            eventTimeMs = 1000L,
            repeatCount = 0,
            volUpAction = ShortcutTargetAction.ASSISTANT_POPUP,
            volDownAction = ShortcutTargetAction.CIRCLE_TO_SEARCH,
            aiKeyAction = ShortcutTargetAction.ASSISTANT_POPUP
        )
        assertNull(first)

        val second = detector.onKeyEvent(
            keyCode = KeyEvent.KEYCODE_VOLUME_UP,
            action = KeyEvent.ACTION_DOWN,
            eventTimeMs = 1240L,
            repeatCount = 0,
            volUpAction = ShortcutTargetAction.ASSISTANT_POPUP,
            volDownAction = ShortcutTargetAction.CIRCLE_TO_SEARCH,
            aiKeyAction = ShortcutTargetAction.ASSISTANT_POPUP
        )
        assertEquals(ShortcutTargetAction.ASSISTANT_POPUP, second)

        // Third press must start a fresh double-press cycle rather than firing again
        val third = detector.onKeyEvent(
            keyCode = KeyEvent.KEYCODE_VOLUME_UP,
            action = KeyEvent.ACTION_DOWN,
            eventTimeMs = 1350L,
            repeatCount = 0,
            volUpAction = ShortcutTargetAction.ASSISTANT_POPUP,
            volDownAction = ShortcutTargetAction.CIRCLE_TO_SEARCH,
            aiKeyAction = ShortcutTargetAction.ASSISTANT_POPUP
        )
        assertNull(third)
    }

    @Test
    fun `long press repeat events and slow double taps are ignored`() {
        val detector = DoublePressKeyDetector(windowMs = 350L)
        assertNull(
            detector.onKeyEvent(
                KeyEvent.KEYCODE_VOLUME_DOWN,
                KeyEvent.ACTION_DOWN,
                1000L,
                0,
                ShortcutTargetAction.ASSISTANT_POPUP,
                ShortcutTargetAction.CIRCLE_TO_SEARCH,
                ShortcutTargetAction.ASSISTANT_POPUP
            )
        )
        // Long press repeat
        assertNull(
            detector.onKeyEvent(
                KeyEvent.KEYCODE_VOLUME_DOWN,
                KeyEvent.ACTION_DOWN,
                1100L,
                1,
                ShortcutTargetAction.ASSISTANT_POPUP,
                ShortcutTargetAction.CIRCLE_TO_SEARCH,
                ShortcutTargetAction.ASSISTANT_POPUP
            )
        )
        // Too late (after 350ms window)
        assertNull(
            detector.onKeyEvent(
                KeyEvent.KEYCODE_VOLUME_DOWN,
                KeyEvent.ACTION_DOWN,
                1500L,
                0,
                ShortcutTargetAction.ASSISTANT_POPUP,
                ShortcutTargetAction.CIRCLE_TO_SEARCH,
                ShortcutTargetAction.ASSISTANT_POPUP
            )
        )
    }

    @Test
    fun `dedicated hardware AI assist button triggers immediately`() {
        val detector = DoublePressKeyDetector(windowMs = 380L)
        val res = detector.onKeyEvent(
            keyCode = KeyEvent.KEYCODE_ASSIST,
            action = KeyEvent.ACTION_DOWN,
            eventTimeMs = 2000L,
            repeatCount = 0,
            volUpAction = ShortcutTargetAction.DISABLED,
            volDownAction = ShortcutTargetAction.DISABLED,
            aiKeyAction = ShortcutTargetAction.MAGIC_PORTAL
        )
        assertEquals(ShortcutTargetAction.MAGIC_PORTAL, res)
    }

    @Test
    fun `instant voice and gemini live screen shortcut actions resolve cleanly`() {
        assertEquals(
            ShortcutTargetAction.VOICE_ASSISTANT_INSTANT,
            ShortcutTargetAction.fromPref("voice_assistant_instant", ShortcutTargetAction.ASSISTANT_POPUP)
        )
        assertEquals(
            ShortcutTargetAction.SCREEN_GEMINI_LIVE,
            ShortcutTargetAction.fromPref("SCREEN_GEMINI_LIVE", ShortcutTargetAction.ASSISTANT_POPUP)
        )
        val detector = DoublePressKeyDetector(windowMs = 380L)
        detector.onKeyEvent(
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.ACTION_DOWN, 100L, 0,
            ShortcutTargetAction.VOICE_ASSISTANT_INSTANT, ShortcutTargetAction.CIRCLE_TO_SEARCH, ShortcutTargetAction.SCREEN_GEMINI_LIVE
        )
        val fired = detector.onKeyEvent(
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.ACTION_DOWN, 250L, 0,
            ShortcutTargetAction.VOICE_ASSISTANT_INSTANT, ShortcutTargetAction.CIRCLE_TO_SEARCH, ShortcutTargetAction.SCREEN_GEMINI_LIVE
        )
        assertEquals(ShortcutTargetAction.VOICE_ASSISTANT_INSTANT, fired)
    }

    @Test
    fun `master pause suppresses AI and volume events without retaining a pending press`() {
        val detector = DoublePressKeyDetector(windowMs = 400L)
        fun key(code: Int, ms: Long, enabled: Boolean = true) = detector.onKeyEvent(
            code, KeyEvent.ACTION_DOWN, ms, 0,
            ShortcutTargetAction.ASSISTANT_POPUP, ShortcutTargetAction.CIRCLE_TO_SEARCH,
            ShortcutTargetAction.MAGIC_PORTAL, shortcutsEnabled = enabled
        )
        assertNull(key(KeyEvent.KEYCODE_VOLUME_UP, 1000L))
        assertNull(key(KeyEvent.KEYCODE_VOLUME_UP, 1150L, false))
        assertNull(key(KeyEvent.KEYCODE_ASSIST, 1220L, false))
        assertNull(key(KeyEvent.KEYCODE_VOLUME_UP, 1300L))
        assertEquals(ShortcutTargetAction.ASSISTANT_POPUP, key(KeyEvent.KEYCODE_VOLUME_UP, 1440L))
        assertEquals(ShortcutTargetAction.MAGIC_PORTAL, key(KeyEvent.KEYCODE_ASSIST, 1600L))
    }

    @Test
    fun `pause rejects system popup entry but preserves private manual entry`() {
        assertEquals(false, AssistantShortcutPolicy.permitsPopup(false, false))
        assertEquals(true, AssistantShortcutPolicy.permitsPopup(false, true))
        assertEquals(true, AssistantShortcutPolicy.permitsPopup(true, false))
    }
}
