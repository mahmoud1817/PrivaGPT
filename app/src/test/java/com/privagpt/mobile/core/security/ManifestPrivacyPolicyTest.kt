package com.privagpt.mobile.core.security

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class ManifestPrivacyPolicyTest {
    private val android = "http://schemas.android.com/apk/res/android"
    private val source = listOf(File("src/main"), File("app/src/main")).first(File::isDirectory)
    private val protectedDomains = setOf("root", "file", "database", "sharedpref", "external",
        "device_root", "device_file", "device_database", "device_sharedpref")

    private fun read(path: String): Element = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    }.newDocumentBuilder().parse(File(source, path)).documentElement

    @Test
    fun networkConfigAndEndpointRulesAllowOnlyExactLoopbackCleartext() {
        val manifest = read("AndroidManifest.xml")
        val application = manifest.getElementsByTagName("application").item(0) as Element
        assertEquals("@xml/priva_network_security", application.getAttributeNS(android, "networkSecurityConfig"))
        assertFalse(application.getAttributeNS(android, "usesCleartextTraffic") == "true")

        val policy = read("res/xml/priva_network_security.xml")
        assertEquals("false", (policy.getElementsByTagName("base-config").item(0) as Element)
            .getAttribute("cleartextTrafficPermitted"))
        val exceptions = policy.getElementsByTagName("domain-config")
        assertEquals(1, exceptions.length)
        val rule = exceptions.item(0) as Element
        assertEquals("true", rule.getAttribute("cleartextTrafficPermitted"))
        val names = rule.getElementsByTagName("domain")
        val actual = (0 until names.length).map {
            val element = names.item(it) as Element
            assertFalse(element.getAttribute("includeSubdomains") == "true")
            element.textContent.trim()
        }.toSet()
        assertEquals(EndpointOriginPolicy.cleartextHosts, actual)
    }

    @Test
    fun noBroadMediaPermissionAndNoAppDataIncludedInAutomaticBackup() {
        val manifest = read("AndroidManifest.xml")
        val application = manifest.getElementsByTagName("application").item(0) as Element
        assertEquals("false", application.getAttributeNS(android, "allowBackup"))
        assertEquals("@xml/priva_backup_rules", application.getAttributeNS(android, "fullBackupContent"))
        assertEquals("@xml/priva_data_extraction_rules", application.getAttributeNS(android, "dataExtractionRules"))
        val permissions = manifest.getElementsByTagName("uses-permission")
        val names = (0 until permissions.length).map { (permissions.item(it) as Element).getAttributeNS(android, "name") }
        assertTrue(names.none { "EXTERNAL_STORAGE" in it || "READ_MEDIA" in it })

        val modern = read("res/xml/priva_data_extraction_rules.xml")
        listOf(
            read("res/xml/priva_backup_rules.xml"),
            modern.getElementsByTagName("cloud-backup").item(0) as Element,
            modern.getElementsByTagName("device-transfer").item(0) as Element
        ).forEach { rule ->
            val exclusions = rule.getElementsByTagName("exclude")
            assertEquals(protectedDomains.size, exclusions.length)
            assertEquals(0, rule.getElementsByTagName("include").length)
            assertEquals(protectedDomains, (0 until exclusions.length).map {
                val exclusion = exclusions.item(it) as Element
                assertEquals(".", exclusion.getAttribute("path"))
                exclusion.getAttribute("domain")
            }.toSet())
        }
    }

    @Test
    fun customAssistantActionsAreNamespacedWithApplicationIdPlaceholder() {
        val manifest = read("AndroidManifest.xml")
        val actions = manifest.getElementsByTagName("action")
        val actionNames = (0 until actions.length).map {
            (actions.item(it) as Element).getAttributeNS(android, "name")
        }
        assertTrue(actionNames.contains("\${applicationId}.ACTION_VOICE_ASSISTANT"))
        assertTrue(actionNames.contains("\${applicationId}.ACTION_GEMINI_SCREEN"))
        assertFalse(actionNames.contains("com.privagpt.mobile.ACTION_VOICE_ASSISTANT"))
        assertFalse(actionNames.contains("com.privagpt.mobile.ACTION_GEMINI_SCREEN"))
    }
}
