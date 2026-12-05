package net.kdt.pojavlaunch.infinity.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.kdt.pojavlaunch.Tools
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.UUID

object MinecraftServerPinger {

    data class SavedServer(
        val id: String = UUID.randomUUID().toString(),
        var name: String,
        var address: String,
        var port: Int = 25565,
        var favorite: Boolean = false,
        var lastJoinedMs: Long = 0L,
        var linkedInstanceDir: String? = null
    )

    enum class PingState { NOT_CHECKED, PINGING, ONLINE, OFFLINE }

    data class PingResult(
        val state: PingState,
        val latencyMs: Long = -1L,
        val onlinePlayers: Int = 0,
        val maxPlayers: Int = 0,
        val versionName: String = "",
        val motd: String = "",
        val faviconBase64: String? = null,
        val errorMessage: String? = null,
        val checkedAtMs: Long = 0L
    ) {
        fun decodeFavicon(): Bitmap? {
            val raw = faviconBase64 ?: return null
            val b64 = raw.substringAfter("base64,", raw)
            return try {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun serversFile(): File = File(Tools.DIR_DATA, "infinity_servers.json")

    @Synchronized
    fun loadServers(): MutableList<SavedServer> {
        val f = serversFile()
        if (!f.isFile) return mutableListOf()
        return try {
            val type = object : TypeToken<MutableList<SavedServer>>() {}.type
            Tools.GLOBAL_GSON.fromJson(f.readText(), type) ?: mutableListOf()
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    @Synchronized
    fun saveServers(list: List<SavedServer>) {
        try {
            val f = serversFile()
            f.parentFile?.mkdirs()
            f.writeText(Tools.GLOBAL_GSON.toJson(list))
        } catch (_: Exception) {}
    }

    fun exportBackupJson(): String = Tools.GLOBAL_GSON.toJson(loadServers())

    fun importBackupJson(json: String): Int {
        val type = object : TypeToken<List<SavedServer>>() {}.type
        val incoming: List<SavedServer> = Tools.GLOBAL_GSON.fromJson(json, type) ?: return 0
        val current = loadServers()
        val seen = current.map { "${it.address.lowercase()}:${it.port}" }.toMutableSet()
        var added = 0
        for (srv in incoming) {
            if (srv.address.isBlank()) continue
            val key = "${srv.address.trim().lowercase()}:${srv.port.coerceIn(1, 65535)}"
            if (seen.add(key)) {
                current.add(
                    SavedServer(
                        name = srv.name.ifBlank { srv.address },
                        address = srv.address.trim(),
                        port = srv.port.coerceIn(1, 65535),
                        favorite = srv.favorite,
                        lastJoinedMs = srv.lastJoinedMs,
                        linkedInstanceDir = srv.linkedInstanceDir
                    )
                )
                added++
            }
        }
        saveServers(current)
        return added
    }

    /** Performs a real Minecraft Java 1.7+ Server List Ping (SLP) over TCP. */
    suspend fun pingServer(host: String, port: Int, timeoutMs: Int = 4500): PingResult = withContext(Dispatchers.IO) {
        val cleanHost = host.trim()
        val cleanPort = port.coerceIn(1, 65535)
        if (cleanHost.isEmpty()) {
            return@withContext PingResult(PingState.OFFLINE, errorMessage = "Empty address", checkedAtMs = System.currentTimeMillis())
        }
        var socket: Socket? = null
        try {
            val connectStart = System.currentTimeMillis()
            socket = Socket()
            socket.soTimeout = timeoutMs
            socket.connect(InetSocketAddress(cleanHost, cleanPort), timeoutMs)
            val connectLatency = (System.currentTimeMillis() - connectStart).coerceAtLeast(1L)

            val out = DataOutputStream(socket.getOutputStream())
            val input = DataInputStream(socket.getInputStream())

            // Build Handshake packet (packet id 0x00, protocol 765, next state 1 = status)
            val handshakeBody = ByteArrayOutputStream()
            val hOut = DataOutputStream(handshakeBody)
            writeVarInt(hOut, 0x00)
            writeVarInt(hOut, 765)
            val hostBytes = cleanHost.toByteArray(StandardCharsets.UTF_8)
            writeVarInt(hOut, hostBytes.size)
            hOut.write(hostBytes)
            hOut.writeShort(cleanPort)
            writeVarInt(hOut, 1)

            val hBytes = handshakeBody.toByteArray()
            writeVarInt(out, hBytes.size)
            out.write(hBytes)

            // Status Request packet (length 1, id 0x00)
            out.writeByte(0x01)
            out.writeByte(0x00)
            out.flush()

            // Read Status Response packet
            val packetLen = readVarInt(input)
            if (packetLen <= 0 || packetLen > 2 * 1024 * 1024) {
                throw IllegalStateException("Invalid SLP packet size: $packetLen")
            }
            val packetId = readVarInt(input)
            if (packetId != 0x00) {
                throw IllegalStateException("Unexpected SLP packet id: $packetId")
            }
            val jsonLen = readVarInt(input)
            if (jsonLen <= 0 || jsonLen > 2 * 1024 * 1024) {
                throw IllegalStateException("Invalid JSON length: $jsonLen")
            }
            val jsonBuf = ByteArray(jsonLen)
            input.readFully(jsonBuf)
            val jsonText = String(jsonBuf, StandardCharsets.UTF_8)

            // Measure round-trip with Ping packet (id 0x01 + 8-byte payload)
            var rtt = connectLatency
            try {
                val pingTime = System.currentTimeMillis()
                out.writeByte(0x09)
                out.writeByte(0x01)
                out.writeLong(pingTime)
                out.flush()
                readVarInt(input)
                val pongId = readVarInt(input)
                if (pongId == 0x01) {
                    input.readLong()
                    rtt = (System.currentTimeMillis() - pingTime).coerceAtLeast(1L)
                }
            } catch (_: Exception) {
                // Keep TCP connect latency if server closes after status response
            }

            val root = JSONObject(jsonText)
            val versionName = stripFormatting(root.optJSONObject("version")?.optString("name", "") ?: "")
            val playersObj = root.optJSONObject("players")
            val online = playersObj?.optInt("online", 0) ?: 0
            val max = playersObj?.optInt("max", 0) ?: 0
            val motd = extractMotd(root.opt("description")).trim()
            val favicon = root.optString("favicon", "").takeIf { it.isNotBlank() }

            PingResult(
                state = PingState.ONLINE,
                latencyMs = rtt,
                onlinePlayers = online,
                maxPlayers = max,
                versionName = versionName,
                motd = motd,
                faviconBase64 = favicon,
                checkedAtMs = System.currentTimeMillis()
            )
        } catch (e: Exception) {
            PingResult(
                state = PingState.OFFLINE,
                errorMessage = e.message ?: e.javaClass.simpleName,
                checkedAtMs = System.currentTimeMillis()
            )
        } finally {
            try { socket?.close() } catch (_: Exception) {}
        }
    }

    internal fun extractMotd(node: Any?): String {
        val sb = StringBuilder()
        when (node) {
            is String -> sb.append(node)
            is JSONObject -> {
                sb.append(node.optString("text", ""))
                val extra = node.optJSONArray("extra")
                if (extra != null) {
                    for (i in 0 until extra.length()) {
                        sb.append(extractMotd(extra.opt(i)))
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    sb.append(extractMotd(node.opt(i)))
                }
            }
        }
        return stripFormatting(sb.toString()).replace(Regex("\\s+"), " ")
    }

    internal fun stripFormatting(text: String): String =
        text.replace(Regex("\u00A7[0-9a-fk-orA-FK-OR]"), "")

    private fun writeVarInt(out: DataOutputStream, value: Int) {
        var v = value
        while (true) {
            if ((v and 0x7F.inv()) == 0) {
                out.writeByte(v)
                return
            }
            out.writeByte((v and 0x7F) or 0x80)
            v = v ushr 7
        }
    }

    private fun readVarInt(input: DataInputStream): Int {
        var numRead = 0
        var result = 0
        while (true) {
            val read = input.readByte().toInt()
            val value = read and 0x7F
            result = result or (value shl (7 * numRead))
            numRead++
            if (numRead > 5) throw IllegalStateException("VarInt too large")
            if ((read and 0x80) == 0) break
        }
        return result
    }
}
