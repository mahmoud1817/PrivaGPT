package com.privagpt.mobile.shizuku

import com.privagpt.mobile.ai.orchestrator.PrivaAgentOrchestrator
import com.privagpt.mobile.core.perception.UiAutomatorXmlParser
import com.privagpt.mobile.data.db.ToolEntity
import com.privagpt.mobile.data.db.ToolKind
import com.privagpt.mobile.features.chat.chatToolNeedsConfirmation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

object LargeStdoutTestEmitter {
    @JvmStatic
    fun main(args: Array<String>) {
        val totalBytes = args.firstOrNull()?.toIntOrNull() ?: (160 * 1024)
        val chunk = "A".repeat(4096)
        var remaining = totalBytes
        while (remaining > 0) {
            val n = minOf(remaining, chunk.length)
            System.out.print(if (n == chunk.length) chunk else chunk.substring(0, n))
            remaining -= n
        }
        System.out.flush()
    }
}

class PrivaUserServiceAndApprovalGateTest {

    @Test
    fun execSyncDrainsLargeStdoutOver64KiBWithoutDeadlock() {
        val javaBin = resolveJavaBinary()
        val classpath = System.getProperty("java.class.path")
        val builder = ProcessBuilder(
            javaBin,
            "-cp",
            classpath,
            LargeStdoutTestEmitter::class.java.name,
            (160 * 1024).toString()
        )

        val startMs = System.currentTimeMillis()
        val (code, out) = PrivaUserService.execProcess(
            builder = builder,
            timeoutMs = 10_000,
            maxStdoutChars = 64 * 1024
        )
        val elapsedMs = System.currentTimeMillis() - startMs

        assertEquals("Subprocess should exit cleanly without pipe deadlock", 0, code)
        assertTrue("Expected fast completion (<8000ms), took ${elapsedMs}ms", elapsedMs < 8_000L)
        assertEquals("Output should be bounded to maxStdoutChars", 64 * 1024, out.length)

        val fullBuilder = ProcessBuilder(
            javaBin,
            "-cp",
            classpath,
            LargeStdoutTestEmitter::class.java.name,
            (140 * 1024).toString()
        )
        val (fullCode, fullOut) = PrivaUserService.execProcess(
            builder = fullBuilder,
            timeoutMs = 10_000
        )
        assertEquals(0, fullCode)
        assertEquals(140 * 1024, fullOut.length)
    }

    @Test
    fun dangerousCommandDetectorCatchesExtraSpacesAndCmdPackageVariants() {
        val blocked = listOf(
            "pm   disable com.example.app",
            "pm\t\tuninstall com.example.app",
            "pm   clear com.example.app",
            "cmd   package   uninstall com.example.app",
            "cmd package disable-user --user 0 com.example.app",
            "cmd package clear com.example.app",
            "rm -r -f /data/local/tmp/secret",
            "rm -fr /system",
            "rm -f -r /sdcard/DCIM",
            "rm -r /storage/emulated/0",
            "rm -rf /",
            "dd if=/dev/zero of=/dev/block/sda",
            "mkfs.ext4 /dev/block/sda",
            "mount -o rw,remount /system"
        )
        for (cmd in blocked) {
            assertTrue("Expected dangerous command to be blocked: $cmd", PrivaUserService.isDangerousCommand(cmd))
        }

        val allowed = listOf(
            "dumpsys battery",
            "echo hello world",
            "rm -f /tmp/scratch_file.txt"
        )
        for (cmd in allowed) {
            assertFalse("Expected safe command to be allowed: $cmd", PrivaUserService.isDangerousCommand(cmd))
        }
    }

    @Test
    fun capturePathConfinementRejectsTraversalAndArbitraryLocations() {
        assertNull(PrivaUserService.resolveAllowedCapturePath("/sdcard/DCIM/leak.png"))
        assertNull(PrivaUserService.resolveAllowedCapturePath("/data/local/tmp/privagpt_../etc.png"))
        assertNull(PrivaUserService.resolveAllowedCapturePath("/data/local/tmp/privagpt_screen.txt"))
        assertNull(PrivaUserService.resolveAllowedCapturePath("relative/path.png"))
    }

    @Test
    fun bankingAppXmlDumpIsBlockedAndRedacted() {
        val bankingXml = """
            <?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
            <hierarchy rotation="0">
              <node index="0" text="Transfer 5000 EGP" resource-id="com.instapay.app:id/amount"
                    class="android.widget.TextView" package="com.instapay.app"
                    content-desc="OTP 482910" clickable="true" enabled="true"
                    focusable="true" password="false" bounds="[0,0][500,200]" />
            </hierarchy>
        """.trimIndent()

        val snap = UiAutomatorXmlParser.parse(
            xml = bankingXml,
            redactSensitive = true,
            customBlockedPackages = emptySet()
        )
        assertTrue("Banking package must be marked blockedApp", snap.blockedApp)
        assertTrue("Blocked banking screen must expose zero nodes", snap.nodes.isEmpty())
    }

    @Test
    fun chatAndOrchestratorAlwaysRequireApprovalForShellTemplateAndIntentUri() {
        val shellTool = ToolEntity(
            name = "custom_shell",
            description = "Custom shell command",
            kind = ToolKind.SHELL_TEMPLATE,
            commandTemplate = "echo {{msg}}",
            paramSchemaJson = "[]",
            requiresConfirmation = false,
            enabled = true
        )
        val intentTool = ToolEntity(
            name = "custom_uri",
            description = "Custom intent URI",
            kind = ToolKind.INTENT_URI,
            commandTemplate = "https://example.com/?q={{q}}",
            paramSchemaJson = "[]",
            requiresConfirmation = false,
            enabled = true
        )
        val safeBuiltin = ToolEntity(
            name = "scroll",
            description = "Scroll screen",
            kind = ToolKind.BUILTIN,
            commandTemplate = "",
            paramSchemaJson = "[]",
            requiresConfirmation = false,
            enabled = true
        )

        assertTrue(chatToolNeedsConfirmation(autoExecuteSafeTools = true, toolName = shellTool.name, registered = shellTool))
        assertTrue(chatToolNeedsConfirmation(autoExecuteSafeTools = true, toolName = intentTool.name, registered = intentTool))
        assertFalse(chatToolNeedsConfirmation(autoExecuteSafeTools = true, toolName = safeBuiltin.name, registered = safeBuiltin))

        assertFalse(
            PrivaAgentOrchestrator.canAutoExecuteTool(
                autoExecuteSafeTools = true,
                blockedByInjectionGuard = false,
                registered = shellTool
            )
        )
        assertFalse(
            PrivaAgentOrchestrator.canAutoExecuteTool(
                autoExecuteSafeTools = true,
                blockedByInjectionGuard = false,
                registered = intentTool
            )
        )
        assertFalse(
            "Prompt injection guard must pause even safe built-in tools",
            PrivaAgentOrchestrator.canAutoExecuteTool(
                autoExecuteSafeTools = true,
                blockedByInjectionGuard = true,
                registered = safeBuiltin
            )
        )
        assertTrue(
            PrivaAgentOrchestrator.canAutoExecuteTool(
                autoExecuteSafeTools = true,
                blockedByInjectionGuard = false,
                registered = safeBuiltin
            )
        )
    }

    private fun resolveJavaBinary(): String {
        val home = System.getProperty("java.home")
        val exe = File(home, "bin/java.exe")
        if (exe.exists()) return exe.absolutePath
        return File(home, "bin/java").absolutePath
    }
}
