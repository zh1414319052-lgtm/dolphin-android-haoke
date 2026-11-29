// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * 浩科版中文/通用金手指解析器（纯 Kotlin，可直接在 JVM 单元测试）。
 *
 * 支持格式：
 * 1. 标准 Dolphin GameINI 段落：[Gecko] / [ActionReplay] / [Gecko_Enabled] / [ActionReplay_Enabled]
 * 2. $金手指名称 或 $金手指名称 [作者] + *备注 + 8位HEX 8位HEX
 * 3. 国内常见 TXT 分享格式：[金手指名] 或 纯文本标题行 + 8位HEX 8位HEX（兼容全角空格、制表符、行尾注释）
 * 4. 自动识别 UTF-8（带/不带 BOM）与 GB18030/GBK 编码
 */
object HaokeCheatImporter {
    enum class CheatType {
        GECKO,
        ACTION_REPLAY
    }

    data class ParsedCheat(
        val type: CheatType,
        val name: String,
        val creator: String,
        val notes: String,
        val code: String,
        val enabledByDefault: Boolean = false
    )

    data class ParseResult(
        val cheats: List<ParsedCheat>,
        val ignoredLines: Int
    )

    private val HEX_PAIR_REGEX =
        Regex("^([0-9A-Fa-f]{8})[\\s\\-:,]+([0-9A-Fa-f]{8})(?:\\s*(?://|#|;|\\*).*)?$")
    private val HEX_COMPACT_16_REGEX =
        Regex("^([0-9A-Fa-f]{8})([0-9A-Fa-f]{8})(?:\\s*(?://|#|;|\\*).*)?$")
    private val HEADER_CREATOR_REGEX = Regex("^(.*?)\\s*\\[([^\\]]+)]\\s*$")

    fun decodeBytes(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        // Strip UTF-8 BOM if present
        val offset = if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) 3 else 0

        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
        } catch (_: CharacterCodingException) {
            val gbk = try {
                Charset.forName("GB18030")
            } catch (_: Throwable) {
                try {
                    Charset.forName("GBK")
                } catch (_: Throwable) {
                    Charsets.UTF_8
                }
            }
            String(bytes, offset, bytes.size - offset, gbk)
        }
    }

    fun parse(
        rawText: String,
        defaultType: CheatType = CheatType.GECKO
    ): ParseResult {
        val text = rawText.removePrefix("\uFEFF")
        val lines = text.lines()

        var currentSection: Section = Section.DEFAULT
        var currentType: CheatType = defaultType

        val enabledGeckoNames = HashSet<String>()
        val enabledArNames = HashSet<String>()

        val result = ArrayList<ParsedCheat>()
        var currentName: String? = null
        var currentCreator = ""
        val currentNotes = ArrayList<String>()
        val currentCodeLines = ArrayList<String>()
        var currentEntryType: CheatType = defaultType
        var ignoredLines = 0

        fun flushCurrent() {
            val name = currentName?.trim().orEmpty()
            if (name.isNotEmpty() && currentCodeLines.isNotEmpty()) {
                result.add(
                    ParsedCheat(
                        type = currentEntryType,
                        name = name,
                        creator = currentCreator.trim(),
                        notes = currentNotes.joinToString("\n").trim(),
                        code = currentCodeLines.joinToString("\n")
                    )
                )
            }
            currentName = null
            currentCreator = ""
            currentNotes.clear()
            currentCodeLines.clear()
        }

        for (rawLine in lines) {
            // 将全角空格规范为空格
            val line = rawLine.replace('\u3000', ' ').trim()
            if (line.isEmpty()) continue

            // 检测节头
            val sectionHeader = parseKnownSection(line)
            if (sectionHeader != null) {
                flushCurrent()
                currentSection = sectionHeader
                when (sectionHeader) {
                    Section.GECKO -> currentType = CheatType.GECKO
                    Section.ACTION_REPLAY -> currentType = CheatType.ACTION_REPLAY
                    else -> {}
                }
                continue
            }

            // 处于 *_Enabled 段落时仅收集启用名
            if (currentSection == Section.GECKO_ENABLED) {
                if (line.startsWith("$")) {
                    enabledGeckoNames.add(line.substring(1).trim())
                }
                continue
            }
            if (currentSection == Section.AR_ENABLED) {
                if (line.startsWith("$")) {
                    enabledArNames.add(line.substring(1).trim())
                }
                continue
            }
            if (currentSection == Section.OTHER_INI) {
                continue
            }

            // 解析标准 $名称 [作者]
            if (line.startsWith("$")) {
                flushCurrent()
                val headerBody = line.substring(1).trim()
                val (parsedName, parsedCreator) = splitNameAndCreator(headerBody)
                currentName = parsedName
                currentCreator = parsedCreator
                currentEntryType = currentType
                continue
            }

            // 备注行（仅在已有标题且在 Dolphin * 注释格式时记录）
            if (line.startsWith("*")) {
                val note = line.substring(1).trim()
                if (currentName != null && note.isNotEmpty()) {
                    currentNotes.add(note)
                }
                continue
            }

            // 纯注释行
            if (line.startsWith("#") || line.startsWith("//") || line.startsWith(";")) {
                continue
            }

            // 十六进制代码行
            val hexCode = extractHexPair(line)
            if (hexCode != null) {
                if (currentName == null) {
                    currentName = "Imported #${result.size + 1}"
                    currentEntryType = currentType
                }
                currentCodeLines.add(hexCode)
                continue
            }

            // 国内常见无 $ 标题行：[中文名] 或 普通非代码标题行
            val bracketTitle = if (line.startsWith("[") && line.endsWith("]") && line.length > 2) {
                line.substring(1, line.length - 1).trim()
            } else {
                null
            }

            if (bracketTitle != null && !isNonCheatIniSectionName(bracketTitle)) {
                flushCurrent()
                val (parsedName, parsedCreator) = splitNameAndCreator(bracketTitle)
                currentName = parsedName
                currentCreator = parsedCreator
                currentEntryType = currentType
                continue
            }

            // 跳过 INI key=value 行（如 Core/Video 设置行）
            if (line.contains("=") && !line.contains(" ") && line.indexOf('=') > 0) {
                ignoredLines++
                continue
            }

            // 视作无前缀的中文/英文金手指名称（例如“无限生命”后紧跟代码）
            if (line.length <= 80 && !looksLikeGarbageHex(line)) {
                flushCurrent()
                val (parsedName, parsedCreator) = splitNameAndCreator(line)
                currentName = parsedName
                currentCreator = parsedCreator
                currentEntryType = currentType
            } else {
                ignoredLines++
            }
        }

        flushCurrent()

        // 应用默认启用标记并按类型+名称+代码去重
        val deduped = ArrayList<ParsedCheat>()
        val seenKeys = HashSet<String>()
        for (cheat in result) {
            val enabled = when (cheat.type) {
                CheatType.GECKO -> enabledGeckoNames.contains(cheat.name)
                CheatType.ACTION_REPLAY -> enabledArNames.contains(cheat.name)
            }
            val dedupKey = "${cheat.type.name}|${cheat.name}|${cheat.code}"
            if (seenKeys.add(dedupKey)) {
                deduped.add(cheat.copy(enabledByDefault = enabled))
            }
        }

        return ParseResult(deduped, ignoredLines)
    }

    private enum class Section {
        DEFAULT,
        GECKO,
        GECKO_ENABLED,
        ACTION_REPLAY,
        AR_ENABLED,
        OTHER_INI
    }

    private fun parseKnownSection(line: String): Section? {
        if (!line.startsWith("[") || !line.endsWith("]")) return null
        return when (line.substring(1, line.length - 1).trim().lowercase()) {
            "gecko" -> Section.GECKO
            "gecko_enabled" -> Section.GECKO_ENABLED
            "actionreplay", "ar" -> Section.ACTION_REPLAY
            "actionreplay_enabled", "ar_enabled" -> Section.AR_ENABLED
            "core", "video_settings", "video_hacks", "video_enhancements",
            "controls", "onframe", "patches", "onpatch", "display", "dsp" -> Section.OTHER_INI
            else -> null
        }
    }

    private fun isNonCheatIniSectionName(name: String): Boolean {
        val lower = name.lowercase()
        return lower in setOf(
            "core", "video_settings", "video_hacks", "video_enhancements",
            "controls", "onframe", "patches", "display", "dsp"
        )
    }

    private fun splitNameAndCreator(header: String): Pair<String, String> {
        val match = HEADER_CREATOR_REGEX.matchEntire(header)
        return if (match != null && match.groupValues[1].isNotBlank()) {
            Pair(match.groupValues[1].trim(), match.groupValues[2].trim())
        } else {
            Pair(header.trim(), "")
        }
    }

    private fun extractHexPair(line: String): String? {
        val m1 = HEX_PAIR_REGEX.matchEntire(line)
        if (m1 != null) {
            return "${m1.groupValues[1].uppercase()} ${m1.groupValues[2].uppercase()}"
        }
        val m2 = HEX_COMPACT_16_REGEX.matchEntire(line)
        if (m2 != null) {
            return "${m2.groupValues[1].uppercase()} ${m2.groupValues[2].uppercase()}"
        }
        return null
    }

    private fun looksLikeGarbageHex(line: String): Boolean {
        val stripped = line.replace(" ", "")
        return stripped.length >= 16 && stripped.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    }
}
