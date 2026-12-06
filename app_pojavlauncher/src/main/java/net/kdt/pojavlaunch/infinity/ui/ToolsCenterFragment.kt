package net.kdt.pojavlaunch.infinity.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.kdt.pojavlaunch.CustomControlsActivity
import net.kdt.pojavlaunch.NewJREUtil
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.contracts.OpenDocumentWithExtension
import net.kdt.pojavlaunch.infinity.core.AutoBackupManager
import net.kdt.pojavlaunch.infinity.core.CrashLogAnalyzer
import net.kdt.pojavlaunch.infinity.core.DownloadCenterManager
import net.kdt.pojavlaunch.infinity.core.InfinityBranding
import net.kdt.pojavlaunch.infinity.core.InfinityDesignStore
import net.kdt.pojavlaunch.infinity.core.InfinityPrefs
import net.kdt.pojavlaunch.infinity.core.InfinityToast
import net.kdt.pojavlaunch.infinity.core.InfinityUi
import net.kdt.pojavlaunch.infinity.core.ModrinthContentApi
import net.kdt.pojavlaunch.infinity.core.PerformancePreset
import net.kdt.pojavlaunch.infinity.core.PlaytimeTracker
import net.kdt.pojavlaunch.infinity.core.SystemMetricsMonitor
import net.kdt.pojavlaunch.infinity.core.ZipBackupHelper
import net.kdt.pojavlaunch.utils.jre.GameRunner
import net.kdt.pojavlaunch.instances.Instances
import net.kdt.pojavlaunch.multirt.MultiRTConfigDialog
import net.kdt.pojavlaunch.multirt.MultiRTUtils
import net.kdt.pojavlaunch.prefs.LauncherPreferences
import net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceControlFragment
import net.kdt.pojavlaunch.tasks.MoJsonExtras
import net.kdt.pojavlaunch.utils.MCOptionUtils
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class ToolsCenterFragment : Fragment() {
    companion object {
        const val TAG = "ToolsCenterFragment"
        const val ARG_SUBTAB = "subtab"
        const val TAB_PERFORMANCE = 0
        const val TAB_RAM_JAVA = 1
        const val TAB_CONTROLS = 2
        const val TAB_LOGS = 3
        const val TAB_DIAGNOSTICS = 4
        const val TAB_PLUGINS = 5
    }

    private data class StorageBucket(val label: String, val bytes: Long)

    private var activeTab = 0
    private lateinit var tabBar: LinearLayout
    private lateinit var contentHost: LinearLayout
    private var selectedLogFile: File? = null

    private var pluginType = ModrinthContentApi.ProjectType.DATAPACK
    private var pluginQuery = ""
    private var pluginResults: List<ModrinthContentApi.SearchHit> = emptyList()
    private var pluginLoading = false
    private var pluginError: String? = null

    private var liveFpsVal: TextView? = null
    private var liveCpuVal: TextView? = null
    private var liveRamVal: TextView? = null
    private var liveStorVal: TextView? = null
    private var liveMetaNote: TextView? = null
    private val metricsHandler = Handler(Looper.getMainLooper())
    private val metricsTicker = object : Runnable {
        override fun run() {
            val ctx = context ?: return
            if (activeTab == TAB_PERFORMANCE && liveFpsVal != null) {
                val snap = SystemMetricsMonitor.readSnapshot(ctx)
                liveFpsVal?.text = if (snap.uiFps > 0) "${snap.uiFps} FPS" else "Measuring…"
                liveCpuVal?.text = snap.cpuPercent?.let { "$it%" } ?: "N/A"
                liveRamVal?.text = "${snap.usedRamMb}/${snap.totalRamMb} MB"
                liveStorVal?.text = "${InfinityUi.formatBytes(snap.freeStorageMb * 1024L * 1024L)}"
                val batt = if (snap.batteryPct >= 0) "Battery ${snap.batteryPct}%${if (snap.isCharging) " ⚡" else ""}" else "Battery N/A"
                liveMetaNote?.text = "Real-time probe (${snap.cpuCores} cores, CPU: ${snap.cpuSource}) • RAM ${snap.ramPercent}% (${snap.availRamMb} MB free) • Heap ${snap.appHeapUsedMb}/${snap.appHeapMaxMb} MB • Thermal: ${snap.thermalLabel} • $batt"
                metricsHandler.postDelayed(this, 1000L)
            }
        }
    }

    private val importControlLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            try {
                val rawName = Tools.getFileName(ctx, uri) ?: "layout_${System.currentTimeMillis()}.json"
                val destName = if (rawName.endsWith(".json", true)) rawName else "$rawName.json"
                val dest = File(Tools.CTRLMAP_PATH, destName).apply { parentFile?.mkdirs() }
                ctx.contentResolver.openInputStream(uri)?.use { ins -> dest.outputStream().use { ins.copyTo(it) } }
                LauncherPreferences.DEFAULT_PREF.edit().putString("defaultCtrl", dest.absolutePath).apply()
                LauncherPreferences.PREF_DEFAULTCTRL_PATH = dest.absolutePath
                InfinityToast.success(ctx, "Imported & activated control layout '$destName'.")
                renderContent()
            } catch (e: Exception) {
                InfinityToast.error(ctx, "Control import failed: ${e.message}")
            }
        }

    private val exportControlLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            try {
                val src = File(LauncherPreferences.PREF_DEFAULTCTRL_PATH)
                if (!src.isFile) {
                    InfinityToast.warn(ctx, "Active control layout file not found.")
                    return@registerForActivityResult
                }
                ctx.contentResolver.openOutputStream(uri)?.use { os -> src.inputStream().use { it.copyTo(os) } }
                InfinityToast.success(ctx, "Exported ${src.name}.")
            } catch (e: Exception) {
                InfinityToast.error(ctx, "Export failed: ${e.message}")
            }
        }

    private val multiRtXzLauncher =
        registerForActivityResult(OpenDocumentWithExtension("xz")) { uri ->
            if (uri != null) installRuntimeUri(uri)
        }

    private val importRuntimeLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) installRuntimeUri(uri)
        }

    private val backupConfigLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val tmp = File(Tools.DIR_CACHE, "infinity_cfg_backup.zip")
                        val items = listOf(
                            File(Tools.DIR_DATA, "infinity_servers.json"),
                            File(Tools.DIR_DATA, "infinity_sessions.json"),
                            File(Tools.DIR_DATA, "infinity_account_meta.json"),
                            File(activeGameDir(), "options.txt"),
                            File(Tools.CTRLMAP_PATH)
                        ).filter { it.exists() }
                        ZipBackupHelper.zipFiles(items, tmp)
                        ctx.contentResolver.openOutputStream(uri)?.use { os -> tmp.inputStream().use { it.copyTo(os) } }
                        tmp.delete()
                    }
                    InfinityToast.success(ctx, "Launcher configs & controls backed up to ZIP.")
                } catch (e: Exception) {
                    InfinityToast.error(ctx, "Backup failed: ${e.message}")
                }
            }
        }

    private fun installRuntimeUri(uri: Uri) {
        val ctx = context ?: return
        InfinityToast.info(ctx, "Installing local Java runtime archive…")
        viewLifecycleOwner.lifecycleScope.launch {
            val rawName = Tools.getFileName(ctx, uri) ?: "custom-jre-${System.currentTimeMillis()}"
            val cleanName = rawName.removeSuffix(".tar.xz").removeSuffix(".xz").ifBlank { "custom-jre" }
            val ok = withContext(Dispatchers.IO) {
                try {
                    ctx.contentResolver.openInputStream(uri)?.use { ins ->
                        MultiRTUtils.installRuntimeNamed(Tools.NATIVE_LIB_DIR, ins, cleanName)
                        MultiRTUtils.postPrepare(cleanName)
                        MultiRTUtils.forceReread(cleanName)
                    }
                    true
                } catch (_: Exception) {
                    false
                }
            }
            if (!isAdded) return@launch
            if (ok) InfinityToast.success(ctx, "Installed Java runtime '$cleanName'.")
            else InfinityToast.error(ctx, "Runtime install failed. Ensure it is a valid Android ABI .tar.xz JRE.")
            renderContent()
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
        val tabScroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        tabBar = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        tabScroll.addView(tabBar)
        root.addView(tabScroll)

        contentHost = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        root.addView(contentHost)
        scroll.addView(root)
        return scroll
    }

    override fun onResume() {
        super.onResume()
        SystemMetricsMonitor.startFps(this)
        renderContent()
    }

    override fun onPause() {
        super.onPause()
        metricsHandler.removeCallbacks(metricsTicker)
        SystemMetricsMonitor.stopFps(this)
    }

    override fun onDestroyView() {
        metricsHandler.removeCallbacksAndMessages(null)
        SystemMetricsMonitor.stopFps(this)
        super.onDestroyView()
    }

    fun selectSubTab(index: Int) {
        activeTab = index.coerceIn(0, 5)
        if (view != null) renderContent()
    }

    private fun activeGameDir(): File = try {
        Instances.loadSelectedInstance()?.gameDirectory ?: File(Tools.DIR_GAME_NEW)
    } catch (_: Exception) { File(Tools.DIR_GAME_NEW) }

    private fun makeStatTile(ctx: Context, label: String, value: String, sub: String): LinearLayout {
        return InfinityUi.makeCard(ctx, padH = 11, padV = 9).apply {
            addView(TextView(ctx).apply {
                text = label
                letterSpacing = 0.08f
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                setTypeface(null, Typeface.BOLD)
            })
            addView(TextView(ctx).apply {
                text = value
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 13f))
                setTypeface(null, Typeface.BOLD)
                layoutParams = InfinityUi.marginLp(top = InfinityUi.dp(ctx, 2))
            })
            addView(TextView(ctx).apply {
                text = sub
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_accent_glow))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            })
        }
    }

    private fun renderContent() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        metricsHandler.removeCallbacks(metricsTicker)
        liveFpsVal = null; liveCpuVal = null; liveRamVal = null; liveStorVal = null; liveMetaNote = null
        tabBar.removeAllViews()
        listOf("Performance", "RAM & Java", "Controls", "Logs & Diagnosis", "Diagnostics & Backup", "Plugin Marketplace")
            .forEachIndexed { i, label ->
                tabBar.addView(InfinityUi.makeChip(ctx, label, activeTab == i) {
                    activeTab = i
                    renderContent()
                }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
            }
        contentHost.removeAllViews()
        when (activeTab) {
            TAB_PERFORMANCE -> renderPerformanceTab()
            TAB_RAM_JAVA -> renderRamJavaTab()
            TAB_CONTROLS -> renderControlsTab()
            TAB_LOGS -> renderLogsTab()
            TAB_DIAGNOSTICS -> renderDiagnosticsTab()
            TAB_PLUGINS -> renderPluginsTab()
        }
    }

    // ==================== 1. LOW-END PERFORMANCE CENTER ====================
    private fun renderPerformanceTab() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val gd = activeGameDir()
        MCOptionUtils.load(gd.absolutePath)
        val stats = InfinityUi.readDeviceStats(ctx)
        val curPreset = PerformancePreset.fromName(InfinityPrefs.getPerformancePreset(ctx))
        val curRender = MCOptionUtils.get("renderDistance")?.toIntOrNull() ?: curPreset.renderDistance
        val curSim = MCOptionUtils.get("simulationDistance")?.toIntOrNull() ?: curPreset.simulationDistance
        val curRes = (LauncherPreferences.PREF_SCALE_FACTOR * 100f).roundToInt().coerceIn(25, 100)

        // Real-time Smart Performance Monitor (Choreographer FPS + /proc CPU + ActivityManager RAM + StatFs Storage)
        val liveCard = InfinityUi.makeCard(ctx, accentBorder = true, padH = 12, padV = 10).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        liveCard.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Smart Performance Monitor (Live)",
            "Real measured Android hardware telemetry — actual in-game FPS depends on GPU, Minecraft version, mods, and shaders."
        ))
        val liveGrid = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(8))
        }
        fun addLiveBox(title: String, init: String, accent: Int, rightMargin: Boolean): TextView {
            val tv = TextView(ctx).apply {
                text = init
                setTextColor(accent)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setTypeface(null, Typeface.BOLD)
            }
            val box = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(9), dp(7), dp(9), dp(7))
                background = InfinityUi.roundedBg(InfinityUi.cardElevatedColor(ctx), dp(8).toFloat(), InfinityUi.borderColor(), dp(1))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (rightMargin) this.rightMargin = dp(6)
                }
                addView(TextView(ctx).apply {
                    text = title
                    setTextColor(InfinityUi.textSecondaryColor())
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f)
                    setTypeface(null, Typeface.BOLD)
                    letterSpacing = 0.08f
                })
                addView(tv)
            }
            liveGrid.addView(box)
            return tv
        }
        val accentGlow = InfinityDesignStore.active().theme.accentGlowColor
        liveFpsVal = addLiveBox("LAUNCHER UI FPS", "—", accentGlow, true)
        liveCpuVal = addLiveBox("CPU USAGE", "—", ContextCompat.getColor(ctx, R.color.inf_success), true)
        liveRamVal = addLiveBox("DEVICE RAM", "—", Color.WHITE, true)
        liveStorVal = addLiveBox("FREE STORAGE", "—", Color.parseColor("#38BDF8"), false)
        liveCard.addView(liveGrid)
        liveMetaNote = TextView(ctx).apply {
            text = "Sampling system metrics…"
            setTextColor(InfinityUi.textSecondaryColor())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            layoutParams = InfinityUi.marginLp(top = dp(6))
        }
        liveCard.addView(liveMetaNote)
        contentHost.addView(liveCard)
        metricsHandler.post(metricsTicker)

        val statRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        val usedRam = (stats.totalRamMb - stats.availRamMb).coerceAtLeast(0)
        statRow.addView(makeStatTile(ctx, "DEVICE RAM", "${usedRam}/${stats.totalRamMb} MB", "${stats.availRamMb} MB free").apply {
            layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(6))
        })
        statRow.addView(makeStatTile(ctx, "PRESET", curPreset.displayName, "Real options.txt").apply {
            layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(6))
        })
        statRow.addView(makeStatTile(ctx, "RESOLUTION", "$curRes%", "Render $curRender ch").apply {
            layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(6))
        })
        val battNote = if (stats.batteryPercent >= 0) "${stats.batteryPercent}% • ${stats.thermalStatusLabel}" else stats.thermalStatusLabel
        statRow.addView(makeStatTile(ctx, "STORAGE / THERMAL", InfinityUi.formatBytes(stats.freeStorageBytes), battNote).apply {
            layoutParams = InfinityUi.marginLp(width = 0, weight = 1f)
        })
        contentHost.addView(statRow)

        if (stats.lowMemory || stats.thermalWarning) {
            val warnCol = ContextCompat.getColor(ctx, R.color.inf_warning)
            contentHost.addView(TextView(ctx).apply {
                text = buildString {
                    append("⚠ Device Advisory: ")
                    if (stats.lowMemory) append("Android reports low memory (${stats.availRamMb} MB free). Close background apps and consider Potato / Ultra Low. ")
                    if (stats.thermalWarning) append("Elevated temperature (${stats.thermalStatusLabel}); lowering resolution & FPS cap helps avoid thermal throttling.")
                }
                setTextColor(Color.parseColor("#FDE68A"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                background = InfinityUi.roundedBg(InfinityUi.alphaColor(warnCol, 30), dp(8).toFloat(), InfinityUi.alphaColor(warnCol, 120), dp(1))
                setPadding(dp(11), dp(8), dp(11), dp(8))
                layoutParams = InfinityUi.marginLp(bottom = dp(10))
            })
        }

        contentHost.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Optimization Presets",
            "Every preset writes real values into Minecraft options.txt and launcher resolution preferences. Actual frame rate depends on your GPU, MC version, and mods."
        ).apply { layoutParams = InfinityUi.marginLp(bottom = dp(8)) })

        val presets = PerformancePreset.entries
        var i = 0
        while (i < presets.size) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = InfinityUi.marginLp(bottom = dp(7))
            }
            for (j in 0..1) {
                val p = presets.getOrNull(i + j)
                if (p != null) {
                    val isSel = p == curPreset
                    val card = InfinityUi.makeCard(ctx, accentBorder = isSel, padH = 12, padV = 10).apply {
                        layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = if (j == 0) dp(7) else 0)
                        setOnClickListener {
                            if (p == PerformancePreset.CUSTOM) {
                                InfinityPrefs.setPerformancePreset(ctx, p.name)
                                renderContent()
                            } else {
                                p.applyTo(ctx, gd)
                                InfinityToast.success(ctx, "Applied '${p.displayName}' preset (${p.renderDistance}ch, ${p.resolutionPercent}% res).")
                                renderContent()
                            }
                        }
                    }
                    val hdr = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                    hdr.addView(TextView(ctx).apply {
                        text = p.displayName
                        setTextColor(Color.WHITE)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                        setTypeface(null, Typeface.BOLD)
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    hdr.addView(InfinityUi.makeBadge(
                        ctx,
                        if (isSel) "ACTIVE" else p.tag.uppercase(),
                        if (isSel) InfinityPrefs.getAccentColor(ctx) else ContextCompat.getColor(ctx, R.color.inf_text_secondary)
                    ))
                    card.addView(hdr)
                    card.addView(TextView(ctx).apply {
                        text = p.description
                        setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                        layoutParams = InfinityUi.marginLp(top = dp(3))
                    })
                    if (p != PerformancePreset.CUSTOM) {
                        card.addView(TextView(ctx).apply {
                            text = "Render ${p.renderDistance}ch • Sim ${p.simulationDistance}ch • Res ${p.resolutionPercent}% • Cap ${if (p.maxFps >= 260) "Unl." else "${p.maxFps}fps"} • ${if (p.graphicsMode == 0) "Fast" else "Fancy"}"
                            setTextColor(ContextCompat.getColor(ctx, R.color.inf_accent_glow))
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                            layoutParams = InfinityUi.marginLp(top = dp(4))
                        })
                    }
                    row.addView(card)
                } else {
                    row.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
                }
            }
            contentHost.addView(row)
            i += 2
        }

        // Manual fine-grained real tweaks
        val tweaks = InfinityUi.makeCard(ctx, padH = 14, padV = 12).apply {
            layoutParams = InfinityUi.marginLp(top = dp(4))
        }
        tweaks.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Fine-Tune Real Settings (options.txt & Launcher)",
            "Changes save directly to ${gd.name}/options.txt and switch preset to Custom."
        ).apply { layoutParams = InfinityUi.marginLp(bottom = dp(8)) })

        fun addSlider(label: String, explanation: String, min: Int, max: Int, current: Int, unit: String, onSet: (Int) -> Unit) {
            val valTv = TextView(ctx).apply {
                text = "$current$unit"
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_accent_glow))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(null, Typeface.BOLD)
            }
            val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(TextView(ctx).apply {
                text = label
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            top.addView(valTv)
            tweaks.addView(top)
            tweaks.addView(TextView(ctx).apply {
                text = explanation
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            })
            tweaks.addView(SeekBar(ctx).apply {
                this.max = (max - min).coerceAtLeast(1)
                progress = (current - min).coerceIn(0, this.max)
                layoutParams = InfinityUi.marginLp(top = dp(2), bottom = dp(10))
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) { valTv.text = "${min + p}$unit" }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {
                        val chosen = min + (sb?.progress ?: 0)
                        InfinityPrefs.setPerformancePreset(ctx, PerformancePreset.CUSTOM.name)
                        onSet(chosen)
                    }
                })
            })
        }

        addSlider("Resolution Scale", "Scales the internal OpenGL framebuffer; lower values reduce GPU fragment load.", 25, 100, curRes, "%") { v ->
            LauncherPreferences.PREF_SCALE_FACTOR = v / 100f
            LauncherPreferences.DEFAULT_PREF.edit().putInt("resolutionRatio", v).apply()
        }
        addSlider("Render Distance", "Controls how many chunk rings are drawn around the player.", 2, 24, curRender, " chunks") { v ->
            MCOptionUtils.load(gd.absolutePath); MCOptionUtils.set("renderDistance", v.toString()); MCOptionUtils.save()
        }
        addSlider("Simulation Distance", "Controls how far mobs and redstone/blocks tick each frame.", 2, 16, curSim, " chunks") { v ->
            MCOptionUtils.load(gd.absolutePath); MCOptionUtils.set("simulationDistance", v.toString()); MCOptionUtils.save()
        }
        val curFps = (MCOptionUtils.get("maxFps")?.toIntOrNull() ?: 60).coerceIn(20, 120)
        addSlider("FPS Cap", "Caps frame rate to reduce heat and save battery on mobile chips.", 20, 120, curFps, " fps") { v ->
            MCOptionUtils.load(gd.absolutePath); MCOptionUtils.set("maxFps", v.toString()); MCOptionUtils.save()
        }
        val curMip = (MCOptionUtils.get("mipmapLevels")?.toIntOrNull() ?: 0).coerceIn(0, 4)
        addSlider("Mipmap Levels", "Texture downsampling levels; 0 uses less video memory on low-end GPUs.", 0, 4, curMip, "") { v ->
            MCOptionUtils.load(gd.absolutePath); MCOptionUtils.set("mipmapLevels", v.toString()); MCOptionUtils.save()
        }
        val curEntityPct = ((MCOptionUtils.get("entityDistanceScaling")?.toFloatOrNull() ?: 1f) * 100f).roundToInt().coerceIn(50, 200)
        addSlider("Entity Distance", "Controls how far away mobs & tile entities render.", 50, 200, curEntityPct, "%") { v ->
            MCOptionUtils.load(gd.absolutePath); MCOptionUtils.set("entityDistanceScaling", (v / 100f).toString()); MCOptionUtils.save()
        }

        fun addToggle(label: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = InfinityUi.marginLp(bottom = dp(8))
            }
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(ctx).apply { text = label; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f); setTypeface(null, Typeface.BOLD) })
            col.addView(TextView(ctx).apply { text = desc; setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted)); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f) })
            row.addView(col)
            row.addView(Switch(ctx).apply { isChecked = checked; setOnCheckedChangeListener { _, c -> onChange(c) } })
            tweaks.addView(row)
        }

        addToggle("Battery Saver Mode", "Avoids sustained-performance boost clock and favors lower launcher overhead.", InfinityPrefs.isBatterySaverEnabled(ctx)) { c ->
            InfinityPrefs.setBatterySaverEnabled(ctx, c)
            LauncherPreferences.PREF_SUSTAINED_PERFORMANCE = !c
            LauncherPreferences.DEFAULT_PREF.edit().putBoolean("sustainedPerformance", !c).apply()
        }
        addToggle("Reduce Background Activity", "Skips optional background manifest/update refreshes on startup.", InfinityPrefs.isReduceBgTasksEnabled(ctx)) { c ->
            InfinityPrefs.setReduceBgTasksEnabled(ctx, c)
        }
        addToggle("Reduced Launcher Animations", "Turns off view transitions to keep the UI snappy on older CPUs.", !InfinityPrefs.isAnimationsEnabled(ctx)) { c ->
            InfinityPrefs.setAnimationsEnabled(ctx, !c)
        }
        addToggle("In-Game VSync (options.txt)", "Synchronizes frames with display refresh to eliminate tearing.", MCOptionUtils.get("enableVsync") == "true") { c ->
            MCOptionUtils.load(gd.absolutePath); MCOptionUtils.set("enableVsync", c.toString()); MCOptionUtils.save()
        }
        addToggle("Smooth Lighting (options.txt)", "Softens block corner shadows; disabling lowers GPU workload.", MCOptionUtils.get("ao") != "0" && MCOptionUtils.get("ao") != "false") { c ->
            MCOptionUtils.load(gd.absolutePath); MCOptionUtils.set("ao", if (c) "2" else "0"); MCOptionUtils.save()
        }
        addToggle("Render Clouds (options.txt)", "Turning off clouds lowers sky overdraw.", MCOptionUtils.get("renderClouds") != "false" && MCOptionUtils.get("renderClouds") != "\"false\"") { c ->
            MCOptionUtils.load(gd.absolutePath); MCOptionUtils.set("renderClouds", if (c) "fast" else "false"); MCOptionUtils.save()
        }

        contentHost.addView(tweaks)
    }

    // ==================== 2. RAM & JAVA RUNTIME MANAGER ====================
    private fun renderRamJavaTab() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val stats = InfinityUi.readDeviceStats(ctx)
        val maxSafe = PerformancePreset.maxSafeRamMb(ctx)
        val recommended = PerformancePreset.recommendedRamMb(ctx)
        val autoMode = InfinityPrefs.isAutoRamEnabled(ctx)
        val currentAlloc = PerformancePreset.clampSafeRamMb(ctx, LauncherPreferences.PREF_RAM_ALLOCATION)

        val ramCard = InfinityUi.makeCard(ctx, accentBorder = true, padH = 14, padV = 12).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(12))
        }
        ramCard.addView(InfinityUi.makeSectionHeader(
            ctx,
            "RAM Allocation Manager",
            PerformancePreset.ramAdvice(ctx)
        ))

        val autoRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(top = dp(10), bottom = dp(6))
        }
        autoRow.addView(TextView(ctx).apply {
            text = "Automatic Safe RAM ($recommended MB)"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        autoRow.addView(Switch(ctx).apply {
            isChecked = autoMode
            setOnCheckedChangeListener { _, checked ->
                InfinityPrefs.setAutoRamEnabled(ctx, checked)
                if (checked) {
                    LauncherPreferences.PREF_RAM_ALLOCATION = recommended
                    LauncherPreferences.DEFAULT_PREF.edit().putInt("allocation", recommended).apply()
                }
                renderContent()
            }
        })
        ramCard.addView(autoRow)

        val ramValueTv = TextView(ctx).apply {
            text = "Allocated to JVM (-Xmx): ${if (autoMode) recommended else currentAlloc} MB  /  Max Safe $maxSafe MB"
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_accent_glow))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
        }
        ramCard.addView(ramValueTv)

        val minMb = PerformancePreset.minRamMb()
        val step = 64
        val ramSeek = SeekBar(ctx).apply {
            isEnabled = !autoMode
            alpha = if (autoMode) 0.45f else 1f
            max = ((maxSafe - minMb) / step).coerceAtLeast(1)
            progress = (((if (autoMode) recommended else currentAlloc) - minMb) / step).coerceIn(0, max)
            layoutParams = InfinityUi.marginLp(top = dp(4), bottom = dp(8))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    ramValueTv.text = "Allocated to JVM (-Xmx): ${minMb + p * step} MB  /  Max Safe $maxSafe MB"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    val mb = PerformancePreset.clampSafeRamMb(ctx, minMb + (sb?.progress ?: 0) * step)
                    LauncherPreferences.PREF_RAM_ALLOCATION = mb
                    LauncherPreferences.DEFAULT_PREF.edit().putInt("allocation", mb).apply()
                    if (mb > stats.availRamMb && stats.availRamMb > 0) {
                        InfinityToast.warn(ctx, "Allocated $mb MB exceeds currently free RAM (${stats.availRamMb} MB). Android may close background apps.")
                    }
                }
            })
        }
        ramCard.addView(ramSeek)

        val presetRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(512, 768, 1024, 1536, 2048, 3072, 4096).filter { it <= maxSafe }.forEach { mb ->
            presetRow.addView(InfinityUi.makeChip(ctx, "${mb}M", !autoMode && currentAlloc == mb) {
                InfinityPrefs.setAutoRamEnabled(ctx, false)
                LauncherPreferences.PREF_RAM_ALLOCATION = mb
                LauncherPreferences.DEFAULT_PREF.edit().putInt("allocation", mb).apply()
                renderContent()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        }
        ramCard.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(presetRow) })
        contentHost.addView(ramCard)

        // Java Runtime Manager Card
        val javaCard = InfinityUi.makeCard(ctx, padH = 14, padV = 12)
        javaCard.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Java Runtime Manager",
            "Auto-select matches Minecraft requirements: Java 8 (≤1.16.5) • Java 17 (1.17–1.20.4) • Java 21 (1.20.5+) • Java 25 (latest)."
        ))

        val jBtns = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(9), bottom = dp(10))
        }
        jBtns.addView(InfinityUi.makePrimaryButton(ctx, "Runtime Manager Dialog") {
            try {
                val dlg = MultiRTConfigDialog()
                dlg.prepare(requireActivity(), multiRtXzLauncher)
                dlg.onDismiss { if (isAdded) renderContent() }
                dlg.show()
            } catch (e: Exception) {
                InfinityToast.error(ctx, "Could not open runtime dialog: ${e.message}")
            }
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        jBtns.addView(InfinityUi.makeSecondaryButton(ctx, "+ Import .tar.xz JRE") {
            importRuntimeLauncher.launch(arrayOf("*/*"))
        })
        javaCard.addView(jBtns)

        // Real signature-verified downloads for Java 17, 21, 25 (+ Java 8 bundled status)
        val dlRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        val hasJ8 = try { MultiRTUtils.getExactJreName(8) != null } catch (_: Exception) { false }
        dlRow.addView(InfinityUi.makeSecondaryButton(ctx, if (hasJ8) "Java 8 ✓" else "Java 8 (Full APK / Import)") {
            if (hasJ8) {
                InfinityToast.success(ctx, "Java 8 is already installed.")
            } else {
                InfinityToast.info(ctx, "Java 8 comes bundled in the Full APK, or import a .tar.xz JRE 8.")
            }
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })

        for (ext in NewJREUtil.ExternalRuntime.values()) {
            val found = try { MultiRTUtils.getExactJreName(ext.majorVersion) != null } catch (_: Exception) { false }
            val label = when {
                ext.isDownloading -> "Java ${ext.majorVersion}…"
                found -> "Reinstall Java ${ext.majorVersion} ✓"
                else -> "Download Java ${ext.majorVersion}"
            }
            dlRow.addView(InfinityUi.makeSecondaryButton(ctx, label) {
                if (ext.isDownloading) {
                    InfinityToast.info(ctx, "Java ${ext.majorVersion} is already downloading.")
                    return@makeSecondaryButton
                }
                ext.isDownloading = true
                InfinityToast.info(ctx, "Downloading & verifying Java ${ext.majorVersion} (watch progress bar below)…")
                renderContent()
                viewLifecycleOwner.lifecycleScope.launch {
                    val err = withContext(Dispatchers.IO) {
                        try {
                            ext.downloadRuntime(ctx.assets)
                            null
                        } catch (e: Exception) {
                            e.message ?: e.javaClass.simpleName
                        } finally {
                            ext.isDownloading = false
                        }
                    }
                    if (!isAdded) return@launch
                    if (err == null) InfinityToast.success(ctx, "Installed Java ${ext.majorVersion} (${ext.name}).")
                    else InfinityToast.error(ctx, "Java ${ext.majorVersion} download failed: $err")
                    renderContent()
                }
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        }
        javaCard.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(dlRow) })

        val runtimes = try { MultiRTUtils.getRuntimes() } catch (_: Exception) { emptyList() }
        val defaultRt = LauncherPreferences.PREF_DEFAULT_RUNTIME
        if (runtimes.isEmpty()) {
            javaCard.addView(TextView(ctx).apply {
                text = "No Java runtimes unpacked yet — required JRE downloads automatically on first launch or via the buttons above."
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            })
        } else {
            for (rt in runtimes) {
                val isDef = rt.name == defaultRt
                val isInternal = rt.name.equals("Internal", true) || rt.name.startsWith("Internal-")
                val rRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = InfinityUi.roundedBg(
                        InfinityUi.cardElevatedColor(ctx),
                        dp(8).toFloat(),
                        if (isDef) InfinityPrefs.getAccentColor(ctx) else ContextCompat.getColor(ctx, R.color.inf_border_subtle),
                        dp(1)
                    )
                    setPadding(dp(10), dp(8), dp(10), dp(8))
                    layoutParams = InfinityUi.marginLp(bottom = dp(6))
                }
                val col = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                col.addView(TextView(ctx).apply {
                    text = "${rt.name}  (Java ${rt.javaVersion}${rt.arch?.let { " • $it" } ?: ""})"
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTypeface(null, Typeface.BOLD)
                })
                col.addView(TextView(ctx).apply {
                    text = rt.versionString ?: "Installed runtime"
                    setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                })
                rRow.addView(col)
                if (!isDef) {
                    rRow.addView(InfinityUi.makeSecondaryButton(ctx, "Set Default") {
                        LauncherPreferences.PREF_DEFAULT_RUNTIME = rt.name
                        LauncherPreferences.DEFAULT_PREF.edit().putString("defaultRuntime", rt.name).apply()
                        InfinityToast.success(ctx, "Default runtime set to ${rt.name}.")
                        renderContent()
                    }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
                } else {
                    rRow.addView(InfinityUi.makeBadge(ctx, "DEFAULT", InfinityPrefs.getAccentColor(ctx)).apply {
                        layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5))
                    })
                }
                if (!isInternal) {
                    rRow.addView(InfinityUi.makeDangerButton(ctx, "Remove") {
                        try {
                            MultiRTUtils.removeRuntimeNamed(rt.name)
                            InfinityToast.info(ctx, "Removed ${rt.name}.")
                            renderContent()
                        } catch (e: Exception) {
                            InfinityToast.error(ctx, "Remove failed: ${e.message}")
                        }
                    })
                }
                javaCard.addView(rRow)
            }
        }
        contentHost.addView(javaCard)
    }

    // ==================== 3. CONTROLS & INPUT CENTER ====================
    private fun renderControlsTab() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }

        val card = InfinityUi.makeCard(ctx, accentBorder = true, padH = 14, padV = 12).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        card.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Custom Controls & Input Hub",
            "Move, resize, opacity-tune, and keymap on-screen buttons, keyboard, mouse, and gamepads."
        ))
        val btns = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(10))
        }
        btns.addView(InfinityUi.makePrimaryButton(ctx, "Open Visual Layout Editor") {
            startActivity(Intent(ctx, CustomControlsActivity::class.java))
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        btns.addView(InfinityUi.makeSecondaryButton(ctx, "Import JSON") {
            importControlLauncher.launch(arrayOf("application/json", "*/*"))
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        btns.addView(InfinityUi.makeSecondaryButton(ctx, "Export Active") {
            exportControlLauncher.launch("infinity_controls.json")
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        btns.addView(InfinityUi.makeSecondaryButton(ctx, "Gamepad / All Options") {
            Tools.swapFragment(requireActivity(), LauncherPreferenceControlFragment::class.java, "LauncherPreferenceControlFragment", null)
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        btns.addView(InfinityUi.makeDangerButton(ctx, "Restore Default") {
            LauncherPreferences.PREF_DEFAULTCTRL_PATH = Tools.CTRLDEF_FILE
            LauncherPreferences.DEFAULT_PREF.edit().putString("defaultCtrl", Tools.CTRLDEF_FILE).apply()
            InfinityToast.success(ctx, "Restored default control layout.")
            renderContent()
        })
        card.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(btns) })
        contentHost.addView(card)

        val tune = InfinityUi.makeCard(ctx, padH = 14, padV = 12).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        tune.addView(TextView(ctx).apply {
            text = "Active Layout: ${File(LauncherPreferences.PREF_DEFAULTCTRL_PATH).name}"
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_accent_glow))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(null, Typeface.BOLD)
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        })

        fun addCtrlSwitch(title: String, desc: String, init: Boolean, onSet: (Boolean) -> Unit) {
            val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; layoutParams = InfinityUi.marginLp(bottom = dp(8)) }
            val c = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
            c.addView(TextView(ctx).apply { text = title; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); setTypeface(null, Typeface.BOLD) })
            c.addView(TextView(ctx).apply { text = desc; setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted)); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f) })
            r.addView(c)
            r.addView(Switch(ctx).apply { isChecked = init; setOnCheckedChangeListener { _, v -> onSet(v) } })
            tune.addView(r)
        }

        addCtrlSwitch("Hide Touch Controls When Keyboard Connected", "Automatically hides on-screen buttons when a physical QWERTY keyboard is detected.", InfinityPrefs.isHideTouchWithKeyboard(ctx)) {
            InfinityPrefs.setHideTouchWithKeyboard(ctx, it)
        }
        addCtrlSwitch("Disable Touch Gestures", "Disables swipe-to-look gestures (useful for mouse/gamepad play).", LauncherPreferences.PREF_DISABLE_GESTURES) {
            LauncherPreferences.PREF_DISABLE_GESTURES = it
            LauncherPreferences.DEFAULT_PREF.edit().putBoolean("disableGestures", it).apply()
        }
        addCtrlSwitch("Enable Virtual Mouse on Start", "Start the game with the on-screen touch mouse cursor.", LauncherPreferences.PREF_VIRTUAL_MOUSE_START) {
            LauncherPreferences.PREF_VIRTUAL_MOUSE_START = it
            LauncherPreferences.DEFAULT_PREF.edit().putBoolean("mouse_start", it).apply()
        }

        val curSpeedPct = (LauncherPreferences.PREF_MOUSESPEED * 100f).roundToInt().coerceIn(25, 300)
        val speedTv = TextView(ctx).apply {
            text = "Mouse Sensitivity: $curSpeedPct%"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(null, Typeface.BOLD)
        }
        tune.addView(speedTv)
        tune.addView(SeekBar(ctx).apply {
            max = 275 // 25..300
            progress = (curSpeedPct - 25).coerceIn(0, 275)
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) { speedTv.text = "Mouse Sensitivity: ${p + 25}%" }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    val v = (sb?.progress ?: 75) + 25
                    LauncherPreferences.PREF_MOUSESPEED = v / 100f
                    LauncherPreferences.DEFAULT_PREF.edit().putInt("mousespeed", v).apply()
                }
            })
        })

        val curBtnScale = LauncherPreferences.PREF_BUTTONSIZE.roundToInt().coerceIn(50, 220)
        val scaleTv = TextView(ctx).apply {
            text = "Button Scale: $curBtnScale%"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(null, Typeface.BOLD)
        }
        tune.addView(scaleTv)
        tune.addView(SeekBar(ctx).apply {
            max = 170 // 50..220
            progress = (curBtnScale - 50).coerceIn(0, 170)
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) { scaleTv.text = "Button Scale: ${p + 50}%" }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    val v = (sb?.progress ?: 50) + 50
                    LauncherPreferences.PREF_BUTTONSIZE = v.toFloat()
                    LauncherPreferences.DEFAULT_PREF.edit().putInt("buttonscale", v).apply()
                }
            })
        })

        val curOpacity = LauncherPreferences.PREF_BUTTON_TRANSPARENCY.toInt().coerceIn(10, 100)
        val opacityTv = TextView(ctx).apply {
            text = "Button Opacity: $curOpacity%"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(null, Typeface.BOLD)
        }
        tune.addView(opacityTv)
        tune.addView(SeekBar(ctx).apply {
            max = 90 // 10..100
            progress = (curOpacity - 10).coerceIn(0, 90)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) { opacityTv.text = "Button Opacity: ${p + 10}%" }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    val v = (sb?.progress ?: 90) + 10
                    LauncherPreferences.PREF_BUTTON_TRANSPARENCY = v.toShort()
                    LauncherPreferences.DEFAULT_PREF.edit().putInt("buttonTransparency", v).apply()
                }
            })
        })
        contentHost.addView(tune)

        val layouts = File(Tools.CTRLMAP_PATH).listFiles { f -> f.isFile && f.name.endsWith(".json", true) }
            ?.sortedBy { it.name.lowercase(Locale.ROOT) }.orEmpty()
        if (layouts.isNotEmpty()) {
            contentHost.addView(InfinityUi.makeSectionHeader(ctx, "Saved Control Layouts", "${layouts.size} layout(s) in controlmap/").apply {
                layoutParams = InfinityUi.marginLp(bottom = dp(6))
            })
            for (lf in layouts) {
                val active = lf.absolutePath == LauncherPreferences.PREF_DEFAULTCTRL_PATH
                val row = InfinityUi.makeCard(ctx, accentBorder = active, padH = 12, padV = 8).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    layoutParams = InfinityUi.marginLp(bottom = dp(5))
                }
                row.addView(TextView(ctx).apply {
                    text = lf.name
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                row.addView(if (active) InfinityUi.makeBadge(ctx, "ACTIVE", InfinityPrefs.getAccentColor(ctx))
                else InfinityUi.makeSecondaryButton(ctx, "Use") {
                    LauncherPreferences.PREF_DEFAULTCTRL_PATH = lf.absolutePath
                    LauncherPreferences.DEFAULT_PREF.edit().putString("defaultCtrl", lf.absolutePath).apply()
                    renderContent()
                })
                contentHost.addView(row)
            }
        }
    }

    // ==================== 4. LOGS & CRASH DIAGNOSIS ====================
    private fun collectLogFiles(gameDir: File): List<File> {
        val found = mutableListOf<File>()
        val launcherLog = File(Tools.DIR_GAME_HOME, "latestlog.txt")
        if (launcherLog.isFile) found.add(launcherLog)
        val mcLatest = File(gameDir, "logs/latest.log")
        if (mcLatest.isFile) found.add(mcLatest)
        val crashDir = File(gameDir, "crash-reports")
        crashDir.listFiles { f -> f.isFile && (f.name.endsWith(".txt", true) || f.name.endsWith(".log", true)) }
            ?.sortedByDescending { it.lastModified() }
            ?.take(8)
            ?.let { found.addAll(it) }
        val logDir = File(gameDir, "logs")
        logDir.listFiles { f -> f.isFile && f.name.endsWith(".log", true) && f.name != "latest.log" }
            ?.sortedByDescending { it.lastModified() }
            ?.take(5)
            ?.let { found.addAll(it) }
        return found.distinctBy { it.absolutePath }
    }

    private fun renderLogsTab() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val gd = activeGameDir()
        val logFiles = collectLogFiles(gd)
        if (selectedLogFile == null || !selectedLogFile!!.exists()) {
            selectedLogFile = logFiles.firstOrNull()
        }

        val chipRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (lf in logFiles.take(12)) {
            chipRow.addView(InfinityUi.makeChip(ctx, lf.name, lf.absolutePath == selectedLogFile?.absolutePath) {
                selectedLogFile = lf
                renderContent()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        }
        if (logFiles.isNotEmpty()) {
            contentHost.addView(HorizontalScrollView(ctx).apply {
                isHorizontalScrollBarEnabled = false
                layoutParams = InfinityUi.marginLp(bottom = dp(8))
                addView(chipRow)
            })
        }

        val curFile = selectedLogFile
        if (curFile == null || !curFile.isFile) {
            val empty = InfinityUi.makeCard(ctx).apply { gravity = Gravity.CENTER; setPadding(dp(18), dp(24), dp(18), dp(24)) }
            empty.addView(TextView(ctx).apply {
                text = "No launcher or crash logs found yet. Launch Minecraft once to generate latestlog.txt."
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
            })
            contentHost.addView(empty)
            return
        }

        val logText = CrashLogAnalyzer.readTail(curFile)
        val findings = CrashLogAnalyzer.analyzeLogText(logText)

        for (f in findings) {
            val col = when (f.severity) {
                "CRITICAL" -> ContextCompat.getColor(ctx, R.color.inf_danger)
                "WARNING" -> ContextCompat.getColor(ctx, R.color.inf_warning)
                else -> ContextCompat.getColor(ctx, R.color.inf_success)
            }
            val box = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = InfinityUi.roundedBg(InfinityUi.alphaColor(col, 30), dp(9).toFloat(), InfinityUi.alphaColor(col, 130), dp(1))
                setPadding(dp(12), dp(9), dp(12), dp(9))
                layoutParams = InfinityUi.marginLp(bottom = dp(7))
            }
            box.addView(TextView(ctx).apply {
                text = "[${f.severity}] ${f.title}"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(null, Typeface.BOLD)
            })
            box.addView(TextView(ctx).apply {
                text = "${f.explanation}\nSuggested fix: ${f.suggestion}"
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                layoutParams = InfinityUi.marginLp(top = dp(2))
            })
            contentHost.addView(box)
        }

        val acts = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(bottom = dp(7))
        }
        acts.addView(InfinityUi.makePrimaryButton(ctx, "Copy Log") {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText(curFile.name, logText))
            InfinityToast.success(ctx, "Copied ${curFile.name} to clipboard.")
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        acts.addView(InfinityUi.makeSecondaryButton(ctx, "Share Log") {
            Tools.shareLog(ctx)
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        acts.addView(InfinityUi.makeSecondaryButton(ctx, "Refresh") { renderContent() })
        contentHost.addView(acts)

        contentHost.addView(TextView(ctx).apply {
            text = logText
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            background = InfinityUi.roundedBg(Color.parseColor("#06080D"), dp(9).toFloat(), ContextCompat.getColor(ctx, R.color.inf_border_subtle), dp(1))
            setPadding(dp(10), dp(10), dp(10), dp(10))
        })
    }

    // ==================== 5. DIAGNOSTICS, STORAGE, ARGS, SCREENSHOTS, PLAYTIME ====================
    private fun computeStorageBuckets(gameDir: File): List<StorageBucket> = listOf(
        StorageBucket("Assets", InfinityUi.folderSizeBytes(File(Tools.ASSETS_PATH))),
        StorageBucket("Libraries", InfinityUi.folderSizeBytes(File(Tools.DIR_HOME_LIBRARY))),
        StorageBucket("Versions", InfinityUi.folderSizeBytes(File(Tools.DIR_HOME_VERSION))),
        StorageBucket("Java Runtimes", InfinityUi.folderSizeBytes(File(Tools.MULTIRT_HOME))),
        StorageBucket("Worlds (saves/)", InfinityUi.folderSizeBytes(File(gameDir, "saves"))),
        StorageBucket("Mods", InfinityUi.folderSizeBytes(File(gameDir, "mods"))),
        StorageBucket("Resource & Shader Packs", InfinityUi.folderSizeBytes(File(gameDir, "resourcepacks")) + InfinityUi.folderSizeBytes(File(gameDir, "shaderpacks"))),
        StorageBucket("Screenshots & Logs", InfinityUi.folderSizeBytes(File(gameDir, "screenshots")) + InfinityUi.folderSizeBytes(File(gameDir, "logs"))),
        StorageBucket("Launcher Cache", InfinityUi.folderSizeBytes(Tools.DIR_CACHE))
    ).sortedByDescending { it.bytes }

    private fun renderDiagnosticsTab() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val gd = activeGameDir()
        val inst = try { Instances.loadSelectedInstance() } catch (_: Exception) { null }
        val ver = MoJsonExtras.normalizeVersionId(inst?.versionId) ?: (inst?.versionId ?: "")

        val diagCard = InfinityUi.makeCard(ctx, padH = 14, padV = 12).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        diagCard.addView(InfinityUi.makeSectionHeader(
            ctx,
            "File Integrity Check & Config Backup",
            "Verify installed Minecraft version JSON, client JAR, asset index, and required libraries."
        ))
        val dBtns = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(9))
        }
        dBtns.addView(InfinityUi.makePrimaryButton(ctx, "Run Integrity Check ($ver)") {
            viewLifecycleOwner.lifecycleScope.launch {
                val rep = withContext(Dispatchers.IO) { CrashLogAnalyzer.checkInstanceIntegrity(inst) }
                val present = (rep.totalLibrariesChecked - rep.missingLibraries.size).coerceAtLeast(0)
                val msg = buildString {
                    append("Version: ${rep.versionId}\n")
                    append("Version JSON: ${if (rep.versionJsonPresent) "OK ✓" else "MISSING ✕"}\n")
                    append("Client JAR: ${if (rep.clientJarPresent) "OK ✓" else "MISSING ✕"}\n")
                    append("Asset Index: ${if (rep.assetIndexPresent) "OK ✓" else "MISSING ✕"}\n")
                    append("Libraries: $present/${rep.totalLibrariesChecked} present\n\n")
                    append(rep.summary)
                    if (rep.missingLibraries.isNotEmpty()) {
                        append("\n\nMissing (first 12):\n• " + rep.missingLibraries.take(12).joinToString("\n• "))
                        append("\n\nTip: Use Versions → Repair to re-download missing files.")
                    }
                }
                AlertDialog.Builder(ctx).setTitle("Integrity Report").setMessage(msg).setPositiveButton("OK", null).show()
            }
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        dBtns.addView(InfinityUi.makeSecondaryButton(ctx, "Backup All Configs ZIP") {
            backupConfigLauncher.launch("infinity_configs_backup.zip")
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        dBtns.addView(InfinityUi.makeSecondaryButton(ctx, "Clear Cache") {
            val cacheDir = Tools.DIR_CACHE
            val freed = InfinityUi.folderSizeBytes(cacheDir)
            cacheDir.listFiles()?.forEach { it.deleteRecursively() }
            InfinityToast.success(ctx, "Cleared ${InfinityUi.formatBytes(freed)} from cache.")
            renderContent()
        })
        diagCard.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(dBtns) })
        contentHost.addView(diagCard)

        // JVM & Custom Launch Arguments Editor
        val argsCard = InfinityUi.makeCard(ctx, padH = 14, padV = 12).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        argsCard.addView(InfinityUi.makeSectionHeader(
            ctx,
            "JVM & Game Launch Arguments",
            "Global JVM flags and extra Minecraft CLI flags applied on launch."
        ))
        val jvmIn = InfinityUi.makeInput(ctx, "Global JVM flags (e.g. -XX:+UseG1GC -XX:MaxGCPauseMillis=50)", LauncherPreferences.PREF_CUSTOM_JAVA_ARGS ?: "").apply {
            layoutParams = InfinityUi.marginLp(top = dp(8), bottom = dp(6))
        }
        val gameIn = InfinityUi.makeInput(ctx, "Custom game arguments (e.g. --demo or --width 1280)", InfinityPrefs.getCustomGameArgs(ctx)).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        argsCard.addView(jvmIn)
        argsCard.addView(gameIn)
        argsCard.addView(InfinityUi.makePrimaryButton(ctx, "Save Launch Arguments") {
            val j = jvmIn.text.toString().trim()
            val g = gameIn.text.toString().trim()
            LauncherPreferences.PREF_CUSTOM_JAVA_ARGS = j
            LauncherPreferences.DEFAULT_PREF.edit().putString("javaArgs", j).apply()
            InfinityPrefs.setCustomGameArgs(ctx, g)
            InfinityToast.success(ctx, "Launch arguments saved.")
        })
        contentHost.addView(argsCard)

        // Storage Analyzer Card
        val storageCard = InfinityUi.makeCard(ctx, padH = 14, padV = 12).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        storageCard.addView(InfinityUi.makeSectionHeader(ctx, "Storage Analyzer", "Disk usage across Infinity Launcher directories"))
        val storageBody = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; layoutParams = InfinityUi.marginLp(top = dp(8)) }
        storageBody.addView(TextView(ctx).apply { text = "Calculating…"; setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted)) })
        storageCard.addView(storageBody)
        contentHost.addView(storageCard)

        viewLifecycleOwner.lifecycleScope.launch {
            val buckets = withContext(Dispatchers.IO) { computeStorageBuckets(gd) }
            if (!isAdded) return@launch
            storageBody.removeAllViews()
            val total = buckets.sumOf { it.bytes }.coerceAtLeast(1L)
            storageBody.addView(TextView(ctx).apply {
                text = "Total Infinity storage: ${InfinityUi.formatBytes(total)}"
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_accent_glow))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTypeface(null, Typeface.BOLD)
                layoutParams = InfinityUi.marginLp(bottom = dp(6))
            })
            for (b in buckets) {
                val pct = ((b.bytes * 100L) / total).toInt()
                val l = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                l.addView(TextView(ctx).apply { text = b.label; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f); layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
                l.addView(TextView(ctx).apply { text = "${InfinityUi.formatBytes(b.bytes)} ($pct%)"; setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary)); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f) })
                storageBody.addView(l)
                storageBody.addView(ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100; progress = pct
                    layoutParams = InfinityUi.marginLp(height = dp(4), top = dp(2), bottom = dp(6))
                })
            }
        }

        // Screenshot Gallery preview
        val shotsDir = File(gd, "screenshots")
        val shots = shotsDir.listFiles { f -> f.isFile && (f.name.endsWith(".png", true) || f.name.endsWith(".jpg", true)) }
            ?.sortedByDescending { it.lastModified() }.orEmpty()
        val shotCard = InfinityUi.makeCard(ctx, padH = 14, padV = 12).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        shotCard.addView(InfinityUi.makeSectionHeader(ctx, "Screenshot Gallery", "${shots.size} screenshot(s) in screenshots/"))
        if (shots.isEmpty()) {
            shotCard.addView(TextView(ctx).apply {
                text = "No screenshots captured yet (press F2 in-game)."
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                layoutParams = InfinityUi.marginLp(top = dp(6))
            })
        } else {
            val hShots = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; layoutParams = InfinityUi.marginLp(top = dp(8)) }
            val sRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            for (sf in shots.take(12)) {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                val bmp = BitmapFactory.decodeFile(sf.absolutePath, opts) ?: continue
                sRow.addView(ImageView(ctx).apply {
                    setImageBitmap(bmp)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    layoutParams = InfinityUi.marginLp(width = dp(128), height = dp(72), right = dp(7))
                    setOnClickListener {
                        val full = BitmapFactory.decodeFile(sf.absolutePath)
                        val iv = ImageView(ctx).apply { setImageBitmap(full); adjustViewBounds = true }
                        AlertDialog.Builder(ctx)
                            .setTitle(sf.name)
                            .setView(iv)
                            .setPositiveButton("Close", null)
                            .setNeutralButton("Delete") { _, _ -> sf.delete(); renderContent() }
                            .show()
                    }
                })
            }
            hShots.addView(sRow)
            shotCard.addView(hShots)
        }
        contentHost.addView(shotCard)

        // Playtime Session History & Device Specs
        val sessions = PlaytimeTracker.loadSessions().take(12)
        val totalPlay = InfinityUi.formatDuration(InfinityPrefs.getTotalPlaytimeSeconds(ctx))
        val sessCard = InfinityUi.makeCard(ctx, padH = 14, padV = 12)
        sessCard.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Session History & Device Specs",
            "Total Playtime: $totalPlay  •  ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT}, ${Build.SUPPORTED_ABIS.firstOrNull() ?: "?"})"
        ))
        val df = SimpleDateFormat("MMM d HH:mm", Locale.getDefault())
        if (sessions.isEmpty()) {
            sessCard.addView(TextView(ctx).apply {
                text = "No completed play sessions recorded yet."
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                layoutParams = InfinityUi.marginLp(top = dp(6))
            })
        } else {
            for (s in sessions) {
                sessCard.addView(TextView(ctx).apply {
                    text = "• ${df.format(Date(s.startedAtMs))} — ${s.instanceName} (MC ${s.versionId}) • ${InfinityUi.formatDuration(s.durationSec)}"
                    setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    layoutParams = InfinityUi.marginLp(top = dp(3))
                })
            }
        }
        contentHost.addView(sessCard)

        // Automatic Backups Panel (AutoBackupManager)
        val abCard = InfinityUi.makeCard(ctx, accentBorder = AutoBackupManager.isEnabled(ctx), padH = 14, padV = 12).apply {
            layoutParams = InfinityUi.marginLp(top = dp(10))
        }
        val lastMs = AutoBackupManager.getLastBackupMs(ctx)
        val lastStr = if (lastMs > 0L) df.format(Date(lastMs)) else "Never"
        abCard.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Automatic Backups",
            "Saves launcher settings, saved designs, control layouts, and optional worlds to ZIP archives. Last backup: $lastStr"
        ))
        val abToggleRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(top = dp(8))
        }
        abToggleRow.addView(TextView(ctx).apply {
            text = "Enable Scheduled Auto-Backup"
            setTextColor(InfinityUi.textPrimaryColor())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        abToggleRow.addView(Switch(ctx).apply {
            isChecked = AutoBackupManager.isEnabled(ctx)
            setOnCheckedChangeListener { _, on ->
                AutoBackupManager.setEnabled(ctx, on)
                renderContent()
            }
        })
        abCard.addView(abToggleRow)

        val worldsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(top = dp(4), bottom = dp(6))
        }
        worldsRow.addView(TextView(ctx).apply {
            text = "Include Active Instance Worlds (Larger ZIP)"
            setTextColor(InfinityUi.textSecondaryColor())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        worldsRow.addView(Switch(ctx).apply {
            isChecked = AutoBackupManager.isIncludeWorlds(ctx)
            setOnCheckedChangeListener { _, on -> AutoBackupManager.setIncludeWorlds(ctx, on) }
        })
        abCard.addView(worldsRow)

        val ivRow = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false }
        val ivInner = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val curH = AutoBackupManager.getIntervalHours(ctx)
        listOf(6 to "6h", 12 to "12h", 24 to "24h", 72 to "3 days", 168 to "7 days").forEach { (h, lbl) ->
            ivInner.addView(InfinityUi.makeChip(ctx, "Every $lbl", curH == h) {
                AutoBackupManager.setIntervalHours(ctx, h)
                renderContent()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        }
        ivInner.addView(InfinityUi.makePrimaryButton(ctx, "Run Backup Now") {
            viewLifecycleOwner.lifecycleScope.launch {
                val res = withContext(Dispatchers.IO) { runCatching { AutoBackupManager.runBackupNow(ctx) } }
                res.onSuccess { f ->
                    InfinityToast.success(ctx, "Backup created: ${f.name} (${InfinityUi.formatBytes(f.length())})")
                    renderContent()
                }.onFailure { err ->
                    InfinityToast.error(ctx, "Backup failed: ${err.message}")
                }
            }
        })
        ivRow.addView(ivInner)
        abCard.addView(ivRow)

        val savedBackups = AutoBackupManager.listBackups()
        if (savedBackups.isNotEmpty()) {
            for (b in savedBackups.take(8)) {
                val br = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    layoutParams = InfinityUi.marginLp(top = dp(6))
                    setPadding(dp(8), dp(6), dp(8), dp(6))
                    background = InfinityUi.roundedBg(InfinityUi.cardElevatedColor(ctx), dp(7).toFloat())
                }
                br.addView(TextView(ctx).apply {
                    text = "${b.file.name}  •  ${InfinityUi.formatBytes(b.sizeBytes)}  •  ${df.format(Date(b.modifiedMs))}"
                    setTextColor(InfinityUi.textPrimaryColor())
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.2f)
                    maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                br.addView(InfinityUi.makeSecondaryButton(ctx, "Restore") {
                    AlertDialog.Builder(ctx)
                        .setTitle("Restore Backup?")
                        .setMessage("Extract ${b.file.name} into launcher data? Existing configs & designs with the same name will be replaced.")
                        .setPositiveButton("Restore") { _, _ ->
                            viewLifecycleOwner.lifecycleScope.launch {
                                val res = withContext(Dispatchers.IO) { runCatching { AutoBackupManager.restoreBackup(b.file) } }
                                res.onSuccess { n ->
                                    InfinityDesignStore.invalidateCache()
                                    InfinityToast.success(ctx, "Restored $n files from ${b.file.name}.")
                                }.onFailure { err ->
                                    InfinityToast.error(ctx, "Restore failed: ${err.message}")
                                }
                            }
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(4)) })
                br.addView(InfinityUi.makeDangerButton(ctx, "Delete") {
                    b.file.delete()
                    renderContent()
                })
                abCard.addView(br)
            }
        }
        contentHost.addView(abCard)
    }

    // ==================== 6. PLUGIN MARKETPLACE ====================
    private fun renderPluginsTab() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val theme = InfinityDesignStore.active().theme

        // Companion Native Plugins Status
        val nativeCard = InfinityUi.makeCard(ctx, accentBorder = true, padH = 14, padV = 11).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(9))
        }
        val hasFfmpeg = GameRunner.hasFfmpeg(ctx)
        nativeCard.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Plugin Marketplace & Companion Add-ons",
            "FFmpeg ReplayMod Plugin: ${if (hasFfmpeg) "Installed ✓" else "Not installed"}  •  Browse real Modrinth Datapacks & Server Plugins below."
        ))
        val nActs = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(7))
        }
        nActs.addView(InfinityUi.makeChip(ctx, "Datapacks (Modrinth)", pluginType == ModrinthContentApi.ProjectType.DATAPACK) {
            pluginType = ModrinthContentApi.ProjectType.DATAPACK
            pluginResults = emptyList()
            fetchPlugins()
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        nActs.addView(InfinityUi.makeChip(ctx, "Server Plugins (Modrinth)", pluginType == ModrinthContentApi.ProjectType.PLUGIN) {
            pluginType = ModrinthContentApi.ProjectType.PLUGIN
            pluginResults = emptyList()
            fetchPlugins()
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        nActs.addView(InfinityUi.makeSecondaryButton(ctx, "FFmpeg Plugin Releases") {
            InfinityBranding.openExternalLink(ctx, "https://github.com/MojoLauncher/FFmpegPlugin/releases", "FFmpeg Plugin")
        })
        nativeCard.addView(nActs)
        contentHost.addView(nativeCard)

        // Search bar
        val sCard = InfinityUi.makeCard(ctx, padH = 11, padV = 8).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(9))
        }
        val sRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val et = EditText(ctx).apply {
            setText(pluginQuery)
            hint = "Search Modrinth ${pluginType.displayName}…"
            setHintTextColor(theme.textSecondaryColor)
            setTextColor(theme.textPrimaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            isSingleLine = true
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = InfinityUi.roundedBg(InfinityUi.alphaColor(theme.bgColor, 195), dp(8).toFloat(), theme.borderColor, dp(1))
            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { rightMargin = dp(6) }
        }
        sRow.addView(et)
        sRow.addView(InfinityUi.makePrimaryButton(ctx, "Search") {
            pluginQuery = et.text.toString().trim()
            fetchPlugins()
        })
        sCard.addView(sRow)
        contentHost.addView(sCard)

        if (pluginResults.isEmpty() && !pluginLoading && pluginError == null) {
            fetchPlugins()
            return
        }
        if (pluginLoading) {
            contentHost.addView(ProgressBar(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(24)
                }
            })
            return
        }
        pluginError?.let { err ->
            contentHost.addView(TextView(ctx).apply {
                text = "Could not load Modrinth results: $err"
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_danger))
                setPadding(dp(8), dp(12), dp(8), dp(8))
            })
            contentHost.addView(InfinityUi.makePrimaryButton(ctx, "Retry") { fetchPlugins() })
            return
        }

        for (hit in pluginResults) {
            val card = InfinityUi.makeCard(ctx, padH = 11, padV = 9).apply {
                layoutParams = InfinityUi.marginLp(bottom = dp(6))
            }
            val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) }
            }
            col.addView(TextView(ctx).apply {
                text = hit.title
                setTextColor(theme.textPrimaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f)
                setTypeface(null, Typeface.BOLD)
            })
            col.addView(TextView(ctx).apply {
                text = "by ${hit.author}  •  ⬇ ${ModrinthContentApi.formatCompactCount(hit.downloads)}"
                setTextColor(theme.accentGlowColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            })
            col.addView(TextView(ctx).apply {
                text = hit.description
                maxLines = 2; ellipsize = TextUtils.TruncateAt.END
                setTextColor(theme.textSecondaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            })
            r.addView(col)
            r.addView(InfinityUi.makePrimaryButton(ctx, "Download") {
                downloadPluginHit(hit)
            })
            card.addView(r)
            contentHost.addView(card)
        }
    }

    private fun fetchPlugins() {
        pluginLoading = true
        pluginError = null
        if (activeTab == TAB_PLUGINS) renderContent()
        viewLifecycleOwner.lifecycleScope.launch {
            val res = runCatching {
                ModrinthContentApi.search(pluginType, pluginQuery, ModrinthContentApi.SortMode.DOWNLOADS, limit = 16)
            }
            pluginLoading = false
            res.onSuccess { pluginResults = it.hits }
                .onFailure { pluginError = it.message ?: "Network error" }
            if (isAdded && activeTab == TAB_PLUGINS) renderContent()
        }
    }

    private fun downloadPluginHit(hit: ModrinthContentApi.SearchHit) {
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val versions = runCatching { ModrinthContentApi.getProjectVersions(hit.projectId) }.getOrDefault(emptyList())
            val latest = versions.firstOrNull { it.fileUrl.isNotBlank() }
            if (latest == null) {
                InfinityToast.error(ctx, "No downloadable file found for ${hit.title}.")
                return@launch
            }
            val gd = activeGameDir()
            val targetDir = if (pluginType == ModrinthContentApi.ProjectType.DATAPACK) {
                val saves = File(gd, "saves").listFiles { f -> f.isDirectory }?.sortedByDescending { it.lastModified() }.orEmpty()
                if (saves.isNotEmpty()) {
                    val names = saves.map { "World: ${it.name}" }.toTypedArray() + "Instance datapacks/"
                    AlertDialog.Builder(ctx)
                        .setTitle("Install ${hit.title} to…")
                        .setItems(names) { _, which ->
                            val dir = if (which < saves.size) File(saves[which], "datapacks") else File(gd, "datapacks")
                            dir.mkdirs()
                            val dest = File(dir, latest.fileName)
                            DownloadCenterManager.enqueue(
                                title = "Datapack: ${hit.title} (${latest.versionNumber})",
                                url = latest.fileUrl,
                                destFile = dest,
                                category = DownloadCenterManager.Category.OTHER,
                                expectedSha1 = latest.sha1
                            ) {
                                InfinityToast.success(ctx, "Installed datapack: ${latest.fileName}")
                            }
                            InfinityToast.info(ctx, "Downloading ${latest.fileName} → ${dir.parentFile?.name}/${dir.name}")
                        }.show()
                    return@launch
                } else File(gd, "datapacks")
            } else File(gd, "plugins")
            targetDir.mkdirs()
            val dest = File(targetDir, latest.fileName)
            DownloadCenterManager.enqueue(
                title = "${pluginType.displayName}: ${hit.title} (${latest.versionNumber})",
                url = latest.fileUrl,
                destFile = dest,
                category = DownloadCenterManager.Category.OTHER,
                expectedSha1 = latest.sha1
            ) {
                InfinityToast.success(ctx, "Installed ${latest.fileName}")
            }
            InfinityToast.info(ctx, "Downloading ${latest.fileName} → ${targetDir.name}/")
        }
    }
}
