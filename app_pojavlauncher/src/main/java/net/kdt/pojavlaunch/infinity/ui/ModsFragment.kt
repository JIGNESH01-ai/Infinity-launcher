package net.kdt.pojavlaunch.infinity.ui

import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.infinity.core.DownloadCenterManager
import net.kdt.pojavlaunch.infinity.core.InfinityPrefs
import net.kdt.pojavlaunch.infinity.core.InfinityToast
import net.kdt.pojavlaunch.infinity.core.InfinityUi
import net.kdt.pojavlaunch.infinity.core.ModInspector
import net.kdt.pojavlaunch.infinity.core.ZipBackupHelper
import net.kdt.pojavlaunch.instances.Instance
import net.kdt.pojavlaunch.instances.Instances
import net.kdt.pojavlaunch.modloaders.modpacks.api.ModrinthApi
import net.kdt.pojavlaunch.modloaders.modpacks.models.ModItem
import net.kdt.pojavlaunch.modloaders.modpacks.models.SearchFilters
import net.kdt.pojavlaunch.tasks.MoJsonExtras
import net.kdt.pojavlaunch.utils.MCOptionUtils
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.ZipFile

class ModsFragment : Fragment() {
    companion object {
        const val TAG = "ModsFragment"
        const val ARG_SUBTAB = "subtab"
    }

    private var activeTab = 0 // 0=Installed Mods, 1=Browse Modrinth, 2=Resource Packs, 3=Shaders
    private var modFilter = "ALL" // ALL, ENABLED, DISABLED, CONFLICTS, FABRIC, FORGE, NEOFORGE, QUILT
    private var modSort = "NAME" // NAME, SIZE, ENABLED, LOADER
    private var searchQuery = ""
    private var modrinthQuery = ""
    private var modrinthResults: List<ModItem> = emptyList()
    private var modrinthLoading = false

    private lateinit var tabBar: LinearLayout
    private lateinit var profileBar: LinearLayout
    private lateinit var contentHost: LinearLayout

    private val importModsLauncher =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isEmpty()) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            val dir = File(activeGameDir(), "mods").apply { mkdirs() }
            var ok = 0
            var invalid = 0
            for (uri in uris) {
                val rawName = Tools.getFileName(ctx, uri) ?: "mod_${System.currentTimeMillis()}.jar"
                val destName = if (rawName.endsWith(".jar", true)) rawName else "$rawName.jar"
                val dest = File(dir, destName)
                try {
                    ctx.contentResolver.openInputStream(uri)?.use { input ->
                        dest.outputStream().use { input.copyTo(it) }
                    }
                    if (!ZipBackupHelper.isValidZipHeader(dest)) {
                        dest.delete()
                        invalid++
                    } else {
                        ok++
                    }
                } catch (_: Exception) {
                    dest.delete()
                    invalid++
                }
            }
            InfinityToast.success(ctx, "Imported $ok mod(s)${if (invalid > 0) " ($invalid invalid file skipped)" else ""}.")
            renderContent()
        }

    private val importRpLauncher =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isEmpty()) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            val dir = File(activeGameDir(), "resourcepacks").apply { mkdirs() }
            var ok = 0
            for (uri in uris) {
                val rawName = Tools.getFileName(ctx, uri) ?: "pack_${System.currentTimeMillis()}.zip"
                val dest = File(dir, rawName)
                try {
                    ctx.contentResolver.openInputStream(uri)?.use { input -> dest.outputStream().use { input.copyTo(it) } }
                    ok++
                } catch (_: Exception) {}
            }
            InfinityToast.success(ctx, "Imported $ok resource pack(s).")
            renderContent()
        }

    private val importShaderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isEmpty()) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            val dir = File(activeGameDir(), "shaderpacks").apply { mkdirs() }
            var ok = 0
            for (uri in uris) {
                val rawName = Tools.getFileName(ctx, uri) ?: "shader_${System.currentTimeMillis()}.zip"
                val dest = File(dir, rawName)
                try {
                    ctx.contentResolver.openInputStream(uri)?.use { input -> dest.outputStream().use { input.copyTo(it) } }
                    ok++
                } catch (_: Exception) {}
            }
            InfinityToast.success(ctx, "Imported $ok shader pack(s).")
            renderContent()
        }

    private var pendingBackupFolder: File? = null
    private val exportFolderZipLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            val src = pendingBackupFolder ?: return@registerForActivityResult
            pendingBackupFolder = null
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        ctx.contentResolver.openOutputStream(uri)?.use { os ->
                            ZipBackupHelper.zipDirectory(src, os, includeRootFolder = false)
                        }
                    }
                    InfinityToast.success(ctx, "Backup ZIP exported successfully.")
                } catch (e: Exception) {
                    InfinityToast.error(ctx, "Backup failed: ${e.message}")
                }
            }
        }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        activeTab = arguments?.getInt(ARG_SUBTAB, activeTab) ?: activeTab
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val scroll = ScrollView(ctx).apply { isFillViewport = true }
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }
        profileBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        root.addView(profileBar)

        tabBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        root.addView(tabBar)

        contentHost = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        root.addView(contentHost)
        scroll.addView(root)
        return scroll
    }

    override fun onResume() {
        super.onResume()
        renderContent()
    }

    private fun activeInstance(): Instance? = try {
        Instances.loadDisplay()
        Instances.loadSelectedInstance()
    } catch (_: Exception) { null }

    private fun activeGameDir(): File = activeInstance()?.gameDirectory ?: File(Tools.DIR_GAME_NEW)

    private fun renderHeader() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val inst = activeInstance()
        val ver = MoJsonExtras.normalizeVersionId(inst?.versionId) ?: (inst?.versionId ?: "?")
        val loader = InfinityUi.detectLoaderFromVersionId(ver)

        profileBar.removeAllViews()
        profileBar.addView(TextView(ctx).apply {
            text = "Active Profile: ${inst?.name ?: "MC $ver"}  ($ver • $loader)"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 12f))
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        profileBar.addView(InfinityUi.makeSecondaryButton(ctx, "Switch Profile") {
            val all = try { Instances.loadAllInstances() } catch (_: Exception) { emptyList() }
            if (all.isEmpty()) return@makeSecondaryButton
            val labels = all.map { "${it.name ?: it.versionId} (${it.versionId})" }.toTypedArray()
            AlertDialog.Builder(ctx)
                .setTitle("Select Profile")
                .setItems(labels) { _, which ->
                    Instances.setSelectedInstance(all[which])
                    renderContent()
                }.show()
        })

        tabBar.removeAllViews()
        listOf("Installed Mods", "Browse Modrinth", "Resource Packs", "Shaders").forEachIndexed { idx, label ->
            tabBar.addView(InfinityUi.makeChip(ctx, label, activeTab == idx) {
                activeTab = idx
                renderContent()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        }
    }

    private fun renderContent() {
        renderHeader()
        contentHost.removeAllViews()
        when (activeTab) {
            0 -> renderInstalledMods()
            1 -> renderBrowseModrinth()
            2 -> renderResourcePacks()
            3 -> renderShaders()
        }
    }

    private fun renderInstalledMods() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val inst = activeInstance()
        val ver = MoJsonExtras.normalizeVersionId(inst?.versionId) ?: inst?.versionId
        val expectedLoader = InfinityUi.detectLoaderFromVersionId(ver)
        val modsDir = File(activeGameDir(), "mods").apply { mkdirs() }

        val actScroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        val acts = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        acts.addView(InfinityUi.makePrimaryButton(ctx, "+ Import .JAR Mods") {
            importModsLauncher.launch(arrayOf("application/java-archive", "application/octet-stream", "*/*"))
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        acts.addView(InfinityUi.makeSecondaryButton(ctx, "Get Mods Online") {
            activeTab = 1
            renderContent()
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        acts.addView(InfinityUi.makeSecondaryButton(ctx, "Mod Profiles") {
            showModProfilesDialog(modsDir)
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        acts.addView(InfinityUi.makeSecondaryButton(ctx, "Backup Mods ZIP") {
            pendingBackupFolder = modsDir
            exportFolderZipLauncher.launch("infinity_mods_backup.zip")
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        acts.addView(InfinityUi.makeSecondaryButton(ctx, "Open Folder") {
            Tools.openPath(ctx, modsDir, false)
        })
        actScroll.addView(acts)
        contentHost.addView(actScroll)

        // Search & sort
        val searchRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        val search = InfinityUi.makeInput(ctx, "Search installed mods…", searchQuery).apply {
            layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(6))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchQuery = s?.toString().orEmpty().trim()
                    renderModRowsAsync(modsDir, expectedLoader)
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        searchRow.addView(search)
        searchRow.addView(InfinityUi.makeSecondaryButton(ctx, "Sort") {
            val labels = arrayOf("Name (A–Z)", "File Size", "Enabled First", "Loader")
            val keys = arrayOf("NAME", "SIZE", "ENABLED", "LOADER")
            AlertDialog.Builder(ctx)
                .setTitle("Sort Mods")
                .setSingleChoiceItems(labels, keys.indexOf(modSort).coerceAtLeast(0)) { d, i ->
                    modSort = keys[i]
                    d.dismiss()
                    renderModRowsAsync(modsDir, expectedLoader)
                }.show()
        })
        contentHost.addView(searchRow)

        val chipScroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        val chips = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            "ALL" to "All", "ENABLED" to "Enabled", "DISABLED" to "Disabled",
            "CONFLICTS" to "Warnings", "FABRIC" to "Fabric", "FORGE" to "Forge",
            "NEOFORGE" to "NeoForge", "QUILT" to "Quilt"
        ).forEach { (k, label) ->
            chips.addView(InfinityUi.makeChip(ctx, label, modFilter == k) {
                modFilter = k
                renderContent()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        }
        chipScroll.addView(chips)
        contentHost.addView(chipScroll)

        modsListHost = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        contentHost.addView(modsListHost)
        renderModRowsAsync(modsDir, expectedLoader)
    }

    private var modsListHost: LinearLayout? = null

    private fun renderModRowsAsync(modsDir: File, expectedLoader: String) {
        val ctx = context ?: return
        val host = modsListHost ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        viewLifecycleOwner.lifecycleScope.launch {
            val report = withContext(Dispatchers.IO) {
                ModInspector.scanModsFolder(modsDir, expectedLoader)
            }
            if (!isAdded) return@launch
            host.removeAllViews()

            if (report.conflictMessages.isNotEmpty()) {
                val danger = ContextCompat.getColor(ctx, R.color.inf_danger)
                host.addView(TextView(ctx).apply {
                    text = "⚠ Mod Conflicts Detected:\n• " + report.conflictMessages.joinToString("\n• ")
                    setTextColor(Color.parseColor("#FECACA"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    background = InfinityUi.roundedBg(InfinityUi.alphaColor(danger, 36), dp(9).toFloat(), InfinityUi.alphaColor(danger, 140), dp(1))
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                    layoutParams = InfinityUi.marginLp(bottom = dp(8))
                })
            }

            val q = searchQuery.lowercase(Locale.ROOT)
            var list = report.mods.filter { m ->
                val fOk = when (modFilter) {
                    "ENABLED" -> m.enabled
                    "DISABLED" -> !m.enabled
                    "CONFLICTS" -> m.warnings.isNotEmpty()
                    "FABRIC" -> m.loader == ModInspector.LoaderType.FABRIC
                    "FORGE" -> m.loader == ModInspector.LoaderType.FORGE
                    "NEOFORGE" -> m.loader == ModInspector.LoaderType.NEOFORGE
                    "QUILT" -> m.loader == ModInspector.LoaderType.QUILT
                    else -> true
                }
                val qOk = q.isEmpty() || m.name.lowercase(Locale.ROOT).contains(q) || m.modId.lowercase(Locale.ROOT).contains(q) || m.file.name.lowercase(Locale.ROOT).contains(q)
                fOk && qOk
            }
            list = when (modSort) {
                "SIZE" -> list.sortedByDescending { it.sizeBytes }
                "ENABLED" -> list.sortedWith(compareByDescending<ModInspector.LocalMod> { it.enabled }.thenBy { it.name.lowercase(Locale.ROOT) })
                "LOADER" -> list.sortedWith(compareBy<ModInspector.LocalMod> { it.loader.label }.thenBy { it.name.lowercase(Locale.ROOT) })
                else -> list.sortedBy { it.name.lowercase(Locale.ROOT) }
            }

            val enabledCount = report.mods.count { it.enabled }
            host.addView(TextView(ctx).apply {
                text = "${report.mods.size} mod(s) total  •  $enabledCount enabled  •  ${report.mods.size - enabledCount} disabled"
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                layoutParams = InfinityUi.marginLp(bottom = dp(6))
            })

            if (list.isEmpty()) {
                val empty = InfinityUi.makeCard(ctx).apply { gravity = Gravity.CENTER; setPadding(dp(16), dp(22), dp(16), dp(22)) }
                empty.addView(TextView(ctx).apply {
                    text = if (report.mods.isEmpty()) "No mods installed in ${modsDir.name}/ yet." else "No mods match your filter."
                    setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                })
                host.addView(empty)
                return@launch
            }

            for (mod in list) {
                val card = InfinityUi.makeCard(ctx, padH = 12, padV = 9).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = InfinityUi.marginLp(bottom = dp(6))
                    alpha = if (mod.enabled) 1f else 0.62f
                }
                val info = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                val l1 = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                l1.addView(TextView(ctx).apply {
                    text = mod.name
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 12.5f))
                    setTypeface(null, Typeface.BOLD)
                    layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6))
                })
                val loaderColor = when (mod.loader) {
                    ModInspector.LoaderType.FABRIC -> ContextCompat.getColor(ctx, R.color.inf_success)
                    ModInspector.LoaderType.FORGE -> ContextCompat.getColor(ctx, R.color.inf_warning)
                    ModInspector.LoaderType.NEOFORGE -> ContextCompat.getColor(ctx, R.color.inf_accent_glow)
                    ModInspector.LoaderType.QUILT -> ContextCompat.getColor(ctx, R.color.inf_purple)
                    ModInspector.LoaderType.UNKNOWN -> ContextCompat.getColor(ctx, R.color.inf_text_muted)
                }
                l1.addView(InfinityUi.makeBadge(ctx, mod.loader.label.uppercase(), loaderColor).apply {
                    layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5))
                })
                l1.addView(TextView(ctx).apply {
                    text = "v${mod.version}"
                    setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                })
                info.addView(l1)

                info.addView(TextView(ctx).apply {
                    text = "${mod.file.name}  •  ${InfinityUi.formatBytes(mod.sizeBytes)}" +
                        (mod.mcRequirement?.let { "  •  MC $it" } ?: "")
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                    layoutParams = InfinityUi.marginLp(top = dp(2))
                })

                if (mod.warnings.isNotEmpty()) {
                    info.addView(TextView(ctx).apply {
                        text = "⚠ " + mod.warnings.joinToString(" • ")
                        setTextColor(ContextCompat.getColor(ctx, R.color.inf_warning))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                        layoutParams = InfinityUi.marginLp(top = dp(2))
                    })
                }
                card.addView(info)

                val toggle = Switch(ctx).apply {
                    isChecked = mod.enabled
                    layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, left = dp(8), right = dp(8))
                    setOnCheckedChangeListener { _, _ ->
                        val renamed = ModInspector.toggleModEnabled(mod)
                        if (renamed == null) {
                            InfinityToast.error(ctx, "Could not rename ${mod.file.name}.")
                        }
                        renderModRowsAsync(modsDir, expectedLoader)
                    }
                }
                card.addView(toggle)

                card.addView(InfinityUi.makeDangerButton(ctx, "Delete") {
                    AlertDialog.Builder(ctx)
                        .setTitle("Remove Mod?")
                        .setMessage("Delete ${mod.file.name}?")
                        .setPositiveButton("Delete") { _, _ ->
                            mod.file.delete()
                            InfinityToast.info(ctx, "Removed ${mod.name}.")
                            renderModRowsAsync(modsDir, expectedLoader)
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                })
                host.addView(card)
            }
        }
    }

    private fun renderBrowseModrinth() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val inst = activeInstance()
        val ver = MoJsonExtras.normalizeVersionId(inst?.versionId) ?: ""
        val modsDir = File(activeGameDir(), "mods").apply { mkdirs() }

        val searchRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        val queryInput = InfinityUi.makeInput(ctx, "Search Modrinth (e.g. Sodium, Lithium, Fabric API, Iris)…", modrinthQuery).apply {
            layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(8))
        }
        searchRow.addView(queryInput)
        searchRow.addView(InfinityUi.makePrimaryButton(ctx, "Search") {
            modrinthQuery = queryInput.text.toString().trim()
            runModrinthSearch(modrinthQuery, ver)
        })
        contentHost.addView(searchRow)

        val quickRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        listOf("Sodium", "Lithium", "Fabric API", "FerriteCore", "EntityCulling", "ImmediatelyFast").forEach { tag ->
            quickRow.addView(InfinityUi.makeChip(ctx, tag, modrinthQuery.equals(tag, true)) {
                modrinthQuery = tag
                queryInput.setText(tag)
                runModrinthSearch(tag, ver)
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        }
        contentHost.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(quickRow) })

        if (modrinthLoading) {
            contentHost.addView(TextView(ctx).apply {
                text = "Searching api.modrinth.com…"
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_accent_glow))
                setPadding(dp(8), dp(14), dp(8), dp(14))
            })
            return
        }

        if (modrinthResults.isEmpty()) {
            contentHost.addView(TextView(ctx).apply {
                text = "Search Modrinth to download real mods with SHA-1 verification straight into '${modsDir.absolutePath}'."
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                setPadding(dp(8), dp(14), dp(8), dp(14))
            })
            return
        }

        for (item in modrinthResults) {
            val card = InfinityUi.makeCard(ctx, padH = 12, padV = 10).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = InfinityUi.marginLp(bottom = dp(7))
            }
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(ctx).apply {
                text = item.title
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 13f))
                setTypeface(null, Typeface.BOLD)
            })
            col.addView(TextView(ctx).apply {
                text = item.description
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                layoutParams = InfinityUi.marginLp(top = dp(2))
            })
            card.addView(col)
            card.addView(InfinityUi.makePrimaryButton(ctx, "Install") {
                pickAndDownloadModrinthVersion(item, modsDir)
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, left = dp(10)) })
            contentHost.addView(card)
        }
    }

    private fun runModrinthSearch(query: String, mcVersion: String) {
        modrinthLoading = true
        renderContent()
        viewLifecycleOwner.lifecycleScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    val api = ModrinthApi()
                    val filters = SearchFilters().apply {
                        isModpack = false
                        name = query
                        // Only pass clean release numbers like 1.20.1, not fabric-loader-0.15-1.20.1
                        this.mcVersion = Regex("""1\.\d+(?:\.\d+)?""").find(mcVersion)?.value ?: ""
                    }
                    api.searchMod(filters, null)?.results?.toList().orEmpty()
                } catch (_: Exception) {
                    emptyList()
                }
            }
            if (!isAdded) return@launch
            modrinthLoading = false
            modrinthResults = res
            if (res.isEmpty()) InfinityToast.warn(context, "No Modrinth mods found for '$query'.")
            renderContent()
        }
    }

    private fun pickAndDownloadModrinthVersion(item: ModItem, modsDir: File) {
        val ctx = context ?: return
        InfinityToast.info(ctx, "Loading versions for ${item.title}…")
        viewLifecycleOwner.lifecycleScope.launch {
            val detail = withContext(Dispatchers.IO) {
                try { ModrinthApi().getModDetails(item) } catch (_: Exception) { null }
            }
            if (!isAdded) return@launch
            if (detail == null || detail.versionNames.isNullOrEmpty()) {
                InfinityToast.error(ctx, "Could not fetch Modrinth versions for ${item.title}.")
                return@launch
            }
            val limit = detail.versionNames.size.coerceAtMost(25)
            val labels = Array(limit) { i ->
                "${detail.versionNames[i]}  (MC ${detail.mcVersionNames.getOrNull(i) ?: "?"})"
            }
            AlertDialog.Builder(ctx)
                .setTitle("Install ${item.title}")
                .setItems(labels) { _, idx ->
                    val url = detail.versionUrls[idx]
                    val sha1 = detail.versionHashes?.getOrNull(idx)
                    val fileName = url.substringAfterLast('/').substringBefore('?').ifBlank { "${item.id}.jar" }
                    val dest = File(modsDir, fileName)
                    DownloadCenterManager.enqueue(
                        title = "${item.title} — ${detail.versionNames[idx]}",
                        url = url,
                        destFile = dest,
                        category = DownloadCenterManager.Category.MOD,
                        expectedSha1 = sha1
                    ) {
                        InfinityToast.success(ctx, "Installed mod: $fileName")
                    }
                    InfinityToast.info(ctx, "Queued download: $fileName (see Downloads tab).")
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun renderResourcePacks() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val gameDir = activeGameDir()
        val rpDir = File(gameDir, "resourcepacks").apply { mkdirs() }
        MCOptionUtils.load(gameDir.absolutePath)
        val enabledList = parseOptionsStringArray(MCOptionUtils.get("resourcePacks"))

        val acts = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        acts.addView(InfinityUi.makePrimaryButton(ctx, "+ Import Pack .ZIP") {
            importRpLauncher.launch(arrayOf("application/zip", "*/*"))
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        acts.addView(InfinityUi.makeSecondaryButton(ctx, "Backup ZIP") {
            pendingBackupFolder = rpDir
            exportFolderZipLauncher.launch("infinity_resourcepacks_backup.zip")
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        acts.addView(InfinityUi.makeSecondaryButton(ctx, "Open Folder") {
            Tools.openPath(ctx, rpDir, false)
        })
        contentHost.addView(acts)

        val packs = rpDir.listFiles { f -> f.isDirectory || f.name.endsWith(".zip", true) }
            ?.sortedBy { it.name.lowercase(Locale.ROOT) }
            .orEmpty()

        if (packs.isEmpty()) {
            val empty = InfinityUi.makeCard(ctx).apply { gravity = Gravity.CENTER; setPadding(dp(16), dp(22), dp(16), dp(22)) }
            empty.addView(TextView(ctx).apply {
                text = "No resource packs installed in resourcepacks/."
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
            })
            contentHost.addView(empty)
            return
        }

        for (pack in packs) {
            val entryKey = "file/${pack.name}"
            val isEnabled = enabledList.contains(entryKey) || enabledList.contains(pack.name)
            var packDesc = ""
            var packFormat = -1
            var iconBmp: android.graphics.Bitmap? = null
            try {
                if (pack.isFile && pack.name.endsWith(".zip", true)) {
                    ZipFile(pack).use { zf ->
                        zf.getEntry("pack.mcmeta")?.let { e ->
                            val j = JSONObject(zf.getInputStream(e).bufferedReader(StandardCharsets.UTF_8).readText())
                            val pObj = j.optJSONObject("pack")
                            packFormat = pObj?.optInt("pack_format", -1) ?: -1
                            packDesc = pObj?.optString("description", "")?.replace(Regex("\u00A7."), "") ?: ""
                        }
                        zf.getEntry("pack.png")?.let { e ->
                            iconBmp = BitmapFactory.decodeStream(zf.getInputStream(e))
                        }
                    }
                } else if (pack.isDirectory) {
                    val meta = File(pack, "pack.mcmeta")
                    if (meta.isFile) {
                        val pObj = JSONObject(meta.readText()).optJSONObject("pack")
                        packFormat = pObj?.optInt("pack_format", -1) ?: -1
                        packDesc = pObj?.optString("description", "")?.replace(Regex("\u00A7."), "") ?: ""
                    }
                    val png = File(pack, "pack.png")
                    if (png.isFile) iconBmp = BitmapFactory.decodeFile(png.absolutePath)
                }
            } catch (_: Exception) {}

            val card = InfinityUi.makeCard(ctx, accentBorder = isEnabled, padH = 12, padV = 9).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = InfinityUi.marginLp(bottom = dp(7))
            }
            if (iconBmp != null) {
                card.addView(ImageView(ctx).apply {
                    setImageBitmap(iconBmp)
                    layoutParams = InfinityUi.marginLp(width = dp(40), height = dp(40), right = dp(10))
                })
            }
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(ctx).apply {
                text = pack.name
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(null, Typeface.BOLD)
            })
            col.addView(TextView(ctx).apply {
                val fmt = if (packFormat > 0) "pack_format $packFormat  •  " else ""
                val sz = InfinityUi.formatBytes(InfinityUi.folderSizeBytes(pack))
                text = "$fmt$sz" + if (packDesc.isNotBlank()) "  •  $packDesc" else ""
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            })
            card.addView(col)

            card.addView(Switch(ctx).apply {
                isChecked = isEnabled
                layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6))
                setOnCheckedChangeListener { _, checked ->
                    val updated = enabledList.toMutableList()
                    if (!updated.contains("vanilla")) updated.add(0, "vanilla")
                    updated.remove(entryKey); updated.remove(pack.name)
                    if (checked) updated.add(entryKey)
                    val formatted = "[" + updated.joinToString(",") { "\"$it\"" } + "]"
                    MCOptionUtils.load(gameDir.absolutePath)
                    MCOptionUtils.set("resourcePacks", formatted)
                    MCOptionUtils.save()
                    InfinityToast.info(ctx, "${pack.name} ${if (checked) "enabled" else "disabled"} in options.txt.")
                    renderContent()
                }
            })
            card.addView(InfinityUi.makeDangerButton(ctx, "Remove") {
                pack.deleteRecursively()
                renderContent()
            })
            contentHost.addView(card)
        }
    }

    private fun renderShaders() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val gameDir = activeGameDir()
        val shaderDir = File(gameDir, "shaderpacks").apply { mkdirs() }
        val modsDir = File(gameDir, "mods")
        val stats = InfinityUi.readDeviceStats(ctx)

        val modNames = modsDir.listFiles()?.map { it.name.lowercase(Locale.ROOT) }.orEmpty()
        val hasIris = modNames.any { it.contains("iris") || it.contains("oculus") }
        val ver = activeInstance()?.versionId?.lowercase(Locale.ROOT).orEmpty()
        val hasOptifine = ver.contains("optifine") || modNames.any { it.contains("optifine") }

        val warnCol = ContextCompat.getColor(ctx, R.color.inf_warning)
        val warnMsg = buildString {
            append("⚠ Low-End Performance Warning: Shaders heavily stress mobile GPUs, increase heat, and lower battery life. Infinity never forces shaders automatically.\n")
            if (stats.totalRamMb <= 4400) {
                append("• Your device has ${stats.totalRamMb} MB RAM — lightweight vanilla lighting is strongly recommended.\n")
            }
            append(
                when {
                    hasIris -> "• Shader engine detected: Iris / Oculus ✓"
                    hasOptifine -> "• Shader engine detected: OptiFine ✓"
                    else -> "• No shader mod detected in this profile. Install Iris (Fabric), Oculus (Forge/NeoForge), or OptiFine to use shader packs."
                }
            )
        }
        contentHost.addView(TextView(ctx).apply {
            text = warnMsg
            setTextColor(Color.parseColor("#FDE68A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            background = InfinityUi.roundedBg(InfinityUi.alphaColor(warnCol, 30), dp(9).toFloat(), InfinityUi.alphaColor(warnCol, 130), dp(1))
            setPadding(dp(12), dp(9), dp(12), dp(9))
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        })

        val irisProps = File(gameDir, "config/iris.properties")
        val activeShader = readIrisShaderName(irisProps)

        val acts = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        acts.addView(InfinityUi.makePrimaryButton(ctx, "+ Import Shader .ZIP") {
            importShaderLauncher.launch(arrayOf("application/zip", "*/*"))
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        if (!activeShader.isNullOrBlank()) {
            acts.addView(InfinityUi.makeSecondaryButton(ctx, "Disable All Shaders") {
                writeIrisShaderName(irisProps, "", false)
                InfinityToast.info(ctx, "Shaders disabled in iris.properties.")
                renderContent()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        }
        acts.addView(InfinityUi.makeSecondaryButton(ctx, "Open Folder") {
            Tools.openPath(ctx, shaderDir, false)
        })
        contentHost.addView(acts)

        val shaders = shaderDir.listFiles { f -> f.isDirectory || f.name.endsWith(".zip", true) }
            ?.sortedBy { it.name.lowercase(Locale.ROOT) }
            .orEmpty()

        if (shaders.isEmpty()) {
            val empty = InfinityUi.makeCard(ctx).apply { gravity = Gravity.CENTER; setPadding(dp(16), dp(22), dp(16), dp(22)) }
            empty.addView(TextView(ctx).apply {
                text = "No shader packs found in shaderpacks/."
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
            })
            contentHost.addView(empty)
            return
        }

        for (sh in shaders) {
            val isActive = sh.name == activeShader
            val card = InfinityUi.makeCard(ctx, accentBorder = isActive, padH = 12, padV = 9).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = InfinityUi.marginLp(bottom = dp(7))
            }
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(ctx).apply {
                text = sh.name
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(null, Typeface.BOLD)
            })
            col.addView(TextView(ctx).apply {
                text = "${InfinityUi.formatBytes(InfinityUi.folderSizeBytes(sh))}  •  ${if (isActive) "Active (Iris config)" else "Inactive"}"
                setTextColor(if (isActive) ContextCompat.getColor(ctx, R.color.inf_success) else ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            })
            card.addView(col)

            card.addView(InfinityUi.makeSecondaryButton(ctx, if (isActive) "Disable" else "Enable") {
                writeIrisShaderName(irisProps, if (isActive) "" else sh.name, !isActive)
                InfinityToast.info(ctx, if (isActive) "Shader disabled." else "Selected '${sh.name}' in config/iris.properties.")
                renderContent()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

            card.addView(InfinityUi.makeDangerButton(ctx, "Remove") {
                sh.deleteRecursively()
                renderContent()
            })
            contentHost.addView(card)
        }
    }

    private fun showModProfilesDialog(modsDir: File) {
        val ctx = context ?: return
        val presetFile = File(modsDir.parentFile, "infinity_mod_profiles.json")
        val type = object : TypeToken<MutableMap<String, List<String>>>() {}.type
        val map: MutableMap<String, List<String>> = try {
            if (presetFile.isFile) Tools.GLOBAL_GSON.fromJson(presetFile.readText(), type) ?: mutableMapOf()
            else mutableMapOf()
        } catch (_: Exception) { mutableMapOf() }

        val keys = map.keys.toList()
        val items = (keys.map { "Apply: $it (${map[it]?.size ?: 0} mods)" } + "+ Save Current Enabled Mods as Preset").toTypedArray()
        AlertDialog.Builder(ctx)
            .setTitle("Mod Profiles")
            .setItems(items) { _, which ->
                if (which == keys.size) {
                    val input = InfinityUi.makeInput(ctx, "Preset name (e.g. PvP, FPS Boost)")
                    AlertDialog.Builder(ctx)
                        .setTitle("Save Mod Profile")
                        .setView(input)
                        .setPositiveButton("Save") { _, _ ->
                            val pname = input.text.toString().trim().ifBlank { "Preset ${keys.size + 1}" }
                            val enabled = modsDir.listFiles { f -> f.isFile && f.name.endsWith(".jar", true) }
                                ?.map { it.name }
                                .orEmpty()
                            map[pname] = enabled
                            presetFile.writeText(Tools.GLOBAL_GSON.toJson(map))
                            InfinityToast.success(ctx, "Saved mod preset '$pname' (${enabled.size} mods).")
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                } else {
                    val chosen = map[keys[which]]?.toSet().orEmpty()
                    modsDir.listFiles { f -> f.isFile && (f.name.endsWith(".jar", true) || f.name.endsWith(".jar.disabled", true)) }
                        ?.forEach { f ->
                            val base = f.name.removeSuffix(".disabled")
                            val wantEnabled = base in chosen
                            val isEnabled = f.name.endsWith(".jar", true)
                            if (wantEnabled && !isEnabled) f.renameTo(File(modsDir, base))
                            else if (!wantEnabled && isEnabled) f.renameTo(File(modsDir, "$base.disabled"))
                        }
                    InfinityToast.success(ctx, "Applied mod profile '${keys[which]}'.")
                    renderContent()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun parseOptionsStringArray(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val inner = raw.trim().removePrefix("[").removeSuffix("]")
        if (inner.isBlank()) return emptyList()
        return inner.split(",").map { it.trim().removeSurrounding("\"") }.filter { it.isNotEmpty() }
    }

    private fun readIrisShaderName(file: File): String? {
        if (!file.isFile) return null
        val lines = try { file.readLines() } catch (_: Exception) { return null }
        val enabled = lines.firstOrNull { it.startsWith("enableShaders=") }?.substringAfter("=")?.trim()
        if (enabled == "false") return null
        return lines.firstOrNull { it.startsWith("shaderPack=") }?.substringAfter("=")?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun writeIrisShaderName(file: File, packName: String, enabled: Boolean) {
        file.parentFile?.mkdirs()
        val map = LinkedHashMap<String, String>()
        if (file.isFile) {
            file.readLines().forEach { line ->
                val idx = line.indexOf('=')
                if (idx > 0 && !line.startsWith("#")) {
                    map[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
                }
            }
        }
        map["shaderPack"] = packName
        map["enableShaders"] = enabled.toString()
        file.writeText(map.entries.joinToString("\n") { "${it.key}=${it.value}" } + "\n")
    }
}
