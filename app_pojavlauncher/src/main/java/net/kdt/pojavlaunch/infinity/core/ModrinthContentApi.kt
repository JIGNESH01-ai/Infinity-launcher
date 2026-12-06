package net.kdt.pojavlaunch.infinity.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Full Modrinth v2 REST API client powering the unified Content Hub
 * (MODPACKS, MODS, TEXTURE PACKS, SHADERS) and Plugin/Datapack Marketplace.
 * Uses real HTTP requests, real facets, real version/dependency inspection,
 * SHA-1 verification hashes, and low-RAM downsampled image caching.
 */
object ModrinthContentApi {
    private const val BASE = "https://api.modrinth.com/v2"
    private const val USER_AGENT = "JIGNESHGAMING/InfinityLauncher/${InfinityBranding.SEMVER} (github.com/JIGNESH01-ai/Infinity-launcher)"

    enum class ProjectType(val apiValue: String, val displayName: String) {
        MODPACK("modpack", "Modpacks"),
        MOD("mod", "Mods"),
        TEXTURE_PACK("resourcepack", "Texture Packs"),
        SHADER("shader", "Shaders"),
        DATAPACK("datapack", "Datapacks"),
        PLUGIN("plugin", "Plugins")
    }

    enum class SortMode(val apiValue: String, val label: String) {
        POPULAR("follows", "Popular"),
        DOWNLOADS("downloads", "Most Downloads"),
        UPDATED("updated", "Recently Updated"),
        RELEVANCE("relevance", "Relevance"),
        NEWEST("newest", "Newest")
    }

    data class SearchHit(
        val projectId: String,
        val slug: String,
        val projectType: String,
        val title: String,
        val description: String,
        val author: String,
        val downloads: Long,
        val follows: Long,
        val iconUrl: String?,
        val featuredGalleryUrl: String?,
        val galleryUrls: List<String>,
        val categories: List<String>,
        val versions: List<String>,
        val latestVersion: String,
        val dateModified: String,
        val license: String,
        val clientSide: String,
        val serverSide: String
    )

    data class SearchPage(
        val hits: List<SearchHit>,
        val offset: Int,
        val limit: Int,
        val totalHits: Int,
        val error: String? = null
    )

    data class DependencyInfo(
        val projectId: String?,
        val versionId: String?,
        val dependencyType: String // required, optional, incompatible, embedded
    )

    data class VersionInfo(
        val id: String,
        val projectId: String,
        val name: String,
        val versionNumber: String,
        val versionType: String, // release, beta, alpha
        val gameVersions: List<String>,
        val loaders: List<String>,
        val fileName: String,
        val fileUrl: String,
        val fileSize: Long,
        val sha1: String?,
        val sha512: String?,
        val datePublished: String,
        val changelog: String,
        val dependencies: List<DependencyInfo>
    )

    data class ProjectDetail(
        val id: String,
        val slug: String,
        val title: String,
        val description: String,
        val body: String,
        val downloads: Long,
        val followers: Long,
        val iconUrl: String?,
        val galleryUrls: List<String>,
        val galleryTitles: List<String>,
        val categories: List<String>,
        val loaders: List<String>,
        val gameVersions: List<String>,
        val licenseId: String,
        val sourceUrl: String?,
        val wikiUrl: String?,
        val issuesUrl: String?,
        val clientSide: String,
        val serverSide: String
    )

    // Small memory-safe LRU cache (max ~6 MB for low-end Android devices)
    private val imageCache = object : LruCache<String, Bitmap>(6 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    fun clearImageCache() {
        imageCache.evictAll()
    }

    suspend fun search(
        type: ProjectType,
        query: String = "",
        sort: SortMode = SortMode.POPULAR,
        mcVersion: String? = null,
        loader: String? = null,
        offset: Int = 0,
        limit: Int = 20
    ): SearchPage = withContext(Dispatchers.IO) {
        try {
            val facets = JSONArray()
            facets.put(JSONArray().put("project_type:${type.apiValue}"))
            val cleanMc = mcVersion?.trim()?.takeIf { it.isNotEmpty() && !it.equals("all", true) }
            if (cleanMc != null) {
                val extracted = Regex("""1\.\d+(?:\.\d+)?""").find(cleanMc)?.value ?: cleanMc
                facets.put(JSONArray().put("versions:$extracted"))
            }
            val cleanLoader = loader?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "all" }
            if (cleanLoader != null) {
                facets.put(JSONArray().put("categories:$cleanLoader"))
            }

            val qEnc = URLEncoder.encode(query.trim(), "UTF-8")
            val fEnc = URLEncoder.encode(facets.toString(), "UTF-8")
            val idx = if (query.isBlank() && sort == SortMode.RELEVANCE) "downloads" else sort.apiValue
            val url = "$BASE/search?query=$qEnc&facets=$fEnc&index=$idx&offset=$offset&limit=$limit"

            val body = httpGet(url)
            val root = JSONObject(body)
            val arr = root.optJSONArray("hits") ?: JSONArray()
            val out = ArrayList<SearchHit>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val gArr = o.optJSONArray("gallery")
                val gUrls = ArrayList<String>()
                if (gArr != null) {
                    for (g in 0 until gArr.length()) {
                        gArr.optString(g, "").takeIf { it.startsWith("http") }?.let { gUrls.add(it) }
                    }
                }
                val cats = jsonStringList(o.optJSONArray("categories"))
                val vers = jsonStringList(o.optJSONArray("versions"))
                out.add(
                    SearchHit(
                        projectId = o.optString("project_id", ""),
                        slug = o.optString("slug", ""),
                        projectType = o.optString("project_type", type.apiValue),
                        title = o.optString("title", "Untitled"),
                        description = o.optString("description", ""),
                        author = o.optString("author", "Unknown"),
                        downloads = o.optLong("downloads", 0L),
                        follows = o.optLong("follows", 0L),
                        iconUrl = o.optString("icon_url", "").takeIf { it.startsWith("http") },
                        featuredGalleryUrl = o.optString("featured_gallery", "").takeIf { it.startsWith("http") },
                        galleryUrls = gUrls,
                        categories = cats,
                        versions = vers,
                        latestVersion = o.optString("latest_version", vers.lastOrNull() ?: ""),
                        dateModified = o.optString("date_modified", "").take(10),
                        license = o.optString("license", ""),
                        clientSide = o.optString("client_side", "unknown"),
                        serverSide = o.optString("server_side", "unknown")
                    )
                )
            }
            SearchPage(
                hits = out,
                offset = root.optInt("offset", offset),
                limit = root.optInt("limit", limit),
                totalHits = root.optInt("total_hits", out.size)
            )
        } catch (e: Exception) {
            SearchPage(
                hits = emptyList(),
                offset = offset,
                limit = limit,
                totalHits = 0,
                error = e.message ?: "Network error contacting Modrinth"
            )
        }
    }

    suspend fun getProjectDetail(idOrSlug: String): ProjectDetail? = withContext(Dispatchers.IO) {
        try {
            val enc = URLEncoder.encode(idOrSlug, "UTF-8")
            val o = JSONObject(httpGet("$BASE/project/$enc"))
            val gArr = o.optJSONArray("gallery")
            val gUrls = ArrayList<String>()
            val gTitles = ArrayList<String>()
            if (gArr != null) {
                for (i in 0 until gArr.length()) {
                    val g = gArr.optJSONObject(i) ?: continue
                    val u = g.optString("url", "")
                    if (u.startsWith("http")) {
                        gUrls.add(u)
                        gTitles.add(g.optString("title", ""))
                    }
                }
            }
            val lic = o.optJSONObject("license")?.optString("id", "") ?: ""
            ProjectDetail(
                id = o.optString("id", idOrSlug),
                slug = o.optString("slug", idOrSlug),
                title = o.optString("title", idOrSlug),
                description = o.optString("description", ""),
                body = o.optString("body", ""),
                downloads = o.optLong("downloads", 0L),
                followers = o.optLong("followers", 0L),
                iconUrl = o.optString("icon_url", "").takeIf { it.startsWith("http") },
                galleryUrls = gUrls,
                galleryTitles = gTitles,
                categories = jsonStringList(o.optJSONArray("categories")),
                loaders = jsonStringList(o.optJSONArray("loaders")),
                gameVersions = jsonStringList(o.optJSONArray("game_versions")),
                licenseId = lic,
                sourceUrl = o.optString("source_url", "").takeIf { it.startsWith("http") },
                wikiUrl = o.optString("wiki_url", "").takeIf { it.startsWith("http") },
                issuesUrl = o.optString("issues_url", "").takeIf { it.startsWith("http") },
                clientSide = o.optString("client_side", "unknown"),
                serverSide = o.optString("server_side", "unknown")
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getProjectVersions(
        idOrSlug: String,
        mcVersion: String? = null,
        loader: String? = null
    ): List<VersionInfo> = withContext(Dispatchers.IO) {
        try {
            val enc = URLEncoder.encode(idOrSlug, "UTF-8")
            val params = ArrayList<String>()
            val cleanMc = mcVersion?.trim()?.takeIf { it.isNotEmpty() && !it.equals("all", true) }
            if (cleanMc != null) {
                val extracted = Regex("""1\.\d+(?:\.\d+)?""").find(cleanMc)?.value ?: cleanMc
                params.add("game_versions=" + URLEncoder.encode(JSONArray().put(extracted).toString(), "UTF-8"))
            }
            val cleanLoader = loader?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "all" }
            if (cleanLoader != null) {
                params.add("loaders=" + URLEncoder.encode(JSONArray().put(cleanLoader).toString(), "UTF-8"))
            }
            val qs = if (params.isEmpty()) "" else "?" + params.joinToString("&")
            val arr = JSONArray(httpGet("$BASE/project/$enc/version$qs"))
            val out = ArrayList<VersionInfo>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val files = o.optJSONArray("files") ?: continue
                var picked: JSONObject? = null
                for (fi in 0 until files.length()) {
                    val f = files.optJSONObject(fi) ?: continue
                    if (f.optBoolean("primary", false)) { picked = f; break }
                }
                if (picked == null && files.length() > 0) picked = files.optJSONObject(0)
                if (picked == null) continue
                val fileUrl = picked.optString("url", "")
                if (!fileUrl.startsWith("http")) continue
                val hashes = picked.optJSONObject("hashes")
                val depsArr = o.optJSONArray("dependencies")
                val deps = ArrayList<DependencyInfo>()
                if (depsArr != null) {
                    for (di in 0 until depsArr.length()) {
                        val d = depsArr.optJSONObject(di) ?: continue
                        deps.add(
                            DependencyInfo(
                                projectId = d.optString("project_id", "").takeIf { it.isNotBlank() && it != "null" },
                                versionId = d.optString("version_id", "").takeIf { it.isNotBlank() && it != "null" },
                                dependencyType = d.optString("dependency_type", "optional")
                            )
                        )
                    }
                }
                out.add(
                    VersionInfo(
                        id = o.optString("id", ""),
                        projectId = o.optString("project_id", idOrSlug),
                        name = o.optString("name", o.optString("version_number", "Release")),
                        versionNumber = o.optString("version_number", ""),
                        versionType = o.optString("version_type", "release"),
                        gameVersions = jsonStringList(o.optJSONArray("game_versions")),
                        loaders = jsonStringList(o.optJSONArray("loaders")),
                        fileName = picked.optString("filename", "download.jar"),
                        fileUrl = fileUrl,
                        fileSize = picked.optLong("size", 0L),
                        sha1 = hashes?.optString("sha1", "")?.takeIf { it.isNotBlank() },
                        sha512 = hashes?.optString("sha512", "")?.takeIf { it.isNotBlank() },
                        datePublished = o.optString("date_published", "").take(10),
                        changelog = o.optString("changelog", ""),
                        dependencies = deps
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Check Modrinth for a newer version of a local mod using its SHA-1 hash. */
    suspend fun lookupLatestBySha1(sha1: String, mcVersion: String?, loader: String?): VersionInfo? =
        withContext(Dispatchers.IO) {
            try {
                val payload = JSONObject().apply {
                    put("loaders", JSONArray().apply {
                        val l = loader?.lowercase()?.takeIf { it in listOf("fabric", "forge", "neoforge", "quilt") }
                        if (l != null) put(l)
                    })
                    put("game_versions", JSONArray().apply {
                        val v = mcVersion?.let { Regex("""1\.\d+(?:\.\d+)?""").find(it)?.value }
                        if (v != null) put(v)
                    })
                }
                val url = "$BASE/version_file/${URLEncoder.encode(sha1, "UTF-8")}/update?algorithm=sha1"
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("User-Agent", USER_AGENT)
                }
                try {
                    conn.outputStream.use { it.write(payload.toString().toByteArray(StandardCharsets.UTF_8)) }
                    if (conn.responseCode !in 200..299) return@withContext null
                    val o = JSONObject(BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() })
                    val files = o.optJSONArray("files") ?: return@withContext null
                    val picked = (0 until files.length()).mapNotNull { files.optJSONObject(it) }
                        .firstOrNull { it.optBoolean("primary", false) } ?: files.optJSONObject(0) ?: return@withContext null
                    val hashes = picked.optJSONObject("hashes")
                    VersionInfo(
                        id = o.optString("id", ""),
                        projectId = o.optString("project_id", ""),
                        name = o.optString("name", o.optString("version_number", "")),
                        versionNumber = o.optString("version_number", ""),
                        versionType = o.optString("version_type", "release"),
                        gameVersions = jsonStringList(o.optJSONArray("game_versions")),
                        loaders = jsonStringList(o.optJSONArray("loaders")),
                        fileName = picked.optString("filename", "mod.jar"),
                        fileUrl = picked.optString("url", ""),
                        fileSize = picked.optLong("size", 0L),
                        sha1 = hashes?.optString("sha1", "")?.takeIf { it.isNotBlank() },
                        sha512 = hashes?.optString("sha512", "")?.takeIf { it.isNotBlank() },
                        datePublished = o.optString("date_published", "").take(10),
                        changelog = o.optString("changelog", ""),
                        dependencies = emptyList()
                    )
                } finally {
                    conn.disconnect()
                }
            } catch (_: Exception) {
                null
            }
        }

    /** Downsampled, memory-safe async image fetch for project icons & gallery screenshots. */
    suspend fun fetchImage(url: String?, maxDimPx: Int = 256): Bitmap? {
        if (url.isNullOrBlank() || !url.startsWith("http")) return null
        val key = "$maxDimPx|$url"
        imageCache.get(key)?.let { if (!it.isRecycled) return it }
        return withContext(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 7000
                    readTimeout = 8000
                    setRequestProperty("User-Agent", USER_AGENT)
                    instanceFollowRedirects = true
                }
                if (conn.responseCode !in 200..299) return@withContext null
                val bytes = conn.inputStream.use { it.readBytes() }
                if (bytes.size > 6 * 1024 * 1024) return@withContext null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
                var sample = 1
                while ((bounds.outWidth / sample) > maxDimPx * 2 || (bounds.outHeight / sample) > maxDimPx * 2) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                if (bmp != null) imageCache.put(key, bmp)
                bmp
            } catch (_: Exception) {
                null
            } finally {
                conn?.disconnect()
            }
        }
    }

    fun formatCompactCount(n: Long): String = when {
        n >= 1_000_000_000L -> String.format("%.1fB", n / 1_000_000_000.0)
        n >= 1_000_000L -> String.format("%.1fM", n / 1_000_000.0)
        n >= 1_000L -> String.format("%.1fK", n / 1_000.0)
        else -> n.toString()
    }

    private fun httpGet(url: String): String {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 9000
                readTimeout = 10000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                throw RuntimeException("Modrinth API returned HTTP $code")
            }
            BufferedReader(InputStreamReader(conn.inputStream, StandardCharsets.UTF_8)).use { it.readText() }
        } finally {
            conn?.disconnect()
        }
    }

    private fun jsonStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val list = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            arr.optString(i, "").takeIf { it.isNotBlank() }?.let { list.add(it) }
        }
        return list
    }
}
