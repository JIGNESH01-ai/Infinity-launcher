package net.kdt.pojavlaunch.infinity.ui

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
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
import net.kdt.pojavlaunch.infinity.core.InfinityPrefs
import net.kdt.pojavlaunch.infinity.core.InfinityToast
import net.kdt.pojavlaunch.infinity.core.InfinityUi
import net.kdt.pojavlaunch.infinity.core.ModInspector
import net.kdt.pojavlaunch.infinity.core.ZipBackupHelper
import net.kdt.pojavlaunch.instances.Instance
import net.kdt.pojavlaunch.instances.Instances
import net.kdt.pojavlaunch.modloaders.modpacks.api.ModrinthApi
import net.kdt.pojavlaunch.tasks.MoJsonExtras
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.ZipFile

class ModpacksFragment : Fragment() {
    companion object {
        const val TAG = "ModpacksFragment"
    }

    private lateinit var listHost: LinearLayout
    private var pendingExportInst: Instance? = null

    private val importPackLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            if (!ProgressLayout.ensureNoOngoingTasks(ctx)) return@registerForActivityResult
            val fileName = Tools.getFileName(ctx, uri) ?: "modpack.zip"
            InfinityToast.info(ctx, "Importing modpack '$fileName'…")

            viewLifecycleOwner.lifecycleScope.launch {
                val resultMsg = withContext(Dispatchers.IO) {
                    val tmpFile = File(Tools.DIR_CACHE, "import_pack_${System.currentTimeMillis()}_$fileName")
                    try {
                        ctx.contentResolver.openInputStream(uri)?.use { input ->
                            tmpFile.outputStream().use { input.copyTo(it) }
                        }
                        if (!ZipBackupHelper.isValidZipHeader(tmpFile)) {
                            return@withContext "ERR:Selected file is not a valid .mrpack or .zip archive."
                        }
                        var isMrpack = false
                        var curseManifestJson: String? = null
                        ZipFile(tmpFile).use { zf ->
                            isMrpack = zf.getEntry("modrinth.index.json") != null
                            zf.getEntry("manifest.json")?.let { e ->
                                curseManifestJson = zf.getInputStream(e).bufferedReader(StandardCharsets.UTF_8).readText()
                            }
                        }

                        val cleanTitle = fileName
                            .removeSuffix(".mrpack")
                            .removeSuffix(".zip")
                            .ifBlank { "Imported Modpack" }

                        when {
                            isMrpack -> {
                                // Use real upstream ModrinthApi.installLocalModpack (downloads all files + overrides + installs loader!)
                                try {
                                    ModrinthApi().installLocalModpack(cleanTitle, tmpFile, null)
                                } finally {
                                    ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK)
                                }
                                "OK:Modrinth pack '$cleanTitle' installed into an isolated profile."
                            }
                            curseManifestJson != null -> {
                                val j = JSONObject(curseManifestJson!!)
                                val packName = j.optString("name", cleanTitle).ifBlank { cleanTitle }
                                val mcObj = j.optJSONObject("minecraft")
                                val mcVer = mcObj?.optString("version", Instance.VERSION_LATEST_RELEASE)
                                    ?: Instance.VERSION_LATEST_RELEASE
                                val overridesDir = j.optString("overrides", "overrides").trimEnd('/') + "/"
                                val fileCount = j.optJSONArray("files")?.length() ?: 0
                                val inst = Instances.createInstance({ i ->
                                    i.name = packName
                                    i.versionId = mcVer
                                    i.sharedData = false
                                }, packName.take(16))
                                ZipFile(tmpFile).use { zf ->
                                    val entries = zf.entries()
                                    val destCanon = inst.gameDirectory.canonicalPath + File.separator
                                    while (entries.hasMoreElements()) {
                                        val entry = entries.nextElement()
                                        if (entry.isDirectory || !entry.name.startsWith(overridesDir)) continue
                                        val rel = entry.name.removePrefix(overridesDir)
                                        val out = File(inst.gameDirectory, rel)
                                        if (!out.canonicalPath.startsWith(destCanon)) continue
                                        out.parentFile?.mkdirs()
                                        zf.getInputStream(entry).use { ins -> out.outputStream().use { ins.copyTo(it) } }
                                    }
                                }
                                Instances.setSelectedInstance(inst)
                                if (fileCount > 0) {
                                    "OK:Created CurseForge pack '$packName' (MC $mcVer) with overrides extracted. Note: $fileCount CurseForge mod reference(s) require a CurseForge API key to auto-download; install loader in Versions → Mod Loaders."
                                } else {
                                    "OK:Imported CurseForge pack '$packName' (MC $mcVer)."
                                }
                            }
                            else -> {
                                // Generic ZIP modpack (mods/, config/, resourcepacks/, options.txt, optional infinity_pack.json)
                                val inst = Instances.createInstance({ i ->
                                    i.name = cleanTitle
                                    i.versionId = Instance.VERSION_LATEST_RELEASE
                                    i.sharedData = false
                                }, cleanTitle.take(16))
                                tmpFile.inputStream().use { ins ->
                                    ZipBackupHelper.unzipSafely(ins, inst.gameDirectory)
                                }
                                val meta = File(inst.gameDirectory, "infinity_pack.json")
                                if (meta.isFile) {
                                    runCatching {
                                        val mj = JSONObject(meta.readText())
                                        mj.optString("name", "").takeIf { it.isNotBlank() }?.let { inst.name = it }
                                        mj.optString("versionId", "").takeIf { it.isNotBlank() }?.let { inst.versionId = it }
                                        inst.write()
                                    }
                                }
                                Instances.setSelectedInstance(inst)
                                "OK:Extracted ZIP modpack '${inst.name}' into an isolated profile."
                            }
                        }
                    } catch (e: Exception) {
                        "ERR:Import failed: ${e.message ?: e.javaClass.simpleName}"
                    } finally {
                        tmpFile.delete()
                    }
                }
                if (!isAdded) return@launch
                if (resultMsg.startsWith("OK:")) {
                    InfinityToast.success(ctx, resultMsg.removePrefix("OK:"))
                } else {
                    InfinityToast.error(ctx, resultMsg.removePrefix("ERR:"))
                }
                renderList()
            }
        }

    private val exportPackLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            val inst = pendingExportInst ?: return@registerForActivityResult
            pendingExportInst = null
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val gd = inst.gameDirectory
                        val manifest = File(gd, "infinity_pack.json")
                        val metaJson = JSONObject().apply {
                            put("format", "infinity-modpack-1")
                            put("name", inst.name ?: inst.versionId)
                            put("versionId", inst.versionId)
                            put("loader", InfinityUi.detectLoaderFromVersionId(inst.versionId))
                            put("exportedAtMs", System.currentTimeMillis())
                        }
                        manifest.writeText(metaJson.toString(2))
                        val tmpZip = File(Tools.DIR_CACHE, "export_pack_${System.currentTimeMillis()}.zip")
                        val toPack = listOf("mods", "config", "resourcepacks", "shaderpacks", "options.txt", "infinity_pack.json")
                            .map { File(gd, it) }
                            .filter { it.exists() }
                        ZipBackupHelper.zipFiles(toPack, tmpZip)
                        ctx.contentResolver.openOutputStream(uri)?.use { os -> tmpZip.inputStream().use { it.copyTo(os) } }
                        tmpZip.delete()
                    }
                    InfinityToast.success(ctx, "Exported modpack ZIP for '${inst.name ?: inst.versionId}'.")
                } catch (e: Exception) {
                    InfinityToast.error(ctx, "Export failed: ${e.message}")
                }
            }
        }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val scroll = ScrollView(ctx).apply { isFillViewport = true }
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }

        // Top hero card for Online Browse & Local Import
        val hero = InfinityUi.makeCard(ctx, accentBorder = true, padH = 14, padV = 12).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(12))
        }
        hero.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Modpack Manager",
            "Install full modpacks from Modrinth / CurseForge or import local .mrpack & .zip archives into separate game directories."
        ))
        val btns = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(10))
        }
        btns.addView(InfinityUi.makePrimaryButton(ctx, "Browse Modrinth & CurseForge") {
            Tools.swapFragment(requireActivity(), SearchModFragment::class.java, SearchModFragment.TAG, null)
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(8)) })

        btns.addView(InfinityUi.makeSecondaryButton(ctx, "Import .mrpack / .zip") {
            importPackLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
        })
        hero.addView(btns)
        root.addView(hero)

        root.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Installed Modpack Profiles",
            "Separate isolated directories prevent mod & config conflicts between packs"
        ).apply { layoutParams = InfinityUi.marginLp(bottom = dp(8)) })

        listHost = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listHost)
        scroll.addView(root)
        return scroll
    }

    override fun onResume() {
        super.onResume()
        renderList()
    }

    private fun renderList() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        listHost.removeAllViews()

        val all = try {
            Instances.loadDisplay()
            Instances.loadAllInstances()
        } catch (_: Exception) { emptyList() }
        val selected = try { Instances.loadSelectedInstance() } catch (_: Exception) { null }

        if (all.isEmpty()) {
            listHost.addView(TextView(ctx).apply {
                text = "No profiles found yet."
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
            })
            return
        }

        val accent = InfinityPrefs.getAccentColor(ctx)
        for (inst in all) {
            val ver = MoJsonExtras.normalizeVersionId(inst.versionId) ?: (inst.versionId ?: "?")
            val loader = InfinityUi.detectLoaderFromVersionId(ver)
            val modsDir = File(inst.gameDirectory, "mods")
            val modCount = modsDir.listFiles { f -> f.isFile && f.name.endsWith(".jar", true) }?.size ?: 0
            val isSel = selected?.directoryName == inst.directoryName

            val card = InfinityUi.makeCard(ctx, accentBorder = isSel, padH = 13, padV = 10).apply {
                layoutParams = InfinityUi.marginLp(bottom = dp(8))
            }
            val top = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            top.addView(TextView(ctx).apply {
                text = inst.name?.takeIf { it.isNotBlank() } ?: "Minecraft $ver"
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 13.5f))
                setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            top.addView(InfinityUi.makeBadge(ctx, loader.uppercase(), ContextCompat.getColor(ctx, R.color.inf_purple)).apply {
                layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5))
            })
            top.addView(InfinityUi.makeBadge(ctx, if (inst.sharedData) "SHARED" else "ISOLATED", accent))
            card.addView(top)

            card.addView(TextView(ctx).apply {
                text = "MC $ver  •  $modCount active mod(s)  •  Path: ${inst.gameDirectory.name}"
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                layoutParams = InfinityUi.marginLp(top = dp(3), bottom = dp(8))
            })

            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(InfinityUi.makePrimaryButton(ctx, "Play") {
                Instances.setSelectedInstance(inst)
                ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true)
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

            row.addView(InfinityUi.makeSecondaryButton(ctx, "Check Compat") {
                val report = ModInspector.scanModsFolder(modsDir, loader)
                val reqJava = InfinityUi.inferRequiredJava(ver)
                val stats = InfinityUi.readDeviceStats(ctx)
                val msg = buildString {
                    append("Version: $ver ($loader)\n")
                    append("Required Java: Java $reqJava\n")
                    append("Installed Mods: ${report.mods.size}\n")
                    append("Device RAM: ${stats.totalRamMb} MB (${stats.availRamMb} MB free)\n")
                    if (stats.totalRamMb <= 3300 && modCount > 30) {
                        append("\n⚠ Heavy mod count ($modCount) for a ${stats.totalRamMb} MB device. Expect high memory pressure.\n")
                    }
                    if (report.conflictMessages.isNotEmpty()) {
                        append("\n⚠ Warnings:\n• ${report.conflictMessages.joinToString("\n• ")}")
                    } else {
                        append("\n✓ No duplicate mod IDs or loader mismatches detected.")
                    }
                }
                AlertDialog.Builder(ctx)
                    .setTitle("Modpack Compatibility")
                    .setMessage(msg)
                    .setPositiveButton("OK", null)
                    .show()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

            row.addView(InfinityUi.makeSecondaryButton(ctx, "Export / Backup ZIP") {
                pendingExportInst = inst
                val safe = (inst.name ?: ver).replace(Regex("[^a-zA-Z0-9_-]"), "_")
                exportPackLauncher.launch("infinity_modpack_${safe}.zip")
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

            row.addView(InfinityUi.makeSecondaryButton(ctx, "Edit") {
                Instances.setSelectedInstance(inst)
                Tools.swapFragment(requireActivity(), InstanceEditorFragment::class.java, InstanceEditorFragment.TAG, null)
            })
            card.addView(row)
            listHost.addView(card)
        }
    }
}
