package net.kdt.pojavlaunch.infinity.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.ZipFile

object ModInspector {

    enum class LoaderType(val label: String) {
        FABRIC("Fabric"),
        QUILT("Quilt"),
        FORGE("Forge"),
        NEOFORGE("NeoForge"),
        UNKNOWN("Unknown")
    }

    data class LocalMod(
        val file: File,
        val enabled: Boolean,
        val modId: String,
        val name: String,
        val version: String,
        val description: String,
        val loader: LoaderType,
        val mcRequirement: String?,
        val breaksIds: Set<String>,
        val dependsIds: Set<String>,
        val sizeBytes: Long,
        val warnings: MutableList<String> = mutableListOf()
    )

    data class ModScanReport(
        val mods: List<LocalMod>,
        val conflictMessages: List<String>
    )

    fun scanModsFolder(modsDir: File, expectedLoaderLabel: String?): ModScanReport {
        if (!modsDir.isDirectory) return ModScanReport(emptyList(), emptyList())
        val files = modsDir.listFiles { f ->
            f.isFile && (f.name.endsWith(".jar", true) || f.name.endsWith(".jar.disabled", true))
        }?.sortedBy { it.name.lowercase(Locale.ROOT) } ?: emptyList()

        val mods = files.map { inspectFile(it) }
        val conflicts = mutableListOf<String>()

        // Duplicate enabled modId check
        val enabledById = mods.filter { it.enabled && it.modId.isNotBlank() && it.modId != "unknown" }
            .groupBy { it.modId.lowercase(Locale.ROOT) }
        for ((id, group) in enabledById) {
            if (group.size > 1) {
                val names = group.joinToString(", ") { it.file.name }
                val msg = "Duplicate mod ID '$id' enabled in: $names"
                conflicts.add(msg)
                group.forEach { it.warnings.add("Duplicate mod ID '$id'") }
            }
        }

        // Declared breaks/conflicts check
        for (mod in mods.filter { it.enabled }) {
            for (brk in mod.breaksIds) {
                val hit = enabledById[brk.lowercase(Locale.ROOT)]
                if (!hit.isNullOrEmpty() && brk.lowercase(Locale.ROOT) != mod.modId.lowercase(Locale.ROOT)) {
                    val msg = "${mod.name} declares conflict with '$brk'."
                    conflicts.add(msg)
                    mod.warnings.add("Conflicts with $brk")
                }
            }
        }

        // Mixed loader check
        val expected = (expectedLoaderLabel ?: "").lowercase(Locale.ROOT)
        for (mod in mods.filter { it.enabled && it.loader != LoaderType.UNKNOWN }) {
            val mismatch = when {
                expected.contains("neoforge") && (mod.loader == LoaderType.FABRIC || mod.loader == LoaderType.QUILT) ->
                    "Fabric/Quilt mod inside NeoForge profile"
                expected.contains("forge") && !expected.contains("neoforge") && (mod.loader == LoaderType.FABRIC || mod.loader == LoaderType.QUILT) ->
                    "Fabric/Quilt mod inside Forge profile"
                expected.contains("fabric") && (mod.loader == LoaderType.FORGE || mod.loader == LoaderType.NEOFORGE) ->
                    "Forge/NeoForge mod inside Fabric profile"
                expected == "vanilla" ->
                    "Mod present in a Vanilla profile (install Fabric/Forge/NeoForge/Quilt to load mods)"
                else -> null
            }
            if (mismatch != null) {
                mod.warnings.add(mismatch)
            }
        }

        val enabledLoaders = mods.filter { it.enabled && it.loader != LoaderType.UNKNOWN }.map { it.loader }.toSet()
        if (enabledLoaders.contains(LoaderType.FABRIC) && (enabledLoaders.contains(LoaderType.FORGE) || enabledLoaders.contains(LoaderType.NEOFORGE))) {
            conflicts.add("Mixed mod loaders detected: both Fabric and Forge/NeoForge mods are enabled simultaneously.")
        }

        return ModScanReport(mods, conflicts.distinct())
    }

    fun inspectFile(file: File): LocalMod {
        val enabled = file.name.endsWith(".jar", true)
        val fallbackName = file.name.removeSuffix(".disabled").removeSuffix(".jar")
        try {
            ZipFile(file).use { zf ->
                zf.getEntry("fabric.mod.json")?.let { entry ->
                    val text = zf.getInputStream(entry).bufferedReader(StandardCharsets.UTF_8).readText()
                    val j = JSONObject(text)
                    val id = j.optString("id", fallbackName)
                    val name = j.optString("name", id).ifBlank { id }
                    val version = j.optString("version", "?")
                    val desc = j.optString("description", "")
                    val deps = j.optJSONObject("depends")
                    val mcReq = deps?.opt("minecraft")?.toString()
                    val depKeys = buildSet {
                        deps?.keys()?.forEach { k ->
                            if (k != "minecraft" && k != "java" && k != "fabricloader") add(k)
                        }
                    }
                    val breaksKeys = buildSet {
                        j.optJSONObject("breaks")?.keys()?.forEach { add(it) }
                        j.optJSONObject("conflicts")?.keys()?.forEach { add(it) }
                    }
                    return LocalMod(file, enabled, id, name, version, desc, LoaderType.FABRIC, mcReq, breaksKeys, depKeys, file.length())
                }

                zf.getEntry("quilt.mod.json")?.let { entry ->
                    val text = zf.getInputStream(entry).bufferedReader(StandardCharsets.UTF_8).readText()
                    val loader = JSONObject(text).optJSONObject("quilt_loader")
                    val id = loader?.optString("id", fallbackName) ?: fallbackName
                    val meta = loader?.optJSONObject("metadata")
                    val name = meta?.optString("name", id)?.ifBlank { id } ?: id
                    val ver = loader?.optString("version", "?") ?: "?"
                    val desc = meta?.optString("description", "") ?: ""
                    return LocalMod(file, enabled, id, name, ver, desc, LoaderType.QUILT, null, emptySet(), emptySet(), file.length())
                }

                zf.getEntry("META-INF/neoforge.mods.toml")?.let { entry ->
                    val text = zf.getInputStream(entry).bufferedReader(StandardCharsets.UTF_8).readText()
                    return parseModsToml(file, enabled, fallbackName, text, LoaderType.NEOFORGE)
                }

                zf.getEntry("META-INF/mods.toml")?.let { entry ->
                    val text = zf.getInputStream(entry).bufferedReader(StandardCharsets.UTF_8).readText()
                    return parseModsToml(file, enabled, fallbackName, text, LoaderType.FORGE)
                }

                zf.getEntry("mcmod.info")?.let { entry ->
                    val text = zf.getInputStream(entry).bufferedReader(StandardCharsets.UTF_8).readText().trim()
                    val first = if (text.startsWith("[")) {
                        JSONArray(text).optJSONObject(0)
                    } else {
                        JSONObject(text).optJSONArray("modList")?.optJSONObject(0)
                    }
                    if (first != null) {
                        val id = first.optString("modid", fallbackName)
                        val name = first.optString("name", id).ifBlank { id }
                        val ver = first.optString("version", "?")
                        val desc = first.optString("description", "")
                        val mc = first.optString("mcversion", "").ifBlank { null }
                        return LocalMod(file, enabled, id, name, ver, desc, LoaderType.FORGE, mc, emptySet(), emptySet(), file.length())
                    }
                }
            }
        } catch (_: Exception) {
            val m = LocalMod(file, enabled, "unknown", fallbackName, "?", "", LoaderType.UNKNOWN, null, emptySet(), emptySet(), file.length())
            m.warnings.add("Unreadable or corrupted JAR archive")
            return m
        }
        return LocalMod(file, enabled, "unknown", fallbackName, "?", "", LoaderType.UNKNOWN, null, emptySet(), emptySet(), file.length())
    }

    private fun parseModsToml(
        file: File,
        enabled: Boolean,
        fallbackName: String,
        toml: String,
        loader: LoaderType
    ): LocalMod {
        fun grab(key: String): String? {
            val m = Regex("""(?m)^\s*$key\s*=\s*"([^"\r\n]*)"""").find(toml)
            return m?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
        }
        val id = grab("modId") ?: fallbackName
        val name = grab("displayName") ?: id
        val ver = grab("version")?.replace("\${file.jarVersion}", "jar") ?: "?"
        val desc = grab("description") ?: ""
        return LocalMod(file, enabled, id, name, ver, desc, loader, null, emptySet(), emptySet(), file.length())
    }

    fun toggleModEnabled(mod: LocalMod): File? {
        val target = if (mod.enabled) {
            File(mod.file.parentFile, mod.file.name + ".disabled")
        } else {
            File(mod.file.parentFile, mod.file.name.removeSuffix(".disabled"))
        }
        if (target.exists()) return null
        return if (mod.file.renameTo(target)) target else null
    }
}
