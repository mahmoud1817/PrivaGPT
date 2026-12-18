package com.privagpt.mobile.features.smartnotif

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartNotificationEngineTest {

    @Test
    fun `analyzeNotifications classifies demo burst into Urgent People Work and Noise buckets accurately`() {
        val summary = SmartNotificationEngine.analyzeNotifications(
            SmartNotificationEngine.sampleNotificationBurst(nowMs = 1_000_000L),
            maskSensitive = true
        )
        assertEquals(6, summary.totalCount)
        assertEquals(2, summary.urgentCount) // Talabat courier + Bank OTP
        assertEquals(1, summary.peopleCount) // WhatsApp Ahmed
        assertEquals(1, summary.workCount)   // Calendar
        assertEquals(2, summary.mutedNoiseCount) // MegaShop + DealsApp
        assertEquals(NotificationPriorityBucket.URGENT, summary.classified.first().bucket)
        assertEquals(NotificationPriorityBucket.NOISE, summary.classified.last().bucket)
    }

    @Test
    fun `analyzeNotifications masks OTP verification codes and sensitive tokens when maskSensitive is true`() {
        val burst = SmartNotificationEngine.sampleNotificationBurst(nowMs = 1_000_000L)
        val maskedSummary = SmartNotificationEngine.analyzeNotifications(burst, maskSensitive = true)
        val otpEntry = maskedSummary.classified.first { it.item.id == "n3" }
        assertTrue(otpEntry.containsSensitiveOtp)
        assertFalse(otpEntry.maskedBody.contains("492817"))
        assertTrue(otpEntry.maskedBody.contains("••••••"))

        val unmaskedSummary = SmartNotificationEngine.analyzeNotifications(burst, maskSensitive = false)
        val unmaskedEntry = unmaskedSummary.classified.first { it.item.id == "n3" }
        assertTrue(unmaskedEntry.containsSensitiveOtp)
        assertTrue(unmaskedEntry.maskedBody.contains("492817"))
    }

    @Test
    fun `analyzeNotifications prioritizes Urgent over Noise even if both keywords appear`() {
        val tricky = CapturedNotificationItem(
            id = "x1",
            packageName = "com.bank.app",
            appLabel = "Bank",
            title = "Security Alert",
            body = "Your OTP code is 123456 for special discount merchant",
            timestampMs = 5000L
        )
        val res = SmartNotificationEngine.analyzeNotifications(listOf(tricky), maskSensitive = true)
        assertEquals(NotificationPriorityBucket.URGENT, res.classified.first().bucket)
        assertFalse(res.classified.first().maskedBody.contains("123456"))
    }

    @Test
    fun `analyzeNotifications masks API keys and card numbers cleanly`() {
        val leak = CapturedNotificationItem(
            id = "s1",
            packageName = "com.notes.app",
            appLabel = "Notes",
            title = "Backup",
            body = "Key sk-1234567890abcdefghij and card 4532 1100 9988 7766",
            timestampMs = 5000L
        )
        val res = SmartNotificationEngine.analyzeNotifications(listOf(leak), maskSensitive = true)
        val entry = res.classified.first()
        assertTrue(entry.containsSensitiveOtp)
        assertFalse(entry.maskedBody.contains("sk-123456"))
        assertFalse(entry.maskedBody.contains("4532 1100"))
    }

    @Test
    fun `formatMarkdownDigest preserves OTP masking for safe Files storage`() {
        val summary = SmartNotificationEngine.analyzeNotifications(
            SmartNotificationEngine.sampleNotificationBurst(nowMs = 1_000_000L),
            maskSensitive = true
        )
        val md = SmartNotificationEngine.formatMarkdownDigest(summary, "2026-11-25 03:00")
        assertTrue(md.contains("# Smart Notifications Digest — 2026-11-25 03:00"))
        assertTrue(md.contains("Focus: 2 Urgent, 1 People, 1 Work (2 promos muted)"))
        assertFalse(md.contains("492817"))
    }

    @Test
    fun `analyzeNotifications handles empty notification list safely`() {
        val empty = SmartNotificationEngine.analyzeNotifications(emptyList())
        assertEquals(0, empty.totalCount)
        assertTrue(empty.classified.isEmpty())
        assertTrue(empty.headlineDigest.contains("No notifications"))
    }

    @Test
    fun masksOtpAndTokensInNotificationTitleAsWellAsBody() {
        val item = CapturedNotificationItem(
            id = "otp-title-1",
            packageName = "com.example.sms",
            appLabel = "Messages",
            title = "Your OTP code is 987654",
            body = "Backup key gsk_1234567890abcdefGHIJKL99",
            timestampMs = 10_000L
        )
        val summary = SmartNotificationEngine.analyzeNotifications(listOf(item), maskSensitive = true)
        val entry = summary.classified.single()
        assertFalse("OTP must not leak in classified title", entry.item.title.contains("987654"))
        assertFalse("Token must not leak in classified body", entry.maskedBody.contains("gsk_"))
        assertFalse("OTP must not leak in headlineDigest", summary.headlineDigest.contains("987654"))

        val md = SmartNotificationEngine.formatMarkdownDigest(summary, "2026-12-18 12:00")
        assertFalse("OTP must not leak in markdown digest", md.contains("987654"))
        assertFalse("Token must not leak in markdown digest", md.contains("gsk_"))
    }
}
