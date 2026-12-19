package com.privagpt.mobile.features.widgets

import com.privagpt.mobile.core.perception.PrivacyRedactor
import com.privagpt.mobile.features.smartnotif.CapturedNotificationItem
import com.privagpt.mobile.features.smartnotif.SmartNotificationEngine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetAndOtpRedactionTest {

    @Test
    fun privacyRedactorAndSmartNotifRedactStandaloneAndPrefixOtpCodes() {
        val cases = listOf(
            "482910" to "482910",
            "G-918273" to "918273",
            "482910 هو رمز التحقق" to "482910",
            "123456 is your code" to "123456",
            "654321 is your verification code" to "654321",
            "رمز التحقق الخاص بك 774411" to "774411",
            "Your OTP is 998877" to "998877"
        )
        for ((input, secretDigits) in cases) {
            val (redacted, hit) = PrivacyRedactor.redactText(input)
            assertTrue("PrivacyRedactor must detect OTP in '$input'", hit)
            assertFalse("PrivacyRedactor must remove '$secretDigits' from '$input' (got '$redacted')", redacted.orEmpty().contains(secretDigits))

            val masked = SmartNotificationEngine.maskSensitiveDigits(input)
            assertFalse("SmartNotificationEngine must mask '$secretDigits' in '$input' (got '$masked')", masked.contains(secretDigits))
            assertTrue("SmartNotificationEngine.containsOtp must detect '$input'", SmartNotificationEngine.containsOtp(input))
        }

        // Benign year in sentence should not be redacted
        val (benignOut, benignHit) = PrivacyRedactor.redactText("Project milestone scheduled for 2026")
        assertFalse("Benign sentence year must not trigger OTP redaction", benignHit)
        assertTrue(benignOut.orEmpty().contains("2026"))
    }

    @Test
    fun smartNotificationDigestMarksAndMasksPrefixAndStandaloneOtp() {
        val items = listOf(
            CapturedNotificationItem(
                id = "otp1",
                packageName = "com.google.android.apps.messaging",
                appLabel = "Messages",
                title = "482910",
                body = "482910 هو رمز التحقق لحسابك",
                timestampMs = 1_000L
            ),
            CapturedNotificationItem(
                id = "otp2",
                packageName = "com.google.android.apps.messaging",
                appLabel = "Messages",
                title = "Security",
                body = "123456 is your code to sign in",
                timestampMs = 2_000L
            )
        )
        val digest = SmartNotificationEngine.analyzeNotifications(items, maskSensitive = true)
        assertTrue(digest.classified.all { it.containsSensitiveOtp })
        for (entry in digest.classified) {
            assertFalse(entry.item.title.contains("482910"))
            assertFalse(entry.maskedBody.contains("482910"))
            assertFalse(entry.maskedBody.contains("123456"))
        }
    }

    @Test
    fun dailyBriefWidgetLineContainsOnlyCountAndAppLabelWithoutTitleOrBody() {
        val line = WidgetDataHelper.formatDailyBriefAlertLine(
            count = 3,
            latestAppLabel = "Messages",
            noAlertsText = "No urgent alerts",
            formatWithCountAndApp = { count, app -> "🔔 $count • Latest: $app" }
        )
        assertTrue("Widget line must include notification count", line.contains("3"))
        assertTrue("Widget line must include app label", line.contains("Messages"))
        assertFalse("Widget line must never expose OTP or message text", line.contains("482910"))

        val emptyLine = WidgetDataHelper.formatDailyBriefAlertLine(
            count = 0,
            latestAppLabel = null,
            noAlertsText = "No urgent alerts",
            formatWithCountAndApp = { count, app -> "🔔 $count • Latest: $app" }
        )
        assertTrue(emptyLine == "No urgent alerts")
    }
}
