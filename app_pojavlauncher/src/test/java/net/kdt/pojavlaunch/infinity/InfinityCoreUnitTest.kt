package net.kdt.pojavlaunch.infinity

import net.kdt.pojavlaunch.infinity.core.AccountStore
import net.kdt.pojavlaunch.infinity.core.CrashLogAnalyzer
import net.kdt.pojavlaunch.infinity.core.InfinityBranding
import net.kdt.pojavlaunch.infinity.core.MinecraftServerPinger
import net.kdt.pojavlaunch.infinity.core.ModInspector
import net.kdt.pojavlaunch.infinity.core.NbtWorldReader
import net.kdt.pojavlaunch.infinity.core.PerformancePreset
import net.kdt.pojavlaunch.infinity.core.ZipBackupHelper
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class InfinityCoreUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun brandingConstantsAndOfficialLinksAreExact() {
        assertEquals("Infinity Launcher", InfinityBranding.LAUNCHER_NAME)
        assertEquals("JIGNESHGAMING", InfinityBranding.CREATOR_NAME)
        assertEquals("Made by JIGNESHGAMING", InfinityBranding.MADE_BY)
        assertEquals("Minecraft Java, Anywhere.", InfinityBranding.TAGLINE)
        assertEquals("https://www.youtube.com/@JIGNESH_GAMING-k7j", InfinityBranding.URL_YOUTUBE)
        assertEquals(
            "https://www.instagram.com/_jignesh_734?fqnt=MWhrenJnZTMwNzdn",
            InfinityBranding.URL_INSTAGRAM
        )
        assertEquals("https://discord.gg/nyn75Un9MR", InfinityBranding.URL_DISCORD)
        assertTrue(InfinityBranding.OPEN_SOURCE_LICENSES.isNotEmpty())
    }

    @Test
    fun semVerComparisonOrdersReleasesProperly() {
        assertTrue(InfinityBranding.compareSemVer("1.0.1", "1.0.0") > 0)
        assertTrue(InfinityBranding.compareSemVer("1.2.0", "1.1.9") > 0)
        assertTrue(InfinityBranding.compareSemVer("2.0.0", "1.9.9") > 0)
        assertEquals(0, InfinityBranding.compareSemVer("1.0.0", "1.0.0"))
        assertEquals(0, InfinityBranding.compareSemVer("1.0.0-beta1", "1.0.0"))
        assertTrue(InfinityBranding.compareSemVer("0.9.9", "1.0.0") < 0)
    }

    @Test
    fun offlineUsernameValidationAndDeterministicUuid() {
        assertTrue(AccountStore.isValidUsername("Steve"))
        assertTrue(AccountStore.isValidUsername("Jignesh_01"))
        assertTrue(AccountStore.isValidUsername("abc"))
        assertTrue(AccountStore.isValidUsername("A123456789012345"))
        assertFalse(AccountStore.isValidUsername("ab"))
        assertFalse(AccountStore.isValidUsername("A1234567890123456"))
        assertFalse(AccountStore.isValidUsername("bad name"))
        assertFalse(AccountStore.isValidUsername("bad-name!"))

        val uuid1 = AccountStore.offlineUuidForUsername("Steve")
        val uuid2 = AccountStore.offlineUuidForUsername("Steve")
        assertEquals(uuid1, uuid2)
        assertEquals(36, uuid1.length)
        assertNotNull(AccountStore.validationHint("x"))
    }

    @Test
    fun zipBackupRoundTripAndZipSlipProtection() {
        val src = tempFolder.newFolder("src_data")
        File(src, "options.txt").writeText("renderDistance:6\n")
        val sub = File(src, "nested").apply { mkdirs() }
        File(sub, "note.json").writeText("{\"ok\":true}")

        val zipFile = File(tempFolder.root, "backup.zip")
        ZipBackupHelper.zipDirectoryToFile(src, zipFile, includeRootFolder = false)
        assertTrue(ZipBackupHelper.isValidZipHeader(zipFile))

        val outDir = tempFolder.newFolder("restored")
        zipFile.inputStream().use { ZipBackupHelper.unzipSafely(it, outDir) }
        assertEquals("renderDistance:6\n", File(outDir, "options.txt").readText())
        assertEquals("{\"ok\":true}", File(outDir, "nested/note.json").readText())

        // Verify Zip-Slip traversal is blocked
        val evilBaos = ByteArrayOutputStream()
        ZipOutputStream(evilBaos).use { zos ->
            zos.putNextEntry(ZipEntry("../../evil.txt"))
            zos.write("blocked".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }
        val safeDest = tempFolder.newFolder("safe_dest")
        try {
            ZipBackupHelper.unzipSafely(ByteArrayInputStream(evilBaos.toByteArray()), safeDest)
            fail("Expected IOException for Zip-Slip traversal entry")
        } catch (_: IOException) {
            assertFalse(File(tempFolder.root, "evil.txt").exists())
        }
    }

    @Test
    fun modInspectorParsesMetadataDetectsConflictsAndToggles() {
        val modsDir = tempFolder.newFolder("mods")

        fun writeJar(name: String, entryName: String, content: String): File {
            val f = File(modsDir, name)
            ZipOutputStream(FileOutputStream(f)).use { zos ->
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(content.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }
            return f
        }

        writeJar(
            "sodium-a.jar",
            "fabric.mod.json",
            """{"id":"sodium","name":"Sodium","version":"0.6.0","depends":{"minecraft":"1.21.4"}}"""
        )
        val dup = writeJar(
            "sodium-b.jar",
            "fabric.mod.json",
            """{"id":"sodium","name":"Sodium","version":"0.6.1"}"""
        )
        writeJar(
            "jei-forge.jar",
            "META-INF/mods.toml",
            """
            [[mods]]
            modId="jei"
            version="15.2.0"
            displayName="Just Enough Items"
            """.trimIndent()
        )
        writeJar(
            "quilt-mod.jar",
            "quilt.mod.json",
            """{"quilt_loader":{"id":"qsl","version":"1.0","metadata":{"name":"Quilt Standard Lib"}}}"""
        )

        val report = ModInspector.scanModsFolder(modsDir, "Fabric")
        assertEquals(4, report.mods.size)
        assertTrue(report.conflictMessages.any { it.contains("Duplicate mod ID 'sodium'") })
        assertTrue(report.conflictMessages.any { it.contains("Mixed mod loaders") })

        val dupMod = report.mods.first { it.file.name == dup.name }
        val disabled = ModInspector.toggleModEnabled(dupMod)
        assertNotNull(disabled)
        assertTrue(disabled!!.name.endsWith(".jar.disabled"))
    }

    @Test
    fun nbtWorldReaderParsesGzipLevelDat() {
        val worldDir = tempFolder.newFolder("my_survival")
        val levelDat = File(worldDir, "level.dat")
        GZIPOutputStream(FileOutputStream(levelDat)).use { gz ->
            val dos = DataOutputStream(gz)
            // Root TAG_Compound ""
            dos.writeByte(10); dos.writeUTF("")
            // Data TAG_Compound "Data"
            dos.writeByte(10); dos.writeUTF("Data")
            dos.writeByte(8); dos.writeUTF("LevelName"); dos.writeUTF("Infinity SMP")
            dos.writeByte(4); dos.writeUTF("LastPlayed"); dos.writeLong(1733400000000L)
            dos.writeByte(3); dos.writeUTF("GameType"); dos.writeInt(0)
            dos.writeByte(1); dos.writeUTF("hardcore"); dos.writeByte(1)
            dos.writeByte(4); dos.writeUTF("Time"); dos.writeLong(24000L)
            dos.writeByte(10); dos.writeUTF("Version")
            dos.writeByte(8); dos.writeUTF("Name"); dos.writeUTF("1.21.4")
            dos.writeByte(0) // end Version
            dos.writeByte(0) // end Data
            dos.writeByte(0) // end Root
        }

        val info = NbtWorldReader.readWorld(worldDir)
        assertEquals("Infinity SMP", info.levelName)
        assertEquals("Hardcore", info.gameMode)
        assertTrue(info.hardcore)
        assertEquals("1.21.4", info.versionName)
        assertEquals(1200L, info.estimatedPlaytimeSec)
    }

    @Test
    fun crashLogAnalyzerDiagnosesKnownFailures() {
        val sample = """
            java.lang.OutOfMemoryError: Java heap space
            java.lang.UnsupportedClassVersionError: compiled by a more recent version of the Java Runtime (class file version 65.0)
            org.spongepowered.asm.mixin.transformer.throwables.MixinTransformerError
        """.trimIndent()
        val findings = CrashLogAnalyzer.analyzeLogText(sample)
        assertTrue(findings.any { it.title.contains("Out of Memory") })
        assertTrue(findings.any { it.title.contains("Java Runtime") && it.explanation.contains("Java 21") })
        assertTrue(findings.any { it.title.contains("Mixin") })
    }

    @Test
    fun serverPingerStripsMotdFormattingCodes() {
        val obj = JSONObject()
            .put("text", "\u00A7b\u00A7lInfinity ")
            .put("extra", JSONArray().put(JSONObject().put("text", "\u00A7fNetwork")))
        assertEquals("Infinity Network", MinecraftServerPinger.extractMotd(obj).trim())
    }

    @Test
    fun performancePresetsAreOrderedFromLowToHighLoad() {
        assertTrue(PerformancePreset.POTATO.renderDistance < PerformancePreset.LOW.renderDistance)
        assertTrue(PerformancePreset.POTATO.resolutionPercent < PerformancePreset.BALANCED.resolutionPercent)
        assertEquals(PerformancePreset.SMOOTH_FPS, PerformancePreset.fromName("smooth_fps"))
        assertEquals(PerformancePreset.BALANCED, PerformancePreset.fromName("unknown"))
    }
}
