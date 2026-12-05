package net.kdt.pojavlaunch.infinity.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.authenticator.accounts.Account
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

object SkinManager {

    data class SkinEntry(
        val id: String = UUID.randomUUID().toString(),
        var name: String,
        val fileName: String,
        var model: String = "classic", // "classic" (Steve 4px) or "slim" (Alex 3px)
        var width: Int = 64,
        var height: Int = 64,
        var favorite: Boolean = false,
        var isBuiltIn: Boolean = false,
        val addedAtMs: Long = System.currentTimeMillis(),
        var lastUsedAtMs: Long = 0L
    )

    data class ValidationResult(
        val valid: Boolean,
        val width: Int,
        val height: Int,
        val isLegacy64x32: Boolean,
        val message: String
    )

    fun skinsDir(): File = File(Tools.DIR_GAME_HOME, "infinity_skins").apply { mkdirs() }
    fun capesDir(): File = File(Tools.DIR_GAME_HOME, "infinity_capes").apply { mkdirs() }
    private fun indexFile(): File = File(skinsDir(), "skins_index.json")

    fun ensureBuiltInSkins(): List<SkinEntry> {
        val list = loadIndex().toMutableList()
        var dirty = false

        fun ensurePreset(id: String, name: String, fileName: String, model: String, gen: () -> Bitmap) {
            val file = File(skinsDir(), fileName)
            if (!file.isFile) {
                val bmp = gen()
                try {
                    FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                } finally {
                    bmp.recycle()
                }
            }
            if (list.none { it.id == id }) {
                list.add(
                    SkinEntry(
                        id = id,
                        name = name,
                        fileName = fileName,
                        model = model,
                        width = 64,
                        height = 64,
                        isBuiltIn = true
                    )
                )
                dirty = true
            }
        }

        ensurePreset("preset_steve", "Classic Steve", "preset_steve.png", "classic") { generateSteveSkinBitmap() }
        ensurePreset("preset_alex", "Classic Alex", "preset_alex.png", "slim") { generateAlexSkinBitmap() }
        ensurePreset("preset_infinity", "Infinity Electric", "preset_infinity.png", "classic") { generateInfinitySkinBitmap() }

        // Remove stale entries whose files vanished
        val removed = list.removeAll { !File(skinsDir(), it.fileName).isFile }
        if (dirty || removed) saveIndex(list)
        return list
    }

    @Synchronized
    fun loadIndex(): List<SkinEntry> {
        val f = indexFile()
        if (!f.isFile) return emptyList()
        return try {
            val type = object : TypeToken<List<SkinEntry>>() {}.type
            Tools.GLOBAL_GSON.fromJson(f.readText(), type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun saveIndex(entries: List<SkinEntry>) {
        try {
            indexFile().writeText(Tools.GLOBAL_GSON.toJson(entries))
        } catch (_: Exception) {}
    }

    fun skinFile(entry: SkinEntry): File = File(skinsDir(), entry.fileName)

    fun validateSkinPng(bytes: ByteArray): ValidationResult {
        if (bytes.size < 24) return ValidationResult(false, 0, 0, false, "File is too small to be a PNG skin.")
        // Verify PNG magic bytes
        val pngSig = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        for (i in pngSig.indices) {
            if (bytes[i] != pngSig[i]) {
                return ValidationResult(false, 0, 0, false, "Invalid file format — only PNG skin images are supported.")
            }
        }
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        val w = opts.outWidth
        val h = opts.outHeight
        if (w <= 0 || h <= 0) return ValidationResult(false, 0, 0, false, "Could not decode PNG dimensions.")
        if (w > 1024 || h > 1024) return ValidationResult(false, w, h, false, "Skin resolution ${w}x${h} is too large (max 1024x1024).")
        val validModern = w >= 64 && w % 64 == 0 && w == h
        val validLegacy = w >= 64 && w % 64 == 0 && h == w / 2
        if (!validModern && !validLegacy) {
            return ValidationResult(
                false, w, h, false,
                "Invalid Minecraft skin size (${w}x${h}). Expected 64×64, 64×32, or an HD multiple (128×128, 256×256)."
            )
        }
        val label = when {
            validLegacy -> "${w}×${h} Legacy Skin (valid)"
            w == 64 -> "64×64 Modern Skin (valid)"
            else -> "${w}×${h} HD Skin (valid)"
        }
        return ValidationResult(true, w, h, validLegacy, label)
    }

    fun importSkinStream(name: String, stream: InputStream, model: String = "classic"): Pair<SkinEntry?, String> {
        val bytes = stream.readBytes()
        val check = validateSkinPng(bytes)
        if (!check.valid) return null to check.message
        val safeBase = name.removeSuffix(".png").replace(Regex("[^a-zA-Z0-9 _-]"), "").trim().ifBlank { "Custom Skin" }
        val fileName = "skin_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.png"
        val dest = File(skinsDir(), fileName)
        dest.writeBytes(bytes)
        val entry = SkinEntry(
            name = safeBase,
            fileName = fileName,
            model = model,
            width = check.width,
            height = check.height
        )
        val list = ensureBuiltInSkins().toMutableList()
        list.add(0, entry)
        saveIndex(list)
        return entry to check.message
    }

    fun toggleFavorite(id: String): Boolean {
        val list = ensureBuiltInSkins().toMutableList()
        val item = list.firstOrNull { it.id == id } ?: return false
        item.favorite = !item.favorite
        saveIndex(list)
        return item.favorite
    }

    fun updateModel(id: String, model: String) {
        val list = ensureBuiltInSkins().toMutableList()
        val item = list.firstOrNull { it.id == id } ?: return
        item.model = model
        saveIndex(list)
    }

    fun markUsed(id: String) {
        val list = ensureBuiltInSkins().toMutableList()
        val item = list.firstOrNull { it.id == id } ?: return
        item.lastUsedAtMs = System.currentTimeMillis()
        saveIndex(list)
    }

    fun deleteSkin(id: String): Boolean {
        val list = ensureBuiltInSkins().toMutableList()
        val item = list.firstOrNull { it.id == id } ?: return false
        if (item.isBuiltIn) return false
        skinFile(item).delete()
        list.remove(item)
        saveIndex(list)
        return true
    }

    fun backupSkinsToZip(destFile: File) {
        ZipBackupHelper.zipDirectoryToFile(skinsDir(), destFile, includeRootFolder = false)
    }

    /** Official Mojang Services API skin upload for authenticated Microsoft accounts. */
    suspend fun uploadSkinToMicrosoft(account: Account, skinFile: File, model: String): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            if (account.isLocal || account.accessToken == "0") {
                return@withContext false to "Selected account is not an authenticated Microsoft account."
            }
            var conn: HttpURLConnection? = null
            try {
                val boundary = "----InfinitySkin${System.currentTimeMillis()}"
                val variant = if (model == "slim") "slim" else "classic"
                conn = (URL("https://api.minecraftservices.com/minecraft/profile/skins").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 15000
                    readTimeout = 20000
                    setRequestProperty("Authorization", "Bearer ${account.accessToken}")
                    setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                    setRequestProperty("User-Agent", "InfinityLauncher/${InfinityBranding.SEMVER}")
                }
                DataOutputStream(conn.outputStream).use { dos ->
                    dos.writeBytes("--$boundary\r\n")
                    dos.writeBytes("Content-Disposition: form-data; name=\"variant\"\r\n\r\n")
                    dos.writeBytes("$variant\r\n")
                    dos.writeBytes("--$boundary\r\n")
                    dos.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\n")
                    dos.writeBytes("Content-Type: image/png\r\n\r\n")
                    FileInputStream(skinFile).use { fis -> fis.copyTo(dos) }
                    dos.writeBytes("\r\n--$boundary--\r\n")
                    dos.flush()
                }
                val code = conn.responseCode
                if (code in 200..299) {
                    account.updateSkinFace()
                    true to "Skin uploaded to Microsoft Minecraft profile (${variant})."
                } else {
                    val err = try { conn.errorStream?.bufferedReader()?.readText()?.take(180) } catch (_: Exception) { null }
                    false to "Microsoft upload failed (HTTP $code)${if (!err.isNullOrBlank()) ": $err" else ". Try reauthenticating."}"
                }
            } catch (e: Exception) {
                false to "Skin upload error: ${e.message ?: "network failure"}"
            } finally {
                conn?.disconnect()
            }
        }

    /** Generates a crisp built-in 64×64 Steve-inspired Minecraft skin bitmap. */
    fun generateSteveSkinBitmap(): Bitmap = buildSkin(
        skinTone = Color.parseColor("#C6906B"),
        skinShade = Color.parseColor("#AD7957"),
        hairColor = Color.parseColor("#3B281B"),
        eyeColor = Color.parseColor("#4B44B8"),
        shirtColor = Color.parseColor("#00A8A8"),
        shirtAccent = Color.parseColor("#008B8B"),
        pantsColor = Color.parseColor("#3D3990"),
        shoeColor = Color.parseColor("#545454"),
        slim = false
    )

    /** Generates a crisp built-in 64×64 Alex-inspired Minecraft skin bitmap. */
    fun generateAlexSkinBitmap(): Bitmap = buildSkin(
        skinTone = Color.parseColor("#E3B796"),
        skinShade = Color.parseColor("#CCA080"),
        hairColor = Color.parseColor("#B85D27"),
        eyeColor = Color.parseColor("#3F7C29"),
        shirtColor = Color.parseColor("#6E9E44"),
        shirtAccent = Color.parseColor("#567E34"),
        pantsColor = Color.parseColor("#5A4232"),
        shoeColor = Color.parseColor("#6E6E6E"),
        slim = true
    )

    /** Generates the custom Infinity Launcher electric-blue 64×64 gaming skin preset. */
    fun generateInfinitySkinBitmap(): Bitmap = buildSkin(
        skinTone = Color.parseColor("#D6A787"),
        skinShade = Color.parseColor("#BC8D6F"),
        hairColor = Color.parseColor("#111827"),
        eyeColor = Color.parseColor("#38BDF8"),
        shirtColor = Color.parseColor("#141B29"),
        shirtAccent = Color.parseColor("#1E88FF"),
        pantsColor = Color.parseColor("#0F172A"),
        shoeColor = Color.parseColor("#1E88FF"),
        slim = false,
        visorStripe = true
    )

    /** Generates the built-in 64×32 Infinity electric-blue cape texture preview. */
    fun generateInfinityCapeBitmap(): Bitmap {
        val bmp = Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint().apply { isAntiAlias = false; style = Paint.Style.FILL }
        // Base dark graphite cape (front 1..11, 1..17; back 12..22, 1..17)
        p.color = Color.parseColor("#0F172A")
        c.drawRect(0f, 0f, 22f, 17f, p)
        // Electric blue border
        p.color = Color.parseColor("#1E88FF")
        c.drawRect(1f, 1f, 11f, 2f, p)
        c.drawRect(1f, 16f, 11f, 17f, p)
        c.drawRect(1f, 1f, 2f, 17f, p)
        c.drawRect(10f, 1f, 11f, 17f, p)
        // Pixel infinity emblem in center of cape (front region x=1..10, y=1..16)
        p.color = Color.parseColor("#38BDF8")
        c.drawRect(2f, 7f, 5f, 10f, p)
        c.drawRect(7f, 7f, 10f, 10f, p)
        c.drawRect(5f, 8f, 7f, 9f, p)
        p.color = Color.parseColor("#0F172A")
        c.drawRect(3f, 8f, 4f, 9f, p)
        c.drawRect(8f, 8f, 9f, 9f, p)
        // Back inner lining
        p.color = Color.parseColor("#1E293B")
        c.drawRect(12f, 1f, 22f, 17f, p)
        return bmp
    }

    private fun buildSkin(
        skinTone: Int,
        skinShade: Int,
        hairColor: Int,
        eyeColor: Int,
        shirtColor: Int,
        shirtAccent: Int,
        pantsColor: Int,
        shoeColor: Int,
        slim: Boolean,
        visorStripe: Boolean = false
    ): Bitmap {
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint().apply { isAntiAlias = false; style = Paint.Style.FILL }
        fun px(x: Int, y: Int, w: Int, h: Int, col: Int) {
            p.color = col
            c.drawRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), p)
        }

        // Head base (0..32, 0..16)
        px(8, 0, 16, 8, hairColor)       // top & bottom
        px(0, 8, 32, 8, skinTone)        // sides + front + back
        px(24, 8, 8, 8, hairColor)       // back hair
        px(0, 8, 8, 4, hairColor)        // right side hair
        px(16, 8, 8, 4, hairColor)       // left side hair
        px(8, 8, 8, 2, hairColor)        // bangs
        px(8, 10, 1, 1, hairColor)
        px(15, 10, 1, 1, hairColor)
        // Eyes
        px(9, 12, 1, 1, Color.WHITE)
        px(10, 12, 1, 1, eyeColor)
        px(13, 12, 1, 1, eyeColor)
        px(14, 12, 1, 1, Color.WHITE)
        // Nose & mouth
        px(11, 13, 2, 1, skinShade)
        px(10, 14, 4, 1, skinShade)
        // Subtle headset / electric blue accent on hat overlay for Infinity skin
        if (visorStripe) {
            px(40, 10, 8, 1, Color.parseColor("#38BDF8"))
            px(32, 11, 8, 2, Color.parseColor("#1E88FF"))
            px(48, 11, 8, 2, Color.parseColor("#1E88FF"))
        }

        // Torso (16..40, 16..32)
        px(16, 16, 24, 16, shirtColor)
        px(20, 20, 8, 12, shirtColor)
        // Collar / infinity stripe
        px(22, 20, 4, 1, skinTone)
        px(20, 24, 8, 2, shirtAccent)
        px(22, 23, 4, 4, shirtAccent)
        px(23, 24, 2, 2, shirtColor)
        px(20, 31, 8, 1, shirtAccent)

        // Right arm (40..56, 16..32) & Left arm (32..48, 48..64)
        val aw = if (slim) 14 else 16
        px(40, 16, aw, 16, skinTone)
        px(40, 16, aw, 8, shirtColor)
        px(40, 23, aw, 1, shirtAccent)
        px(32, 48, aw, 16, skinTone)
        px(32, 48, aw, 8, shirtColor)
        px(32, 55, aw, 1, shirtAccent)

        // Right leg (0..16, 16..32) & Left leg (16..32, 48..64)
        px(0, 16, 16, 16, pantsColor)
        px(0, 29, 16, 3, shoeColor)
        px(16, 48, 16, 16, pantsColor)
        px(16, 61, 16, 3, shoeColor)

        return bmp
    }
}
