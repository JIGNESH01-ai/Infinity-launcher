package net.kdt.pojavlaunch.infinity.ui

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
import net.kdt.pojavlaunch.JVersionList
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.extra.ExtraConstants
import net.kdt.pojavlaunch.extra.ExtraCore
import net.kdt.pojavlaunch.fragments.BTAInstallFragment
import net.kdt.pojavlaunch.fragments.FabricInstallFragment
import net.kdt.pojavlaunch.fragments.ForgeInstallFragment
import net.kdt.pojavlaunch.fragments.InstanceEditorFragment
import net.kdt.pojavlaunch.fragments.LegacyFabricInstallFragment
import net.kdt.pojavlaunch.fragments.NeoforgeInstallFragment
import net.kdt.pojavlaunch.fragments.OptiFineInstallFragment
import net.kdt.pojavlaunch.fragments.ProfileTypeSelectFragment
import net.kdt.pojavlaunch.fragments.QuiltInstallFragment
import net.kdt.pojavlaunch.infinity.core.InfinityBranding
import net.kdt.pojavlaunch.infinity.core.InfinityPrefs
import net.kdt.pojavlaunch.infinity.core.InfinityToast
import net.kdt.pojavlaunch.infinity.core.InfinityUi
import net.kdt.pojavlaunch.infinity.core.PerformancePreset
import net.kdt.pojavlaunch.infinity.core.ZipBackupHelper
import net.kdt.pojavlaunch.instances.Instance
import net.kdt.pojavlaunch.instances.Instances
import net.kdt.pojavlaunch.multirt.MultiRTUtils
import net.kdt.pojavlaunch.tasks.AsyncVersionList
import net.kdt.pojavlaunch.tasks.MoJsonDownloader
import net.kdt.pojavlaunch.tasks.MoJsonExtras
import java.io.File
import java.util.Locale

class VersionsFragment : Fragment() {
    companion object {
        const val TAG = "VersionsFragment"
        const val ARG_SUBTAB = "subtab"
    }

    private var activeTab = 0 // 0=Profiles, 1=MC Versions, 2=Mod Loaders
    private var verFilter = "RELEASE" // ALL, RELEASE, SNAPSHOT, HISTORICAL, INSTALLED, FAVORITES
    private var searchQuery = ""
    private lateinit var tabBar: LinearLayout
    private lateinit var contentContainer: LinearLayout
    private var exportTargetInstance: Instance? = null
    private var bgTargetInstance: Instance? = null

    private val jarInstallerPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) Tools.launchModInstaller(requireContext(), uri)
        }

    private val exportProfileLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            val inst = exportTargetInstance ?: return@registerForActivityResult
            exportTargetInstance = null
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val root = inst.instanceRoot ?: inst.gameDirectory
                        ctx.contentResolver.openOutputStream(uri)?.use { os ->
                            ZipBackupHelper.zipDirectory(root, os, includeRootFolder = false)
                        }
                    }
                    InfinityToast.success(ctx, "Exported profile '${inst.name ?: inst.versionId}'.")
                } catch (e: Exception) {
                    InfinityToast.error(ctx, "Profile export failed: ${e.message}")
                }
            }
        }

    private val importProfileLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val importedName = withContext(Dispatchers.IO) {
                        val newInst = Instances.createInstance({ i ->
                            i.name = "Imported Profile"
                            i.versionId = Instance.VERSION_LATEST_RELEASE
                            i.sharedData = false
                        }, "imported")
                        ctx.contentResolver.openInputStream(uri)?.use { input ->
                            ZipBackupHelper.unzipSafely(input, newInst.instanceRoot)
                        }
                        Instances.setSelectedInstance(newInst)
                        val reloaded = Instances.loadSelectedInstance()
                        reloaded?.name ?: "Imported Profile"
                    }
                    InfinityToast.success(ctx, "Imported profile '$importedName'.")
                    renderContent()
                } catch (e: Exception) {
                    InfinityToast.error(ctx, "Profile import failed: ${e.message}")
                }
            }
        }

    private val customBgPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val inst = bgTargetInstance ?: return@registerForActivityResult
            bgTargetInstance = null
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            try {
                val out = File(Tools.DIR_DATA, "profile_bg_${inst.directoryName}.img")
                ctx.contentResolver.openInputStream(uri)?.use { input ->
                    out.outputStream().use { input.copyTo(it) }
                }
                InfinityPrefs.setInstanceBgPath(ctx, inst.directoryName, out.absolutePath)
                InfinityToast.success(ctx, "Custom profile background applied.")
                renderContent()
            } catch (e: Exception) {
                InfinityToast.error(ctx, "Failed to save image: ${e.message}")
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
        tabBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        root.addView(tabBar)
        contentContainer = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        root.addView(contentContainer)
        scroll.addView(root)
        return scroll
    }

    override fun onResume() {
        super.onResume()
        renderContent()
    }

    fun selectSubTab(index: Int) {
        activeTab = index.coerceIn(0, 2)
        if (view != null) renderContent()
    }

    private fun renderTabs() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        tabBar.removeAllViews()
        listOf("Profiles", "Minecraft Versions", "Mod Loaders").forEachIndexed { idx, label ->
            tabBar.addView(InfinityUi.makeChip(ctx, label, activeTab == idx) {
                activeTab = idx
                renderContent()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(7)) })
        }
    }

    private fun renderContent() {
        renderTabs()
        contentContainer.removeAllViews()
        when (activeTab) {
            0 -> renderProfilesTab()
            1 -> renderVersionsTab()
            2 -> renderModLoadersTab()
        }
    }

    private fun renderProfilesTab() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        actions.addView(InfinityUi.makePrimaryButton(ctx, "+ New Vanilla Profile") {
            try {
                val inst = Instances.createDefaultInstance()
                Instances.setSelectedInstance(inst)
                Tools.swapFragment(requireActivity(), InstanceEditorFragment::class.java, InstanceEditorFragment.TAG, Bundle(1))
            } catch (e: Exception) {
                InfinityToast.error(ctx, "Could not create profile: ${e.message}")
            }
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        actions.addView(InfinityUi.makeSecondaryButton(ctx, "+ Modded Profile") {
            Tools.swapFragment(requireActivity(), ProfileTypeSelectFragment::class.java, ProfileTypeSelectFragment.TAG, null)
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        actions.addView(InfinityUi.makeSecondaryButton(ctx, "Import Profile ZIP") {
            importProfileLauncher.launch(arrayOf("application/zip", "*/*"))
        })
        contentContainer.addView(actions)

        val instances = try {
            Instances.loadDisplay()
            Instances.loadAllInstances()
        } catch (_: Exception) { emptyList() }
        val selected = try { Instances.loadSelectedInstance() } catch (_: Exception) { null }
        val favs = InfinityPrefs.getFavoriteInstances(ctx)
        val sorted = instances.sortedWith(compareByDescending<Instance> { it.directoryName in favs }.thenBy { it.name ?: it.versionId ?: "" })

        val accent = InfinityPrefs.getAccentColor(ctx)
        for (inst in sorted) {
            val isSel = selected?.directoryName == inst.directoryName
            val isFav = inst.directoryName in favs
            val resolvedVer = MoJsonExtras.normalizeVersionId(inst.versionId) ?: (inst.versionId ?: "Unset")
            val loader = InfinityUi.detectLoaderFromVersionId(resolvedVer)
            val customRam = InfinityPrefs.getInstanceRamMb(ctx, inst.directoryName)
            val installedOnDisk = File(Tools.DIR_HOME_VERSION, "$resolvedVer/$resolvedVer.json").isFile
            val reqJava = InfinityUi.inferRequiredJava(resolvedVer)
            val hasJava = MultiRTUtils.getNearestJreName(reqJava) != null

            val card = InfinityUi.makeCard(ctx, accentBorder = isSel, padH = 14, padV = 11).apply {
                layoutParams = InfinityUi.marginLp(bottom = dp(8))
            }
            val top = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val titleCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val nameRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            nameRow.addView(TextView(ctx).apply {
                text = inst.name?.takeIf { it.isNotBlank() } ?: "Minecraft $resolvedVer"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 13.5f))
                setTypeface(null, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(7))
            })
            nameRow.addView(InfinityUi.makeBadge(ctx, loader.uppercase(), ContextCompat.getColor(ctx, R.color.inf_purple)).apply {
                layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5))
            })
            nameRow.addView(InfinityUi.makeBadge(
                ctx,
                if (installedOnDisk) "INSTALLED" else "READY TO DOWNLOAD",
                if (installedOnDisk) ContextCompat.getColor(ctx, R.color.inf_success) else accent
            ))
            titleCol.addView(nameRow)

            val metaText = buildString {
                append("Version: $resolvedVer  •  ")
                append(if (inst.sharedData) "Shared game dir" else "Isolated dir (${inst.directoryName.take(14)})")
                append("  •  Java $reqJava ${if (hasJava) "✓" else "(will download)"}")
                if (customRam >= 256) append("  •  RAM: $customRam MB")
                if (InfinityPrefs.getInstanceBgPath(ctx, inst.directoryName) != null) append("  •  Custom BG")
            }
            titleCol.addView(TextView(ctx).apply {
                text = metaText
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 10.5f))
                layoutParams = InfinityUi.marginLp(top = dp(3))
            })
            top.addView(titleCol)

            top.addView(TextView(ctx).apply {
                text = if (isFav) "★" else "☆"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                setTextColor(if (isFav) ContextCompat.getColor(ctx, R.color.inf_warning) else ContextCompat.getColor(ctx, R.color.inf_text_muted))
                setPadding(dp(8), dp(4), dp(4), dp(4))
                setOnClickListener {
                    InfinityPrefs.toggleFavoriteInstance(ctx, inst.directoryName)
                    renderContent()
                }
            })
            card.addView(top)

            val hBtns = HorizontalScrollView(ctx).apply {
                isHorizontalScrollBarEnabled = false
                layoutParams = InfinityUi.marginLp(top = dp(9))
            }
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(InfinityUi.makePrimaryButton(ctx, "Play") {
                Instances.setSelectedInstance(inst)
                ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true)
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

            if (!isSel) {
                row.addView(InfinityUi.makeSecondaryButton(ctx, "Select") {
                    Instances.setSelectedInstance(inst)
                    renderContent()
                }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
            }
            row.addView(InfinityUi.makeSecondaryButton(ctx, "Edit") {
                Instances.setSelectedInstance(inst)
                Tools.swapFragment(requireActivity(), InstanceEditorFragment::class.java, InstanceEditorFragment.TAG, null)
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

            row.addView(InfinityUi.makeSecondaryButton(ctx, "RAM") {
                showInstanceRamDialog(inst)
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

            row.addView(InfinityUi.makeSecondaryButton(ctx, "Background") {
                bgTargetInstance = inst
                customBgPicker.launch(arrayOf("image/*"))
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

            row.addView(InfinityUi.makeSecondaryButton(ctx, "Duplicate") {
                duplicateProfile(inst)
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

            row.addView(InfinityUi.makeSecondaryButton(ctx, "Export ZIP") {
                exportTargetInstance = inst
                val safe = (inst.name ?: resolvedVer).replace(Regex("[^a-zA-Z0-9_-]"), "_")
                exportProfileLauncher.launch("infinity_profile_${safe}.zip")
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

            row.addView(InfinityUi.makeSecondaryButton(ctx, "Repair") {
                repairVersion(resolvedVer)
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

            if (sorted.size > 1) {
                row.addView(InfinityUi.makeDangerButton(ctx, "Delete") {
                    AlertDialog.Builder(ctx)
                        .setTitle("Delete Profile?")
                        .setMessage("Delete '${inst.name ?: resolvedVer}'? ${if (inst.sharedData) "Shared game data is kept." else "Its isolated folder (mods/saves/config) will be deleted!"}")
                        .setPositiveButton("Delete") { _, _ ->
                            try {
                                Instances.removeInstance(inst)
                                InfinityToast.info(ctx, "Profile deleted.")
                                renderContent()
                            } catch (e: Exception) {
                                InfinityToast.error(ctx, "Delete failed: ${e.message}")
                            }
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                })
            }
            hBtns.addView(row)
            card.addView(hBtns)
            contentContainer.addView(card)
        }
    }

    private fun renderVersionsTab() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }

        val topRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        val search = InfinityUi.makeInput(ctx, "Search version (e.g. 1.21.4, 1.20.1, 1.12.2, 1.8.9, b1.7.3)…", searchQuery).apply {
            layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(8))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchQuery = s?.toString().orEmpty().trim()
                    renderVersionRows()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        topRow.addView(search)
        topRow.addView(InfinityUi.makeSecondaryButton(ctx, "Refresh Manifest") {
            InfinityToast.info(ctx, "Fetching Mojang version manifest…")
            AsyncVersionList().getVersionList { versions ->
                ExtraCore.setValue(ExtraConstants.RELEASE_TABLE, versions)
                Tools.runOnUiThread {
                    if (isAdded) {
                        InfinityToast.success(ctx, if (versions != null) "Loaded ${versions.versions?.size ?: 0} versions." else "Failed to fetch manifest.")
                        renderContent()
                    }
                }
            }
        })
        contentContainer.addView(topRow)

        val chipScroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        val chipRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            "RELEASE" to "Releases",
            "SNAPSHOT" to "Snapshots",
            "HISTORICAL" to "Beta / Alpha",
            "INSTALLED" to "Installed",
            "FAVORITES" to "Favorites",
            "ALL" to "All"
        ).forEach { (k, label) ->
            chipRow.addView(InfinityUi.makeChip(ctx, label, verFilter == k) {
                verFilter = k
                renderContent()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        }
        chipScroll.addView(chipRow)
        contentContainer.addView(chipScroll)

        versionRowsHost = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        contentContainer.addView(versionRowsHost)
        renderVersionRows()
    }

    private var versionRowsHost: LinearLayout? = null

    private fun renderVersionRows() {
        val ctx = context ?: return
        val host = versionRowsHost ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        host.removeAllViews()

        val verList = ExtraCore.getValue(ExtraConstants.RELEASE_TABLE) as? JVersionList
        val installedDirs = File(Tools.DIR_HOME_VERSION)
            .listFiles { f -> f.isDirectory && File(f, "${f.name}.json").isFile }
            ?.map { it.name }
            ?.toSet()
            ?: emptySet()
        val favs = InfinityPrefs.getFavoriteVersions(ctx)
        val recents = InfinityPrefs.getRecentVersions(ctx)

        val manifestVersions = verList?.versions?.toList().orEmpty()
        // Include custom installed modded versions (Fabric/Forge/etc.)
        val manifestIds = manifestVersions.map { it.id }.toSet()
        val customInstalled = installedDirs.filter { it !in manifestIds }.map { id ->
            JVersionList.Version().apply {
                this.id = id
                this.type = "custom"
                this.releaseTime = ""
            }
        }
        val combined = customInstalled + manifestVersions

        val q = searchQuery.lowercase(Locale.ROOT)
        val filtered = combined.filter { v ->
            val typeOk = when (verFilter) {
                "RELEASE" -> v.type == "release" || v.type == "custom"
                "SNAPSHOT" -> v.type == "snapshot"
                "HISTORICAL" -> v.type == "old_beta" || v.type == "old_alpha"
                "INSTALLED" -> v.id in installedDirs
                "FAVORITES" -> v.id in favs
                else -> true
            }
            val qOk = q.isEmpty() || v.id.lowercase(Locale.ROOT).contains(q)
            typeOk && qOk
        }.sortedWith(
            compareByDescending<JVersionList.Version> { it.id in favs }
                .thenBy { val idx = recents.indexOf(it.id); if (idx == -1) 9999 else idx }
        )

        if (filtered.isEmpty()) {
            host.addView(TextView(ctx).apply {
                text = if (verList == null && installedDirs.isEmpty())
                    "Version list is loading or offline. Tap 'Refresh Manifest' with an internet connection."
                else "No matching Minecraft versions in this filter."
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                setPadding(dp(8), dp(16), dp(8), dp(16))
            })
            return
        }

        val shown = filtered.take(80)
        if (filtered.size > shown.size) {
            host.addView(TextView(ctx).apply {
                text = "Showing first ${shown.size} of ${filtered.size} versions — use search to filter quickly."
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                layoutParams = InfinityUi.marginLp(bottom = dp(6))
            })
        }

        val accent = InfinityPrefs.getAccentColor(ctx)
        for (v in shown) {
            val isInstalled = v.id in installedDirs
            val isFav = v.id in favs
            val reqJava = InfinityUi.inferRequiredJava(v.id)
            val dateStr = v.releaseTime?.take(10)?.takeIf { it.isNotBlank() } ?: "Custom/Local"
            val typeColor = when (v.type) {
                "release" -> ContextCompat.getColor(ctx, R.color.inf_success)
                "snapshot" -> ContextCompat.getColor(ctx, R.color.inf_warning)
                "custom" -> ContextCompat.getColor(ctx, R.color.inf_purple)
                else -> ContextCompat.getColor(ctx, R.color.inf_text_secondary)
            }

            val row = InfinityUi.makeCard(ctx, padH = 12, padV = 9).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = InfinityUi.marginLp(bottom = dp(6))
            }
            val left = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val line1 = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            line1.addView(TextView(ctx).apply {
                text = v.id
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 13f))
                setTypeface(null, Typeface.BOLD)
                layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(7))
            })
            line1.addView(InfinityUi.makeBadge(ctx, (v.type ?: "release").uppercase(), typeColor).apply {
                layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5))
            })
            if (isInstalled) {
                line1.addView(InfinityUi.makeBadge(ctx, "INSTALLED", accent))
            }
            left.addView(line1)
            left.addView(TextView(ctx).apply {
                text = "Released: $dateStr  •  Requires Java $reqJava"
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 10f))
                layoutParams = InfinityUi.marginLp(top = dp(2))
            })
            row.addView(left)

            row.addView(TextView(ctx).apply {
                text = if (isFav) "★" else "☆"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setTextColor(if (isFav) ContextCompat.getColor(ctx, R.color.inf_warning) else ContextCompat.getColor(ctx, R.color.inf_text_muted))
                setPadding(dp(6), dp(4), dp(8), dp(4))
                setOnClickListener {
                    InfinityPrefs.toggleFavoriteVersion(ctx, v.id)
                    renderVersionRows()
                }
            })

            if (!isInstalled) {
                row.addView(InfinityUi.makePrimaryButton(ctx, "Install") {
                    downloadVersionOnly(v)
                }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
            } else {
                row.addView(InfinityUi.makeSecondaryButton(ctx, "Repair") {
                    repairVersion(v.id)
                }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
            }

            row.addView(InfinityUi.makeSecondaryButton(ctx, "+ Profile") {
                createProfileForVersion(v.id)
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })

            row.addView(InfinityUi.makeSecondaryButton(ctx, "Notes") {
                val slug = v.id.replace(".", "-")
                InfinityBranding.openExternalLink(ctx, "https://minecraft.wiki/w/Java_Edition_${v.id}", "Changelog $slug")
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = if (isInstalled) dp(5) else 0) })

            if (isInstalled) {
                row.addView(InfinityUi.makeDangerButton(ctx, "Remove") {
                    AlertDialog.Builder(ctx)
                        .setTitle("Remove Version ${v.id}?")
                        .setMessage("Deletes .minecraft/versions/${v.id}. Worlds and mods are not touched.")
                        .setPositiveButton("Remove") { _, _ ->
                            val dir = File(Tools.DIR_HOME_VERSION, v.id)
                            dir.deleteRecursively()
                            InfinityToast.info(ctx, "Removed version ${v.id}.")
                            renderVersionRows()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                })
            }

            host.addView(row)
        }
    }

    private fun renderModLoadersTab() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        contentContainer.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Mod Loader Installers",
            "Install real compatible mod loaders as separate profiles. Compatibility warnings are enforced automatically on launch."
        ).apply { layoutParams = InfinityUi.marginLp(bottom = dp(10)) })

        data class LoaderSpec(val name: String, val badge: String, val desc: String, val color: Int, val onClick: () -> Unit)
        val loaders = listOf(
            LoaderSpec(
                "Fabric",
                "RECOMMENDED FOR LOW-END",
                "Lightweight modern loader. Great with Sodium, Lithium & FerriteCore on mobile.",
                ContextCompat.getColor(ctx, R.color.inf_success)
            ) { Tools.swapFragment(requireActivity(), FabricInstallFragment::class.java, FabricInstallFragment.TAG, null) },
            LoaderSpec(
                "Forge",
                "CLASSIC & MODDED",
                "Standard loader for classic & large content modpacks (1.7.10 – latest supported).",
                ContextCompat.getColor(ctx, R.color.inf_warning)
            ) { Tools.swapFragment(requireActivity(), ForgeInstallFragment::class.java, ForgeInstallFragment.TAG, null) },
            LoaderSpec(
                "NeoForge",
                "MODERN FORGE (1.20.1+)",
                "Active Forge continuation for modern Minecraft 1.20.1+ mods.",
                ContextCompat.getColor(ctx, R.color.inf_accent_glow)
            ) { Tools.swapFragment(requireActivity(), NeoforgeInstallFragment::class.java, NeoforgeInstallFragment.TAG, null) },
            LoaderSpec(
                "Quilt",
                "FABRIC-COMPATIBLE",
                "Community-driven loader compatible with many Fabric mods.",
                ContextCompat.getColor(ctx, R.color.inf_purple)
            ) { Tools.swapFragment(requireActivity(), QuiltInstallFragment::class.java, QuiltInstallFragment.TAG, null) },
            LoaderSpec(
                "OptiFine",
                "GRAPHICS & ZOOM",
                "Legacy performance/shader tweak. Note: on 1.17+, Fabric + Sodium is generally faster and more compatible with OpenLTW.",
                ContextCompat.getColor(ctx, R.color.inf_accent)
            ) { Tools.swapFragment(requireActivity(), OptiFineInstallFragment::class.java, OptiFineInstallFragment.TAG, null) },
            LoaderSpec(
                "Legacy Fabric",
                "MC 1.3 – 1.13",
                "Fabric loader backported to historical Minecraft versions.",
                ContextCompat.getColor(ctx, R.color.inf_text_secondary)
            ) { Tools.swapFragment(requireActivity(), LegacyFabricInstallFragment::class.java, LegacyFabricInstallFragment.TAG, null) },
            LoaderSpec(
                "Better than Adventure!",
                "BETA 1.7.3 MOD",
                "Standalone alternate-history mod for Beta 1.7.3.",
                ContextCompat.getColor(ctx, R.color.inf_text_secondary)
            ) { Tools.swapFragment(requireActivity(), BTAInstallFragment::class.java, BTAInstallFragment.TAG, null) },
            LoaderSpec(
                "Custom Installer .JAR",
                "AWT GUI",
                "Run any downloaded installer JAR (Forge, Cleanroom, LiteLoader, etc.) using Caciocavallo AWT.",
                ContextCompat.getColor(ctx, R.color.inf_accent_glow)
            ) {
                if (ProgressLayout.ensureNoOngoingTasks(ctx)) {
                    jarInstallerPicker.launch(arrayOf("application/java-archive", "application/octet-stream", "*/*"))
                }
            }
        )

        // Two-column grid of loader cards
        var i = 0
        while (i < loaders.size) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = InfinityUi.marginLp(bottom = dp(8))
            }
            for (j in 0..1) {
                val item = loaders.getOrNull(i + j)
                if (item != null) {
                    val card = InfinityUi.makeCard(ctx, padH = 13, padV = 11).apply {
                        layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = if (j == 0) dp(8) else 0)
                    }
                    val hdr = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    hdr.addView(TextView(ctx).apply {
                        text = item.name
                        setTextColor(Color.WHITE)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 13.5f))
                        setTypeface(null, Typeface.BOLD)
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    hdr.addView(InfinityUi.makeBadge(ctx, item.badge, item.color))
                    card.addView(hdr)
                    card.addView(TextView(ctx).apply {
                        text = item.desc
                        setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 10.5f))
                        layoutParams = InfinityUi.marginLp(top = dp(5), bottom = dp(9))
                    })
                    card.addView(InfinityUi.makePrimaryButton(ctx, "Install ${item.name}", item.onClick))
                    row.addView(card)
                } else {
                    row.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
                }
            }
            contentContainer.addView(row)
            i += 2
        }

        // Compatibility notice card
        val warnCol = ContextCompat.getColor(ctx, R.color.inf_warning)
        contentContainer.addView(TextView(ctx).apply {
            text = "⚠ Loader Compatibility Notes:\n" +
                "• MC 1.17+ with Sodium requires OpenLTW / MobileGlues (OpenGL ES 3+); GL4ES cannot run Sodium.\n" +
                "• MC 1.20.5+ requires Java 21; MC 1.17–1.20.4 requires Java 17; MC ≤1.16.5 requires Java 8.\n" +
                "• Use separate isolated game directories when mixing Fabric, Forge, and NeoForge profiles."
            setTextColor(Color.parseColor("#FDE68A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 10.5f))
            background = InfinityUi.roundedBg(InfinityUi.alphaColor(warnCol, 26), dp(9).toFloat(), InfinityUi.alphaColor(warnCol, 110), dp(1))
            setPadding(dp(12), dp(9), dp(12), dp(9))
            layoutParams = InfinityUi.marginLp(top = dp(4))
        })
    }

    private fun downloadVersionOnly(version: JVersionList.Version) {
        val ctx = context ?: return
        if (!ProgressLayout.ensureNoOngoingTasks(ctx)) return
        InfinityToast.info(ctx, "Downloading Minecraft ${version.id} (watch progress bar below)…")
        MoJsonDownloader().start(
            ctx.assets,
            version,
            version.id,
            object : MoJsonExtras.DoneListener {
                override fun onDownloadDone(classpath: Array<File>?) {
                    Tools.runOnUiThread {
                        if (isAdded) {
                            InfinityToast.success(ctx, "Minecraft ${version.id} downloaded and verified.")
                            renderContent()
                        }
                    }
                }

                override fun onDownloadFailed(throwable: Throwable?) {
                    Tools.runOnUiThread {
                        InfinityToast.error(ctx, "Download failed for ${version.id}: ${throwable?.message ?: "error"}")
                    }
                }
            }
        )
    }

    private fun repairVersion(versionId: String) {
        val ctx = context ?: return
        if (!ProgressLayout.ensureNoOngoingTasks(ctx)) return
        val listed = MoJsonExtras.getListedVersion(versionId)
        AlertDialog.Builder(ctx)
            .setTitle("Repair / Reinstall $versionId?")
            .setMessage("Re-verifies and re-downloads core client metadata, JAR, libraries, and assets for $versionId. Your worlds & mods stay safe.")
            .setPositiveButton("Repair") { _, _ ->
                if (listed != null) {
                    File(Tools.DIR_HOME_VERSION, "$versionId/$versionId.jar").delete()
                }
                InfinityToast.info(ctx, "Verifying & repairing $versionId…")
                MoJsonDownloader().start(
                    ctx.assets,
                    listed,
                    versionId,
                    object : MoJsonExtras.DoneListener {
                        override fun onDownloadDone(classpath: Array<File>?) {
                            Tools.runOnUiThread {
                                InfinityToast.success(ctx, "Repair finished for $versionId.")
                                if (isAdded) renderContent()
                            }
                        }

                        override fun onDownloadFailed(throwable: Throwable?) {
                            Tools.runOnUiThread {
                                InfinityToast.error(ctx, "Repair failed: ${throwable?.message ?: "error"}")
                            }
                        }
                    }
                )
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun createProfileForVersion(versionId: String) {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val input = InfinityUi.makeInput(ctx, "Profile name", "Minecraft $versionId")
        val box = LinearLayout(ctx).apply { setPadding(dp(18), dp(12), dp(18), dp(6)); addView(input) }
        AlertDialog.Builder(ctx)
            .setTitle("Create Profile ($versionId)")
            .setView(box)
            .setPositiveButton("Isolated Dir") { _, _ ->
                try {
                    val created = Instances.createInstance({ i ->
                        i.name = input.text.toString().trim().ifBlank { "Minecraft $versionId" }
                        i.versionId = versionId
                        i.sharedData = false
                    }, versionId)
                    Instances.setSelectedInstance(created)
                    activeTab = 0
                    renderContent()
                    InfinityToast.success(ctx, "Created isolated profile '${created.name}'.")
                } catch (e: Exception) {
                    InfinityToast.error(ctx, "Failed: ${e.message}")
                }
            }
            .setNeutralButton("Shared Dir") { _, _ ->
                try {
                    val created = Instances.createInstance({ i ->
                        i.name = input.text.toString().trim().ifBlank { "Minecraft $versionId" }
                        i.versionId = versionId
                        i.sharedData = true
                    }, versionId)
                    Instances.setSelectedInstance(created)
                    activeTab = 0
                    renderContent()
                    InfinityToast.success(ctx, "Created shared profile '${created.name}'.")
                } catch (e: Exception) {
                    InfinityToast.error(ctx, "Failed: ${e.message}")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun duplicateProfile(source: Instance) {
        val ctx = context ?: return
        try {
            val copy = Instances.createInstance({ i ->
                i.name = "${source.name ?: source.versionId} (Copy)"
                i.versionId = source.versionId
                i.renderer = source.renderer
                i.jvmArgs = source.jvmArgs
                i.argsMode = source.argsMode
                i.selectedRuntime = source.selectedRuntime
                i.controlLayout = source.controlLayout
                i.sharedData = source.sharedData
                i.useAngle = source.useAngle
                i.icon = source.icon
            }, "copy")
            val oldRam = InfinityPrefs.getInstanceRamMb(ctx, source.directoryName)
            if (oldRam > 0) InfinityPrefs.setInstanceRamMb(ctx, copy.directoryName, oldRam)
            renderContent()
            InfinityToast.success(ctx, "Duplicated as '${copy.name}'.")
        } catch (e: Exception) {
            InfinityToast.error(ctx, "Duplicate failed: ${e.message}")
        }
    }

    private fun showInstanceRamDialog(inst: Instance) {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val maxSafe = PerformancePreset.maxSafeRamMb(ctx)
        val cur = InfinityPrefs.getInstanceRamMb(ctx, inst.directoryName)
        val input = InfinityUi.makeInput(ctx, "MB (0 = global/auto, max safe $maxSafe)", cur.toString())
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(6))
            addView(TextView(ctx).apply {
                text = "Recommended for this device: ${PerformancePreset.recommendedRamMb(ctx)} MB  •  Safe limit: $maxSafe MB"
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                layoutParams = InfinityUi.marginLp(bottom = dp(8))
            })
            addView(input)
        }
        AlertDialog.Builder(ctx)
            .setTitle("Profile RAM — ${inst.name ?: inst.versionId}")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val v = input.text.toString().trim().toIntOrNull() ?: 0
                val finalV = if (v <= 0) 0 else PerformancePreset.clampSafeRamMb(ctx, v)
                InfinityPrefs.setInstanceRamMb(ctx, inst.directoryName, finalV)
                renderContent()
                InfinityToast.success(ctx, if (finalV == 0) "Using global RAM allocation." else "Profile RAM set to $finalV MB.")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
