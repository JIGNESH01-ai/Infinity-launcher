package net.kdt.pojavlaunch.infinity.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.google.gson.reflect.TypeToken
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.authenticator.AuthType
import net.kdt.pojavlaunch.authenticator.accounts.Account
import net.kdt.pojavlaunch.authenticator.accounts.Accounts
import net.kdt.pojavlaunch.authenticator.accounts.SkinHeadRenderer
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.random.Random

object AccountStore {
    private const val KEYSTORE_ALIAS = "infinity_launcher_vault_aes"
    private val USERNAME_REGEX = Regex("^[a-zA-Z0-9_]{3,16}$")

    data class AccountMeta(
        var accountKey: String = "",
        var isGuest: Boolean = false,
        var skinPreset: String = "steve", // "steve", "alex", "custom"
        var customSkinPath: String? = null,
        var skinModel: String = "classic", // "classic", "slim"
        var gamertag: String? = null,
        var lastLoginAtMs: Long = 0L,
        var rememberAccount: Boolean = true,
        var linkedInstanceDir: String? = null,
        var preferredRamMb: Int = 0
    )

    data class PortableAccountBackup(
        val username: String,
        val authType: String,
        val profileId: String,
        val gamertag: String?,
        val meta: AccountMeta
    )

    private fun metaFile(): File = File(Tools.DIR_DATA, "infinity_account_meta.json")

    fun isValidUsername(name: String): Boolean = USERNAME_REGEX.matches(name.trim())

    fun validationHint(name: String): String? {
        val t = name.trim()
        return when {
            t.length < 3 -> "Username must be at least 3 characters."
            t.length > 16 -> "Username must be at most 16 characters."
            !USERNAME_REGEX.matches(t) -> "Only English letters (A-Z), numbers (0-9), and underscores (_) are allowed."
            else -> null
        }
    }

    fun getAccountKey(account: Account): String {
        val loc = account.saveFileName
        if (!loc.isNullOrBlank()) return loc
        return "${account.authType.name}_${account.username}_${account.profileId}"
    }

    @Synchronized
    private fun loadAllMeta(): MutableMap<String, AccountMeta> {
        val f = metaFile()
        if (!f.isFile) return mutableMapOf()
        return try {
            val type = object : TypeToken<MutableMap<String, AccountMeta>>() {}.type
            Tools.GLOBAL_GSON.fromJson(f.readText(), type) ?: mutableMapOf()
        } catch (_: Exception) {
            mutableMapOf()
        }
    }

    @Synchronized
    private fun saveAllMeta(map: Map<String, AccountMeta>) {
        try {
            val f = metaFile()
            f.parentFile?.mkdirs()
            f.writeText(Tools.GLOBAL_GSON.toJson(map))
        } catch (_: Exception) {}
    }

    fun getMeta(account: Account): AccountMeta {
        val key = getAccountKey(account)
        val map = loadAllMeta()
        return map[key] ?: AccountMeta(accountKey = key, gamertag = account.gamertag)
    }

    fun updateMeta(account: Account, block: (AccountMeta) -> Unit) {
        val key = getAccountKey(account)
        val map = loadAllMeta()
        val m = map[key] ?: AccountMeta(accountKey = key, gamertag = account.gamertag)
        block(m)
        map[key] = m
        saveAllMeta(map)
    }

    fun removeMeta(account: Account) {
        val key = getAccountKey(account)
        val map = loadAllMeta()
        if (map.remove(key) != null) saveAllMeta(map)
        getOfflineHeadFile(key).delete()
    }

    @JvmStatic
    fun recordLogin(account: Account) {
        updateMeta(account) {
            it.lastLoginAtMs = System.currentTimeMillis()
            if (!account.gamertag.isNullOrBlank()) it.gamertag = account.gamertag
        }
    }

    fun offlineUuidForUsername(username: String): String {
        val bytes = "OfflinePlayer:$username".toByteArray(StandardCharsets.UTF_8)
        return UUID.nameUUIDFromBytes(bytes).toString()
    }

    fun createOfflineAccount(
        username: String,
        skinPreset: String = "steve",
        isGuest: Boolean = false,
        remember: Boolean = true
    ): Account {
        val clean = username.trim()
        require(isValidUsername(clean)) { validationHint(clean) ?: "Invalid username" }
        val account = Accounts.create { acc ->
            acc.username = clean
            acc.authType = AuthType.LOCAL
            acc.isMicrosoft = false
            acc.accessToken = "0"
            acc.refreshToken = "0"
            acc.profileId = offlineUuidForUsername(clean)
        }
        updateMeta(account) {
            it.isGuest = isGuest
            it.skinPreset = skinPreset
            it.skinModel = if (skinPreset == "alex") "slim" else "classic"
            it.rememberAccount = remember
            it.lastLoginAtMs = System.currentTimeMillis()
        }
        renderAndCacheOfflineHead(account)
        Accounts.setCurrent(account)
        return account
    }

    fun createGuestAccount(): Account {
        val suffix = Random.nextInt(1000, 9999)
        return createOfflineAccount("Guest_$suffix", skinPreset = "steve", isGuest = true, remember = false)
    }

    fun duplicateOfflineAccount(source: Account, newUsername: String): Account {
        val srcMeta = getMeta(source)
        val dup = createOfflineAccount(newUsername, srcMeta.skinPreset, isGuest = false, remember = srcMeta.rememberAccount)
        updateMeta(dup) {
            it.customSkinPath = srcMeta.customSkinPath
            it.skinModel = srcMeta.skinModel
            it.linkedInstanceDir = srcMeta.linkedInstanceDir
            it.preferredRamMb = srcMeta.preferredRamMb
        }
        renderAndCacheOfflineHead(dup)
        return dup
    }

    fun applyCustomSkinToOffline(account: Account, skinFile: File, model: String) {
        updateMeta(account) {
            it.skinPreset = "custom"
            it.customSkinPath = skinFile.absolutePath
            it.skinModel = model
        }
        renderAndCacheOfflineHead(account)
    }

    fun getOfflineHeadFile(accountKey: String): File =
        File(Tools.DIR_CACHE, "inf-head-${accountKey.replace(Regex("[^a-zA-Z0-9_-]"), "_")}.png")

    fun renderAndCacheOfflineHead(account: Account): Bitmap? {
        val meta = getMeta(account)
        val skinBmp = when {
            meta.skinPreset == "custom" && !meta.customSkinPath.isNullOrBlank() && File(meta.customSkinPath!!).isFile ->
                BitmapFactory.decodeFile(meta.customSkinPath)
            meta.skinPreset == "alex" -> SkinManager.generateAlexSkinBitmap()
            else -> SkinManager.generateSteveSkinBitmap()
        } ?: return null
        val head = try {
            SkinHeadRenderer().render(112, skinBmp)
        } finally {
            skinBmp.recycle()
        } ?: return null
        try {
            val out = getOfflineHeadFile(getAccountKey(account))
            out.parentFile?.mkdirs()
            FileOutputStream(out).use { head.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } catch (_: Exception) {}
        return head
    }

    @JvmStatic
    fun getAvatarBitmap(account: Account?): Bitmap {
        if (account == null) {
            val steve = SkinManager.generateSteveSkinBitmap()
            return try {
                SkinHeadRenderer().render(96, steve) ?: steve
            } catch (_: Exception) {
                steve
            }
        }
        if (!account.isLocal) {
            val msFace = account.skinFace
            if (msFace != null) return msFace
        }
        val key = getAccountKey(account)
        val cached = getOfflineHeadFile(key)
        if (cached.isFile) {
            BitmapFactory.decodeFile(cached.absolutePath)?.let { return it }
        }
        return renderAndCacheOfflineHead(account) ?: SkinManager.generateSteveSkinBitmap()
    }

    fun exportPortableBackupJson(): String {
        val list = Accounts.load().accounts.map { acc ->
            // Intentionally excludes raw OAuth accessToken / refreshToken for security!
            PortableAccountBackup(
                username = acc.username,
                authType = acc.authType.name,
                profileId = acc.profileId,
                gamertag = acc.gamertag,
                meta = getMeta(acc)
            )
        }
        return Tools.GLOBAL_GSON.toJson(list)
    }

    fun importPortableBackupJson(json: String): Pair<Int, Int> {
        val type = object : TypeToken<List<PortableAccountBackup>>() {}.type
        val entries: List<PortableAccountBackup> = Tools.GLOBAL_GSON.fromJson(json, type) ?: return 0 to 0
        val existingNames = Accounts.load().accounts.map { "${it.authType.name}:${it.username.lowercase()}" }.toMutableSet()
        var imported = 0
        var skippedOnline = 0
        for (entry in entries) {
            if (entry.authType != AuthType.LOCAL.name) {
                // Microsoft / Ely.by accounts must be re-authenticated officially — never fabricate tokens
                skippedOnline++
                continue
            }
            if (!isValidUsername(entry.username)) continue
            val sig = "${AuthType.LOCAL.name}:${entry.username.lowercase()}"
            if (sig in existingNames) continue
            val created = createOfflineAccount(
                username = entry.username,
                skinPreset = entry.meta.skinPreset.ifBlank { "steve" },
                isGuest = entry.meta.isGuest,
                remember = entry.meta.rememberAccount
            )
            updateMeta(created) {
                it.skinModel = entry.meta.skinModel
                it.preferredRamMb = entry.meta.preferredRamMb
                it.linkedInstanceDir = entry.meta.linkedInstanceDir
                if (!entry.meta.customSkinPath.isNullOrBlank() && File(entry.meta.customSkinPath!!).isFile) {
                    it.customSkinPath = entry.meta.customSkinPath
                }
            }
            existingNames.add(sig)
            imported++
        }
        return imported to skippedOnline
    }

    fun isDefaultAccount(ctx: Context, account: Account): Boolean {
        val def = InfinityPrefs.getDefaultAccountFile(ctx)
        return !def.isNullOrBlank() && def == getAccountKey(account)
    }

    fun ensureDefaultAccountSelected(ctx: Context) {
        val def = InfinityPrefs.getDefaultAccountFile(ctx) ?: return
        try {
            val all = Accounts.load().accounts
            val target = all.firstOrNull { getAccountKey(it) == def }
            if (target != null && Accounts.getCurrent() == null) {
                Accounts.setCurrent(target)
            }
        } catch (_: Exception) {}
    }

    /** Android Keystore AES-256-GCM encryption helper for securing local credentials. */
    private fun getOrCreateSecretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getEntry(KEYSTORE_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        kg.init(spec)
        return kg.generateKey()
    }

    fun encryptWithKeystore(plainText: String): String? = try {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val enc = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        "KS1:${Base64.encodeToString(iv, Base64.NO_WRAP)}:${Base64.encodeToString(enc, Base64.NO_WRAP)}"
    } catch (_: Exception) {
        null
    }

    fun decryptWithKeystore(encoded: String): String? = try {
        if (!encoded.startsWith("KS1:")) null
        else {
            val parts = encoded.split(":", limit = 3)
            val iv = Base64.decode(parts[1], Base64.NO_WRAP)
            val enc = Base64.decode(parts[2], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(enc), StandardCharsets.UTF_8)
        }
    } catch (_: Exception) {
        null
    }

    fun tokenStatusLabel(account: Account): Pair<String, Boolean> {
        if (account.isLocal) return "Local only • No online auth" to true
        if (account.expiresAt <= 0L) return "Authenticated • Check status on launch" to true
        val remainingMs = account.expiresAt - System.currentTimeMillis()
        return if (remainingMs <= 0L) {
            "Token expired — Reauthenticate" to false
        } else {
            val hrs = remainingMs / 3_600_000L
            val mins = (remainingMs % 3_600_000L) / 60_000L
            if (hrs > 0) "Verified • Token valid (${hrs}h ${mins}m)" to true
            else "Verified • Token valid (${mins}m)" to true
        }
    }
}
