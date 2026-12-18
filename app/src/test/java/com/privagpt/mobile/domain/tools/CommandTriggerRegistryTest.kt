package com.privagpt.mobile.domain.tools

import com.privagpt.mobile.ai.orchestrator.ActionIntentClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandTriggerRegistryTest {

    @Test
    fun `custom Arabic and English rules match bare and verb-prefixed prompts`() {
        val custom = CommandTriggerRegistry.DEFAULT_RULES + CommandTriggerRule(
            id = "custom_notes_app",
            labelAr = "نوشن",
            labelEn = "Notion",
            triggers = listOf("نوشن", "ملاحظاتي", "notion"),
            targetType = TriggerTargetType.APP,
            targetValue = "notion.id",
            enabled = true,
            isDefault = false
        )

        val bare = CommandTriggerRegistry.matchCommand("نوشن", custom)
        assertNotNull(bare)
        assertEquals("notion.id", bare?.targetValue)

        val prefixed = CommandTriggerRegistry.matchCommand("ممكن تفتحلي تطبيق نوشن لو سمحت؟", custom)
        assertNotNull(prefixed)
        assertEquals("notion.id", prefixed?.targetValue)

        val taskRule = CommandTriggerRegistry.matchCommand("شغل الترجمة الحية", custom)
        assertNotNull(taskRule)
        assertEquals(CommandTriggerRegistry.TASK_LIVE_SUBTITLES, taskRule?.targetValue)
    }

    @Test
    fun `disabled rules and explanatory questions do not trigger`() {
        val rules = CommandTriggerRegistry.DEFAULT_RULES.map { rule ->
            if (rule.targetValue == CommandTriggerRegistry.TASK_CIRCLE_BUBBLE) {
                rule.copy(enabled = false)
            } else {
                rule
            }
        }
        assertNull(CommandTriggerRegistry.matchCommand("شغل سيركل سيرش", rules))
        assertNull(CommandTriggerRegistry.matchCommand("ما هو سيركل سيرش", CommandTriggerRegistry.DEFAULT_RULES))
        assertNull(CommandTriggerRegistry.matchCommand("how to use live subtitles", CommandTriggerRegistry.DEFAULT_RULES))
    }

    @Test
    fun `ActionIntentClassifier routes assistant tasks and custom app rules deterministically`() {
        val circleCall = ActionIntentClassifier.tryFastDeterministicRoute("سيركل سيرش")
        assertNotNull(circleCall)
        assertEquals("launch_app", circleCall?.tool)
        assertEquals(CommandTriggerRegistry.TASK_CIRCLE_BUBBLE, circleCall?.args?.get("packageName"))

        val customRules = CommandTriggerRegistry.DEFAULT_RULES + CommandTriggerRule(
            id = "custom_spotify",
            labelAr = "سبوتيفاي",
            labelEn = "Spotify",
            triggers = listOf("المزيكا", "سبوتيفاي"),
            targetType = TriggerTargetType.APP,
            targetValue = "com.spotify.music",
            enabled = true,
            isDefault = false
        )
        val routed = ActionIntentClassifier.tryFastDeterministicRoute("افتح المزيكا", customRules)
        assertEquals("launch_app", routed?.tool)
        assertEquals("com.spotify.music", routed?.args?.get("packageName"))
        assertTrue(CommandTriggerRegistry.appAliasesMap(customRules).containsKey("سبوتيفاي"))
    }

    @Test
    fun `multiline paste accepts 500 phrases and deduplicates normalized variants`() {
        val aliases = CommandTriggerRegistry.parseTriggersInput((1..510).joinToString("\r\n") { "أمر $it" })
        assertEquals(500, aliases.size)
        assertEquals(listOf("الأوامر", "openvpn"), CommandTriggerRegistry.parseTriggersInput("الأوامر، الاوامر; openvpn"))
        val task = CommandTriggerRule("custom_many", "أوامر", "Many", aliases, TriggerTargetType.TASK, "settings:display")
        assertEquals(task, CommandTriggerRegistry.matchCommand("أمر 500", listOf(task)))
        assertNull(CommandTriggerRegistry.matchCommand("أمر 501", listOf(task)))
    }

    @Test
    fun `custom alias overrides defaults without giving an arbitrary winner to conflicting entries`() {
        val baseline = CommandTriggerRule(
            "base", "مذكرات", "Notes", listOf("مذكرات"), TriggerTargetType.APP, "first.demo", isDefault = true
        )
        val override = baseline.copy(id = "override", targetValue = "second.demo", isDefault = false)
        assertEquals(override, CommandTriggerRegistry.matchCommand("افتح مذكرات يا اسطى", listOf(baseline, override)))
        assertEquals("second.demo", CommandTriggerRegistry.appAliasesMap(listOf(override, baseline))["مذكرات"])
        val duplicate = override.copy(id = "duplicate", targetValue = "third.demo")
        assertEquals(listOf("مذكرات"), CommandTriggerRegistry.conflictingTriggers(duplicate, listOf(override)))
        assertNull(CommandTriggerRegistry.matchCommand("مذكرات", listOf(baseline, override, duplicate)))
        assertTrue(CommandTriggerRegistry.appAliasesMap(listOf(override, duplicate, baseline)).isEmpty())
    }
}
