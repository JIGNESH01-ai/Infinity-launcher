package net.kdt.pojavlaunch.infinity.core

import net.kdt.pojavlaunch.JVersionList
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.instances.Instance
import net.kdt.pojavlaunch.tasks.MoJsonExtras
import java.io.File

object CrashLogAnalyzer {

    data class Diagnosis(
        val title: String,
        val severity: String, // "CRITICAL", "WARNING", "INFO"
        val explanation: String,
        val suggestion: String
    )

    data class IntegrityReport(
        val versionId: String,
        val versionJsonPresent: Boolean,
        val clientJarPresent: Boolean,
        val assetIndexPresent: Boolean,
        val totalLibrariesChecked: Int,
        val missingLibraries: List<String>,
        val summary: String
    ) {
        val isHealthy: Boolean
            get() = versionJsonPresent && clientJarPresent && missingLibraries.isEmpty()
    }

    fun readTail(file: File, maxBytes: Int = 65536): String {
        if (!file.isFile) return ""
        return try {
            val len = file.length()
            if (len <= maxBytes) file.readText()
            else {
                file.inputStream().use { fis ->
                    fis.skip(len - maxBytes)
                    "... (showing last ${maxBytes / 1024} KB of ${InfinityUi.formatBytes(len)})\n" +
                        fis.bufferedReader().readText()
                }
            }
        } catch (e: Exception) {
            "Failed to read ${file.name}: ${e.message}"
        }
    }

    fun analyzeLogText(log: String): List<Diagnosis> {
        if (log.isBlank()) {
            return listOf(
                Diagnosis(
                    "No log data found",
                    "INFO",
                    "No crash reports or launcher log output exist yet.",
                    "Launch Minecraft at least once to generate latestlog.txt."
                )
            )
        }
        val findings = mutableListOf<Diagnosis>()

        if (log.contains("OutOfMemoryError", true) || log.contains("Java heap space", true) || log.contains("GC overhead limit exceeded", true)) {
            findings.add(
                Diagnosis(
                    "Out of Memory (RAM Exhausted)",
                    "CRITICAL",
                    "The JVM ran out of allocated heap memory while loading Minecraft or mods.",
                    "Open Tools → RAM & Java to raise RAM within the safe limit, disable heavy mods/shaders, or apply the Low / Ultra Low performance preset."
                )
            )
        }

        if (log.contains("UnsupportedClassVersionError", true) || log.contains("compiled by a more recent version of the Java Runtime", true)) {
            val verHint = when {
                log.contains("class file version 65") -> "Java 21"
                log.contains("class file version 61") -> "Java 17"
                log.contains("class file version 69") -> "Java 25"
                else -> "a newer Java runtime"
            }
            findings.add(
                Diagnosis(
                    "Java Runtime Version Mismatch",
                    "CRITICAL",
                    "Minecraft or an installed mod requires $verHint, which is newer than the active runtime.",
                    "Open Tools → RAM & Java and install/select $verHint (MC 1.17–1.20.4 needs Java 17; 1.20.5+ needs Java 21)."
                )
            )
        }

        if (log.contains("ModResolutionException", true) || log.contains("Incompatible mod set", true) || log.contains("Missing or unsupported mandatory dependencies", true)) {
            findings.add(
                Diagnosis(
                    "Mod Dependency / Compatibility Error",
                    "CRITICAL",
                    "The mod loader could not resolve required dependencies or found mismatched mod versions.",
                    "Open Mods to check for mixed Fabric/Forge mods, duplicate IDs, or install the missing dependency listed in the log."
                )
            )
        }

        if (log.contains("MixinApplyError", true) || log.contains("MixinTransformerError", true)) {
            findings.add(
                Diagnosis(
                    "Mixin Patch Failure",
                    "CRITICAL",
                    "A mod's Mixin failed to patch Minecraft — usually caused by two conflicting mods or a mod built for a different Minecraft patch.",
                    "Temporarily disable recently added mods in the Mods tab until the conflicting mod is isolated."
                )
            )
        }

        if (log.contains("GL_INVALID", true) || log.contains("GLFW error 65542", true) || log.contains("WGL:", true) || log.contains("OpenGL context", true) || log.contains("Failed to initialize OpenGL", true) || log.contains("shader compilation failed", true)) {
            findings.add(
                Diagnosis(
                    "OpenGL / Renderer Compatibility Issue",
                    "WARNING",
                    "The active graphics renderer reported an OpenGL context or shader compilation error.",
                    "Open Settings → Video & Renderer and switch between OpenLTW (for MC 1.17+/Sodium), GL4ES (for older MC ≤1.16.5), or MobileGlues."
                )
            )
        }

        if (log.contains("NoClassDefFoundError", true) || log.contains("ClassNotFoundException", true)) {
            findings.add(
                Diagnosis(
                    "Missing Library or Class",
                    "WARNING",
                    "A required game library or mod API class could not be found on the classpath.",
                    "Run the Installation Integrity Checker under Tools → Diagnostics & Backup, or verify required library mods (e.g. Fabric API)."
                )
            )
        }

        if (log.contains("ZipException", true) || log.contains("zip END header not found", true)) {
            findings.add(
                Diagnosis(
                    "Corrupted JAR / ZIP Archive",
                    "CRITICAL",
                    "An incomplete or corrupted .jar/.zip file could not be opened.",
                    "Re-download the affected mod or run Repair Game for this Minecraft version."
                )
            )
        }

        if (log.contains("SIGSEGV", true) || log.contains("SIGBUS", true) || log.contains("A fatal error has been detected by the Java Runtime Environment", true)) {
            findings.add(
                Diagnosis(
                    "Native Driver / JVM Crash (SIGSEGV)",
                    "CRITICAL",
                    "A native crash occurred inside graphics drivers, JNI, or the JVM.",
                    "Try lowering render distance, disabling custom shaders, switching renderer, or lowering RAM if Android killed graphics buffers."
                )
            )
        }

        if (findings.isEmpty()) {
            findings.add(
                Diagnosis(
                    "No known crash signatures matched",
                    "INFO",
                    "The log was scanned without matching common OOM, Java mismatch, Mixin, or renderer errors.",
                    "Review the bottom lines of the log directly or share it in the official Infinity Discord for help."
                )
            )
        }
        return findings
    }

    fun checkInstanceIntegrity(instance: Instance?): IntegrityReport {
        if (instance == null || instance.versionId.isNullOrBlank()) {
            return IntegrityReport(
                versionId = "None",
                versionJsonPresent = false,
                clientJarPresent = false,
                assetIndexPresent = false,
                totalLibrariesChecked = 0,
                missingLibraries = emptyList(),
                summary = "No active profile or version selected."
            )
        }
        val verId = MoJsonExtras.normalizeVersionId(instance.versionId)
        val verDir = File(Tools.DIR_HOME_VERSION, verId)
        val verJson = File(verDir, "$verId.json")
        if (!verJson.isFile) {
            return IntegrityReport(
                versionId = verId,
                versionJsonPresent = false,
                clientJarPresent = false,
                assetIndexPresent = false,
                totalLibrariesChecked = 0,
                missingLibraries = emptyList(),
                summary = "Version '$verId' is not installed yet ($verId.json missing). Tap Repair / Download to install it."
            )
        }

        val info: JVersionList.Version? = try {
            Tools.getVersionInfo(verId)
        } catch (_: Exception) {
            null
        }
        val jarId = info?.inheritsFrom ?: verId
        val clientJar = File(Tools.DIR_HOME_VERSION, "$jarId/$jarId.jar")
        val assetIndexId = info?.assets
        val assetIndexOk = if (assetIndexId.isNullOrBlank()) true else File(Tools.ASSETS_PATH, "indexes/$assetIndexId.json").isFile

        val missing = mutableListOf<String>()
        var checked = 0
        val libs = info?.libraries
        if (libs != null) {
            for (lib in libs) {
                val path = lib?.downloads?.artifact?.path ?: continue
                checked++
                val libFile = File(Tools.DIR_HOME_LIBRARY, path)
                if (!libFile.isFile || libFile.length() == 0L) {
                    missing.add(path)
                }
            }
        }

        val summary = when {
            !clientJar.isFile -> "Client JAR ($jarId.jar) is missing. Run Repair Game to re-download."
            missing.isNotEmpty() -> "${missing.size} of $checked required libraries are missing or empty."
            !assetIndexOk -> "Asset index ($assetIndexId.json) is missing; assets will verify on next launch."
            else -> "All checked core files for $verId are present ($checked libraries verified)."
        }

        return IntegrityReport(
            versionId = verId,
            versionJsonPresent = true,
            clientJarPresent = clientJar.isFile && clientJar.length() > 0L,
            assetIndexPresent = assetIndexOk,
            totalLibrariesChecked = checked,
            missingLibraries = missing,
            summary = summary
        )
    }
}
