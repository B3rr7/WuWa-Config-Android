package com.wuwaconfig.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Guards the package-visibility declarations the self-updater depends on.
 *
 * On API 30+ resolveActivity() is filtered by `<queries>`, and
 * com.android.settings is not force-queryable. Dropping these entries brought
 * back the OTA failure where the app claimed no install-permission screen
 * existed (or skipped the all-files access screen on first run).
 */
class AndroidManifestQueriesTest {
    private fun manifestFile(): File {
        var dir: File? = File(".").absoluteFile
        val tried = mutableListOf<String>()
        while (dir != null) {
            val direct = File(dir, "app/src/main/AndroidManifest.xml")
            tried += direct.path
            if (direct.isFile) return direct
            val fromModule = File(dir, "src/main/AndroidManifest.xml")
            tried += fromModule.path
            if (fromModule.isFile) return fromModule
            dir = dir.parentFile
        }
        error(
            "AndroidManifest.xml not found walking up from user.dir=${System.getProperty("user.dir")}. " +
                "Tried:\n  " + tried.joinToString("\n  "),
        )
    }

    private fun queryIntents(): List<Element> {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val document = factory.newDocumentBuilder().parse(manifestFile())
        val queriesNodes = document.getElementsByTagName("queries")
        assertEquals("expected exactly one <queries> element", 1, queriesNodes.length)
        val queries = queriesNodes.item(0) as Element
        val intentNodes = queries.getElementsByTagName("intent")
        return (0 until intentNodes.length).map { intentNodes.item(it) as Element }
    }

    private fun Element.androidAttr(name: String): String = getAttributeNS(ANDROID_NS, name).ifEmpty { getAttribute("android:$name") }

    private fun Element.actionName(): String? {
        val actions = getElementsByTagName("action")
        if (actions.length == 0) return null
        return (actions.item(0) as Element).androidAttr("name")
    }

    private fun Element.dataValues(attribute: String): Set<String> {
        val data = getElementsByTagName("data")
        return (0 until data.length)
            .map { (data.item(it) as Element).androidAttr(attribute) }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    @Test
    fun `install permission Settings screen is declared for package visibility`() {
        val entry =
            queryIntents().firstOrNull {
                it.actionName() == "android.settings.MANAGE_UNKNOWN_APP_SOURCES"
            }
        assertNotNull("missing MANAGE_UNKNOWN_APP_SOURCES <queries> intent", entry)
        assertEquals(setOf("package"), entry!!.dataValues("scheme"))
    }

    @Test
    fun `all files access Settings screen is declared for package visibility`() {
        val entry =
            queryIntents().firstOrNull {
                it.actionName() == "android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION"
            }
        assertNotNull("missing MANAGE_APP_ALL_FILES_ACCESS_PERMISSION <queries> intent", entry)
        assertEquals(setOf("package"), entry!!.dataValues("scheme"))
    }

    @Test
    fun `system package installer stays visible to the update flow`() {
        val entry =
            queryIntents().firstOrNull {
                it.actionName() == "android.intent.action.VIEW"
            }
        assertNotNull("missing package-installer ACTION_VIEW <queries> intent", entry)
        assertTrue(
            "package-installer query must match the APK MIME type",
            "application/vnd.android.package-archive" in entry!!.dataValues("mimeType"),
        )
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }
}
