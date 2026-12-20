// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import org.dolphinemu.dolphinemu.features.input.model.InputOverrider.ControlId
import org.dolphinemu.dolphinemu.overlay.HaokeMotionInputs
import org.dolphinemu.dolphinemu.overlay.HaokeMotionInputs.Action
import org.dolphinemu.dolphinemu.overlay.HaokeMotionInputs.Key
import org.dolphinemu.dolphinemu.utils.HaokeBackupHelper.Options
import org.dolphinemu.dolphinemu.utils.HaokeBackupHelper.Source
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.image.BufferedImage
import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO

class HaokeMigrationTest {
    @get:Rule val temp = TemporaryFolder()
    private val helper = HaokeBackupHelper
    private val transaction = HaokeRestoreTransaction

    private fun File.put(name: String, text: String) = resolve(name).also {
        it.parentFile!!.mkdirs()
        it.writeText(text)
    }

    private fun archive(vararg entries: Pair<String, ByteArray>): File = temp.newFile().also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }

    private fun sample(slot: Int): ByteArray {
        val buffer = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("TEST01".toByteArray())
        buffer.putInt(24, (0xBAADBABEL + 192).toInt())
        buffer.putShort(32, 1)
        buffer.putLong(40, 16L)
        buffer.putInt(60, slot)
        return buffer.array()
    }

    @Test fun cancelDuringSecondRenameRestoresFirst() {
        val user = temp.newFolder()
        val a = user.put("GC/A", "oldA")
        val b = user.put("GC/B", "oldB")
        var steps = 0
        val failure = runCatching {
            transaction.apply(user, { ++steps == 2 }) { staging ->
                staging.put("GC/A", "newA")
                staging.put("GC/B", "newB")
                listOf("GC/A", "GC/B") to 2
            }
        }.exceptionOrNull()
        assertTrue(failure is InterruptedIOException)
        assertEquals("oldA", a.readText())
        assertEquals("oldB", b.readText())
        assertFalse(user.resolve(transaction.DIR).exists())
    }

    @Test fun recoveryAfterInterruptedReplaceAndInsertIsIdempotent() {
        val user = temp.newFolder()
        val txn = user.resolve(transaction.DIR)
        val old = user.put("GC/replace", "new data")
        val added = user.put("GC/insert", "inserted")
        txn.put("old/GC/replace", "before")
        txn.put("pending", "1GC/replace\n0GC/insert")
        transaction.recover(user)
        transaction.recover(user)
        assertEquals("before", old.readText())
        assertFalse(added.exists())
        assertFalse(txn.exists())
    }

    @Test fun recoveryHonoursCommitAndNeverRestoresDisplacedFile() {
        val user = temp.newFolder()
        val txn = user.resolve(transaction.DIR)
        val current = user.put("GC/save", "committed")
        txn.put("old/GC/save", "before")
        txn.put("pending", "1GC/save")
        txn.put("committed", "")
        transaction.recover(user)
        assertEquals("committed", current.readText())
        assertFalse(txn.exists())
    }

    @Test fun interruptedReadNeverOpensDestinationForWriting() {
        val user = temp.newFolder()
        val original = user.put("GC/save", "original")
        val random = ByteArray(192 * 1024).apply { java.util.Random(42).nextBytes(this) }
        val valid = archive("GC/save" to random)
        val broken = object : FilterInputStream(valid.inputStream()) {
            var consumed = 0
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (consumed >= 65536) throw IOException("Simulated disconnected provider")
                return super.read(b, off, len).also { consumed += it }
            }
        }
        assertTrue(runCatching { helper.importCompactZip(user, broken) }.exceptionOrNull() is IOException)
        assertEquals("original", original.readText())
    }

    @Test fun cancelledExportCannotBeValidatedAsSuccess() {
        val src = temp.newFolder()
        src.put("GC/save", "ok")
        val output = ByteArrayOutputStream()
        assertTrue(runCatching { helper.exportCompactZip(src, output) { true } }
            .exceptionOrNull() is InterruptedIOException)
        assertFalse(helper.isValidBackupZip(output.toByteArray().inputStream()))
    }

    @Test fun originRequiredAndUnrelatedConfigurationStaysLocal() {
        val user = temp.newFolder()
        val ini = user.put("Config/Dolphin.ini", "phone")
        val slot = user.put("StateSaves/TEST01.s00", "existing")
        val archive = archive("StateSaves/TEST01.s01" to sample(1),
            "StateSaves/TEST01.s02" to sample(2),
            "Config/Dolphin.ini" to "desktop".toByteArray())
        val index = helper.inspect(archive)
        assertEquals(Source.UNKNOWN, index.source)
        assertTrue(runCatching { index.plan(user, Options()) }.isFailure)
        val plan = index.plan(user, Options(source = Source.WINDOWS))
        assertEquals(1, plan.conflicts)
        assertEquals(2, plan.skipped)
        helper.restore(user, archive, Options(source = Source.WINDOWS))
        assertEquals("phone", ini.readText())
        assertEquals("existing", slot.readText())
        assertArrayEquals(sample(2), user.resolve("StateSaves/TEST01.s01").readBytes())
    }

    @Test fun v1AndroidIsNativeAndFullRestoreRejectsCompact() {
        val user = temp.newFolder()
        val keep = user.put("Cache/current", "keep")
        val manifest = """{"format":"haoke-dolphin-compact-v1","fileCount":2,"totalBytes":66}"""
        val file = archive("StateSaves/TEST01.s01" to sample(2), "Config/Dolphin.ini" to "ok".toByteArray(),
            helper.MANIFEST_ENTRY to manifest.toByteArray())
        assertEquals(Source.ANDROID, helper.inspect(file).source)
        assertTrue(runCatching { helper.restore(user, file, Options(), full = true) }.isFailure)
        assertEquals("keep", keep.readText())
        helper.restore(user, file, Options())
        assertArrayEquals(sample(2), user.resolve("StateSaves/TEST01.s01").readBytes())
        assertFalse(user.resolve("StateSaves/TEST01.s00").exists())
    }

    @Test fun rejectDuplicateNamesAndJournalPath() {
        val a = archive("GC/A" to byteArrayOf(1), "GC/a" to byteArrayOf(2))
        assertTrue(runCatching { helper.inspect(a) }.isFailure)
        val b = archive("Config/Dolphin.ini" to byteArrayOf(1),
            ".haoke-transfer-v2/committed" to byteArrayOf(2))
        assertTrue(runCatching { helper.inspect(b, full = true) }.isFailure)
    }

    @Test fun incompatibleForeignStateStopsWholeRestore() {
        val user = temp.newFolder()
        val old = user.put("GC/data", "local")
        val broken = sample(1).apply { this[24] = 0 }
        for (bad in listOf(broken, sample(2).copyOf(40), sample(3).apply { this[0] = 88 })) {
            val zip = archive("GC/data" to "incoming".toByteArray(), "StateSaves/TEST01.s01" to bad)
            assertTrue(runCatching {
                helper.restore(user, zip, Options(source = Source.WINDOWS, overwrite = true))
            }.isFailure)
            assertEquals("local", old.readText())
            assertFalse(user.resolve("StateSaves/TEST01.s00").exists())
        }
    }

    @Test fun speedRestoresPriorLayerAndRespectsExplicitChange() {
        val control = HaokeSpeedOverride()
        var layer: Float? = 0.8f
        control.enable(layer, 2f) { layer = it }
        control.enable(layer, 0f) { layer = it }
        control.clear(layer) { layer = it }
        assertEquals(0.8f, layer)
        control.enable(null, 3f) { layer = it }
        control.clear(layer) { layer = it }
        assertNull(layer)
        control.enable(null, 2f) { layer = it }
        layer = 1.2f
        control.clear(layer) { layer = it }
        assertEquals(1.2f, layer)
        assertFalse(control.enabled)
    }

    @Test fun motionAxesRecomputeAcrossFingersAndControllerPorts() {
        val out = mutableMapOf<Pair<Int, Int>, Double?>()
        val control = HaokeMotionInputs { port, axis, amount -> out[port to axis] = amount }
        val a = Key(false, Action.TILT_LEFT)
        val b = Key(false, Action.TILT_RIGHT)
        val c = Key(true, Action.SWING_UP)
        control.set(0, a, true)
        control.set(0, b, true)
        control.set(1, c, true)
        assertEquals(0.0, out[0 to ControlId.WIIMOTE_TILT_X])
        control.set(0, b, false)
        assertEquals(-1.0, out[0 to ControlId.WIIMOTE_TILT_X])
        assertEquals(1.0, out[1 to ControlId.NUNCHUK_SWING_Y])
        control.cancelTouches()
        assertTrue(out.values.all { it == null })
    }

    @Test fun releasingOriginalShakePreservesIndependentNunchukPulse() {
        val out = mutableMapOf<Int, Double?>()
        val control = HaokeMotionInputs { _, id, value -> out[id] = value }
        control.setCombined(0, true)
        control.set(0, Key(true, Action.SHAKE), true)
        control.setCombined(0, false)
        assertNull(out[ControlId.WIIMOTE_SHAKE_X])
        assertEquals(1.0, out[ControlId.NUNCHUK_SHAKE_Z])
        control.cancelTouches()
        assertTrue(out.values.all { it == null })
    }

    // Use the actual Windows migration target in a local integration run. In ordinary
    // Android-only CI the desktop binary isn't available.
    @Test fun exchangeSixSlotsQuickExitAndPreviewsWithWindows() {
        val exe = System.getenv("HAOKE_INTEROP_TEST_EXE").orEmpty()
        assumeTrue("Requires Windows CMake haoke-transfer-tests", File(exe).isFile)
        val phone = temp.newFolder("Android")
        val pc = temp.newFolder("Windows")
        val back = temp.newFolder("Android-new")
        val fromPhone = temp.newFile("from-android.zip")
        val fromPc = temp.newFile("from-windows.zip")
        val slots = listOf(1, 2, 3, 4, 5, 6, 10, 0)
        val local = pc.put("Config/Dolphin.ini", "desktop configuration")
        phone.put("Config/Dolphin.ini", "mobile configuration")
        phone.put("GC/card", "memory")
        phone.put("Wii/title/00010000/abcdef10/data/save.bin", "wii save")
        for (number in slots) {
            val slot = HaokeBackupHelper.Slot("TEST01", number, false)
            phone.put(slot.path, "").writeBytes(sample(number))
            val jpeg = phone.put(slot.copy(thumb = true).path, "")
            val image = BufferedImage(8 + number, 8, BufferedImage.TYPE_INT_RGB)
            check(ImageIO.write(image, "JPEG", jpeg))
        }
        assertEquals(19, helper.exportCompactZip(phone, fromPhone.outputStream()).fileCount)
        fun runWindows(command: String, zip: File) {
            val process = ProcessBuilder(exe, command, pc.absolutePath, zip.absolutePath)
                .redirectErrorStream(true).start()
            assertTrue(process.waitFor(45, TimeUnit.SECONDS))
            val output = process.inputStream.bufferedReader().readText()
            assertEquals(output, 0, process.exitValue())
        }
        runWindows("import", fromPhone)
        assertEquals("desktop configuration", local.readText())
        for (number in slots) {
            val suffix = if (number == 0) "auto" else "s" + number.toString().padStart(2, '0')
            val filename = if (number == 0) "haoke_auto.sav" else suffix
            assertArrayEquals(sample(number), pc.resolve("StateSaves/TEST01.$filename").readBytes())
            val png = pc.resolve("StateSaves/HaokeThumbs/TEST01.$suffix.png")
            assertEquals(8 + number, ImageIO.read(png).width)
        }
        runWindows("export", fromPc)
        assertEquals(Source.WINDOWS, helper.inspect(fromPc, verify = true).source)
        val kept = back.put("Config/Dolphin.ini", "my settings")
        val result = helper.restore(back, fromPc, Options(), convertThumbnail = { file ->
            val image = ImageIO.read(file)
            val rgb = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_RGB)
            val draw = rgb.createGraphics()
            draw.drawImage(image, 0, 0, null)
            draw.dispose()
            check(ImageIO.write(rgb, "JPEG", file))
        })
        assertEquals(18, result.fileCount)
        assertEquals("my settings", kept.readText())
        assertEquals("memory", back.resolve("GC/card").readText())
        assertEquals("wii save", back.resolve("Wii/title/00010000/abcdef10/data/save.bin").readText())
        for (number in slots) {
            val slot = HaokeBackupHelper.Slot("TEST01", number, false)
            assertArrayEquals(sample(number), back.resolve(slot.path).readBytes())
            assertEquals(8 + number, ImageIO.read(back.resolve(slot.copy(thumb = true).path)).width)
        }
    }
}
