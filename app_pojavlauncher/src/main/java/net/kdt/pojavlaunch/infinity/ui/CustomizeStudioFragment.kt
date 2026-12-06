package net.kdt.pojavlaunch.infinity.ui

import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import net.kdt.pojavlaunch.LauncherActivity
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.infinity.core.AnimatedBackgroundView
import net.kdt.pojavlaunch.infinity.core.InfinityBranding
import net.kdt.pojavlaunch.infinity.core.InfinityDesignStore
import net.kdt.pojavlaunch.infinity.core.InfinityToast
import net.kdt.pojavlaunch.infinity.core.InfinityUi
import java.io.File
import java.net.URLEncoder
import java.util.UUID

/**
 * Customize Launcher — Complete Zero-Code Design Studio.
 * Covers Layout Editor, natural-language Theme Creator, Background Themes,
 * Animated Themes (GIF/WebP/MP4 + 8 built-in Minecraft effects), Custom Button Designer,
 * Sidebar Designer, Widget Studio, Animation Studio, My Designs, and Community Themes.
 */
class CustomizeStudioFragment : Fragment() {
    companion object {
        const val TAG = "CustomizeStudioFragment"
        const val ARG_SUBTAB = "arg_subtab"

        const val TAB_LAYOUT = 0
        const val TAB_THEME_CREATOR = 1
        const val TAB_BACKGROUNDS = 2
        const val TAB_ANIMATED = 3
        const val TAB_BUTTONS = 4
        const val TAB_SIDEBAR = 5
        const val TAB_WIDGETS = 6
        const val TAB_ANIMATIONS = 7
        const val TAB_MY_DESIGNS = 8
        const val TAB_COMMUNITY = 9
    }

    private var activeTab = TAB_LAYOUT
    private var selectedLayoutElId = InfinityDesignStore.EL_PLAY_BTN
    private var themePrompt = ""
    private var previewGenerated: InfinityDesignStore.DesignPreset? = null
    private var communitySearch = ""
    private var communityTag = "all"

    private var replaceBgTargetId: String? = null
    private var pendingButtonIconId: String? = null
    private var pendingExportDesign: InfinityDesignStore.DesignPreset? = null
    private var activePreviewView: AnimatedBackgroundView? = null

    private lateinit var subTabRow: LinearLayout
    private lateinit var bodyHost: LinearLayout

    // SAF Pickers
    private val pickStaticBg = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val ctx = context ?: return@registerForActivityResult
        val name = Tools.getFileName(ctx, uri) ?: "background.jpg"
        val res = InfinityDesignStore.importStaticBackground(ctx, uri, name, replaceBgTargetId)
        replaceBgTargetId = null
        res.onSuccess { item ->
            InfinityDesignStore.updateActive(ctx, true) { d ->
                d.background.mode = "CUSTOM_IMAGE"
                d.background.customImagePath = item.filePath
                d.animated.useCustomAnim = false
            }
            notifyHostShell()
            InfinityToast.success(ctx, "Imported & applied ${item.format} background '${item.name}'.")
            renderBody()
        }.onFailure { err ->
            InfinityToast.error(ctx, err.message ?: "Failed to import background image.")
        }
    }

    private val pickAnimatedBg = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val ctx = context ?: return@registerForActivityResult
        val name = Tools.getFileName(ctx, uri) ?: "animation.gif"
        val res = InfinityDesignStore.importAnimatedBackground(ctx, uri, name)
        res.onSuccess { item ->
            InfinityDesignStore.updateActive(ctx, true) { d ->
                d.animated.customAnimPath = item.filePath
                d.animated.customAnimFormat = item.format
                d.animated.useCustomAnim = true
                d.animated.playing = true
            }
            notifyHostShell()
            InfinityToast.success(ctx, "Imported & applied ${item.format} animated background '${item.name}'.")
            renderBody()
        }.onFailure { err ->
            InfinityToast.error(ctx, err.message ?: "Unsupported animated file.")
        }
    }

    private val pickCustomBtnIcon = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val targetId = pendingButtonIconId ?: return@registerForActivityResult
        pendingButtonIconId = null
        if (uri == null) return@registerForActivityResult
        val ctx = context ?: return@registerForActivityResult
        val res = InfinityDesignStore.importAssetFile(ctx, uri, "btnicon", "png", maxMb = 4)
        res.onSuccess { f ->
            InfinityDesignStore.updateActive(ctx, true) { d ->
                d.customButtons.firstOrNull { it.id == targetId }?.customIconPath = f.absolutePath
            }
            InfinityToast.success(ctx, "Updated custom button icon.")
            renderBody()
        }.onFailure { InfinityToast.error(ctx, it.message ?: "Icon import failed.") }
    }

    private val pickCustomLogo = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val ctx = context ?: return@registerForActivityResult
        InfinityDesignStore.importAssetFile(ctx, uri, "logo", "png", maxMb = 5).onSuccess { f ->
            InfinityDesignStore.updateActive(ctx, true) { it.theme.customLogoPath = f.absolutePath }
            notifyHostShell()
            InfinityToast.success(ctx, "Custom launcher logo applied.")
            renderBody()
        }.onFailure { InfinityToast.error(ctx, it.message ?: "Logo import failed.") }
    }

    private val pickCustomLoadingBg = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val ctx = context ?: return@registerForActivityResult
        InfinityDesignStore.importAssetFile(ctx, uri, "loading", "jpg", maxMb = 10).onSuccess { f ->
            InfinityDesignStore.updateActive(ctx, true) { it.theme.customLoadingBgPath = f.absolutePath }
            InfinityToast.success(ctx, "Custom splash/loading background saved.")
            renderBody()
        }.onFailure { InfinityToast.error(ctx, it.message ?: "Loading screen import failed.") }
    }

    private val pickCustomFont = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val ctx = context ?: return@registerForActivityResult
        InfinityDesignStore.importAssetFile(ctx, uri, "font", "ttf", maxMb = 8).onSuccess { f ->
            val ok = runCatching { Typeface.createFromFile(f) }.isSuccess
            if (!ok) {
                f.delete()
                InfinityToast.error(ctx, "Selected file is not a valid TTF/OTF font.")
                return@onSuccess
            }
            InfinityDesignStore.updateActive(ctx, true) {
                it.theme.fontStyle = "CUSTOM"
                it.theme.customFontPath = f.absolutePath
            }
            InfinityDesignStore.invalidateCache()
            notifyHostShell()
            InfinityToast.success(ctx, "Custom font applied!")
            renderBody()
        }.onFailure { InfinityToast.error(ctx, it.message ?: "Font import failed.") }
    }

    private val pickClickSound = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val ctx = context ?: return@registerForActivityResult
        InfinityDesignStore.importAssetFile(ctx, uri, "click_sfx", "ogg", maxMb = 4).onSuccess { f ->
            InfinityDesignStore.updateActive(ctx, true) { it.theme.customClickSoundPath = f.absolutePath }
            InfinityToast.success(ctx, "Custom click sound applied.")
            renderBody()
        }.onFailure { InfinityToast.error(ctx, it.message ?: "Audio import failed.") }
    }

    private val pickLaunchSound = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val ctx = context ?: return@registerForActivityResult
        InfinityDesignStore.importAssetFile(ctx, uri, "launch_sfx", "ogg", maxMb = 6).onSuccess { f ->
            InfinityDesignStore.updateActive(ctx, true) { it.theme.customLaunchSoundPath = f.absolutePath }
            InfinityToast.success(ctx, "Custom PLAY launch sound applied.")
            renderBody()
        }.onFailure { InfinityToast.error(ctx, it.message ?: "Audio import failed.") }
    }

    private val exportThemeLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val design = pendingExportDesign ?: return@registerForActivityResult
        pendingExportDesign = null
        if (uri == null) return@registerForActivityResult
        val ctx = context ?: return@registerForActivityResult
        runCatching {
            ctx.contentResolver.openOutputStream(uri)?.use { os ->
                os.write(design.toJson().toString(2).toByteArray())
            }
            InfinityToast.success(ctx, "Exported theme '${design.name}'.")
        }.onFailure {
            InfinityToast.error(ctx, "Export failed: ${it.message}")
        }
    }

    private val importThemeLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val ctx = context ?: return@registerForActivityResult
        val raw = runCatching {
            ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
        if (raw == null) { InfinityToast.error(ctx, "Could not read file."); return@registerForActivityResult }
        InfinityDesignStore.validateAndParseThemeJson(raw).onSuccess { parsed ->
            val saved = InfinityDesignStore.saveDesign(parsed.copy(id = "imp_${System.currentTimeMillis().toString(36)}"))
            AlertDialog.Builder(ctx)
                .setTitle("Valid Theme: ${saved.name}")
                .setMessage("Creator: ${saved.creator}\n${saved.description.ifBlank { "Validated successfully." }}\n\nSaved to My Designs. Apply now?")
                .setPositiveButton("Apply Now") { _, _ ->
                    InfinityDesignStore.replaceActive(saved, ctx, true)
                    notifyHostShell()
                    InfinityToast.success(ctx, "Applied '${saved.name}'.")
                    renderBody()
                }
                .setNegativeButton("Keep in Library") { _, _ -> renderBody() }
                .show()
        }.onFailure { err ->
            InfinityToast.error(ctx, "Rejected theme file: ${err.message}")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activeTab = (arguments?.getInt(ARG_SUBTAB, TAB_LAYOUT) ?: TAB_LAYOUT).coerceIn(0, 9)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        // Scrollable sub-tab pill bar covering all 10 studio tools
        val hsv = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        subTabRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        hsv.addView(subTabRow)
        root.addView(hsv)

        val scroll = ScrollView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            isFillViewport = true
        }
        bodyHost = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(bodyHost)
        root.addView(scroll)

        renderSubTabs()
        renderBody()
        return root
    }

    override fun onPause() {
        super.onPause()
        activePreviewView?.onHostPause()
    }

    override fun onResume() {
        super.onResume()
        activePreviewView?.onHostResume()
    }

    override fun onDestroyView() {
        activePreviewView?.release()
        activePreviewView = null
        super.onDestroyView()
    }

    private fun notifyHostShell() {
        (activity as? LauncherActivity)?.applyDesignLive()
    }

    private fun renderSubTabs() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        subTabRow.removeAllViews()
        val tabs = arrayOf(
            "Layout Editor",
            "Theme Creator",
            "Backgrounds",
            "Animated Themes",
            "Custom Buttons",
            "Sidebar Designer",
            "Widget Studio",
            "Animations",
            "My Designs",
            "Community"
        )
        tabs.forEachIndexed { i, title ->
            subTabRow.addView(InfinityUi.makeChip(ctx, title, activeTab == i) {
                if (activeTab != i) {
                    activeTab = i
                    renderSubTabs()
                    renderBody()
                }
            }.apply {
                layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5))
            })
        }
    }

    private fun renderBody() {
        activePreviewView?.release()
        activePreviewView = null
        bodyHost.removeAllViews()
        when (activeTab) {
            TAB_LAYOUT -> renderLayoutEditor()
            TAB_THEME_CREATOR -> renderThemeCreator()
            TAB_BACKGROUNDS -> renderBackgroundThemes()
            TAB_ANIMATED -> renderAnimatedThemes()
            TAB_BUTTONS -> renderCustomButtons()
            TAB_SIDEBAR -> renderSidebarDesigner()
            TAB_WIDGETS -> renderWidgetStudio()
            TAB_ANIMATIONS -> renderAnimationStudio()
            TAB_MY_DESIGNS -> renderMyDesigns()
            TAB_COMMUNITY -> renderCommunityThemes()
        }
    }

    // ==================== 0. LAYOUT EDITOR ====================
    private fun renderLayoutEditor() {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val design = InfinityDesignStore.active()
        val theme = design.theme

        val hero = InfinityUi.makeCard(ctx, accentBorder = true, padH = 14, padV = 11).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(9))
        }
        hero.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Home Screen Layout Editor",
            "Drag & drop the 3D character, character name, PLAY button, version selector, account pill, widgets, and custom buttons directly on the live Home canvas."
        ))
        val acts = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(9))
        }
        acts.addView(InfinityUi.makePrimaryButton(ctx, "Open Drag & Drop on Home") {
            (activity as? LauncherActivity)?.openHomeLayoutEditor()
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        acts.addView(InfinityUi.makeSecondaryButton(ctx, "Undo") {
            if (InfinityDesignStore.undo(ctx)) { notifyHostShell(); renderBody() }
            else InfinityToast.info(ctx, "Nothing to undo.")
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        acts.addView(InfinityUi.makeSecondaryButton(ctx, "Redo") {
            if (InfinityDesignStore.redo(ctx)) { notifyHostShell(); renderBody() }
            else InfinityToast.info(ctx, "Nothing to redo.")
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        acts.addView(InfinityUi.makeDangerButton(ctx, "Restore Default Layout") {
            InfinityDesignStore.restoreDefaultLayout(ctx)
            InfinityToast.success(ctx, "Default Home layout restored.")
            renderBody()
        })
        hero.addView(acts)
        bodyHost.addView(hero)

        // Precision Element Selector + Sliders
        val chipRow = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = InfinityUi.marginLp(bottom = dp(7))
        }
        val inner = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (el in design.homeElements) {
            val tag = if (el.locked) "🔒 ${el.label}" else if (!el.visible) "⊘ ${el.label}" else el.label
            inner.addView(InfinityUi.makeChip(ctx, tag, el.id == selectedLayoutElId) {
                selectedLayoutElId = el.id
                renderBody()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        }
        chipRow.addView(inner)
        bodyHost.addView(chipRow)

        val el = design.element(selectedLayoutElId)
        val panel = InfinityUi.makeCard(ctx, padH = 14, padV = 11)
        panel.addView(TextView(ctx).apply {
            text = "Precision Controls — ${el.label}"
            setTextColor(theme.textPrimaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(null, Typeface.BOLD)
            layoutParams = InfinityUi.marginLp(bottom = dp(6))
        })

        addSwitchRow(panel, "Visible on Home Screen", el.visible) { v ->
            InfinityDesignStore.updateActive(ctx, true) { it.element(el.id).visible = v }
            renderBody()
        }
        addSwitchRow(panel, "Lock Element Position & Size", el.locked) { v ->
            InfinityDesignStore.updateActive(ctx, true) { it.element(el.id).locked = v }
            renderBody()
        }
        addSliderRow(panel, "Horizontal Position (X)", (el.xPct * 100).toInt(), 5, 95, "%") { v ->
            if (!el.locked) InfinityDesignStore.updateActive(ctx, false) { it.element(el.id).xPct = v / 100f }
        }
        addSliderRow(panel, "Vertical Position (Y)", (el.yPct * 100).toInt(), 6, 94, "%") { v ->
            if (!el.locked) InfinityDesignStore.updateActive(ctx, false) { it.element(el.id).yPct = v / 100f }
        }
        addSliderRow(panel, "Width", el.wDp, 60, 420, " dp") { v ->
            if (!el.locked) InfinityDesignStore.updateActive(ctx, false) { it.element(el.id).wDp = v }
        }
        addSliderRow(panel, "Height", el.hDp, 32, 360, " dp") { v ->
            if (!el.locked) InfinityDesignStore.updateActive(ctx, false) { it.element(el.id).hDp = v }
        }
        addSliderRow(panel, "Scale", (el.scale * 100).toInt(), 55, 180, "%") { v ->
            if (!el.locked) InfinityDesignStore.updateActive(ctx, false) { it.element(el.id).scale = v / 100f }
        }
        addSliderRow(panel, "Inner Padding", el.paddingDp, 0, 28, " dp") { v ->
            InfinityDesignStore.updateActive(ctx, false) { it.element(el.id).paddingDp = v }
        }

        val alignRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(top = dp(6))
        }
        alignRow.addView(TextView(ctx).apply {
            text = "Alignment:"
            setTextColor(theme.textSecondaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(8))
        })
        for (a in listOf("LEFT", "CENTER", "RIGHT")) {
            alignRow.addView(InfinityUi.makeChip(ctx, a, el.align == a) {
                InfinityDesignStore.updateActive(ctx, true) { it.element(el.id).align = a }
                renderBody()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        }
        panel.addView(alignRow)
        bodyHost.addView(panel)
    }

    // ==================== 1. THEME CREATOR ====================
    private fun renderThemeCreator() {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val active = InfinityDesignStore.active()
        val theme = active.theme

        // Natural-Language Prompt Generator Card
        val genCard = InfinityUi.makeCard(ctx, accentBorder = true, padH = 14, padV = 11).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(9))
        }
        genCard.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Theme Creator — Describe Your Style",
            "Type any palette, mood, or Minecraft dimension in plain words to generate matching background, buttons, sidebar, cards, text, borders & particles."
        ))
        val promptRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(top = dp(8))
        }
        val et = EditText(ctx).apply {
            setText(themePrompt)
            hint = "e.g. Make a Black and Gold theme"
            setHintTextColor(theme.textSecondaryColor)
            setTextColor(theme.textPrimaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            isSingleLine = true
            setPadding(dp(10), dp(7), dp(10), dp(7))
            background = InfinityUi.roundedBg(InfinityUi.alphaColor(theme.bgColor, 195), dp(8).toFloat(), theme.borderColor, dp(1))
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply { rightMargin = dp(6) }
        }
        promptRow.addView(et)
        promptRow.addView(InfinityUi.makePrimaryButton(ctx, "Generate Preview") {
            themePrompt = et.text.toString().trim()
            if (themePrompt.isBlank()) {
                InfinityToast.warn(ctx, "Describe a theme first (or tap a suggestion below).")
                return@makePrimaryButton
            }
            previewGenerated = InfinityDesignStore.generateThemeFromPrompt(themePrompt)
            renderBody()
        })
        genCard.addView(promptRow)

        val sugScroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = InfinityUi.marginLp(top = dp(7))
        }
        val sugRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val examples = listOf(
            "Black and Gold theme",
            "Minecraft Nether theme",
            "Purple Neon theme",
            "White Minimal theme",
            "Cherry Grove pink theme",
            "Ocean cyan theme",
            "Forest emerald theme",
            "Retro pixel green theme",
            "AMOLED black stealth"
        )
        for (ex in examples) {
            sugRow.addView(InfinityUi.makeChip(ctx, ex, false) {
                themePrompt = ex
                previewGenerated = InfinityDesignStore.generateThemeFromPrompt(ex)
                renderBody()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        }
        sugScroll.addView(sugRow)
        genCard.addView(sugScroll)

        previewGenerated?.let { preview ->
            genCard.addView(TextView(ctx).apply {
                text = "PREVIEW: ${preview.name}"
                setTextColor(preview.theme.accentGlowColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTypeface(null, Typeface.BOLD)
                layoutParams = InfinityUi.marginLp(top = dp(10), bottom = dp(4))
            })
            genCard.addView(buildMiniLauncherPreview(preview, heightDp = 128))
            val pActs = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = InfinityUi.marginLp(top = dp(7))
            }
            pActs.addView(InfinityUi.makePrimaryButton(ctx, "Apply Theme") {
                InfinityDesignStore.replaceActive(preview, ctx, true)
                notifyHostShell()
                InfinityToast.success(ctx, "Applied '${preview.name}'!")
                previewGenerated = null
                renderSubTabs(); renderBody()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
            pActs.addView(InfinityUi.makeSecondaryButton(ctx, "Save to My Designs") {
                InfinityDesignStore.saveDesign(preview)
                InfinityToast.success(ctx, "Saved '${preview.name}' to My Designs.")
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
            pActs.addView(InfinityUi.makeSecondaryButton(ctx, "Discard") {
                previewGenerated = null
                renderBody()
            })
            genCard.addView(pActs)
        }
        bodyHost.addView(genCard)

        // Manual Palette, Radius, Font, Custom Logo, Loading Screen & Sounds
        val manual = InfinityUi.makeCard(ctx, padH = 14, padV = 11).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(9))
        }
        manual.addView(InfinityUi.makeSectionHeader(ctx, "Fine-Tune Palette & Shape", "Tap any swatch to update live"))
        val accentPalette = intArrayOf(
            0xFF1E88FF.toInt(), 0xFF22C55E.toInt(), 0xFFF59E0B.toInt(), 0xFFF97316.toInt(),
            0xFFEF4444.toInt(), 0xFFEC4899.toInt(), 0xFFA855F7.toInt(), 0xFF06B6D4.toInt(),
            0xFF14B8A6.toInt(), 0xFF6366F1.toInt()
        )
        addColorSwatchRow(manual, "Accent Color", theme.accentColor, accentPalette) { c ->
            InfinityDesignStore.updateActive(ctx, true) {
                it.theme.accentColor = c
                it.theme.accentGlowColor = c
            }
            notifyHostShell(); renderSubTabs(); renderBody()
        }
        addColorSwatchRow(manual, "PLAY Button Color", theme.playButtonColor, accentPalette) { c ->
            InfinityDesignStore.updateActive(ctx, true) {
                it.theme.playButtonColor = c
                it.theme.playButtonEndColor = InfinityUi.darkenColor(c, 0.72f)
            }
            notifyHostShell(); renderBody()
        }
        val surfacePalette = intArrayOf(
            0xFF000000.toInt(), 0xFF0A0E16.toInt(), 0xFF111827.toInt(), 0xFF14120D.toInt(),
            0xFF160807.toInt(), 0xFF170E18.toInt(), 0xFF0C0716.toInt(), 0xFF05131B.toInt(),
            0xFF08120B.toInt(), 0xFFF1F5F9.toInt()
        )
        addColorSwatchRow(manual, "Card / Panel Surface", theme.cardColor, surfacePalette) { c ->
            val lum = 0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)
            InfinityDesignStore.updateActive(ctx, true) {
                it.theme.cardColor = c
                it.theme.cardElevatedColor = if (lum > 155) Color.WHITE else Color.rgb(
                    (Color.red(c) + 12).coerceAtMost(255),
                    (Color.green(c) + 14).coerceAtMost(255),
                    (Color.blue(c) + 18).coerceAtMost(255)
                )
                it.theme.textPrimaryColor = if (lum > 155) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt()
                it.theme.textSecondaryColor = if (lum > 155) 0xFF475569.toInt() else 0xFF94A3B8.toInt()
            }
            notifyHostShell(); renderBody()
        }
        addSliderRow(manual, "Card Corner Radius", theme.cardRadiusDp, 0, 26, " dp") { v ->
            InfinityDesignStore.updateActive(ctx, false) { it.theme.cardRadiusDp = v }
        }
        addSliderRow(manual, "Button Corner Radius", theme.buttonRadiusDp, 0, 28, " dp") { v ->
            InfinityDesignStore.updateActive(ctx, false) { it.theme.buttonRadiusDp = v }
        }
        addSliderRow(manual, "Card Opacity", (theme.cardAlpha * 100) / 255, 30, 100, "%") { v ->
            InfinityDesignStore.updateActive(ctx, false) { it.theme.cardAlpha = (v * 255) / 100 }
        }
        bodyHost.addView(manual)

        // Typography, Custom Logo, Loading Screen & Sound Effects
        val media = InfinityUi.makeCard(ctx, padH = 14, padV = 11)
        media.addView(InfinityUi.makeSectionHeader(ctx, "Fonts, Logo, Loading Screen & Sounds", "Personalize identity assets"))
        val fontRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(8), bottom = dp(8))
        }
        for (fs in listOf("DEFAULT", "SANS", "SERIF", "MONO")) {
            fontRow.addView(InfinityUi.makeChip(ctx, fs, theme.fontStyle == fs) {
                InfinityDesignStore.updateActive(ctx, true) { it.theme.fontStyle = fs }
                notifyHostShell(); renderBody()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        }
        fontRow.addView(InfinityUi.makeSecondaryButton(ctx, "Import .ttf/.otf") {
            pickCustomFont.launch(arrayOf("font/*", "application/octet-stream", "*/*"))
        })
        media.addView(fontRow)

        val assetRow1 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(bottom = dp(6))
        }
        assetRow1.addView(InfinityUi.makeSecondaryButton(ctx, "Custom Logo") {
            pickCustomLogo.launch(arrayOf("image/*"))
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        if (theme.customLogoPath.isNotBlank()) {
            assetRow1.addView(InfinityUi.makeDangerButton(ctx, "Reset Logo") {
                InfinityDesignStore.updateActive(ctx, true) { it.theme.customLogoPath = "" }
                notifyHostShell(); renderBody()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(8)) })
        }
        assetRow1.addView(InfinityUi.makeSecondaryButton(ctx, "Custom Loading Screen") {
            pickCustomLoadingBg.launch(arrayOf("image/*"))
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        if (theme.customLoadingBgPath.isNotBlank()) {
            assetRow1.addView(InfinityUi.makeDangerButton(ctx, "Reset Loading") {
                InfinityDesignStore.updateActive(ctx, true) { it.theme.customLoadingBgPath = "" }
                renderBody()
            })
        }
        media.addView(assetRow1)

        val assetRow2 = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        assetRow2.addView(InfinityUi.makeSecondaryButton(ctx, "Click Sound (OGG/MP3/WAV)") {
            pickClickSound.launch(arrayOf("audio/*"))
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        assetRow2.addView(InfinityUi.makeSecondaryButton(ctx, "PLAY Launch Sound") {
            pickLaunchSound.launch(arrayOf("audio/*"))
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        if (theme.customClickSoundPath.isNotBlank() || theme.customLaunchSoundPath.isNotBlank()) {
            assetRow2.addView(InfinityUi.makeDangerButton(ctx, "Clear Sounds") {
                InfinityDesignStore.updateActive(ctx, true) {
                    it.theme.customClickSoundPath = ""
                    it.theme.customLaunchSoundPath = ""
                }
                InfinityToast.info(ctx, "Restored default UI sounds.")
                renderBody()
            })
        }
        media.addView(assetRow2)
        bodyHost.addView(media)
    }

    // ==================== 2. BACKGROUND THEMES ====================
    private fun renderBackgroundThemes() {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val design = InfinityDesignStore.active()
        val bg = design.background
        val theme = design.theme

        // Live preview card
        val prevCard = InfinityUi.makeCard(ctx, accentBorder = true, padH = 12, padV = 10).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(9))
        }
        val pHeader = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        pHeader.addView(TextView(ctx).apply {
            text = "Background Themes (PNG / JPG / JPEG / WEBP)"
            setTextColor(theme.textPrimaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        pHeader.addView(InfinityUi.makePrimaryButton(ctx, "+ Import Image") {
            replaceBgTargetId = null
            pickStaticBg.launch(arrayOf("image/png", "image/jpeg", "image/webp"))
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        pHeader.addView(InfinityUi.makeSecondaryButton(ctx, "Remove BG") {
            InfinityDesignStore.updateActive(ctx, true) {
                it.background.mode = "SOLID"
                it.animated.useCustomAnim = false
            }
            notifyHostShell(); renderBody()
        })
        prevCard.addView(pHeader)

        val preview = AnimatedBackgroundView(ctx).apply {
            layoutParams = InfinityUi.marginLp(height = dp(126), top = dp(8))
            applyConfig(bg, design.animated, theme.bgColor, design.animation.enabled, compactPreview = true)
        }
        activePreviewView = preview
        prevCard.addView(preview)
        bodyHost.addView(prevCard)

        // Built-in Minecraft Biome Backgrounds (Forest, Cherry Grove, Nether, End, Ocean, Mountains + Classic)
        bodyHost.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Built-in Minecraft Biome Backgrounds",
            "Tap any biome to preview & apply instantly"
        ).apply { layoutParams = InfinityUi.marginLp(bottom = dp(6)) })

        val biomeScroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        val bRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (biome in InfinityDesignStore.BiomeBg.entries) {
            val isSel = bg.mode == "BIOME" && bg.biomeId == biome.id && !design.animated.useCustomAnim
            val tile = InfinityUi.makeCard(ctx, accentBorder = isSel, padH = 6, padV = 6).apply {
                layoutParams = InfinityUi.marginLp(width = dp(148), right = dp(7))
                isClickable = true
                setOnClickListener {
                    InfinityUi.clickFeedback(it)
                    InfinityDesignStore.updateActive(ctx, true) { d ->
                        d.background.mode = "BIOME"
                        d.background.biomeId = biome.id
                        d.animated.useCustomAnim = false
                    }
                    notifyHostShell()
                    renderBody()
                }
            }
            tile.addView(ImageView(ctx).apply {
                layoutParams = InfinityUi.marginLp(height = dp(76), bottom = dp(4))
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageResource(biome.drawableRes)
            })
            tile.addView(TextView(ctx).apply {
                text = if (isSel) "✓ ${biome.label}" else biome.label
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                setTextColor(if (isSel) theme.accentGlowColor else theme.textPrimaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTypeface(null, Typeface.BOLD)
            })
            tile.addView(TextView(ctx).apply {
                text = biome.desc
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                setTextColor(theme.textSecondaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.8f)
            })
            bRow.addView(tile)
        }
        biomeScroll.addView(bRow)
        bodyHost.addView(biomeScroll)

        // Saved Custom Backgrounds Library
        val saved = InfinityDesignStore.listSavedBackgrounds()
        if (saved.isNotEmpty()) {
            bodyHost.addView(InfinityUi.makeSectionHeader(
                ctx,
                "Saved Custom Backgrounds (${saved.size})",
                "Apply, replace, or remove your imported images"
            ).apply { layoutParams = InfinityUi.marginLp(bottom = dp(6)) })
            for (item in saved) {
                val activeHere = bg.mode == "CUSTOM_IMAGE" && bg.customImagePath == item.filePath && !design.animated.useCustomAnim
                val rowCard = InfinityUi.makeCard(ctx, accentBorder = activeHere, padH = 10, padV = 7).apply {
                    layoutParams = InfinityUi.marginLp(bottom = dp(6))
                }
                val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                val thumb = ImageView(ctx).apply {
                    layoutParams = InfinityUi.marginLp(width = dp(64), height = dp(38), right = dp(9))
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    val o = BitmapFactory.Options().apply { inSampleSize = 4 }
                    setImageBitmap(BitmapFactory.decodeFile(item.filePath, o))
                }
                r.addView(thumb)
                r.addView(TextView(ctx).apply {
                    text = "${item.name}  [${item.format}]"
                    setTextColor(theme.textPrimaryColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setTypeface(null, Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                r.addView(InfinityUi.makePrimaryButton(ctx, if (activeHere) "Active" else "Apply") {
                    InfinityDesignStore.updateActive(ctx, true) {
                        it.background.mode = "CUSTOM_IMAGE"
                        it.background.customImagePath = item.filePath
                        it.animated.useCustomAnim = false
                    }
                    notifyHostShell(); renderBody()
                }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(4)) })
                r.addView(InfinityUi.makeSecondaryButton(ctx, "Replace") {
                    replaceBgTargetId = item.id
                    pickStaticBg.launch(arrayOf("image/png", "image/jpeg", "image/webp"))
                }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(4)) })
                r.addView(InfinityUi.makeDangerButton(ctx, "Remove") {
                    InfinityDesignStore.removeSavedBackground(item.id)
                    if (activeHere) {
                        InfinityDesignStore.updateActive(ctx, true) {
                            it.background.mode = "BIOME"
                            it.background.customImagePath = ""
                        }
                        notifyHostShell()
                    }
                    renderBody()
                })
                rowCard.addView(r)
                bodyHost.addView(rowCard)
            }
        }

        // Adjustments: Brightness, Blur, Scale Mode, Position X/Y, Dark Overlay
        val adj = InfinityUi.makeCard(ctx, padH = 14, padV = 11)
        adj.addView(InfinityUi.makeSectionHeader(ctx, "Background Adjustments", "Brightness, blur, scaling, focal position & dark overlay"))
        fun refreshPreviewAndHost() {
            val d = InfinityDesignStore.active()
            preview.applyConfig(d.background, d.animated, d.theme.bgColor, d.animation.enabled, compactPreview = true)
            notifyHostShell()
        }
        addSliderRow(adj, "Brightness", (bg.brightness * 100).toInt(), 25, 150, "%") { v ->
            InfinityDesignStore.updateActive(ctx, false) { it.background.brightness = v / 100f }
            refreshPreviewAndHost()
        }
        val blurTitle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "Blur Radius" else "Blur Radius (Requires Android 12+)"
        addSliderRow(adj, blurTitle, bg.blurRadius.toInt(), 0, 25, " px") { v ->
            InfinityDesignStore.updateActive(ctx, false) { it.background.blurRadius = v.toFloat() }
            refreshPreviewAndHost()
        }
        addSliderRow(adj, "Dark Overlay Strength", (bg.overlayAlpha * 100) / 225, 0, 100, "%") { v ->
            InfinityDesignStore.updateActive(ctx, false) { it.background.overlayAlpha = (v * 225) / 100 }
            refreshPreviewAndHost()
        }
        addSliderRow(adj, "Position X (Focal)", (bg.posX * 100).toInt(), 0, 100, "%") { v ->
            InfinityDesignStore.updateActive(ctx, false) { it.background.posX = v / 100f }
            refreshPreviewAndHost()
        }
        addSliderRow(adj, "Position Y (Focal)", (bg.posY * 100).toInt(), 0, 100, "%") { v ->
            InfinityDesignStore.updateActive(ctx, false) { it.background.posY = v / 100f }
            refreshPreviewAndHost()
        }

        val scaleRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(top = dp(6))
        }
        scaleRow.addView(TextView(ctx).apply {
            text = "Scaling:"
            setTextColor(theme.textSecondaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(8))
        })
        for (sm in listOf("CROP", "FIT", "FILL", "CENTER")) {
            scaleRow.addView(InfinityUi.makeChip(ctx, sm, bg.scaleMode == sm) {
                InfinityDesignStore.updateActive(ctx, true) { it.background.scaleMode = sm }
                refreshPreviewAndHost(); renderBody()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        }
        adj.addView(scaleRow)

        addColorSwatchRow(adj, "Overlay Tint", bg.overlayColor, intArrayOf(
            0xFF060911.toInt(), 0xFF000000.toInt(), 0xFF0A192F.toInt(), 0xFF1A0808.toInt(),
            0xFF160B24.toInt(), 0xFF061A14.toInt(), 0xFF1E1306.toInt(), 0xFFE2E8F0.toInt()
        )) { c ->
            InfinityDesignStore.updateActive(ctx, true) { it.background.overlayColor = c }
            refreshPreviewAndHost(); renderBody()
        }
        bodyHost.addView(adj)
    }

    // ==================== 3. ANIMATED THEMES ====================
    private fun renderAnimatedThemes() {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val design = InfinityDesignStore.active()
        val anim = design.animated
        val theme = design.theme

        val topCard = InfinityUi.makeCard(ctx, accentBorder = true, padH = 12, padV = 10).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(9))
        }
        val hdr = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        hdr.addView(TextView(ctx).apply {
            text = "Animated Themes (GIF / WebP / MP4 + Minecraft Effects)"
            setTextColor(theme.textPrimaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        hdr.addView(InfinityUi.makePrimaryButton(ctx, "+ Import GIF/WebP/MP4") {
            pickAnimatedBg.launch(arrayOf("image/gif", "image/webp", "video/mp4"))
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        hdr.addView(InfinityUi.makeSecondaryButton(ctx, "Disable Anim") {
            InfinityDesignStore.updateActive(ctx, true) {
                it.animated.useCustomAnim = false
                it.animated.builtinEffect = InfinityDesignStore.BuiltinAnimEffect.NONE.id
            }
            notifyHostShell(); renderBody()
        })
        topCard.addView(hdr)

        val preview = AnimatedBackgroundView(ctx).apply {
            layoutParams = InfinityUi.marginLp(height = dp(130), top = dp(8))
            applyConfig(design.background, anim, theme.bgColor, true, compactPreview = true)
        }
        activePreviewView = preview
        topCard.addView(preview)

        topCard.addView(TextView(ctx).apply {
            text = "Low-end safe: capped at ~28 FPS, automatically pauses when minimized, and falls back to a static frame if a video codec is unsupported."
            setTextColor(theme.textSecondaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            layoutParams = InfinityUi.marginLp(top = dp(5))
        })
        bodyHost.addView(topCard)

        // Built-in Minecraft Animated Backgrounds
        val builtinCard = InfinityUi.makeCard(ctx, padH = 14, padV = 11).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(9))
        }
        builtinCard.addView(InfinityUi.makeSectionHeader(ctx, "Built-in Minecraft Animated Effects", "Lightweight ambient layers over your selected biome"))
        val wrap = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = InfinityUi.marginLp(top = dp(8))
        }
        val eRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (eff in InfinityDesignStore.BuiltinAnimEffect.entries) {
            val isOn = !anim.useCustomAnim && anim.builtinEffect == eff.id
            val pill = InfinityUi.makeCard(ctx, accentBorder = isOn, padH = 10, padV = 8).apply {
                layoutParams = InfinityUi.marginLp(width = dp(138), right = dp(6))
                isClickable = true
                setOnClickListener {
                    InfinityUi.clickFeedback(it)
                    InfinityDesignStore.updateActive(ctx, true) { d ->
                        d.animated.useCustomAnim = false
                        d.animated.builtinEffect = eff.id
                        d.animated.playing = true
                    }
                    notifyHostShell(); renderBody()
                }
            }
            pill.addView(TextView(ctx).apply {
                text = if (isOn) "✓ ${eff.label}" else eff.label
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                setTextColor(if (isOn) theme.accentGlowColor else theme.textPrimaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTypeface(null, Typeface.BOLD)
            })
            pill.addView(TextView(ctx).apply {
                text = eff.desc
                maxLines = 2; ellipsize = TextUtils.TruncateAt.END
                setTextColor(theme.textSecondaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                layoutParams = InfinityUi.marginLp(top = dp(2))
            })
            eRow.addView(pill)
        }
        wrap.addView(eRow)
        builtinCard.addView(wrap)
        bodyHost.addView(builtinCard)

        // Saved Custom Animated Backgrounds
        val saved = InfinityDesignStore.listSavedAnimations()
        if (saved.isNotEmpty()) {
            val lib = InfinityUi.makeCard(ctx, padH = 14, padV = 11).apply {
                layoutParams = InfinityUi.marginLp(bottom = dp(9))
            }
            lib.addView(InfinityUi.makeSectionHeader(ctx, "Saved Animated Backgrounds (${saved.size})", "Imported GIF, animated WebP & MP4 files"))
            for (item in saved) {
                val isOn = anim.useCustomAnim && anim.customAnimPath == item.filePath
                val r = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    layoutParams = InfinityUi.marginLp(top = dp(6))
                }
                r.addView(InfinityUi.makeBadge(ctx, item.format, theme.accentGlowColor).apply {
                    layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(7))
                })
                r.addView(TextView(ctx).apply {
                    text = item.name
                    setTextColor(theme.textPrimaryColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setTypeface(null, Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                r.addView(InfinityUi.makePrimaryButton(ctx, if (isOn) "Active" else "Apply") {
                    InfinityDesignStore.updateActive(ctx, true) {
                        it.animated.useCustomAnim = true
                        it.animated.customAnimPath = item.filePath
                        it.animated.customAnimFormat = item.format
                        it.animated.playing = true
                    }
                    notifyHostShell(); renderBody()
                }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
                r.addView(InfinityUi.makeDangerButton(ctx, "Remove") {
                    InfinityDesignStore.removeSavedAnimation(item.id)
                    if (isOn) {
                        InfinityDesignStore.updateActive(ctx, true) {
                            it.animated.useCustomAnim = false
                            it.animated.customAnimPath = ""
                        }
                        notifyHostShell()
                    }
                    renderBody()
                })
                lib.addView(r)
            }
            bodyHost.addView(lib)
        }

        // Playback & Loop Controls
        val ctrl = InfinityUi.makeCard(ctx, padH = 14, padV = 11)
        ctrl.addView(InfinityUi.makeSectionHeader(ctx, "Playback & Low-End Controls", "Pause when minimized to save battery & RAM"))
        fun sync() {
            val d = InfinityDesignStore.active()
            preview.applyConfig(d.background, d.animated, d.theme.bgColor, true, compactPreview = true)
            notifyHostShell()
        }
        addSwitchRow(ctrl, "Playback Active (Play / Pause)", anim.playing) { v ->
            InfinityDesignStore.updateActive(ctx, true) { it.animated.playing = v }
            sync()
        }
        addSwitchRow(ctrl, "Loop Continuously", anim.loop) { v ->
            InfinityDesignStore.updateActive(ctx, true) { it.animated.loop = v }
            sync()
        }
        addSwitchRow(ctrl, "Auto-Pause When Launcher Minimized", anim.pauseOnMinimize) { v ->
            InfinityDesignStore.updateActive(ctx, true) { it.animated.pauseOnMinimize = v }
        }
        addSliderRow(ctrl, "Playback Speed", (anim.speed * 100).toInt(), 25, 250, "%") { v ->
            InfinityDesignStore.updateActive(ctx, false) { it.animated.speed = v / 100f }
            sync()
        }
        val dRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(top = dp(6))
        }
        dRow.addView(TextView(ctx).apply {
            text = "Particle Density:"
            setTextColor(theme.textSecondaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(8))
        })
        for (dn in listOf("LOW", "MEDIUM", "HIGH")) {
            dRow.addView(InfinityUi.makeChip(ctx, dn, anim.density == dn) {
                InfinityDesignStore.updateActive(ctx, true) { it.animated.density = dn }
                sync(); renderBody()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        }
        ctrl.addView(dRow)
        bodyHost.addView(ctrl)
    }

    // ==================== 4. CUSTOM BUTTON DESIGNER ====================
    private fun renderCustomButtons() {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val design = InfinityDesignStore.active()
        val theme = design.theme

        val top = InfinityUi.makeCard(ctx, accentBorder = true, padH = 14, padV = 10).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(9))
        }
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(InfinityUi.makeSectionHeader(ctx, "Custom Button Designer", "Add shortcut buttons directly to your Home Screen (drag them in Layout Editor)").apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(InfinityUi.makePrimaryButton(ctx, "+ New Button") {
            showEditCustomButtonDialog(null)
        })
        top.addView(row)
        bodyHost.addView(top)

        if (design.customButtons.isEmpty()) {
            bodyHost.addView(TextView(ctx).apply {
                text = "No custom buttons yet. Tap '+ New Button' to create quick shortcuts (e.g. Mods, Shaders, Skins, Global Search, Discord URL)."
                setTextColor(theme.textSecondaryColor)
                setPadding(dp(12), dp(24), dp(12), dp(24))
            })
            return
        }

        for (cb in design.customButtons) {
            val c = InfinityUi.makeCard(ctx, accentBorder = cb.visible, padH = 12, padV = 9).apply {
                layoutParams = InfinityUi.marginLp(bottom = dp(7))
            }
            val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val previewChip = View(ctx).apply {
                layoutParams = InfinityUi.marginLp(width = dp(24), height = dp(24), right = dp(8))
                background = InfinityUi.roundedBg(cb.bgColor, dp(if (cb.shape == "PILL") 12 else if (cb.shape == "SQUARE") 2 else 6).toFloat(), theme.borderColor, dp(1))
            }
            r.addView(previewChip)
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(ctx).apply {
                text = "${cb.label}  (${cb.wDp}×${cb.hDp} dp • ${cb.shape})"
                setTextColor(theme.textPrimaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(null, Typeface.BOLD)
            })
            col.addView(TextView(ctx).apply {
                text = "Action: ${cb.action} • Pos: ${(cb.xPct * 100).toInt()}%, ${(cb.yPct * 100).toInt()}%"
                setTextColor(theme.textSecondaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.8f)
            })
            r.addView(col)
            r.addView(InfinityUi.makeSecondaryButton(ctx, "Icon") {
                pendingButtonIconId = cb.id
                pickCustomBtnIcon.launch(arrayOf("image/*"))
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(4)) })
            r.addView(InfinityUi.makeSecondaryButton(ctx, "Edit") {
                showEditCustomButtonDialog(cb)
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(4)) })
            r.addView(InfinityUi.makeSecondaryButton(ctx, if (cb.visible) "Hide" else "Show") {
                InfinityDesignStore.updateActive(ctx, true) { d ->
                    d.customButtons.firstOrNull { it.id == cb.id }?.let { it.visible = !it.visible }
                }
                renderBody()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(4)) })
            r.addView(InfinityUi.makeDangerButton(ctx, "Delete") {
                InfinityDesignStore.updateActive(ctx, true) { d -> d.customButtons.removeAll { it.id == cb.id } }
                renderBody()
            })
            c.addView(r)
            bodyHost.addView(c)
        }
    }

    private fun showEditCustomButtonDialog(existing: InfinityDesignStore.CustomButtonDef?) {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val draft = existing?.copy() ?: InfinityDesignStore.CustomButtonDef(
            id = "cb_${UUID.randomUUID().toString().take(6)}",
            label = "Content Hub",
            iconKey = "content",
            bgColor = InfinityDesignStore.active().theme.accentColor,
            yPct = (0.18f + (InfinityDesignStore.active().customButtons.size % 4) * 0.14f).coerceAtMost(0.68f)
        )
        val scroll = ScrollView(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(10))
        }
        val nameEt = EditText(ctx).apply {
            hint = "Button Label"
            setText(draft.label)
        }
        box.addView(nameEt)

        val actions = listOf(
            "LAUNCH_GAME" to "Launch Minecraft",
            "OPEN_CONTENT_HUB" to "Open Content Hub (Modpacks)",
            "OPEN_MODS" to "Open Content Hub → Mods",
            "OPEN_TEXTURES" to "Open Content Hub → Texture Packs",
            "OPEN_SHADERS" to "Open Content Hub → Shaders",
            "OPEN_VERSIONS" to "Open Versions",
            "OPEN_ACCOUNTS" to "Open Accounts",
            "OPEN_SKINS" to "Open 3D Skin Studio",
            "OPEN_WORLDS" to "Open Worlds",
            "OPEN_SERVERS" to "Open Servers",
            "OPEN_DOWNLOADS" to "Open Downloads",
            "OPEN_FILES" to "Open File Manager",
            "OPEN_TOOLS" to "Open Smart Performance / Tools",
            "OPEN_CUSTOMIZE" to "Open Customize Launcher",
            "OPEN_SETTINGS" to "Open Settings",
            "OPEN_GLOBAL_SEARCH" to "Open Global Search",
            "OPEN_URL" to "Open External HTTPS URL"
        )
        val actionBtn = InfinityUi.makeSecondaryButton(ctx, "Action: ${actions.firstOrNull { it.first == draft.action }?.second ?: draft.action}") {}
        val urlEt = EditText(ctx).apply {
            hint = "https://..."
            setText(draft.actionArg)
            visibility = if (draft.action == "OPEN_URL") View.VISIBLE else View.GONE
        }
        actionBtn.setOnClickListener {
            AlertDialog.Builder(ctx)
                .setTitle("Choose Button Action")
                .setItems(actions.map { it.second }.toTypedArray()) { _, i ->
                    draft.action = actions[i].first
                    actionBtn.text = "Action: ${actions[i].second}"
                    urlEt.visibility = if (draft.action == "OPEN_URL") View.VISIBLE else View.GONE
                }.show()
        }
        box.addView(actionBtn.apply { layoutParams = InfinityUi.marginLp(top = dp(8)) })
        box.addView(urlEt)

        val icons = arrayOf("star", "play", "content", "mods", "modpacks", "versions", "accounts", "skins", "worlds", "servers", "downloads", "files", "tools", "customize", "settings", "search", "bolt", "plugin")
        val iconBtn = InfinityUi.makeSecondaryButton(ctx, "Icon: ${draft.iconKey}") {}
        iconBtn.setOnClickListener {
            AlertDialog.Builder(ctx)
                .setTitle("Pick Built-in Icon")
                .setItems(icons) { _, i -> draft.iconKey = icons[i]; iconBtn.text = "Icon: ${draft.iconKey}" }
                .show()
        }
        box.addView(iconBtn.apply { layoutParams = InfinityUi.marginLp(top = dp(6)) })

        val shapes = arrayOf("ROUNDED", "PILL", "SQUARE")
        val shapeBtn = InfinityUi.makeSecondaryButton(ctx, "Shape: ${draft.shape}") {}
        shapeBtn.setOnClickListener {
            AlertDialog.Builder(ctx)
                .setTitle("Pick Shape")
                .setItems(shapes) { _, i -> draft.shape = shapes[i]; shapeBtn.text = "Shape: ${draft.shape}" }
                .show()
        }
        box.addView(shapeBtn.apply { layoutParams = InfinityUi.marginLp(top = dp(6)) })

        addColorSwatchRow(box, "Button Color", draft.bgColor, intArrayOf(
            0xFF1E88FF.toInt(), 0xFF22C55E.toInt(), 0xFFF59E0B.toInt(), 0xFFF97316.toInt(),
            0xFFEF4444.toInt(), 0xFFEC4899.toInt(), 0xFFA855F7.toInt(), 0xFF06B6D4.toInt(),
            0xCC1E2638.toInt(), 0xEE090C14.toInt()
        )) { c -> draft.bgColor = c }
        addSliderRow(box, "Width", draft.wDp, 52, 260, " dp") { draft.wDp = it }
        addSliderRow(box, "Height", draft.hDp, 30, 84, " dp") { draft.hDp = it }
        addSliderRow(box, "Home X Position", (draft.xPct * 100).toInt(), 8, 92, "%") { draft.xPct = it / 100f }
        addSliderRow(box, "Home Y Position", (draft.yPct * 100).toInt(), 10, 90, "%") { draft.yPct = it / 100f }

        scroll.addView(box)
        AlertDialog.Builder(ctx)
            .setTitle(if (existing == null) "New Custom Button" else "Edit Custom Button")
            .setView(scroll)
            .setPositiveButton("Save") { _, _ ->
                draft.label = nameEt.text.toString().trim().ifBlank { "Shortcut" }.take(28)
                draft.actionArg = urlEt.text.toString().trim()
                InfinityDesignStore.updateActive(ctx, true) { d ->
                    val idx = d.customButtons.indexOfFirst { it.id == draft.id }
                    if (idx >= 0) d.customButtons[idx] = draft else d.customButtons.add(draft)
                }
                InfinityToast.success(ctx, "Saved button '${draft.label}' on Home Screen.")
                renderBody()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ==================== 5. SIDEBAR DESIGNER ====================
    private fun renderSidebarDesigner() {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val design = InfinityDesignStore.active()
        val sb = design.sidebar
        val theme = design.theme

        val card = InfinityUi.makeCard(ctx, padH = 14, padV = 11).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(9))
        }
        card.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Single Sidebar Designer",
            "Position (Left default or Right — never duplicated), width, display mode, spacing, style, color & custom tab order."
        ))

        val posRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(top = dp(8), bottom = dp(6))
        }
        posRow.addView(TextView(ctx).apply {
            text = "Sidebar Side:"
            setTextColor(theme.textSecondaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(8))
        })
        for (pos in listOf("LEFT", "RIGHT")) {
            posRow.addView(InfinityUi.makeChip(ctx, pos, sb.position == pos) {
                InfinityDesignStore.updateActive(ctx, true) { it.sidebar.position = pos }
                notifyHostShell(); renderBody()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        }
        card.addView(posRow)

        addSwitchRow(card, "Icon-Only Compact Mode", sb.iconOnly) { v ->
            InfinityDesignStore.updateActive(ctx, true) { it.sidebar.iconOnly = v }
            notifyHostShell(); renderBody()
        }
        addSliderRow(card, "Expanded Sidebar Width", sb.widthDp, 124, 240, " dp") { v ->
            InfinityDesignStore.updateActive(ctx, false) { it.sidebar.widthDp = v }
            notifyHostShell()
        }
        addSliderRow(card, "Button Spacing", sb.itemSpacingDp, 0, 14, " dp") { v ->
            InfinityDesignStore.updateActive(ctx, false) { it.sidebar.itemSpacingDp = v }
            notifyHostShell()
        }

        val stRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(top = dp(6))
        }
        stRow.addView(TextView(ctx).apply {
            text = "Style:"
            setTextColor(theme.textSecondaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(8))
        })
        for (st in listOf("GLASS", "SOLID", "BORDERED", "FLOATING")) {
            stRow.addView(InfinityUi.makeChip(ctx, st, sb.style == st) {
                InfinityDesignStore.updateActive(ctx, true) { it.sidebar.style = st }
                notifyHostShell(); renderBody()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        }
        card.addView(stRow)

        addColorSwatchRow(card, "Sidebar Background Color", theme.sidebarColor, intArrayOf(
            0xE6090C14.toInt(), 0xF5000000.toInt(), 0xCC0D1624.toInt(), 0xE8160807.toInt(),
            0xE61A0F1D.toInt(), 0xE80D0819.toInt(), 0xE806161F.toInt(), 0xE80A160D.toInt(),
            0xEBF8FAFC.toInt()
        )) { c ->
            InfinityDesignStore.updateActive(ctx, true) { it.theme.sidebarColor = c }
            notifyHostShell(); renderBody()
        }
        bodyHost.addView(card)

        // Custom Button Order
        val orderCard = InfinityUi.makeCard(ctx, padH = 14, padV = 11)
        val oHdr = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        oHdr.addView(TextView(ctx).apply {
            text = "Sidebar Navigation Order (12 Items)"
            setTextColor(theme.textPrimaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        oHdr.addView(InfinityUi.makeSecondaryButton(ctx, "Reset Default") {
            InfinityDesignStore.updateActive(ctx, true) {
                it.sidebar.customOrder = InfinityDesignStore.defaultNavOrder().toMutableList()
            }
            notifyHostShell(); renderBody()
        })
        orderCard.addView(oHdr)

        val ordered = InfinityNav.orderedEntries()
        ordered.forEachIndexed { idx, nav ->
            val r = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(5), dp(8), dp(5))
                layoutParams = InfinityUi.marginLp(top = dp(4))
                background = InfinityUi.roundedBg(InfinityUi.cardElevatedColor(ctx), dp(7).toFloat())
            }
            r.addView(ImageView(ctx).apply {
                setImageResource(nav.iconRes)
                setColorFilter(theme.accentGlowColor)
                layoutParams = InfinityUi.marginLp(width = dp(18), height = dp(18), right = dp(8))
            })
            r.addView(TextView(ctx).apply {
                text = "${idx + 1}. ${nav.label}"
                setTextColor(theme.textPrimaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            r.addView(InfinityUi.makeSecondaryButton(ctx, "▲") {
                if (idx > 0) {
                    InfinityDesignStore.updateActive(ctx, true) { d ->
                        val o = d.sidebar.customOrder
                        val tmp = o[idx]; o[idx] = o[idx - 1]; o[idx - 1] = tmp
                    }
                    notifyHostShell(); renderBody()
                }
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(4)) })
            r.addView(InfinityUi.makeSecondaryButton(ctx, "▼") {
                if (idx < ordered.lastIndex) {
                    InfinityDesignStore.updateActive(ctx, true) { d ->
                        val o = d.sidebar.customOrder
                        val tmp = o[idx]; o[idx] = o[idx + 1]; o[idx + 1] = tmp
                    }
                    notifyHostShell(); renderBody()
                }
            })
            orderCard.addView(r)
        }
        bodyHost.addView(orderCard)
    }

    // ==================== 6. WIDGET STUDIO ====================
    private fun renderWidgetStudio() {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val design = InfinityDesignStore.active()
        val theme = design.theme

        val top = InfinityUi.makeCard(ctx, accentBorder = true, padH = 14, padV = 10).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        top.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Widget Studio (All 8 Live Widgets)",
            "Disabled by default to keep Home spacious. Enable any widget below, resize it, or drag it live inside Layout Editor."
        ))
        top.addView(InfinityUi.makePrimaryButton(ctx, "Position Enabled Widgets on Home") {
            (activity as? LauncherActivity)?.openHomeLayoutEditor()
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, top = dp(7)) })
        bodyHost.addView(top)

        for (w in design.widgets) {
            val wt = InfinityDesignStore.WidgetType.fromId(w.type) ?: continue
            val c = InfinityUi.makeCard(ctx, accentBorder = w.visible, padH = 12, padV = 9).apply {
                layoutParams = InfinityUi.marginLp(bottom = dp(6))
            }
            addSwitchRow(c, wt.label, w.visible) { on ->
                InfinityDesignStore.updateActive(ctx, true) { d ->
                    d.widgets.firstOrNull { it.id == w.id }?.visible = on
                }
                renderBody()
            }
            if (w.visible) {
                addSwitchRow(c, "Lock position", w.locked) { lk ->
                    InfinityDesignStore.updateActive(ctx, true) { d ->
                        d.widgets.firstOrNull { it.id == w.id }?.locked = lk
                    }
                }
                addSliderRow(c, "Width", w.wDp, 80, 280, " dp") { v ->
                    InfinityDesignStore.updateActive(ctx, false) { d -> d.widgets.firstOrNull { it.id == w.id }?.wDp = v }
                }
                addSliderRow(c, "Height", w.hDp, 34, 110, " dp") { v ->
                    InfinityDesignStore.updateActive(ctx, false) { d -> d.widgets.firstOrNull { it.id == w.id }?.hDp = v }
                }
                addSliderRow(c, "X Position", (w.xPct * 100).toInt(), 6, 94, "%") { v ->
                    InfinityDesignStore.updateActive(ctx, false) { d -> d.widgets.firstOrNull { it.id == w.id }?.xPct = v / 100f }
                }
                addSliderRow(c, "Y Position", (w.yPct * 100).toInt(), 8, 92, "%") { v ->
                    InfinityDesignStore.updateActive(ctx, false) { d -> d.widgets.firstOrNull { it.id == w.id }?.yPct = v / 100f }
                }
                addSliderRow(c, "Card Opacity", (w.bgAlpha * 100) / 255, 0, 100, "%") { v ->
                    InfinityDesignStore.updateActive(ctx, false) { d -> d.widgets.firstOrNull { it.id == w.id }?.bgAlpha = (v * 255) / 100 }
                }
            } else {
                c.addView(TextView(ctx).apply {
                    text = "Hidden on Home Screen"
                    setTextColor(theme.textSecondaryColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                })
            }
            bodyHost.addView(c)
        }
    }

    // ==================== 7. ANIMATION STUDIO ====================
    private fun renderAnimationStudio() {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val a = InfinityDesignStore.active().animation

        val c = InfinityUi.makeCard(ctx, padH = 14, padV = 12)
        c.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Animation Studio",
            "Tune button feedback, hover effects, page transitions, sidebar motion, 3D character pose & animation speed."
        ))
        addSwitchRow(c, "Enable Launcher Animations (turn off for max battery)", a.enabled) { v ->
            InfinityDesignStore.updateActive(ctx, true) { it.animation.enabled = v }
            notifyHostShell(); renderBody()
        }
        addSliderRow(c, "Animation Speed Multiplier", (a.speedMultiplier * 100).toInt(), 30, 250, "%") { v ->
            InfinityDesignStore.updateActive(ctx, false) { it.animation.speedMultiplier = v / 100f }
        }
        addChoiceRow(c, "Button Animation", listOf("SCALE", "BOUNCE", "GLOW", "NONE"), a.buttonAnim) { v ->
            InfinityDesignStore.updateActive(ctx, true) { it.animation.buttonAnim = v }; renderBody()
        }
        addChoiceRow(c, "Hover Effect (Mouse/Pad)", listOf("LIFT", "BORDER_GLOW", "NONE"), a.hoverEffect) { v ->
            InfinityDesignStore.updateActive(ctx, true) { it.animation.hoverEffect = v }; renderBody()
        }
        addChoiceRow(c, "Click Effect", listOf("PRESS", "SPRING", "NONE"), a.clickEffect) { v ->
            InfinityDesignStore.updateActive(ctx, true) { it.animation.clickEffect = v }; renderBody()
        }
        addChoiceRow(c, "Page Transition", listOf("FADE", "SLIDE", "ZOOM", "NONE"), a.pageTransition) { v ->
            InfinityDesignStore.updateActive(ctx, true) { it.animation.pageTransition = v }; renderBody()
        }
        addChoiceRow(c, "Sidebar Animation", listOf("SMOOTH", "SNAP"), a.sidebarAnim) { v ->
            InfinityDesignStore.updateActive(ctx, true) { it.animation.sidebarAnim = v }; renderBody()
        }
        addChoiceRow(c, "3D Character Animation", listOf("IDLE_WALK", "SLOW_SPIN", "BREATHE", "STATIC"), a.characterAnim) { v ->
            InfinityDesignStore.updateActive(ctx, true) { it.animation.characterAnim = v }; renderBody()
        }
        bodyHost.addView(c)
    }

    // ==================== 8. MY DESIGNS ====================
    private fun renderMyDesigns() {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val active = InfinityDesignStore.active()
        val theme = active.theme

        val top = InfinityUi.makeCard(ctx, accentBorder = true, padH = 14, padV = 11).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(9))
        }
        top.addView(InfinityUi.makeSectionHeader(
            ctx,
            "My Designs",
            "Save full snapshots of your theme, background, layout, custom buttons, sidebar & widgets. Export or share `.infinitytheme.json` files."
        ))
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(8))
        }
        row.addView(InfinityUi.makePrimaryButton(ctx, "+ Save Current Design") {
            val et = EditText(ctx).apply { hint = "Design Name"; setText(active.name) }
            AlertDialog.Builder(ctx)
                .setTitle("Save Current Design")
                .setView(et)
                .setPositiveButton("Save") { _, _ ->
                    val saved = InfinityDesignStore.saveCurrentAsDesign(et.text.toString())
                    InfinityToast.success(ctx, "Saved '${saved.name}'!")
                    renderBody()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        row.addView(InfinityUi.makeSecondaryButton(ctx, "Import Theme File") {
            importThemeLauncher.launch(arrayOf("application/json", "*/*"))
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        row.addView(InfinityUi.makeSecondaryButton(ctx, "Export Active") {
            pendingExportDesign = active
            val safe = active.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").lowercase()
            exportThemeLauncher.launch("${safe}.infinitytheme.json")
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        row.addView(InfinityUi.makeSecondaryButton(ctx, "Share Active") {
            shareThemeText(active)
        })
        top.addView(row)
        bodyHost.addView(top)

        val list = InfinityDesignStore.listSavedDesigns()
        if (list.isEmpty()) {
            bodyHost.addView(TextView(ctx).apply {
                text = "No saved designs yet. Tap '+ Save Current Design' or import a `.infinitytheme.json` theme file."
                setTextColor(theme.textSecondaryColor)
                setPadding(dp(12), dp(24), dp(12), dp(24))
            })
            return
        }

        for (d in list) {
            val isAct = d.id == active.id
            val card = InfinityUi.makeCard(ctx, accentBorder = isAct, padH = 12, padV = 10).apply {
                layoutParams = InfinityUi.marginLp(bottom = dp(8))
            }
            card.addView(buildMiniLauncherPreview(d, heightDp = 78).apply {
                layoutParams = InfinityUi.marginLp(height = dp(78), bottom = dp(7))
            })
            card.addView(TextView(ctx).apply {
                text = if (isAct) "✓ ${d.name}  (by ${d.creator})" else "${d.name}  (by ${d.creator})"
                setTextColor(theme.textPrimaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(null, Typeface.BOLD)
            })
            val acts = HorizontalScrollView(ctx).apply {
                isHorizontalScrollBarEnabled = false
                layoutParams = InfinityUi.marginLp(top = dp(6))
            }
            val aRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            aRow.addView(InfinityUi.makePrimaryButton(ctx, "Apply") {
                InfinityDesignStore.replaceActive(d, ctx, true)
                notifyHostShell()
                InfinityToast.success(ctx, "Switched to '${d.name}'.")
                renderSubTabs(); renderBody()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
            aRow.addView(InfinityUi.makeSecondaryButton(ctx, "Duplicate") {
                InfinityDesignStore.duplicateDesign(d)
                renderBody()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
            aRow.addView(InfinityUi.makeSecondaryButton(ctx, "Rename") {
                val et = EditText(ctx).apply { setText(d.name) }
                AlertDialog.Builder(ctx)
                    .setTitle("Rename Design")
                    .setView(et)
                    .setPositiveButton("Rename") { _, _ ->
                        InfinityDesignStore.renameDesign(d, et.text.toString())
                        renderBody()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
            aRow.addView(InfinityUi.makeSecondaryButton(ctx, "Export") {
                pendingExportDesign = d
                exportThemeLauncher.launch("${d.name.replace(Regex("[^a-zA-Z0-9_-]"), "_")}.infinitytheme.json")
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
            aRow.addView(InfinityUi.makeSecondaryButton(ctx, "Share") {
                shareThemeText(d)
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
            aRow.addView(InfinityUi.makeDangerButton(ctx, "Delete") {
                InfinityDesignStore.deleteDesign(d.id)
                renderBody()
            })
            acts.addView(aRow)
            card.addView(acts)
            bodyHost.addView(card)
        }
    }

    private fun shareThemeText(design: InfinityDesignStore.DesignPreset) {
        val ctx = context ?: return
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Infinity Launcher Theme: ${design.name}")
                putExtra(Intent.EXTRA_TEXT, design.toJson().toString(2))
            }
            startActivity(Intent.createChooser(intent, "Share '${design.name}' Theme JSON"))
        }.onFailure {
            InfinityToast.error(ctx, "Could not open share sheet: ${it.message}")
        }
    }

    // ==================== 9. COMMUNITY THEMES ====================
    private fun renderCommunityThemes() {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val theme = InfinityDesignStore.active().theme
        val reported = InfinityDesignStore.reportedThemeIds()

        val bar = InfinityUi.makeCard(ctx, padH = 12, padV = 9).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val et = EditText(ctx).apply {
            setText(communitySearch)
            hint = "Search community themes by name or creator…"
            setHintTextColor(theme.textSecondaryColor)
            setTextColor(theme.textPrimaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            isSingleLine = true
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = InfinityUi.roundedBg(InfinityUi.alphaColor(theme.bgColor, 195), dp(8).toFloat(), theme.borderColor, dp(1))
            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { rightMargin = dp(6) }
        }
        r.addView(et)
        r.addView(InfinityUi.makePrimaryButton(ctx, "Filter") {
            communitySearch = et.text.toString().trim()
            renderBody()
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        r.addView(InfinityUi.makeSecondaryButton(ctx, "Import & Validate JSON") {
            importThemeLauncher.launch(arrayOf("application/json", "*/*"))
        })
        bar.addView(r)

        val tScroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = InfinityUi.marginLp(top = dp(7))
        }
        val tRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (tg in listOf("all", "official", "dark", "light", "neon", "nether", "cherry", "ocean", "forest", "gold", "amoled", "minimal")) {
            tRow.addView(InfinityUi.makeChip(ctx, tg.replaceFirstChar { it.uppercase() }, communityTag == tg) {
                communityTag = tg
                renderBody()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(4)) })
        }
        tScroll.addView(tRow)
        bar.addView(tScroll)
        bodyHost.addView(bar)

        val all = InfinityDesignStore.curatedCommunityThemes().filter { d ->
            val matchQ = communitySearch.isBlank() ||
                d.name.contains(communitySearch, true) ||
                d.creator.contains(communitySearch, true) ||
                d.description.contains(communitySearch, true)
            val matchT = communityTag == "all" || d.tags.any { it.equals(communityTag, true) }
            matchQ && matchT
        }
        if (all.isEmpty()) {
            bodyHost.addView(TextView(ctx).apply {
                text = "No community themes matched your filter."
                setTextColor(theme.textSecondaryColor)
                setPadding(dp(12), dp(24), dp(12), dp(24))
            })
            return
        }

        val cols = if (resources.displayMetrics.widthPixels >= dp(760)) 2 else 1
        var i = 0
        while (i < all.size) {
            val gridRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = InfinityUi.marginLp(bottom = dp(8))
            }
            for (c in 0 until cols) {
                val idx = i + c
                if (idx < all.size) {
                    val item = all[idx]
                    val isRep = item.id in reported
                    val card = InfinityUi.makeCard(ctx, padH = 11, padV = 9).apply {
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                            if (c == 0 && cols > 1) rightMargin = dp(8)
                        }
                        alpha = if (isRep) 0.55f else 1f
                    }
                    card.addView(buildMiniLauncherPreview(item, heightDp = 96).apply {
                        layoutParams = InfinityUi.marginLp(height = dp(96), bottom = dp(7))
                    })
                    card.addView(TextView(ctx).apply {
                        text = item.name + if (isRep) "  [Reported]" else ""
                        setTextColor(theme.textPrimaryColor)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                        setTypeface(null, Typeface.BOLD)
                    })
                    card.addView(TextView(ctx).apply {
                        text = "by ${item.creator}  •  ${item.tags.joinToString(", ")}"
                        setTextColor(item.theme.accentGlowColor)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                    })
                    card.addView(TextView(ctx).apply {
                        text = item.description
                        maxLines = 2; ellipsize = TextUtils.TruncateAt.END
                        setTextColor(theme.textSecondaryColor)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                        layoutParams = InfinityUi.marginLp(top = dp(3), bottom = dp(7))
                    })
                    val btns = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                    btns.addView(InfinityUi.makePrimaryButton(ctx, "Import & Apply") {
                        val saved = InfinityDesignStore.saveDesign(item)
                        InfinityDesignStore.replaceActive(saved, ctx, true)
                        notifyHostShell()
                        InfinityToast.success(ctx, "Applied community theme '${item.name}'!")
                        renderSubTabs(); renderBody()
                    }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
                    btns.addView(InfinityUi.makeSecondaryButton(ctx, "Preview") {
                        showCommunityPreviewDialog(item)
                    }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
                    btns.addView(InfinityUi.makeSecondaryButton(ctx, "Report") {
                        showReportThemeDialog(item)
                    })
                    card.addView(btns)
                    gridRow.addView(card)
                } else {
                    gridRow.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
                }
            }
            bodyHost.addView(gridRow)
            i += cols
        }
    }

    private fun showCommunityPreviewDialog(item: InfinityDesignStore.DesignPreset) {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(8))
        }
        box.addView(buildMiniLauncherPreview(item, heightDp = 170))
        box.addView(TextView(ctx).apply {
            text = "Creator: ${item.creator}\nBiome: ${InfinityDesignStore.BiomeBg.fromId(item.background.biomeId).label}  •  Effect: ${InfinityDesignStore.BuiltinAnimEffect.fromId(item.animated.builtinEffect).label}\n\n${item.description}"
            setTextColor(InfinityUi.textSecondaryColor())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            layoutParams = InfinityUi.marginLp(top = dp(10))
        })
        AlertDialog.Builder(ctx)
            .setTitle(item.name)
            .setView(box)
            .setPositiveButton("Import & Apply") { _, _ ->
                val saved = InfinityDesignStore.saveDesign(item)
                InfinityDesignStore.replaceActive(saved, ctx, true)
                notifyHostShell()
                InfinityToast.success(ctx, "Applied '${item.name}'!")
                renderSubTabs(); renderBody()
            }
            .setNeutralButton("Save Only") { _, _ ->
                InfinityDesignStore.saveDesign(item)
                InfinityToast.success(ctx, "Saved '${item.name}' to My Designs.")
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showReportThemeDialog(item: InfinityDesignStore.DesignPreset) {
        val ctx = requireContext()
        val et = EditText(ctx).apply { hint = "Reason (e.g. broken colors, offensive name, copyright)…" }
        AlertDialog.Builder(ctx)
            .setTitle("Report '${item.name}'")
            .setMessage("Flag this theme locally and optionally open a GitHub moderation issue.")
            .setView(et)
            .setPositiveButton("Flag Locally") { _, _ ->
                val reason = et.text.toString().trim().ifBlank { "User reported inappropriate content" }
                InfinityDesignStore.reportCommunityTheme(item.id, item.name, reason)
                InfinityToast.warn(ctx, "Flagged '${item.name}' locally.")
                renderBody()
            }
            .setNeutralButton("Report on GitHub") { _, _ ->
                val reason = et.text.toString().trim().ifBlank { "Inappropriate theme report" }
                InfinityDesignStore.reportCommunityTheme(item.id, item.name, reason)
                val title = URLEncoder.encode("Theme Report: ${item.name} (${item.id})", "UTF-8")
                val body = URLEncoder.encode("Reported theme: ${item.name}\nCreator: ${item.creator}\nReason: $reason", "UTF-8")
                InfinityBranding.openExternalLink(ctx, "${InfinityBranding.URL_GITHUB}/issues/new?title=$title&body=$body", "GitHub Issues")
                renderBody()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ==================== VISUAL MINI-LAUNCHER PREVIEW ====================
    private fun buildMiniLauncherPreview(preset: InfinityDesignStore.DesignPreset, heightDp: Int): FrameLayout {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val t = preset.theme
        val frame = FrameLayout(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp))
            background = InfinityUi.roundedBg(t.bgColor, dp(8).toFloat(), t.borderColor, dp(1))
            clipToOutline = true
        }
        if (preset.background.mode != "SOLID") {
            frame.addView(ImageView(ctx).apply {
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageResource(InfinityDesignStore.BiomeBg.fromId(preset.background.biomeId).drawableRes)
            })
        }
        frame.addView(View(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundColor(Color.argb(preset.background.overlayAlpha.coerceIn(0, 210), Color.red(preset.background.overlayColor), Color.green(preset.background.overlayColor), Color.blue(preset.background.overlayColor)))
        })

        // Mini horizontal shell (sidebar + home play button)
        val row = LinearLayout(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            orientation = LinearLayout.HORIZONTAL
        }
        val miniSidebar = LinearLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.MATCH_PARENT)
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(t.sidebarColor)
            setPadding(dp(5), dp(6), dp(5), dp(6))
        }
        for (k in 0..3) {
            miniSidebar.addView(View(ctx).apply {
                layoutParams = InfinityUi.marginLp(height = dp(6), bottom = dp(4))
                background = InfinityUi.roundedBg(if (k == 0) t.accentColor else InfinityUi.alphaColor(t.textSecondaryColor, 95), dp(3).toFloat())
            })
        }

        val mainCol = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
        // Top name pill
        mainCol.addView(TextView(ctx).apply {
            text = "Player"
            setTextColor(t.textPrimaryColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(7), dp(2), dp(7), dp(2))
            background = InfinityUi.roundedBg(Color.argb(120, Color.red(t.bgColor), Color.green(t.bgColor), Color.blue(t.bgColor)), dp(8).toFloat())
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = dp(6)
            }
        })
        // Mini character silhouette in center
        val charBody = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        }
        charBody.addView(View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(12), dp(12))
            background = InfinityUi.roundedBg(t.accentGlowColor, dp(1).toFloat())
        })
        charBody.addView(View(ctx).apply {
            layoutParams = InfinityUi.marginLp(width = dp(18), height = dp(16), top = dp(1))
            background = InfinityUi.roundedBg(t.accentColor, dp(1).toFloat())
        })
        mainCol.addView(charBody)

        // Bottom mini PLAY button
        mainCol.addView(TextView(ctx).apply {
            text = "PLAY"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 8f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(14), dp(3), dp(14), dp(3))
            background = InfinityUi.gradientBg(t.playButtonColor, t.playButtonEndColor, dp(t.buttonRadiusDp.coerceAtMost(12) / 2 + 2).toFloat())
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = dp(6)
            }
        })

        if (preset.sidebar.position == "RIGHT") {
            row.addView(mainCol); row.addView(miniSidebar)
        } else {
            row.addView(miniSidebar); row.addView(mainCol)
        }
        frame.addView(row)
        return frame
    }

    // ==================== REUSABLE FORM HELPERS ====================
    private fun addSwitchRow(parent: LinearLayout, label: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(top = dp(4), bottom = dp(2))
        }
        row.addView(TextView(ctx).apply {
            text = label
            setTextColor(InfinityUi.textPrimaryColor())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val sw = Switch(ctx).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, v -> onChanged(v) }
        }
        row.addView(sw)
        parent.addView(row)
    }

    private fun addSliderRow(parent: LinearLayout, label: String, current: Int, minVal: Int, maxVal: Int, suffix: String, onChanged: (Int) -> Unit) {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val hdr = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(6))
        }
        hdr.addView(TextView(ctx).apply {
            text = label
            setTextColor(InfinityUi.textSecondaryColor())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.8f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val valTv = TextView(ctx).apply {
            text = "$current$suffix"
            setTextColor(InfinityDesignStore.active().theme.accentGlowColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.8f)
            setTypeface(null, Typeface.BOLD)
        }
        hdr.addView(valTv)
        parent.addView(hdr)

        val sb = SeekBar(ctx).apply {
            max = (maxVal - minVal).coerceAtLeast(1)
            progress = (current - minVal).coerceIn(0, max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = minVal + p
                    valTv.text = "$v$suffix"
                    if (fromUser) onChanged(v)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        parent.addView(sb)
    }

    private fun addColorSwatchRow(parent: LinearLayout, label: String, current: Int, colors: IntArray, onPick: (Int) -> Unit) {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        parent.addView(TextView(ctx).apply {
            text = label
            setTextColor(InfinityUi.textSecondaryColor())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.8f)
            layoutParams = InfinityUi.marginLp(top = dp(8), bottom = dp(4))
        })
        val hsv = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (c in colors) {
            val sel = c == current
            row.addView(View(ctx).apply {
                layoutParams = InfinityUi.marginLp(width = dp(28), height = dp(28), right = dp(6))
                background = InfinityUi.roundedBg(c, dp(14).toFloat(), if (sel) Color.WHITE else Color.argb(90, 255, 255, 255), dp(if (sel) 2 else 1))
                setOnClickListener { InfinityUi.clickFeedback(it); onPick(c) }
            })
        }
        hsv.addView(row)
        parent.addView(hsv)
    }

    private fun addChoiceRow(parent: LinearLayout, label: String, options: List<String>, current: String, onPick: (String) -> Unit) {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        parent.addView(TextView(ctx).apply {
            text = label
            setTextColor(InfinityUi.textSecondaryColor())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.8f)
            layoutParams = InfinityUi.marginLp(top = dp(8), bottom = dp(4))
        })
        val hsv = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (opt in options) {
            row.addView(InfinityUi.makeChip(ctx, opt.replace('_', ' '), opt == current) { onPick(opt) }.apply {
                layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5))
            })
        }
        hsv.addView(row)
        parent.addView(hsv)
    }
}
