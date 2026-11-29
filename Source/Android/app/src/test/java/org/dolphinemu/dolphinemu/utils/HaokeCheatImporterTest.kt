// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class HaokeCheatImporterTest {

    @Test
    fun parsesStandardDolphinIniGeckoAndArWithEnabledFlags() {
        val ini = """
            [Core]
            CPUThread = True

            [Gecko]
            ${'$'}无限生命 [浩科测试]
            *锁定体力满值
            04123456 3F800000
            0412345A 42C80000

            ${'$'}金币不减
            04200000 000F423F

            [Gecko_Enabled]
            ${'$'}无限生命

            [ActionReplay]
            ${'$'}解锁全关卡
            04300010 00000001
        """.trimIndent()

        val result = HaokeCheatImporter.parse(ini)
        assertEquals(3, result.cheats.size)

        val first = result.cheats[0]
        assertEquals(HaokeCheatImporter.CheatType.GECKO, first.type)
        assertEquals("无限生命", first.name)
        assertEquals("浩科测试", first.creator)
        assertEquals("锁定体力满值", first.notes)
        assertEquals("04123456 3F800000\n0412345A 42C80000", first.code)
        assertTrue(first.enabledByDefault)

        val second = result.cheats[1]
        assertEquals("金币不减", second.name)
        assertFalse(second.enabledByDefault)

        val third = result.cheats[2]
        assertEquals(HaokeCheatImporter.CheatType.ACTION_REPLAY, third.type)
        assertEquals("解锁全关卡", third.name)
        assertEquals("04300010 00000001", third.code)
    }

    @Test
    fun parsesChineseForumTxtFormatsAndDeduplicates() {
        val txt = """
            # 中文贴吧分享金手指
            [全武器解锁]
            04abcdef　12345678 // 行尾注释
            04112233-44556677

            无限弹药
            0499887766554433

            [全武器解锁]
            04ABCDEF 12345678
            04112233 44556677
        """.trimIndent()

        val result = HaokeCheatImporter.parse(txt, HaokeCheatImporter.CheatType.GECKO)
        assertEquals(2, result.cheats.size)
        assertEquals("全武器解锁", result.cheats[0].name)
        assertEquals("04ABCDEF 12345678\n04112233 44556677", result.cheats[0].code)
        assertEquals("无限弹药", result.cheats[1].name)
        assertEquals("04998877 66554433", result.cheats[1].code)
    }

    @Test
    fun decodesUtf8BomAndGbkEncodedChineseFiles() {
        val sample = "\$无限血量\n04123456 3F800000"
        val utf8BomBytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            sample.toByteArray(Charsets.UTF_8)
        assertEquals(sample, HaokeCheatImporter.decodeBytes(utf8BomBytes))

        val gbkBytes = sample.toByteArray(Charset.forName("GBK"))
        val decoded = HaokeCheatImporter.decodeBytes(gbkBytes)
        val parsed = HaokeCheatImporter.parse(decoded)
        assertEquals(1, parsed.cheats.size)
        assertEquals("无限血量", parsed.cheats[0].name)
    }
}
