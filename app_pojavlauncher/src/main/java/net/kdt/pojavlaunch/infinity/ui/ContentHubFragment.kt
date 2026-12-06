package net.kdt.pojavlaunch.infinity.ui

import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.kdt.mcgui.ProgressLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.extra.ExtraConstants
import net.kdt.pojavlaunch.extra.ExtraCore
import net.kdt.pojavlaunch.fragments.InstanceEditorFragment
import net.kdt.pojavlaunch.fragments.SearchModFragment
import net.kdt.pojavlaunch.infinity.core.DownloadCenterManager
import net.kdt.pojavlaunch.infinity.core.InfinityBranding
import net.kdt.pojavlaunch.infinity.core.InfinityDesignStore
import net.kdt.pojavlaunch.infinity.core.InfinityToast
import net.kdt.pojavlaunch.infinity.core.InfinityUi
import net.kdt.pojavlaunch.infinity.core.ModInspector
import net.kdt.pojavlaunch.infinity.core.ModrinthContentApi
import net.kdt.pojavlaunch.infinity.core.ZipBackupHelper
import net.kdt.pojavlaunch.instances.Instance
import net.kdt.pojavlaunch.instances.Instances
import net.kdt.pojavlaunch.modloaders.modpacks.api.ModrinthApi
import net.kdt.pojavlaunch.tasks.MoJsonExtras
import net.kdt.pojavlaunch.utils.MCOptionUtils
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipFile

/**
 * Unified Content Hub displaying EXACTLY FOUR horizontal equal-width tabs in one row:
 *   MODPACKS | MODS | TEXTURE PACKS | SHADERS
 * Powered by live Modrinth v2 REST API + optional CurseForge browser bridge,
 * real dependency checking, SHA-1 verified resumable downloads, screenshot galleries,
 * mod update checks, compatibility warnings, and full local installed management.
 */
class ContentHubFragment : Fragment() {
    companion object {
        const val TAG = "ContentHubFragment"
        const val ARG_SUBTAB = "arg_subtab"
        const val ARG_QUERY = "arg_query"

        const val TAB_MODPACKS = 0
        const val TAB_MODS = 1
        const val TAB_TEXTURES = 2
        const val TAB_SHADERS = 3
    }

    private var activeTab = TAB_MODPACKS
    private var showInstalledOnly = false
    private var queryText = ""
    private var sortMode = ModrinthContentApi.SortMode.POPULAR
    private var filterMcVersion = "ALL"
    private var filterLoader = "ALL"

    private var loading = false
    private var lastError: String? = null
    private var totalHits = 0
    private var currentOffset = 0
    private val hits = ArrayList<ModrinthContentApi.SearchHit>()
    private var lastLoadedKey: String? = null

    private var pendingExportInst: Instance? = null

    private lateinit var tabBar: LinearLayout
    private lateinit var contentHost: LinearLayout
    private var searchInput: EditText? = null

    // SAF Launchers for real local import / export
    private val importModpackLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            if (!ProgressLayout.ensureNoOngoingTasks(ctx)) return@registerForActivityResult
            val fileName = Tools.getFileName(ctx, uri) ?: "modpack.zip"
            InfinityToast.info(ctx, "Importing modpack '$fileName'…")
            viewLifecycleOwner.lifecycleScope.launch {
                val res = withContext(Dispatchers.IO) {
                    val tmp = File(Tools.DIR_CACHE, "imp_pack_${System.currentTimeMillis()}_$fileName")
                    try {
                        ctx.contentResolver.openInputStream(uri)?.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                        if (!ZipBackupHelper.isValidZipHeader(tmp)) return@withContext "ERR:Not a valid .mrpack or .zip archive."
                        var isMrpack = false
                        var cfManifest: String? = null
                        ZipFile(tmp).use { zf ->
                            isMrpack = zf.getEntry("modrinth.index.json") != null
                            zf.getEntry("manifest.json")?.let { e ->
                                cfManifest = zf.getInputStream(e).bufferedReader(StandardCharsets.UTF_8).readText()
                            }
                        }
                        val title = fileName.removeSuffix(".mrpack").removeSuffix(".zip").ifBlank { "Imported Pack" }
                        when {
                            isMrpack -> {
                                try {
                                    ModrinthApi().installLocalModpack(title, tmp, null)
                                } finally {
                                    ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK)
                                }
                                "OK:Installed Modrinth modpack '$title' into an isolated profile."
                            }
                            cfManifest != null -> {
                                val j = JSONObject(cfManifest!!)
                                val packName = j.optString("name", title).ifBlank { title }
                                val mcVer = j.optJSONObject("minecraft")?.optString("version", Instance.VERSION_LATEST_RELEASE)
                                    ?: Instance.VERSION_LATEST_RELEASE
                                val overrides = j.optString("overrides", "overrides").trimEnd('/') + "/"
                                val refCount = j.optJSONArray("files")?.length() ?: 0
                                val inst = Instances.createInstance({ i ->
                                    i.name = packName; i.versionId = mcVer; i.sharedData = false
                                }, packName.take(16))
                                ZipFile(tmp).use { zf ->
                                    val destCanon = inst.gameDirectory.canonicalPath + File.separator
                                    val en = zf.entries()
                                    while (en.hasMoreElements()) {
                                        val entry = en.nextElement()
                                        if (entry.isDirectory || !entry.name.startsWith(overrides)) continue
                                        val out = File(inst.gameDirectory, entry.name.removePrefix(overrides))
                                        if (!out.canonicalPath.startsWith(destCanon)) continue
                                        out.parentFile?.mkdirs()
                                        zf.getInputStream(entry).use { ins -> out.outputStream().use { ins.copyTo(it) } }
                                    }
                                }
                                Instances.setSelectedInstance(inst)
                                if (refCount > 0) {
                                    "OK:Imported CurseForge '$packName' (MC $mcVer). Note: $refCount mod references require CURSEFORGE_API_KEY for auto-download."
                                } else "OK:Imported CurseForge pack '$packName'."
                            }
                            else -> {
                                val inst = Instances.createInstance({ i ->
                                    i.name = title; i.versionId = Instance.VERSION_LATEST_RELEASE; i.sharedData = false
                                }, title.take(16))
                                tmp.inputStream().use { ZipBackupHelper.unzipSafely(it, inst.gameDirectory) }
                                Instances.setSelectedInstance(inst)
                                "OK:Extracted ZIP modpack '$title' into an isolated profile."
                            }
                        }
                    } catch (e: Exception) {
                        "ERR:Import failed: ${e.message ?: e.javaClass.simpleName}"
                    } finally {
                        tmp.delete()
                    }
                }
                if (!isAdded) return@launch
                if (res.startsWith("OK:")) InfinityToast.success(ctx, res.removePrefix("OK:"))
                else InfinityToast.error(ctx, res.removePrefix("ERR:"))
                if (showInstalledOnly) renderBody()
            }
        }

    private val exportModpackLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            val inst = pendingExportInst ?: return@registerForActivityResult
            pendingExportInst = null
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val gd = inst.gameDirectory
                        val items = listOf("mods", "config", "resourcepacks", "shaderpacks", "options.txt")
                            .map { File(gd, it) }.filter { it.exists() }
                        val tmp = File(Tools.DIR_CACHE, "exp_pack_${System.currentTimeMillis()}.zip")
                        ZipBackupHelper.zipFiles(items, tmp)
                        ctx.contentResolver.openOutputStream(uri)?.use { o -> tmp.inputStream().use { it.copyTo(o) } }
                        tmp.delete()
                    }
                    InfinityToast.success(ctx, "Exported modpack ZIP for '${inst.name ?: inst.versionId}'.")
                } catch (e: Exception) {
                    InfinityToast.error(ctx, "Export failed: ${e.message}")
                }
            }
        }

    private val importModJarsLauncher =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNullOrEmpty()) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            val destDir = File(activeGameDir(), "mods").apply { mkdirs() }
            importFilesIntoDir(uris, destDir, ".jar", "mod(s)")
        }

    private val importZipPackLauncher =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNullOrEmpty()) return@registerForActivityResult
            val folder = if (activeTab == TAB_SHADERS) "shaderpacks" else "resourcepacks"
            val label = if (activeTab == TAB_SHADERS) "shader pack(s)" else "texture pack(s)"
            val destDir = File(activeGameDir(), folder).apply { mkdirs() }
            importFilesIntoDir(uris, destDir, ".zip", label)
        }

    private fun importFilesIntoDir(uris: List<android.net.Uri>, destDir: File, defaultExt: String, label: String) {
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            var ok = 0
            var bad = 0
            withContext(Dispatchers.IO) {
                for (u in uris) {
                    val name = (Tools.getFileName(ctx, u) ?: "imported_${System.currentTimeMillis()}$defaultExt")
                        .replace(Regex("[^a-zA-Z0-9._ -]"), "_")
                    val dst = File(destDir, name)
                    try {
                        ctx.contentResolver.openInputStream(u)?.use { ins -> dst.outputStream().use { ins.copyTo(it) } }
                        if (!ZipBackupHelper.isValidZipHeader(dst)) {
                            dst.delete(); bad++
                        } else ok++
                    } catch (_: Exception) {
                        dst.delete(); bad++
                    }
                }
            }
            if (!isAdded) return@launch
            if (ok > 0) InfinityToast.success(ctx, "Imported $ok $label.")
            if (bad > 0) InfinityToast.warn(ctx, "Skipped $bad invalid/non-archive file(s).")
            renderBody()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activeTab = (arguments?.getInt(ARG_SUBTAB, TAB_MODPACKS) ?: TAB_MODPACKS).coerceIn(0, 3)
        arguments?.getString(ARG_QUERY)?.let { queryText = it }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        // === EXACTLY FOUR EQUAL-WIDTH HORIZONTAL TABS IN ONE ROW ===
        tabBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = InfinityUi.roundedBg(
                InfinityUi.cardBgColor(ctx),
                dp(InfinityDesignStore.active().theme.buttonRadiusDp + 2).toFloat(),
                InfinityUi.alphaColor(InfinityUi.borderColor(), 190),
                dp(1)
            )
        }
        root.addView(tabBar)

        val scroll = ScrollView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            isFillViewport = true
        }
        contentHost = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(contentHost)
        root.addView(scroll)

        renderTabs()
        renderBody()
        triggerSearch(reset = true)
        return root
    }

    private fun currentProjectType(): ModrinthContentApi.ProjectType = when (activeTab) {
        TAB_MODPACKS -> ModrinthContentApi.ProjectType.MODPACK
        TAB_MODS -> ModrinthContentApi.ProjectType.MOD
        TAB_TEXTURES -> ModrinthContentApi.ProjectType.TEXTURE_PACK
        else -> ModrinthContentApi.ProjectType.SHADER
    }

    private fun activeInstance(): Instance? = runCatching {
        Instances.loadDisplay()
        Instances.loadSelectedInstance() ?: Instances.loadAllInstances().firstOrNull()
    }.getOrNull()

    private fun activeGameDir(): File = activeInstance()?.gameDirectory ?: File(Tools.DIR_GAME_NEW)

    private fun activeMcVersionClean(): String {
        val raw = activeInstance()?.versionId ?: return ""
        val norm = runCatching { MoJsonExtras.normalizeVersionId(raw) }.getOrNull() ?: raw
        return Regex("""1\.\d+(?:\.\d+)?""").find(norm)?.value ?: ""
    }

    private fun activeLoaderName(): String {
        val raw = activeInstance()?.versionId ?: return "Vanilla"
        val norm = runCatching { MoJsonExtras.normalizeVersionId(raw) }.getOrNull() ?: raw
        return InfinityUi.detectLoaderFromVersionId(norm)
    }

    private fun renderTabs() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val theme = InfinityDesignStore.active().theme
        val tf = InfinityDesignStore.resolveTypeface()
        tabBar.removeAllViews()

        val labels = arrayOf("MODPACKS", "MODS", "TEXTURE PACKS", "SHADERS")
        labels.forEachIndexed { idx, label ->
            val isActive = idx == activeTab
            val tabBtn = TextView(ctx).apply {
                text = label
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                letterSpacing = 0.04f
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 11f))
                setTypeface(tf, Typeface.BOLD)
                setTextColor(if (isActive) Color.WHITE else theme.textSecondaryColor)
                setPadding(dp(4), dp(9), dp(4), dp(9))
                background = if (isActive) {
                    InfinityUi.gradientBg(
                        theme.accentColor,
                        InfinityUi.darkenColor(theme.accentColor, 0.80f),
                        dp(theme.buttonRadiusDp).toFloat(),
                        InfinityUi.alphaColor(Color.WHITE, 65),
                        dp(1)
                    )
                } else null
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < labels.lastIndex) rightMargin = dp(3)
                }
                isClickable = true
                isFocusable = true
                InfinityUi.applyHoverEffect(this)
                setOnClickListener {
                    InfinityUi.clickFeedback(it)
                    if (activeTab != idx) {
                        activeTab = idx
                        filterLoader = "ALL"
                        lastLoadedKey = null
                        renderTabs()
                        if (showInstalledOnly) renderBody()
                        else triggerSearch(reset = true)
                    }
                }
            }
            tabBar.addView(tabBtn)
        }
    }

    private fun triggerSearch(reset: Boolean) {
        if (showInstalledOnly) {
            renderBody()
            return
        }
        val offset = if (reset) 0 else currentOffset
        val key = "${activeTab}|${queryText}|${sortMode.name}|${filterMcVersion}|${filterLoader}|$offset"
        if (reset && key == lastLoadedKey && hits.isNotEmpty() && lastError == null) {
            renderBody()
            return
        }
        loading = true
        lastError = null
        if (reset) {
            hits.clear()
            currentOffset = 0
        }
        renderBody()

        val type = currentProjectType()
        val q = queryText
        val s = sortMode
        val mv = if (filterMcVersion == "ALL") null else filterMcVersion
        val ld = if (filterLoader == "ALL") null else filterLoader

        viewLifecycleOwner.lifecycleScope.launch {
            val page = ModrinthContentApi.search(
                type = type, query = q, sort = s, mcVersion = mv, loader = ld, offset = offset, limit = 18
            )
            if (!isAdded || type != currentProjectType()) return@launch
            loading = false
            lastError = page.error
            totalHits = page.totalHits
            if (page.error == null) {
                if (reset) hits.clear()
                hits.addAll(page.hits)
                currentOffset = hits.size
                lastLoadedKey = key
            }
            renderBody()
        }
    }

    private fun renderBody() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val theme = InfinityDesignStore.active().theme
        val tf = InfinityDesignStore.resolveTypeface()
        contentHost.removeAllViews()

        val inst = activeInstance()
        val mcVer = activeMcVersionClean()
        val loader = activeLoaderName()

        // === Compact Toolbar: Discover / Installed + Search Bar + Sort + Filters ===
        val bar = InfinityUi.makeCard(ctx, padH = 10, padV = 8).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        val topRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(InfinityUi.makeChip(ctx, "Discover", !showInstalledOnly) {
            if (showInstalledOnly) {
                showInstalledOnly = false
                triggerSearch(reset = true)
            }
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })

        topRow.addView(InfinityUi.makeChip(ctx, "Installed", showInstalledOnly) {
            if (!showInstalledOnly) {
                showInstalledOnly = true
                renderBody()
            }
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(8)) })

        val et = EditText(ctx).apply {
            setText(queryText)
            setSelection(text.length)
            hint = "Search ${currentProjectType().displayName.lowercase()}…"
            setHintTextColor(theme.textSecondaryColor)
            setTextColor(theme.textPrimaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 12f))
            typeface = tf
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = InfinityUi.roundedBg(
                InfinityUi.alphaColor(theme.bgColor, 195),
                dp(8).toFloat(),
                theme.borderColor,
                dp(1)
            )
            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { rightMargin = dp(6) }
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    queryText = text.toString().trim()
                    if (showInstalledOnly) renderBody() else triggerSearch(reset = true)
                    true
                } else false
            }
        }
        searchInput = et
        topRow.addView(et)

        topRow.addView(InfinityUi.makePrimaryButton(ctx, "Search") {
            queryText = searchInput?.text?.toString()?.trim().orEmpty()
            if (showInstalledOnly) renderBody() else triggerSearch(reset = true)
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })

        // Quick local import button tailored to active tab
        val importLbl = when (activeTab) {
            TAB_MODPACKS -> "+ Import"
            TAB_MODS -> "+ Add JAR"
            else -> "+ Import ZIP"
        }
        topRow.addView(InfinityUi.makeSecondaryButton(ctx, importLbl) {
            when (activeTab) {
                TAB_MODPACKS -> importModpackLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                TAB_MODS -> importModJarsLauncher.launch(arrayOf("application/java-archive", "application/zip", "*/*"))
                else -> importZipPackLauncher.launch(arrayOf("application/zip", "*/*"))
            }
        })
        bar.addView(topRow)

        // Filter row (when discovering online)
        if (!showInstalledOnly) {
            val fScroll = HorizontalScrollView(ctx).apply {
                isHorizontalScrollBarEnabled = false
                layoutParams = InfinityUi.marginLp(top = dp(7))
            }
            val fRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            fun pill(txt: String, active: Boolean = false, onClick: () -> Unit) {
                fRow.addView(InfinityUi.makeChip(ctx, txt, active, onClick).apply {
                    setPadding(dp(9), dp(4), dp(9), dp(4))
                    layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5))
                })
            }

            pill("Sort: ${sortMode.label} ▾", true) {
                val modes = ModrinthContentApi.SortMode.entries
                AlertDialog.Builder(ctx)
                    .setTitle("Sort Results")
                    .setItems(modes.map { it.label }.toTypedArray()) { _, i ->
                        sortMode = modes[i]
                        triggerSearch(reset = true)
                    }.show()
            }

            val mcLabel = if (filterMcVersion == "ALL") "MC: All ▾" else "MC: $filterMcVersion ▾"
            pill(mcLabel, filterMcVersion != "ALL") {
                val vers = linkedSetOf("ALL")
                if (mcVer.isNotBlank()) vers.add(mcVer)
                vers.addAll(listOf("1.21.4", "1.21.3", "1.21.1", "1.20.6", "1.20.4", "1.20.1", "1.19.4", "1.19.2", "1.18.2", "1.16.5", "1.12.2", "1.8.9", "1.7.10"))
                val arr = vers.toTypedArray()
                AlertDialog.Builder(ctx)
                    .setTitle("Filter Minecraft Version")
                    .setItems(arr) { _, i ->
                        filterMcVersion = arr[i]
                        triggerSearch(reset = true)
                    }.show()
            }

            if (activeTab == TAB_MODPACKS || activeTab == TAB_MODS || activeTab == TAB_SHADERS) {
                val loaders = if (activeTab == TAB_SHADERS) {
                    arrayOf("ALL", "iris", "optifine", "vanilla")
                } else {
                    arrayOf("ALL", "fabric", "forge", "neoforge", "quilt")
                }
                val lLbl = if (filterLoader == "ALL") "Loader: All ▾" else "Loader: ${filterLoader.uppercase()} ▾"
                pill(lLbl, filterLoader != "ALL") {
                    AlertDialog.Builder(ctx)
                        .setTitle("Filter Loader / Engine")
                        .setItems(loaders.map { if (it == "ALL") "All" else it.replaceFirstChar { c -> c.uppercase() } }.toTypedArray()) { _, i ->
                            filterLoader = loaders[i]
                            triggerSearch(reset = true)
                        }.show()
                }
            }

            if (activeTab == TAB_MODPACKS || activeTab == TAB_MODS) {
                val hasCfKey = runCatching {
                    val k = getString(R.string.curseforge_api_key)
                    k.isNotBlank() && k != "DUMMY"
                }.getOrDefault(false)
                pill(if (hasCfKey) "CurseForge ✓" else "CurseForge / Legacy", false) {
                    Tools.swapFragment(requireActivity(), SearchModFragment::class.java, SearchModFragment.TAG, null)
                }
            }

            fRow.addView(TextView(ctx).apply {
                text = "Target: ${inst?.name?.takeIf { it.isNotBlank() } ?: "Default"} (${mcVer.ifBlank { "?" }} • $loader)"
                setTextColor(theme.textSecondaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                setPadding(dp(8), 0, dp(4), 0)
            })
            fScroll.addView(fRow)
            bar.addView(fScroll)
        }
        contentHost.addView(bar)

        // Shader low-end compatibility warning banner
        if (activeTab == TAB_SHADERS) {
            renderShaderCompatBanner(inst, loader)
        }

        if (showInstalledOnly) {
            when (activeTab) {
                TAB_MODPACKS -> renderInstalledModpacks()
                TAB_MODS -> renderInstalledMods(mcVer, loader)
                TAB_TEXTURES -> renderInstalledTexturePacks(mcVer)
                else -> renderInstalledShaders()
            }
        } else {
            renderOnlineDiscover(mcVer, loader)
        }
    }

    private fun renderShaderCompatBanner(inst: Instance?, loader: String) {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val stats = InfinityUi.readDeviceStats(ctx)
        val modsDir = File(activeGameDir(), "mods")
        val modNames = modsDir.listFiles()?.map { it.name.lowercase() }.orEmpty()
        val hasIris = modNames.any { "iris" in it || "oculus" in it }
        val hasOptifine = modNames.any { "optifine" in it } || loader.equals("OptiFine", true)
        val renderer = inst?.getLaunchRenderer() ?: "default"
        val isGl4es = renderer.contains("gl4es", true) || renderer.contains("holy", true)

        val warnings = ArrayList<String>()
        if (stats.totalRamMb <= 4200) warnings.add("Low-RAM device (${stats.totalRamMb} MB): shaders can cause lag or crash.")
        if (isGl4es) warnings.add("Renderer '$renderer' has limited shader support; use OpenLTW / MobileGlues where supported.")
        if (!hasIris && !hasOptifine) warnings.add("No Iris, Oculus, or OptiFine detected in this profile's mods folder.")

        val col = if (warnings.isEmpty()) ContextCompat.getColor(ctx, R.color.inf_success)
        else ContextCompat.getColor(ctx, R.color.inf_warning)
        contentHost.addView(TextView(ctx).apply {
            text = if (warnings.isEmpty()) {
                "✓ Shader engine detected (${if (hasIris) "Iris/Oculus" else "OptiFine"}) • Renderer: $renderer"
            } else {
                "⚠ Shader Compatibility: " + warnings.joinToString("  •  ")
            }
            setTextColor(col)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            background = InfinityUi.roundedBg(InfinityUi.alphaColor(col, 26), dp(8).toFloat(), InfinityUi.alphaColor(col, 110), dp(1))
            setPadding(dp(11), dp(7), dp(11), dp(7))
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        })
    }

    // ==================== ONLINE DISCOVER (MODRINTH v2) ====================
    private fun renderOnlineDiscover(activeMc: String, activeLoader: String) {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val theme = InfinityDesignStore.active().theme
        val tf = InfinityDesignStore.resolveTypeface()

        if (lastError != null) {
            val err = InfinityUi.makeCard(ctx, padH = 14, padV = 12).apply {
                layoutParams = InfinityUi.marginLp(bottom = dp(8))
            }
            err.addView(TextView(ctx).apply {
                text = "Could not load Modrinth catalog"
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_danger))
                setTypeface(tf, Typeface.BOLD)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            })
            err.addView(TextView(ctx).apply {
                text = lastError
                setTextColor(theme.textSecondaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                layoutParams = InfinityUi.marginLp(top = dp(3), bottom = dp(8))
            })
            err.addView(InfinityUi.makePrimaryButton(ctx, "Retry") { triggerSearch(reset = true) })
            contentHost.addView(err)
            return
        }

        if (loading && hits.isEmpty()) {
            contentHost.addView(TextView(ctx).apply {
                text = "Loading real ${currentProjectType().displayName.lowercase()} from Modrinth…"
                gravity = Gravity.CENTER
                setTextColor(theme.textSecondaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setPadding(dp(16), dp(36), dp(16), dp(36))
            })
            return
        }

        if (hits.isEmpty()) {
            contentHost.addView(TextView(ctx).apply {
                text = "No matching ${currentProjectType().displayName.lowercase()} found. Try clearing version or loader filters."
                gravity = Gravity.CENTER
                setTextColor(theme.textSecondaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(dp(16), dp(36), dp(16), dp(36))
            })
            return
        }

        contentHost.addView(TextView(ctx).apply {
            text = "Showing ${hits.size} of ${ModrinthContentApi.formatCompactCount(totalHits.toLong())} results from Modrinth"
            setTextColor(theme.textSecondaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            layoutParams = InfinityUi.marginLp(bottom = dp(6))
        })

        // 2-column responsive grid in landscape!
        val cols = if (resources.displayMetrics.widthPixels >= dp(760)) 2 else 1
        var i = 0
        while (i < hits.size) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = InfinityUi.marginLp(bottom = dp(7))
            }
            for (c in 0 until cols) {
                val idx = i + c
                if (idx < hits.size) {
                    val card = buildHitCard(hits[idx], activeMc, activeLoader).apply {
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                            if (c == 0 && cols > 1) rightMargin = dp(7)
                        }
                    }
                    row.addView(card)
                } else {
                    row.addView(View(ctx).apply {
                        layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                    })
                }
            }
            contentHost.addView(row)
            i += cols
        }

        if (hits.size < totalHits) {
            val btn = InfinityUi.makeSecondaryButton(ctx, if (loading) "Loading…" else "Load More Results") {
                if (!loading) triggerSearch(reset = false)
            }.apply {
                layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.MATCH_PARENT, top = dp(4), bottom = dp(10))
            }
            contentHost.addView(btn)
        }
    }

    private fun buildHitCard(hit: ModrinthContentApi.SearchHit, activeMc: String, activeLoader: String): LinearLayout {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val theme = InfinityDesignStore.active().theme
        val tf = InfinityDesignStore.resolveTypeface()

        val card = InfinityUi.makeCard(ctx, padH = 11, padV = 9).apply {
            isClickable = true
            isFocusable = true
            InfinityUi.applyHoverEffect(this)
            setOnClickListener {
                InfinityUi.clickFeedback(it)
                openProjectDetailDialog(hit)
            }
        }

        // Optional screenshot preview strip for Modpacks / Texture Packs / Shaders if featuredGallery exists
        val previewUrl = if (activeTab != TAB_MODS) hit.featuredGalleryUrl ?: hit.galleryUrls.firstOrNull() else null
        if (previewUrl != null) {
            val banner = ImageView(ctx).apply {
                layoutParams = InfinityUi.marginLp(height = dp(86), bottom = dp(7))
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(InfinityUi.alphaColor(theme.bgColor, 180))
                tag = previewUrl
            }
            card.addView(banner)
            viewLifecycleOwner.lifecycleScope.launch {
                val bmp = ModrinthContentApi.fetchImage(previewUrl, 360)
                if (bmp != null && isAdded && banner.tag == previewUrl) banner.setImageBitmap(bmp)
            }
        }

        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val icon = ImageView(ctx).apply {
            layoutParams = InfinityUi.marginLp(width = dp(42), height = dp(42), right = dp(9))
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = InfinityUi.roundedBg(InfinityUi.alphaColor(theme.accentColor, 34), dp(8).toFloat())
            setImageResource(R.drawable.ic_inf_content_hub)
            setColorFilter(theme.accentGlowColor)
            tag = hit.iconUrl
        }
        if (hit.iconUrl != null) {
            viewLifecycleOwner.lifecycleScope.launch {
                val bmp = ModrinthContentApi.fetchImage(hit.iconUrl, 96)
                if (bmp != null && isAdded && icon.tag == hit.iconUrl) {
                    icon.clearColorFilter()
                    icon.setImageBitmap(bmp)
                }
            }
        }
        top.addView(icon)

        val meta = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        meta.addView(TextView(ctx).apply {
            text = hit.title
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(theme.textPrimaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 13f))
            setTypeface(tf, Typeface.BOLD)
        })
        meta.addView(TextView(ctx).apply {
            text = "by ${hit.author}  •  ⬇ ${ModrinthContentApi.formatCompactCount(hit.downloads)}  •  ♥ ${ModrinthContentApi.formatCompactCount(hit.follows)}"
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(theme.textSecondaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = tf
        })
        top.addView(meta)
        card.addView(top)

        card.addView(TextView(ctx).apply {
            text = hit.description.ifBlank { "No summary provided." }
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(theme.textSecondaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = tf
            layoutParams = InfinityUi.marginLp(top = dp(5), bottom = dp(7))
        })

        // Loader + MC version compatibility badges
        val foot = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val knownLoaders = hit.categories.filter { it in setOf("fabric", "forge", "neoforge", "quilt", "iris", "optifine") }.take(3)
        for (l in knownLoaders) {
            foot.addView(InfinityUi.makeBadge(ctx, l.uppercase(), ContextCompat.getColor(ctx, R.color.inf_purple)).apply {
                layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(4))
            })
        }
        val verCompat = activeMc.isBlank() || hit.versions.contains(activeMc)
        val verBadgeText = if (hit.latestVersion.isNotBlank()) "MC ${hit.latestVersion}" else "MC"
        foot.addView(InfinityUi.makeBadge(
            ctx,
            if (verCompat) "$verBadgeText ✓" else verBadgeText,
            if (verCompat) ContextCompat.getColor(ctx, R.color.inf_success) else ContextCompat.getColor(ctx, R.color.inf_warning)
        ))
        foot.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        foot.addView(TextView(ctx).apply {
            text = "Details / Install →"
            setTextColor(theme.accentGlowColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTypeface(tf, Typeface.BOLD)
        })
        card.addView(foot)
        return card
    }

    // ==================== FULL PROJECT DETAILS DIALOG ====================
    private fun openProjectDetailDialog(hit: ModrinthContentApi.SearchHit) {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val theme = InfinityDesignStore.active().theme
        val tf = InfinityDesignStore.resolveTypeface()

        val scroll = ScrollView(ctx)
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        body.addView(TextView(ctx).apply {
            text = hit.description
            setTextColor(theme.textPrimaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = tf
        })
        body.addView(TextView(ctx).apply {
            text = "Author: ${hit.author}  •  Downloads: ${ModrinthContentApi.formatCompactCount(hit.downloads)}  •  Updated: ${hit.dateModified}  •  License: ${hit.license.ifBlank { "N/A" }}"
            setTextColor(theme.textSecondaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            layoutParams = InfinityUi.marginLp(top = dp(4), bottom = dp(8))
        })

        val dynamicHost = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        dynamicHost.addView(TextView(ctx).apply {
            text = "Fetching screenshots, versions & dependencies from Modrinth…"
            setTextColor(theme.accentGlowColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(0, dp(10), 0, dp(10))
        })
        body.addView(dynamicHost)
        scroll.addView(body)

        val dlg = AlertDialog.Builder(ctx)
            .setTitle(hit.title)
            .setView(scroll)
            .setNegativeButton("Close", null)
            .setNeutralButton("Open on Modrinth") { _, _ ->
                InfinityBranding.openExternalLink(ctx, "https://modrinth.com/${hit.projectType}/${hit.slug}", hit.title)
            }
            .create()
        dlg.show()

        viewLifecycleOwner.lifecycleScope.launch {
            val detail = ModrinthContentApi.getProjectDetail(hit.projectId)
            val versions = ModrinthContentApi.getProjectVersions(hit.projectId)
            if (!isAdded || !dlg.isShowing) return@launch

            dynamicHost.removeAllViews()

            // Screenshots gallery
            val gallery = detail?.galleryUrls?.take(6).orEmpty().ifEmpty { hit.galleryUrls.take(6) }
            if (gallery.isNotEmpty()) {
                dynamicHost.addView(TextView(ctx).apply {
                    text = "SCREENSHOTS (${gallery.size})"
                    setTextColor(theme.textSecondaryColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                    setTypeface(tf, Typeface.BOLD)
                    layoutParams = InfinityUi.marginLp(top = dp(4), bottom = dp(4))
                })
                val gScroll = HorizontalScrollView(ctx).apply {
                    layoutParams = InfinityUi.marginLp(bottom = dp(8))
                }
                val gRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                for (u in gallery) {
                    val iv = ImageView(ctx).apply {
                        layoutParams = InfinityUi.marginLp(width = dp(190), height = dp(108), right = dp(6))
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        setBackgroundColor(Color.argb(120, 0, 0, 0))
                        setOnClickListener {
                            InfinityBranding.openExternalLink(ctx, u, "Screenshot")
                        }
                    }
                    gRow.addView(iv)
                    viewLifecycleOwner.lifecycleScope.launch {
                        val bmp = ModrinthContentApi.fetchImage(u, 420)
                        if (bmp != null && dlg.isShowing) iv.setImageBitmap(bmp)
                    }
                }
                gScroll.addView(gRow)
                dynamicHost.addView(gScroll)
            }

            // External project links if present
            if (detail != null) {
                val linkRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = InfinityUi.marginLp(bottom = dp(8))
                }
                detail.sourceUrl?.let { u ->
                    linkRow.addView(InfinityUi.makeSecondaryButton(ctx, "Source") {
                        InfinityBranding.openExternalLink(ctx, u, "Source")
                    }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
                }
                detail.wikiUrl?.let { u ->
                    linkRow.addView(InfinityUi.makeSecondaryButton(ctx, "Wiki") {
                        InfinityBranding.openExternalLink(ctx, u, "Wiki")
                    }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
                }
                detail.issuesUrl?.let { u ->
                    linkRow.addView(InfinityUi.makeSecondaryButton(ctx, "Issues") {
                        InfinityBranding.openExternalLink(ctx, u, "Issues")
                    })
                }
                if (linkRow.childCount > 0) dynamicHost.addView(linkRow)

                if (detail.body.isNotBlank()) {
                    val plain = detail.body
                        .replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), "")
                        .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
                        .replace(Regex("[#*`>]"), "")
                        .trim()
                        .take(550)
                    dynamicHost.addView(TextView(ctx).apply {
                        text = if (detail.body.length > 550) "$plain…" else plain
                        setTextColor(theme.textSecondaryColor)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                        layoutParams = InfinityUi.marginLp(bottom = dp(10))
                    })
                }
            }

            // Versions list (prefer versions matching active profile MC & loader first)
            val activeMc = activeMcVersionClean()
            val activeLd = activeLoaderName().lowercase()
            val sortedVersions = versions.sortedWith(
                compareByDescending<ModrinthContentApi.VersionInfo> { activeMc.isNotBlank() && activeMc in it.gameVersions }
                    .thenByDescending { activeLd in it.loaders.map { l -> l.lowercase() } }
            )

            dynamicHost.addView(TextView(ctx).apply {
                text = "AVAILABLE FILES (${versions.size}) — Target: MC ${activeMc.ifBlank { "Any" }} • ${activeLoaderName()}"
                setTextColor(theme.accentGlowColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                setTypeface(tf, Typeface.BOLD)
                layoutParams = InfinityUi.marginLp(bottom = dp(6))
            })

            if (sortedVersions.isEmpty()) {
                dynamicHost.addView(TextView(ctx).apply {
                    text = "No downloadable files published on Modrinth for this project."
                    setTextColor(ContextCompat.getColor(ctx, R.color.inf_warning))
                })
                return@launch
            }

            for (ver in sortedVersions.take(15)) {
                val reqDeps = ver.dependencies.filter { it.dependencyType == "required" && it.projectId != null }
                val incompDeps = ver.dependencies.filter { it.dependencyType == "incompatible" }
                val matchesMc = activeMc.isBlank() || activeMc in ver.gameVersions
                val row = InfinityUi.makeCard(ctx, accentBorder = matchesMc, padH = 10, padV = 7).apply {
                    layoutParams = InfinityUi.marginLp(bottom = dp(6))
                }
                val topR = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val infoCol = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                infoCol.addView(TextView(ctx).apply {
                    text = "${ver.versionNumber.ifBlank { ver.name }}  (${ver.versionType})"
                    maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                    setTextColor(theme.textPrimaryColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setTypeface(tf, Typeface.BOLD)
                })
                infoCol.addView(TextView(ctx).apply {
                    val mcs = ver.gameVersions.take(4).joinToString(", ")
                    val lds = ver.loaders.joinToString("/").ifBlank { "universal" }
                    text = "MC: $mcs  •  $lds  •  ${InfinityUi.formatBytes(ver.fileSize)}"
                    maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                    setTextColor(theme.textSecondaryColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                })
                if (reqDeps.isNotEmpty() || incompDeps.isNotEmpty()) {
                    infoCol.addView(TextView(ctx).apply {
                        text = buildString {
                            if (reqDeps.isNotEmpty()) append("${reqDeps.size} required dep(s)")
                            if (reqDeps.isNotEmpty() && incompDeps.isNotEmpty()) append(" • ")
                            if (incompDeps.isNotEmpty()) append("⚠ ${incompDeps.size} incompatible")
                        }
                        setTextColor(if (incompDeps.isNotEmpty()) ContextCompat.getColor(ctx, R.color.inf_warning) else theme.accentGlowColor)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.2f)
                    })
                }
                topR.addView(infoCol)

                val btnLbl = if (activeTab == TAB_MODS && reqDeps.isNotEmpty()) "Install + Deps" else "Install"
                topR.addView(InfinityUi.makePrimaryButton(ctx, btnLbl) {
                    installVersionFromHub(hit, ver, reqDeps)
                    dlg.dismiss()
                })
                row.addView(topR)
                dynamicHost.addView(row)
            }
        }
    }

    private fun installVersionFromHub(
        hit: ModrinthContentApi.SearchHit,
        ver: ModrinthContentApi.VersionInfo,
        reqDeps: List<ModrinthContentApi.DependencyInfo>
    ) {
        val ctx = context ?: return
        val gameDir = activeGameDir()
        when (activeTab) {
            TAB_MODPACKS -> {
                val tmpDest = File(Tools.DIR_CACHE, "hub_pack_${System.currentTimeMillis()}_${ver.fileName}")
                DownloadCenterManager.enqueue(
                    title = "Modpack: ${hit.title} (${ver.versionNumber})",
                    url = ver.fileUrl,
                    destFile = tmpDest,
                    category = DownloadCenterManager.Category.MODPACK,
                    expectedSha1 = ver.sha1
                ) { downloaded ->
                    viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                        try {
                            ModrinthApi().installLocalModpack(hit.title, downloaded, hit.iconUrl)
                            InfinityToast.success(ctx, "Installed modpack '${hit.title}' into a new profile!")
                        } catch (e: Exception) {
                            InfinityToast.error(ctx, "Modpack setup failed: ${e.message}")
                        } finally {
                            ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK)
                            downloaded.delete()
                        }
                    }
                }
                InfinityToast.info(ctx, "Downloading '${hit.title}' — track in Downloads tab.")
            }
            TAB_MODS -> {
                val modsDir = File(gameDir, "mods").apply { mkdirs() }
                val dest = File(modsDir, ver.fileName)
                DownloadCenterManager.enqueue(
                    title = "Mod: ${hit.title} ${ver.versionNumber}",
                    url = ver.fileUrl,
                    destFile = dest,
                    category = DownloadCenterManager.Category.MOD,
                    expectedSha1 = ver.sha1
                ) {
                    InfinityToast.success(ctx, "Installed mod: ${ver.fileName}")
                }
                // Queue required Modrinth dependencies automatically!
                if (reqDeps.isNotEmpty()) {
                    val targetMc = ver.gameVersions.firstOrNull()
                    val targetLd = ver.loaders.firstOrNull()
                    viewLifecycleOwner.lifecycleScope.launch {
                        var queuedDeps = 0
                        for (dep in reqDeps.take(6)) {
                            val pid = dep.projectId ?: continue
                            val depVers = ModrinthContentApi.getProjectVersions(pid, targetMc, targetLd)
                                .ifEmpty { ModrinthContentApi.getProjectVersions(pid) }
                            val pick = depVers.firstOrNull() ?: continue
                            val depFile = File(modsDir, pick.fileName)
                            if (depFile.isFile) continue
                            DownloadCenterManager.enqueue(
                                title = "Dep: ${pick.fileName}",
                                url = pick.fileUrl,
                                destFile = depFile,
                                category = DownloadCenterManager.Category.MOD,
                                expectedSha1 = pick.sha1
                            )
                            queuedDeps++
                        }
                        if (queuedDeps > 0 && isAdded) {
                            InfinityToast.info(ctx, "Also queued $queuedDeps required dependency mod(s).")
                        }
                    }
                }
                InfinityToast.info(ctx, "Queued ${ver.fileName} (see Downloads tab).")
            }
            TAB_TEXTURES -> {
                val dir = File(gameDir, "resourcepacks").apply { mkdirs() }
                DownloadCenterManager.enqueue(
                    title = "Texture Pack: ${hit.title}",
                    url = ver.fileUrl,
                    destFile = File(dir, ver.fileName),
                    category = DownloadCenterManager.Category.RESOURCE_PACK,
                    expectedSha1 = ver.sha1
                ) {
                    InfinityToast.success(ctx, "Installed texture pack: ${ver.fileName}")
                }
                InfinityToast.info(ctx, "Queued ${ver.fileName} → resourcepacks/.")
            }
            else -> {
                val dir = File(gameDir, "shaderpacks").apply { mkdirs() }
                DownloadCenterManager.enqueue(
                    title = "Shader: ${hit.title}",
                    url = ver.fileUrl,
                    destFile = File(dir, ver.fileName),
                    category = DownloadCenterManager.Category.SHADER_PACK,
                    expectedSha1 = ver.sha1
                ) {
                    InfinityToast.success(ctx, "Installed shader: ${ver.fileName}")
                }
                InfinityToast.info(ctx, "Queued ${ver.fileName} → shaderpacks/.")
            }
        }
    }

    // ==================== INSTALLED: MODPACKS ====================
    private fun renderInstalledModpacks() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val theme = InfinityDesignStore.active().theme
        val all = runCatching { Instances.loadDisplay(); Instances.loadAllInstances() }.getOrDefault(emptyList())
        val selected = runCatching { Instances.loadSelectedInstance() }.getOrNull()
        val filtered = all.filter {
            queryText.isBlank() || (it.name ?: "").contains(queryText, true) || (it.versionId ?: "").contains(queryText, true)
        }
        if (filtered.isEmpty()) {
            contentHost.addView(TextView(ctx).apply {
                text = "No installed profiles/modpacks found. Switch to Discover or tap + Import."
                setTextColor(theme.textSecondaryColor)
                setPadding(dp(12), dp(24), dp(12), dp(24))
            })
            return
        }
        for (inst in filtered) {
            val ver = runCatching { MoJsonExtras.normalizeVersionId(inst.versionId) }.getOrNull() ?: (inst.versionId ?: "?")
            val ld = InfinityUi.detectLoaderFromVersionId(ver)
            val modsDir = File(inst.gameDirectory, "mods")
            val modCount = modsDir.listFiles { f -> f.isFile && f.name.endsWith(".jar", true) }?.size ?: 0
            val isSel = selected?.directoryName == inst.directoryName
            val card = InfinityUi.makeCard(ctx, accentBorder = isSel, padH = 12, padV = 9).apply {
                layoutParams = InfinityUi.marginLp(bottom = dp(7))
            }
            val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(TextView(ctx).apply {
                text = inst.name?.takeIf { it.isNotBlank() } ?: "Minecraft $ver"
                setTextColor(theme.textPrimaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            top.addView(InfinityUi.makeBadge(ctx, ld.uppercase(), ContextCompat.getColor(ctx, R.color.inf_purple)).apply {
                layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(4))
            })
            top.addView(InfinityUi.makeBadge(ctx, if (inst.sharedData) "SHARED" else "ISOLATED", theme.accentColor))
            card.addView(top)
            card.addView(TextView(ctx).apply {
                text = "MC $ver  •  $modCount active mod(s)  •  Dir: ${inst.gameDirectory.name}"
                setTextColor(theme.textSecondaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                layoutParams = InfinityUi.marginLp(top = dp(3), bottom = dp(7))
            })
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(InfinityUi.makePrimaryButton(ctx, "Play") {
                Instances.setSelectedInstance(inst)
                ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true)
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
            row.addView(InfinityUi.makeSecondaryButton(ctx, "Export ZIP") {
                pendingExportInst = inst
                val safe = (inst.name ?: ver).replace(Regex("[^a-zA-Z0-9_-]"), "_")
                exportModpackLauncher.launch("infinity_modpack_$safe.zip")
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
            row.addView(InfinityUi.makeSecondaryButton(ctx, "Edit") {
                Instances.setSelectedInstance(inst)
                Tools.swapFragment(requireActivity(), InstanceEditorFragment::class.java, InstanceEditorFragment.TAG, null)
            })
            card.addView(row)
            contentHost.addView(card)
        }
    }

    // ==================== INSTALLED: MODS ====================
    private fun renderInstalledMods(mcVer: String, loader: String) {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val theme = InfinityDesignStore.active().theme
        val modsDir = File(activeGameDir(), "mods").apply { mkdirs() }
        val report = ModInspector.scanModsFolder(modsDir, loader)

        val acts = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(bottom = dp(7))
        }
        acts.addView(InfinityUi.makeSecondaryButton(ctx, "Check Updates (Modrinth)") {
            checkModUpdates(report.mods, modsDir, mcVer, loader)
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        acts.addView(TextView(ctx).apply {
            text = "${report.mods.size} mod(s) (${report.mods.count { it.enabled }} enabled)"
            gravity = Gravity.CENTER_VERTICAL
            setTextColor(theme.textSecondaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setPadding(dp(4), dp(8), 0, 0)
        })
        contentHost.addView(acts)

        if (report.conflictMessages.isNotEmpty()) {
            val warnCol = ContextCompat.getColor(ctx, R.color.inf_warning)
            contentHost.addView(TextView(ctx).apply {
                text = "⚠ Compatibility warnings:\n• ${report.conflictMessages.joinToString("\n• ")}"
                setTextColor(warnCol)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                background = InfinityUi.roundedBg(InfinityUi.alphaColor(warnCol, 28), dp(8).toFloat(), InfinityUi.alphaColor(warnCol, 120), dp(1))
                setPadding(dp(11), dp(8), dp(11), dp(8))
                layoutParams = InfinityUi.marginLp(bottom = dp(7))
            })
        }

        val list = report.mods.filter {
            queryText.isBlank() || it.name.contains(queryText, true) || it.modId.contains(queryText, true) || it.file.name.contains(queryText, true)
        }
        if (list.isEmpty()) {
            contentHost.addView(TextView(ctx).apply {
                text = "No installed mods in ${modsDir.name}/. Use Discover or + Add JAR."
                setTextColor(theme.textSecondaryColor)
                setPadding(dp(12), dp(24), dp(12), dp(24))
            })
            return
        }
        for (mod in list) {
            val card = InfinityUi.makeCard(ctx, padH = 11, padV = 8).apply {
                layoutParams = InfinityUi.marginLp(bottom = dp(6))
                alpha = if (mod.enabled) 1f else 0.62f
            }
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(ctx).apply {
                text = "${mod.name}  v${mod.version}"
                setTextColor(theme.textPrimaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(null, Typeface.BOLD)
            })
            col.addView(TextView(ctx).apply {
                text = "${mod.loader}  •  id: ${mod.modId}  •  ${InfinityUi.formatBytes(mod.sizeBytes)}"
                setTextColor(theme.textSecondaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.8f)
            })
            row.addView(col)
            row.addView(InfinityUi.makeSecondaryButton(ctx, if (mod.enabled) "Disable" else "Enable") {
                ModInspector.toggleModEnabled(mod)
                renderBody()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
            row.addView(InfinityUi.makeDangerButton(ctx, "Remove") {
                AlertDialog.Builder(ctx)
                    .setTitle("Remove ${mod.name}?")
                    .setMessage("Deletes ${mod.file.name} permanently.")
                    .setPositiveButton("Delete") { _, _ -> mod.file.delete(); renderBody() }
                    .setNegativeButton("Cancel", null)
                    .show()
            })
            card.addView(row)
            contentHost.addView(card)
        }
    }

    private fun checkModUpdates(mods: List<ModInspector.LocalMod>, modsDir: File, mcVer: String, loader: String) {
        val ctx = context ?: return
        if (mods.isEmpty()) { InfinityToast.info(ctx, "No mods installed to check."); return }
        InfinityToast.info(ctx, "Checking ${mods.size} mod(s) against Modrinth SHA-1 index…")
        viewLifecycleOwner.lifecycleScope.launch {
            val updates = ArrayList<Pair<ModInspector.LocalMod, ModrinthContentApi.VersionInfo>>()
            withContext(Dispatchers.IO) {
                for (m in mods.take(40)) {
                    val sha = sha1OfFile(m.file) ?: continue
                    val latest = ModrinthContentApi.lookupLatestBySha1(sha, mcVer, loader) ?: continue
                    if (latest.sha1 != null && !latest.sha1.equals(sha, true) && latest.fileUrl.startsWith("http")) {
                        updates.add(m to latest)
                    }
                }
            }
            if (!isAdded) return@launch
            if (updates.isEmpty()) {
                InfinityToast.success(ctx, "All checked Modrinth mods are up to date!")
                return@launch
            }
            val msg = updates.joinToString("\n") { (m, v) -> "• ${m.name}: ${m.version} → ${v.versionNumber}" }
            AlertDialog.Builder(ctx)
                .setTitle("${updates.size} Update(s) Available")
                .setMessage(msg)
                .setPositiveButton("Download All") { _, _ ->
                    for ((oldMod, newVer) in updates) {
                        DownloadCenterManager.enqueue(
                            title = "Update: ${oldMod.name} ${newVer.versionNumber}",
                            url = newVer.fileUrl,
                            destFile = File(modsDir, newVer.fileName),
                            category = DownloadCenterManager.Category.MOD,
                            expectedSha1 = newVer.sha1
                        ) {
                            if (oldMod.file.name != newVer.fileName) oldMod.file.delete()
                        }
                    }
                    InfinityToast.success(ctx, "Queued ${updates.size} mod update(s) in Downloads.")
                }
                .setNegativeButton("Later", null)
                .show()
        }
    }

    private fun sha1OfFile(file: File): String? = runCatching {
        val md = MessageDigest.getInstance("SHA-1")
        val buf = ByteArray(16384)
        FileInputStream(file).use { fis ->
            var r: Int
            while (fis.read(buf).also { r = it } != -1) md.update(buf, 0, r)
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    // ==================== INSTALLED: TEXTURE PACKS ====================
    private fun renderInstalledTexturePacks(mcVer: String) {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val theme = InfinityDesignStore.active().theme
        val gameDir = activeGameDir()
        val rpDir = File(gameDir, "resourcepacks").apply { mkdirs() }
        MCOptionUtils.load(gameDir.absolutePath)
        val enabled = parseOptionsList(MCOptionUtils.get("resourcePacks"))

        val files = rpDir.listFiles { f -> f.isFile && f.name.endsWith(".zip", true) || f.isDirectory }
            ?.filter { queryText.isBlank() || it.name.contains(queryText, true) }
            ?.sortedBy { it.name.lowercase() }
            .orEmpty()
        if (files.isEmpty()) {
            contentHost.addView(TextView(ctx).apply {
                text = "No texture packs installed in resourcepacks/. Browse Discover or tap + Import ZIP."
                setTextColor(theme.textSecondaryColor)
                setPadding(dp(12), dp(24), dp(12), dp(24))
            })
            return
        }
        for (f in files) {
            val key = "file/${f.name}"
            val isOn = enabled.contains(key)
            val (desc, fmt, iconBmp) = readPackMeta(f)
            val card = InfinityUi.makeCard(ctx, accentBorder = isOn, padH = 11, padV = 8).apply {
                layoutParams = InfinityUi.marginLp(bottom = dp(6))
            }
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val iv = ImageView(ctx).apply {
                layoutParams = InfinityUi.marginLp(width = dp(38), height = dp(38), right = dp(9))
                scaleType = ImageView.ScaleType.CENTER_CROP
                if (iconBmp != null) setImageBitmap(iconBmp)
                else { setImageResource(R.drawable.ic_inf_content_hub); setColorFilter(theme.textSecondaryColor) }
            }
            row.addView(iv)
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(ctx).apply {
                text = f.name
                setTextColor(theme.textPrimaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(null, Typeface.BOLD)
            })
            col.addView(TextView(ctx).apply {
                val fmtNote = if (fmt > 0) "pack_format $fmt • " else ""
                text = "$fmtNote${desc.ifBlank { InfinityUi.formatBytes(f.length()) }}"
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                setTextColor(theme.textSecondaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.8f)
            })
            row.addView(col)
            row.addView(InfinityUi.makeSecondaryButton(ctx, if (isOn) "Disable" else "Enable") {
                val next = enabled.toMutableList()
                if (isOn) next.remove(key) else { if ("vanilla" !in next) next.add(0, "vanilla"); next.add(key) }
                MCOptionUtils.set("resourcePacks", JSONArray(next).toString())
                MCOptionUtils.save()
                InfinityToast.success(ctx, "${if (isOn) "Disabled" else "Enabled"} ${f.name}")
                renderBody()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
            row.addView(InfinityUi.makeDangerButton(ctx, "Remove") {
                if (f.isDirectory) f.deleteRecursively() else f.delete()
                renderBody()
            })
            card.addView(row)
            contentHost.addView(card)
        }
    }

    private fun readPackMeta(f: File): Triple<String, Int, android.graphics.Bitmap?> {
        return runCatching {
            if (f.isFile) {
                ZipFile(f).use { zf ->
                    var desc = ""
                    var fmt = 0
                    zf.getEntry("pack.mcmeta")?.let { e ->
                        val j = JSONObject(zf.getInputStream(e).bufferedReader().readText()).optJSONObject("pack")
                        fmt = j?.optInt("pack_format", 0) ?: 0
                        desc = (j?.opt("description")?.toString() ?: "").replace(Regex("§."), "")
                    }
                    val bmp = zf.getEntry("pack.png")?.let { e ->
                        BitmapFactory.decodeStream(zf.getInputStream(e))
                    }
                    Triple(desc, fmt, bmp)
                }
            } else {
                val mcmeta = File(f, "pack.mcmeta")
                var desc = ""; var fmt = 0
                if (mcmeta.isFile) {
                    val j = JSONObject(mcmeta.readText()).optJSONObject("pack")
                    fmt = j?.optInt("pack_format", 0) ?: 0
                    desc = (j?.opt("description")?.toString() ?: "").replace(Regex("§."), "")
                }
                val icon = File(f, "pack.png").takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.absolutePath) }
                Triple(desc, fmt, icon)
            }
        }.getOrDefault(Triple("", 0, null))
    }

    private fun parseOptionsList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    // ==================== INSTALLED: SHADERS ====================
    private fun renderInstalledShaders() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val theme = InfinityDesignStore.active().theme
        val gameDir = activeGameDir()
        val spDir = File(gameDir, "shaderpacks").apply { mkdirs() }
        val irisFile = File(gameDir, "config/iris.properties")
        val props = Properties().apply { if (irisFile.isFile) runCatching { irisFile.inputStream().use { load(it) } } }
        val activeShader = props.getProperty("shaderPack", "")
        val shadersOn = props.getProperty("enableShaders", "false").equals("true", true)

        val files = spDir.listFiles { f -> f.isFile && f.name.endsWith(".zip", true) || f.isDirectory }
            ?.filter { queryText.isBlank() || it.name.contains(queryText, true) }
            ?.sortedBy { it.name.lowercase() }
            .orEmpty()
        if (files.isEmpty()) {
            contentHost.addView(TextView(ctx).apply {
                text = "No shaders installed in shaderpacks/. Browse Discover or tap + Import ZIP."
                setTextColor(theme.textSecondaryColor)
                setPadding(dp(12), dp(24), dp(12), dp(24))
            })
            return
        }
        for (f in files) {
            val isOn = shadersOn && activeShader == f.name
            val card = InfinityUi.makeCard(ctx, accentBorder = isOn, padH = 11, padV = 8).apply {
                layoutParams = InfinityUi.marginLp(bottom = dp(6))
            }
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(ctx).apply {
                text = f.name
                setTextColor(theme.textPrimaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(null, Typeface.BOLD)
            })
            col.addView(TextView(ctx).apply {
                text = "${if (isOn) "ACTIVE in iris.properties • " else ""}${InfinityUi.formatBytes(f.length())}"
                setTextColor(if (isOn) ContextCompat.getColor(ctx, R.color.inf_success) else theme.textSecondaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.8f)
            })
            row.addView(col)
            row.addView(InfinityUi.makeSecondaryButton(ctx, if (isOn) "Disable" else "Enable") {
                irisFile.parentFile?.mkdirs()
                if (isOn) {
                    props.setProperty("enableShaders", "false")
                } else {
                    props.setProperty("shaderPack", f.name)
                    props.setProperty("enableShaders", "true")
                }
                irisFile.outputStream().use { props.store(it, "Updated by Infinity Launcher") }
                InfinityToast.success(ctx, if (isOn) "Disabled shaders." else "Selected shader: ${f.name}")
                renderBody()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
            row.addView(InfinityUi.makeDangerButton(ctx, "Remove") {
                if (f.isDirectory) f.deleteRecursively() else f.delete()
                renderBody()
            })
            card.addView(row)
            contentHost.addView(card)
        }
    }
}
