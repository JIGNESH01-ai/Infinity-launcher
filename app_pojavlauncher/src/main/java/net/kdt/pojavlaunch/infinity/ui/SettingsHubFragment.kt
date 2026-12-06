package net.kdt.pojavlaunch.infinity.ui

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.fragment.app.Fragment
import net.kdt.pojavlaunch.LauncherActivity
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.infinity.core.AutoBackupManager
import net.kdt.pojavlaunch.infinity.core.InfinityDesignStore
import net.kdt.pojavlaunch.infinity.core.InfinityPrefs
import net.kdt.pojavlaunch.infinity.core.InfinityToast
import net.kdt.pojavlaunch.infinity.core.InfinityUi
import net.kdt.pojavlaunch.prefs.screens.LauncherPreferenceFragment
import java.io.File
import kotlin.math.roundToInt

class SettingsHubFragment : Fragment() {
    companion object {
        const val TAG = "SettingsHubFragment"
        const val ARG_SUBTAB = "subtab"
        const val TAB_ENGINE = 0
        const val TAB_APPEARANCE = 1
        const val TAB_ABOUT = 2
    }

    private var activeTab = TAB_ENGINE
    private lateinit var tabBar: LinearLayout
    private lateinit var childContainer: FrameLayout
    private lateinit var appearanceScroll: ScrollView
    private val childContainerId = View.generateViewId()

    private val customGlobalBgPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            try {
                val dest = File(Tools.DIR_DATA, "infinity_custom_bg.img")
                ctx.contentResolver.openInputStream(uri)?.use { ins -> dest.outputStream().use { ins.copyTo(it) } }
                InfinityPrefs.setCustomBackgroundPath(ctx, dest.absolutePath)
                InfinityToast.success(ctx, "Custom launcher background saved! Reopen Home to preview.")
                renderAppearance()
            } catch (e: Exception) {
                InfinityToast.error(ctx, "Could not save background: ${e.message}")
            }
        }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        activeTab = arguments?.getInt(ARG_SUBTAB, activeTab) ?: activeTab
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        tabBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(14), dp(10), dp(14), dp(8))
            setBackgroundColor(ContextCompat.getColor(ctx, R.color.inf_bg_surface))
        }
        root.addView(tabBar)

        root.addView(View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
            setBackgroundColor(ContextCompat.getColor(ctx, R.color.inf_border_subtle))
        })

        val stack = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        childContainer = FrameLayout(ctx).apply {
            id = childContainerId
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        appearanceScroll = ScrollView(ctx).apply {
            isFillViewport = true
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        stack.addView(childContainer)
        stack.addView(appearanceScroll)
        root.addView(stack)

        switchTab(activeTab)
        return root
    }

    fun switchTab(index: Int) {
        activeTab = index.coerceIn(0, 2)
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }

        tabBar.removeAllViews()
        listOf("Launcher & Game", "Appearance & Theme", "About Infinity").forEachIndexed { idx, label ->
            tabBar.addView(InfinityUi.makeChip(ctx, label, activeTab == idx) {
                switchTab(idx)
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(7)) })
        }

        when (activeTab) {
            TAB_ENGINE -> {
                appearanceScroll.visibility = View.GONE
                childContainer.visibility = View.VISIBLE
                childFragmentManager.beginTransaction()
                    .replace(childContainerId, LauncherPreferenceFragment(), "LauncherPreferenceFragment")
                    .commitAllowingStateLoss()
            }
            TAB_APPEARANCE -> {
                childContainer.visibility = View.GONE
                appearanceScroll.visibility = View.VISIBLE
                renderAppearance()
            }
            TAB_ABOUT -> {
                appearanceScroll.visibility = View.GONE
                childContainer.visibility = View.VISIBLE
                childFragmentManager.beginTransaction()
                    .replace(childContainerId, AboutInfinityFragment(), AboutInfinityFragment.TAG)
                    .commitAllowingStateLoss()
            }
        }
    }

    private fun renderAppearance() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        appearanceScroll.removeAllViews()

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(16))
        }

        val activeDesign = InfinityDesignStore.active()
        val biomeName = InfinityDesignStore.BiomeBg.fromId(activeDesign.background.biomeId).label
        val animName = if (activeDesign.animated.useCustomAnim) {
            "Custom ${activeDesign.animated.customAnimFormat}"
        } else {
            InfinityDesignStore.BuiltinAnimEffect.fromId(activeDesign.animated.builtinEffect).label
        }

        // Dedicated Background Themes & Animated Themes (Separate Buttons inside Appearance!)
        val themesHub = InfinityUi.makeCard(ctx, accentBorder = true, padH = 14, padV = 12).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        themesHub.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Themes, Backgrounds & Design Studio",
            "Active Design: ${activeDesign.name}  •  BG: ${if (activeDesign.background.mode == "CUSTOM_IMAGE") "Custom Image" else if (activeDesign.background.mode == "SOLID") "Solid" else biomeName}  •  Animated: $animName"
        ))
        val dedRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(10))
        }
        dedRow.addView(InfinityUi.makePrimaryButton(ctx, "Background Themes") {
            (activity as? LauncherActivity)?.navigateToTab(InfinityNav.CUSTOMIZE.id, CustomizeStudioFragment.TAB_BACKGROUNDS)
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { rightMargin = dp(6) } })
        dedRow.addView(InfinityUi.makePrimaryButton(ctx, "Animated Themes") {
            (activity as? LauncherActivity)?.navigateToTab(InfinityNav.CUSTOMIZE.id, CustomizeStudioFragment.TAB_ANIMATED)
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { rightMargin = dp(6) } })
        dedRow.addView(InfinityUi.makeSecondaryButton(ctx, "Open Design Studio") {
            (activity as? LauncherActivity)?.navigateToTab(InfinityNav.CUSTOMIZE.id, CustomizeStudioFragment.TAB_THEME_CREATOR)
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f) })
        themesHub.addView(dedRow)

        val quickRow = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = InfinityUi.marginLp(top = dp(8))
        }
        val qInner = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            "Layout Editor" to CustomizeStudioFragment.TAB_LAYOUT,
            "Theme Creator" to CustomizeStudioFragment.TAB_THEME_CREATOR,
            "Sidebar Designer" to CustomizeStudioFragment.TAB_SIDEBAR,
            "Widget Studio" to CustomizeStudioFragment.TAB_WIDGETS,
            "Custom Buttons" to CustomizeStudioFragment.TAB_BUTTONS,
            "Animations" to CustomizeStudioFragment.TAB_ANIMATIONS,
            "My Designs" to CustomizeStudioFragment.TAB_MY_DESIGNS,
            "Community Themes" to CustomizeStudioFragment.TAB_COMMUNITY
        ).forEach { (lbl, sub) ->
            qInner.addView(InfinityUi.makeChip(ctx, lbl, false) {
                (activity as? LauncherActivity)?.navigateToTab(InfinityNav.CUSTOMIZE.id, sub)
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        }
        quickRow.addView(qInner)
        themesHub.addView(quickRow)
        root.addView(themesHub)

        // Multi-language, Custom Branding Assets & Auto-Backup quick bar
        val langCard = InfinityUi.makeCard(ctx, padH = 14, padV = 11).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        val curLocale = AppCompatDelegate.getApplicationLocales().toLanguageTags().ifBlank { "System Default" }
        langCard.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Language, Custom Identity & Auto-Backup",
            "Current Language: $curLocale  •  Auto-Backup: ${if (AutoBackupManager.isEnabled(ctx)) "Every ${AutoBackupManager.getIntervalHours(ctx)}h" else "Off"}"
        ))
        val langBtns = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = InfinityUi.marginLp(top = dp(8))
        }
        val lRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        lRow.addView(InfinityUi.makeSecondaryButton(ctx, "Change Language") {
            val langs = listOf(
                "System Default" to "",
                "English" to "en",
                "हिन्दी (Hindi)" to "hi",
                "Español (Spanish)" to "es",
                "Português (Brasil)" to "pt-BR",
                "Français (French)" to "fr",
                "Deutsch (German)" to "de",
                "Русский (Russian)" to "ru",
                "日本語 (Japanese)" to "ja",
                "한국어 (Korean)" to "ko",
                "中文 (简体)" to "zh-CN",
                "العربية (Arabic)" to "ar",
                "Bahasa Indonesia" to "in",
                "Türkçe (Turkish)" to "tr",
                "Polski (Polish)" to "pl",
                "Tiếng Việt (Vietnamese)" to "vi"
            )
            AlertDialog.Builder(ctx)
                .setTitle("Launcher Language")
                .setItems(langs.map { it.first }.toTypedArray()) { _, i ->
                    val tag = langs[i].second
                    val locales = if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList()
                    else LocaleListCompat.forLanguageTags(tag)
                    AppCompatDelegate.setApplicationLocales(locales)
                    InfinityToast.success(ctx, "Language set to ${langs[i].first}.")
                }.show()
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        lRow.addView(InfinityUi.makeSecondaryButton(ctx, "Fonts / Logo / Loading / SFX") {
            (activity as? LauncherActivity)?.navigateToTab(InfinityNav.CUSTOMIZE.id, CustomizeStudioFragment.TAB_THEME_CREATOR)
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        lRow.addView(InfinityUi.makeSecondaryButton(ctx, "Configure Auto-Backups") {
            (activity as? LauncherActivity)?.navigateToTab(InfinityNav.TOOLS.id, ToolsCenterFragment.TAB_DIAGNOSTICS)
        })
        langBtns.addView(lRow)
        langCard.addView(langBtns)
        root.addView(langCard)

        val card = InfinityUi.makeCard(ctx, padH = 14, padV = 12).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        card.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Theme, Layout & Display Modes",
            "Dark Graphite / Electric Blue gaming design with optional pure-black AMOLED, Compact, and Minimal modes."
        ).apply { layoutParams = InfinityUi.marginLp(bottom = dp(10)) })

        fun addToggle(title: String, desc: String, init: Boolean, onSet: (Boolean) -> Unit) {
            val r = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = InfinityUi.marginLp(bottom = dp(9))
            }
            val c = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            c.addView(TextView(ctx).apply { text = title; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); setTypeface(null, Typeface.BOLD) })
            c.addView(TextView(ctx).apply { text = desc; setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted)); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f) })
            r.addView(c)
            r.addView(Switch(ctx).apply {
                isChecked = init
                setOnCheckedChangeListener { _, checked ->
                    onSet(checked)
                    InfinityToast.info(ctx, "Updated '$title'.")
                }
            })
            card.addView(r)
        }

        addToggle("AMOLED Pure Black Mode", "Uses #000000 backgrounds for OLED battery savings and maximum contrast.", InfinityPrefs.isAmoledMode(ctx)) {
            InfinityPrefs.setAmoledMode(ctx, it)
            activity?.recreate()
        }
        addToggle("Compact Mode", "Tighter padding and narrower sidebar on smaller landscape screens.", InfinityPrefs.isCompactMode(ctx)) {
            InfinityPrefs.setCompactMode(ctx, it)
            activity?.recreate()
        }
        addToggle("Minimal Home Mode", "Hides secondary news & quick-action strips for an ultra-clean Home screen.", InfinityPrefs.isMinimalMode(ctx)) {
            InfinityPrefs.setMinimalMode(ctx, it)
        }
        addToggle("UI Animations", "Smooth fade transitions between screens. Turn off on very low-end CPUs.", InfinityPrefs.isAnimationsEnabled(ctx)) {
            InfinityPrefs.setAnimationsEnabled(ctx, it)
        }
        addToggle("Optional Backdrop Blur (Android 12+)", "Softens hero/custom background artwork on supported devices.", InfinityPrefs.isBlurEnabled(ctx)) {
            InfinityPrefs.setBlurEnabled(ctx, it)
        }
        addToggle("UI Click Sound Feedback", "Plays subtle system click sound on launcher navigation taps.", InfinityPrefs.isSoundEffectsEnabled(ctx)) {
            InfinityPrefs.setSoundEffectsEnabled(ctx, it)
        }
        addToggle("In-App Notification Banners", "Shows top-right floating status banners inside the launcher.", InfinityPrefs.isBannerNotificationsEnabled(ctx)) {
            InfinityPrefs.setBannerNotificationsEnabled(ctx, it)
        }
        addToggle("Lock Horizontal / Landscape Mode", "Keeps launcher in PC-style widescreen layout (recommended).", InfinityPrefs.getOrientationMode(ctx) == InfinityPrefs.ORIENTATION_LANDSCAPE) {
            InfinityPrefs.setOrientationMode(ctx, if (it) InfinityPrefs.ORIENTATION_LANDSCAPE else InfinityPrefs.ORIENTATION_AUTO)
            activity?.recreate()
        }

        val curScalePct = (InfinityPrefs.getUiScale(ctx) * 100f).roundToInt().coerceIn(85, 120)
        val scaleTv = TextView(ctx).apply {
            text = "UI Text Scale: $curScalePct%"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
            layoutParams = InfinityUi.marginLp(top = dp(4))
        }
        card.addView(scaleTv)
        card.addView(SeekBar(ctx).apply {
            max = 35 // 85..120
            progress = (curScalePct - 85).coerceIn(0, 35)
            layoutParams = InfinityUi.marginLp(bottom = dp(6))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) { scaleTv.text = "UI Text Scale: ${p + 85}%" }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    InfinityPrefs.setUiScale(ctx, ((sb?.progress ?: 15) + 85) / 100f)
                    renderAppearance()
                }
            })
        })
        root.addView(card)

        // Accent Color Picker
        val accentCard = InfinityUi.makeCard(ctx, padH = 14, padV = 12).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        accentCard.addView(InfinityUi.makeSectionHeader(ctx, "Accent Color", "Default: Electric Blue (#1E88FF)"))
        val curAcc = InfinityPrefs.getAccentColor(ctx)
        val swatchRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(10))
        }
        InfinityPrefs.ACCENT_PRESETS.forEach { (name, color) ->
            swatchRow.addView(InfinityUi.makeChip(ctx, name, curAcc == color) {
                InfinityPrefs.setAccentColor(ctx, color)
                InfinityDesignStore.updateActive(ctx, true) {
                    it.theme.accentColor = color
                    it.theme.accentGlowColor = color
                }
                (activity as? LauncherActivity)?.applyDesignLive()
                renderAppearance()
                InfinityToast.success(ctx, "Accent set to $name.")
            }.apply {
                setTextColor(if (curAcc == color) Color.WHITE else color)
                layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6))
            })
        }
        accentCard.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(swatchRow) })
        root.addView(accentCard)

        // Reset UI Defaults
        val bgCard = InfinityUi.makeCard(ctx, padH = 14, padV = 12)
        bgCard.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Quick Reset",
            "Restore default Infinity appearance, dark slate theme, Mountains biome & left sidebar layout."
        ))
        val bgBtns = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(10))
        }
        bgBtns.addView(InfinityUi.makeSecondaryButton(ctx, "Background Themes") {
            (activity as? LauncherActivity)?.navigateToTab(InfinityNav.CUSTOMIZE.id, CustomizeStudioFragment.TAB_BACKGROUNDS)
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        bgBtns.addView(InfinityUi.makeSecondaryButton(ctx, "Animated Themes") {
            (activity as? LauncherActivity)?.navigateToTab(InfinityNav.CUSTOMIZE.id, CustomizeStudioFragment.TAB_ANIMATED)
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        bgBtns.addView(InfinityUi.makeDangerButton(ctx, "Reset UI Defaults") {
            InfinityPrefs.resetLauncherUiSettings(ctx)
            InfinityDesignStore.replaceActive(InfinityDesignStore.DesignPreset(), ctx, true)
            (activity as? LauncherActivity)?.applyDesignLive()
            InfinityToast.info(ctx, "Restored default Infinity appearance & design.")
            activity?.recreate()
        })
        bgCard.addView(bgBtns)
        root.addView(bgCard)

        appearanceScroll.addView(root)
    }
}
