package net.kdt.pojavlaunch.infinity.core

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.kdt.pojavlaunch.BuildConfig
import net.kdt.pojavlaunch.R
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

object InfinityBranding {
    const val LAUNCHER_NAME = "Infinity Launcher"
    const val CREATOR_NAME = "JIGNESHGAMING"
    const val MADE_BY = "Made by JIGNESHGAMING"
    const val TAGLINE = "Minecraft Java, Anywhere."
    const val SEMVER = "2.0.0"

    const val URL_YOUTUBE = "https://www.youtube.com/@JIGNESH_GAMING-k7j"
    const val URL_INSTAGRAM = "https://www.instagram.com/_jignesh_734?fqnt=MWhrenJnZTMwNzdn"
    const val URL_DISCORD = "https://discord.gg/nyn75Un9MR"
    const val URL_GITHUB = "https://github.com/JIGNESH01-ai/Infinity-launcher"
    const val URL_RELEASES_API = "https://api.github.com/repos/JIGNESH01-ai/Infinity-launcher/releases/latest"
    const val URL_RELEASES_PAGE = "https://github.com/JIGNESH01-ai/Infinity-launcher/releases"

    const val MINECRAFT_COMPAT_INFO =
        "Minecraft: Java Edition (1.0 – Latest Releases, Snapshots, Alpha/Beta)\n" +
        "Loaders: Vanilla, Fabric, Legacy Fabric, Forge, NeoForge, Quilt, OptiFine, BTA\n" +
        "Platform: Android 9+ (API 28+) • ARM64 / ARM32 / x86_64"

    const val MOJANG_DISCLAIMER =
        "NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT."

    data class UpdateCheckResult(
        val success: Boolean,
        val updateAvailable: Boolean,
        val latestVersion: String?,
        val releaseName: String?,
        val releaseNotes: String?,
        val downloadUrl: String?,
        val message: String
    )

    data class LicenseEntry(
        val name: String,
        val license: String,
        val author: String,
        val url: String
    )

    val OPEN_SOURCE_LICENSES: List<LicenseEntry> = listOf(
        LicenseEntry("PojavLauncher", "GNU LGPL-3.0", "PojavLauncherTeam", "https://github.com/PojavLauncherTeam/PojavLauncher"),
        LicenseEntry("MojoLauncher Runtime & WSI", "GNU LGPL-3.0", "MojoLauncher Contributors", "https://github.com/MojoLauncher"),
        LicenseEntry("OpenJDK Mobile (Android builds)", "GNU GPL-2.0 + Classpath Exception", "OpenJDK / Adoptium / MojoLauncher", "https://openjdk.org"),
        LicenseEntry("GLFW & SDL3", "zlib / libpng License", "GLFW & libsdl.org", "https://www.glfw.org"),
        LicenseEntry("Caciocavallo", "GNU GPL-2.0 + Classpath Exception", "Caciocavallo Project", "https://github.com/MojoLauncher/caciocavallo"),
        LicenseEntry("MobileGlues / GL4ES / OpenLTW", "LGPL / MIT", "Swung0x48, ptitSeb, MojoLauncher", "https://github.com/MojoLauncher/LTW"),
        LicenseEntry("ANGLE & OpenAL Soft", "BSD-3-Clause / LGPL-2.0+", "Google ANGLE, kcat", "https://openal-soft.org"),
        LicenseEntry("MioLibPatcher & NoBlocklist", "Apache-2.0 / LGPL-3.0", "PojavLauncherTeam / MojoLauncher", "https://github.com/TeamPojavLauncher/MioLibPatcher"),
        LicenseEntry("Apache Commons IO & Compress", "Apache-2.0", "Apache Software Foundation", "https://commons.apache.org"),
        LicenseEntry("Gson", "Apache-2.0", "Google", "https://github.com/google/gson"),
        LicenseEntry("XZ for Java", "Public Domain (0BSD)", "Tukaani Project", "https://tukaani.org/xz/java.html"),
        LicenseEntry("AndroidX & Kotlin Coroutines", "Apache-2.0", "Google & JetBrains", "https://developer.android.com/jetpack")
    )

    @JvmStatic
    fun openExternalLink(context: Context, url: String, label: String): Boolean {
        return try {
            val uri = Uri.parse(url)
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                context,
                context.getString(R.string.inf_link_open_failed, label),
                Toast.LENGTH_LONG
            ).show()
            false
        } catch (_: Exception) {
            Toast.makeText(
                context,
                context.getString(R.string.inf_link_open_failed, label),
                Toast.LENGTH_LONG
            ).show()
            false
        }
    }

    suspend fun checkForUpdates(): UpdateCheckResult = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(URL_RELEASES_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "InfinityLauncher/$SEMVER")
            }
            val code = conn.responseCode
            if (code == 404) {
                return@withContext UpdateCheckResult(
                    success = true,
                    updateAvailable = false,
                    latestVersion = null,
                    releaseName = null,
                    releaseNotes = null,
                    downloadUrl = URL_RELEASES_PAGE,
                    message = "No published GitHub release found yet. Installed: ${BuildConfig.VERSION_NAME}"
                )
            }
            if (code !in 200..299) {
                return@withContext UpdateCheckResult(
                    success = false,
                    updateAvailable = false,
                    latestVersion = null,
                    releaseName = null,
                    releaseNotes = null,
                    downloadUrl = URL_RELEASES_PAGE,
                    message = "Update check returned HTTP $code."
                )
            }
            val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name", "").trim()
            val name = json.optString("name", tag).trim()
            val notes = json.optString("body", "").trim()
            val htmlUrl = json.optString("html_url", URL_RELEASES_PAGE).trim()
            val normalizedTag = tag.removePrefix("v").removePrefix("V")
            val isNewer = normalizedTag.isNotEmpty() && compareSemVer(normalizedTag, SEMVER) > 0
            val msg = if (isNewer) {
                "Update available: $tag (installed: v$SEMVER)"
            } else {
                "You are up to date (installed: v$SEMVER, latest: ${if (tag.isEmpty()) "none" else tag})."
            }
            UpdateCheckResult(
                success = true,
                updateAvailable = isNewer,
                latestVersion = tag.ifEmpty { null },
                releaseName = name.ifEmpty { null },
                releaseNotes = notes.ifEmpty { null },
                downloadUrl = htmlUrl,
                message = msg
            )
        } catch (e: Exception) {
            UpdateCheckResult(
                success = false,
                updateAvailable = false,
                latestVersion = null,
                releaseName = null,
                releaseNotes = null,
                downloadUrl = URL_RELEASES_PAGE,
                message = "Could not check updates: ${e.message ?: "network unavailable"}"
            )
        } finally {
            conn?.disconnect()
        }
    }

    internal fun compareSemVer(remote: String, local: String): Int {
        val rParts = remote.split("-", limit = 2)[0].split(".").map { it.toIntOrNull() ?: 0 }
        val lParts = local.split("-", limit = 2)[0].split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val rv = rParts.getOrElse(i) { 0 }
            val lv = lParts.getOrElse(i) { 0 }
            if (rv != lv) return rv.compareTo(lv)
        }
        return 0
    }
}
