package net.kdt.pojavlaunch.infinity.core

import com.google.gson.reflect.TypeToken
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.instances.Instances
import java.io.File

object PlaytimeTracker {
    data class SessionRecord(
        val instanceName: String,
        val versionId: String,
        val startedAtMs: Long,
        val durationSec: Long
    )

    private fun sessionsFile(): File = File(Tools.DIR_DATA, "infinity_sessions.json")

    @Synchronized
    fun loadSessions(): List<SessionRecord> {
        val f = sessionsFile()
        if (!f.isFile) return emptyList()
        return try {
            val type = object : TypeToken<List<SessionRecord>>() {}.type
            Tools.GLOBAL_GSON.fromJson<List<SessionRecord>>(f.readText(), type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    @JvmStatic
    fun appendSession(instanceName: String, versionId: String, startedAtMs: Long, durationSec: Long) {
        try {
            val current = loadSessions().toMutableList()
            current.add(0, SessionRecord(instanceName, versionId, startedAtMs, durationSec))
            val trimmed = current.take(100)
            val f = sessionsFile()
            f.parentFile?.mkdirs()
            f.writeText(Tools.GLOBAL_GSON.toJson(trimmed))
        } catch (_: Exception) {}
    }

    @Synchronized
    fun clearSessions() {
        try { sessionsFile().delete() } catch (_: Exception) {}
    }

    /** Finds the most recently modified Minecraft world across the selected instance (or all instances). */
    fun detectLastPlayedWorldName(): String? {
        return try {
            val inst = Instances.loadSelectedInstance() ?: return null
            val saves = File(inst.gameDirectory, "saves")
            if (!saves.isDirectory) return null
            val dirs = saves.listFiles { f -> f.isDirectory && File(f, "level.dat").isFile } ?: return null
            val latest = dirs.maxByOrNull { File(it, "level.dat").lastModified() } ?: return null
            val info = NbtWorldReader.readWorld(latest)
            info.levelName
        } catch (_: Exception) {
            null
        }
    }
}
