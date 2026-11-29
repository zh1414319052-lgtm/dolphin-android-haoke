// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Guards the Simplified Chinese resources added by the Haoke build against format drift. */
class LocalizedResourcesTest {
    private val placeholder = Regex("""%(?:\d+\$)?[-#+0,(]*\d*(?:\.\d+)?[a-zA-Z]""")

    private fun strings(path: String): Map<String, String> {
        val file = File(path)
        assertTrue(file.absolutePath, file.isFile)
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        return (0 until nodes.length).associate {
            val e = nodes.item(it) as Element
            e.getAttribute("name") to e.textContent
        }
    }

    @Test
    fun chineseStringsMatchDefaultNamesAndPlaceholders() {
        val base = strings("src/main/res/values/strings.xml")
        val zh = strings("src/main/res/values-zh/strings.xml")
        assertTrue("translated: ${zh.size}", zh.size >= base.size - 20)
        for ((name, text) in zh) {
            val source = base[name]
            assertTrue("unknown string $name", source != null)
            assertEquals(name, placeholder.findAll(source!!).map { it.value }.sorted().toList(),
                placeholder.findAll(text).map { it.value }.sorted().toList())
        }
        for (name in listOf("app_name", "app_name_qa", "settings", "about_haoke_tools")) {
            assertTrue("missing zh $name", zh.containsKey(name))
        }
    }

    @Test
    fun traditionalChineseSystemsGetTheChineseLauncherName() {
        val hant = strings("src/main/res/values-b+zh+Hant/strings.xml")
        val zh = strings("src/main/res/values-zh/strings.xml")
        assertEquals(zh["app_name"], hant["app_name"])
        assertEquals(zh["app_name_qa"], hant["app_name_qa"])
    }
}
