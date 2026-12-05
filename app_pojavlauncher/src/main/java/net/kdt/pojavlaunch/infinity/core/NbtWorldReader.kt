package net.kdt.pojavlaunch.infinity.core

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.util.zip.GZIPInputStream

/** Pure-Kotlin reader for Minecraft Java Edition GZIP-compressed binary NBT level.dat files. */
object NbtWorldReader {
    data class WorldInfo(
        val folder: File,
        val levelName: String,
        val lastPlayedMs: Long,
        val gameMode: String,
        val hardcore: Boolean,
        val versionName: String?,
        val worldTimeTicks: Long,
        val sizeBytes: Long,
        val iconFile: File?
    ) {
        val estimatedPlaytimeSec: Long
            get() = (worldTimeTicks / 20L).coerceAtLeast(0L)
    }

    fun readWorld(worldDir: File): WorldInfo {
        val levelDat = File(worldDir, "level.dat")
        val icon = File(worldDir, "icon.png").takeIf { it.isFile }
        val size = InfinityUi.folderSizeBytes(worldDir)
        var name = worldDir.name
        var lastPlayed = levelDat.lastModified()
        var gameType = -1
        var hardcore = false
        var versionName: String? = null
        var timeTicks = 0L

        if (levelDat.isFile) {
            try {
                val root = parseGzipNbt(levelDat)
                val data = (root["Data"] as? Map<*, *>) ?: root
                (data["LevelName"] as? String)?.takeIf { it.isNotBlank() }?.let { name = it }
                (data["LastPlayed"] as? Long)?.takeIf { it > 0L }?.let { lastPlayed = it }
                (data["GameType"] as? Int)?.let { gameType = it }
                (data["hardcore"] as? Byte)?.let { hardcore = it.toInt() != 0 }
                (data["Time"] as? Long)?.let { timeTicks = it }
                val verMap = data["Version"] as? Map<*, *>
                (verMap?.get("Name") as? String)?.let { versionName = it }
            } catch (_: Exception) {
                // Fall back gracefully to folder metadata if level.dat is old/corrupted/uncompressed
            }
        }

        val modeLabel = when {
            hardcore -> "Hardcore"
            gameType == 0 -> "Survival"
            gameType == 1 -> "Creative"
            gameType == 2 -> "Adventure"
            gameType == 3 -> "Spectator"
            else -> "Unknown"
        }

        return WorldInfo(
            folder = worldDir,
            levelName = name,
            lastPlayedMs = lastPlayed,
            gameMode = modeLabel,
            hardcore = hardcore,
            versionName = versionName,
            worldTimeTicks = timeTicks,
            sizeBytes = size,
            iconFile = icon
        )
    }

    private fun parseGzipNbt(file: File): Map<String, Any?> {
        FileInputStream(file).use { fis ->
            BufferedInputStream(fis).use { bis ->
                bis.mark(2)
                val b0 = bis.read()
                val b1 = bis.read()
                bis.reset()
                val raw = if (b0 == 0x1F && b1 == 0x8B) GZIPInputStream(bis) else bis
                DataInputStream(BufferedInputStream(raw)).use { dis ->
                    val rootType = dis.readUnsignedByte()
                    if (rootType != 10) return emptyMap()
                    dis.readUTF() // root tag name
                    return readCompound(dis, 0)
                }
            }
        }
    }

    private fun readCompound(dis: DataInputStream, depth: Int): Map<String, Any?> {
        if (depth > 16) return emptyMap()
        val map = LinkedHashMap<String, Any?>()
        while (true) {
            val tagType = dis.readUnsignedByte()
            if (tagType == 0) break // TAG_End
            val name = dis.readUTF()
            val keep = depth == 0 && name == "Data" ||
                depth == 1 && name in setOf("LevelName", "LastPlayed", "GameType", "hardcore", "Time", "Version") ||
                depth == 2 && name == "Name"
            val value = readPayload(dis, tagType, depth + 1, keep)
            if (keep) map[name] = value
        }
        return map
    }

    private fun readPayload(dis: DataInputStream, tagType: Int, depth: Int, keep: Boolean): Any? {
        return when (tagType) {
            1 -> dis.readByte()
            2 -> dis.readShort()
            3 -> dis.readInt()
            4 -> dis.readLong()
            5 -> dis.readFloat()
            6 -> dis.readDouble()
            7 -> { // Byte Array
                val len = dis.readInt().coerceAtLeast(0)
                skipFully(dis, len.toLong())
                null
            }
            8 -> dis.readUTF()
            9 -> { // List
                val elemType = dis.readUnsignedByte()
                val len = dis.readInt().coerceAtLeast(0)
                for (i in 0 until len) readPayload(dis, elemType, depth + 1, false)
                null
            }
            10 -> {
                if (keep && depth <= 3) readCompound(dis, depth)
                else { skipCompound(dis); null }
            }
            11 -> { // Int Array
                val len = dis.readInt().coerceAtLeast(0)
                skipFully(dis, len.toLong() * 4L)
                null
            }
            12 -> { // Long Array
                val len = dis.readInt().coerceAtLeast(0)
                skipFully(dis, len.toLong() * 8L)
                null
            }
            else -> throw IllegalStateException("Unknown NBT tag type: $tagType")
        }
    }

    private fun skipCompound(dis: DataInputStream) {
        while (true) {
            val t = dis.readUnsignedByte()
            if (t == 0) return
            val nameLen = dis.readUnsignedShort()
            skipFully(dis, nameLen.toLong())
            readPayload(dis, t, 99, false)
        }
    }

    private fun skipFully(dis: DataInputStream, bytes: Long) {
        var remaining = bytes
        while (remaining > 0L) {
            val skipped = dis.skip(remaining)
            if (skipped <= 0L) {
                if (dis.read() == -1) return
                remaining--
            } else {
                remaining -= skipped
            }
        }
    }
}
