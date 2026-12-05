package net.kdt.pojavlaunch.infinity.ui

import android.content.Intent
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
import android.widget.FrameLayout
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
import net.kdt.pojavlaunch.BuildConfig
import net.kdt.pojavlaunch.CustomControlsActivity
import net.kdt.pojavlaunch.JVersionList
import net.kdt.pojavlaunch.LauncherActivity
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.authenticator.AuthType
import net.kdt.pojavlaunch.authenticator.accounts.Account
import net.kdt.pojavlaunch.authenticator.accounts.Accounts
import net.kdt.pojavlaunch.extra.ExtraConstants
import net.kdt.pojavlaunch.extra.ExtraCore
import net.kdt.pojavlaunch.fragments.GamepadMapperFragment
import net.kdt.pojavlaunch.fragments.InstanceEditorFragment
import net.kdt.pojavlaunch.infinity.core.AccountStore
import net.kdt.pojavlaunch.infinity.core.DownloadCenterManager
import net.kdt.pojavlaunch.infinity.core.InfinityBranding
import net.kdt.pojavlaunch.infinity.core.InfinityPrefs
import net.kdt.pojavlaunch.infinity.core.InfinityToast
import net.kdt.pojavlaunch.infinity.core.InfinityUi
import net.kdt.pojavlaunch.infinity.core.PerformancePreset
import net.kdt.pojavlaunch.infinity.core.PlaytimeTracker
import net.kdt.pojavlaunch.instances.Instance
import net.kdt.pojavlaunch.instances.Instances
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import net.kdt.pojavlaunch.tasks.MoJsonExtras
import net.kdt.pojavlaunch.utils.jre.GameRunner
import java.io.File

open class HomeDashboardFragment : Fragment() {
    companion object {
        const val TAG = "HomeDashboardFragment"
    }

    private lateinit var rootContainer: LinearLayout
    private var updateBannerText: String? = null
    private var updateDownloadUrl: String? = null
    private var lastDetectedWorld: String? = null

    private val jarInstallerPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                Tools.launchModInstaller(requireContext(), uri)
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        val scroll = ScrollView(ctx).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            setBackgroundColor(Color.TRANSPARENT)
        }
        rootContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val pad = InfinityUi.dp(ctx, if (InfinityPrefs.isCompactMode(ctx)) 10 else 14)
            setPadding(pad, pad, pad, pad)
        }
        scroll.addView(rootContainer)
        return scroll
    }

    override fun onResume() {
        super.onResume()
        ExtraCore.setValue(ExtraConstants.REFRESH_ACCOUNT_SPINNER, true)
        renderDashboard()
        loadAsyncDashboardMeta()
    }

    private fun loadAsyncDashboardMeta() {
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val worldName = withContext(Dispatchers.IO) {
                PlaytimeTracker.detectLastPlayedWorldName()
            }
            if (worldName != null && isAdded) {
                lastDetectedWorld = worldName
                InfinityPrefs.setLastPlayedWorld(ctx, worldName)
                renderDashboard()
            }

            // Quietly check GitHub release updates unless user enabled background task reduction
            if (!InfinityPrefs.isReduceBgTasksEnabled(ctx) && updateBannerText == null) {
                val res = InfinityBranding.checkForUpdates()
                if (isAdded && res.success && res.updateAvailable && res.latestVersion != null) {
                    updateBannerText = "Update available: ${res.latestVersion} (installed v${InfinityBranding.SEMVER})"
                    updateDownloadUrl = res.downloadUrl
                    InfinityPrefs.setLastKnownReleaseTag(ctx, res.latestVersion)
                    renderDashboard()
                }
            }
        }
    }

    private fun renderDashboard() {
        val ctx = context ?: return
        val accent = InfinityPrefs.getAccentColor(ctx)
        val minimal = InfinityPrefs.isMinimalMode(ctx)
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }

        val currentAccount: Account? = try { Accounts.getCurrent() } catch (_: Exception) { null }
        val allInstances: List<Instance> = try {
            Instances.loadDisplay()
            Instances.loadAllInstances()
        } catch (_: Exception) { emptyList() }
        val selectedInstance: Instance? = try { Instances.loadSelectedInstance() } catch (_: Exception) { allInstances.firstOrNull() }

        val rawVer = selectedInstance?.versionId ?: Instance.VERSION_LATEST_RELEASE
        val resolvedVer = MoJsonExtras.normalizeVersionId(rawVer) ?: rawVer
        val profileTitle = selectedInstance?.name?.takeIf { it.isNotBlank() } ?: "Minecraft $resolvedVer"
        val loader = InfinityUi.detectLoaderFromVersionId(resolvedVer)
        val ramMb = InfinityPrefs.resolveEffectiveRamMb(ctx, selectedInstance?.directoryName, resolvedVer)
        val preset = PerformancePreset.fromName(InfinityPrefs.getPerformancePreset(ctx))
        val stats = InfinityUi.readDeviceStats(ctx)
        val activeTasks = ProgressKeeper.getTaskCount() + DownloadCenterManager.activeCount()

        rootContainer.removeAllViews()

        // Optional launcher update notification banner (only shown when a real newer GitHub release exists)
        if (!updateBannerText.isNullOrBlank()) {
            val updBar = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = InfinityUi.roundedBg(
                    InfinityUi.alphaColor(accent, 38),
                    dp(10).toFloat(),
                    accent,
                    dp(1)
                )
                setPadding(dp(12), dp(8), dp(10), dp(8))
                layoutParams = InfinityUi.marginLp(bottom = dp(10))
            }
            updBar.addView(TextView(ctx).apply {
                text = updateBannerText
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 11.5f))
                setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            updBar.addView(InfinityUi.makePrimaryButton(ctx, "View Release") {
                InfinityBranding.openExternalLink(ctx, updateDownloadUrl ?: InfinityBranding.URL_RELEASES_PAGE, "GitHub Releases")
            })
            rootContainer.addView(updBar)
        }

        // Low-memory / low-storage / thermal notice if truly triggered
        val warnings = mutableListOf<String>()
        if (stats.lowMemory) warnings.add("Low free RAM (${stats.availRamMb} MB available)")
        if (stats.freeStorageBytes in 1L..(600L * 1024L * 1024L)) warnings.add("Low storage (${InfinityUi.formatBytes(stats.freeStorageBytes)} free)")
        if (stats.thermalWarning) warnings.add("Thermal: ${stats.thermalStatusLabel}")
        if (warnings.isNotEmpty()) {
            val warnColor = ContextCompat.getColor(ctx, R.color.inf_warning)
            rootContainer.addView(TextView(ctx).apply {
                text = "⚠  " + warnings.joinToString("  •  ")
                setTextColor(Color.parseColor("#FDE68A"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 11f))
                background = InfinityUi.roundedBg(InfinityUi.alphaColor(warnColor, 34), dp(8).toFloat(), InfinityUi.alphaColor(warnColor, 130), dp(1))
                setPadding(dp(12), dp(7), dp(12), dp(7))
                layoutParams = InfinityUi.marginLp(bottom = dp(10))
                setOnClickListener { navigate(InfinityNav.TOOLS) }
            })
        }

        // === HERO HORIZONTAL BANNER CARD ===
        val heroFrame = FrameLayout(ctx).apply {
            background = InfinityUi.roundedBg(
                InfinityUi.cardBgColor(ctx),
                dp(14).toFloat(),
                InfinityUi.alphaColor(accent, 115),
                dp(1)
            )
            clipToOutline = true
            layoutParams = InfinityUi.marginLp(bottom = dp(12))
        }

        if (!minimal) {
            val heroBg = ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
            val instBg = selectedInstance?.directoryName?.let { InfinityPrefs.getInstanceBgPath(ctx, it) }
            val customBg = instBg ?: InfinityPrefs.getCustomBackgroundPath(ctx)
            if (customBg != null) {
                val bmp = BitmapFactory.decodeFile(customBg)
                if (bmp != null) heroBg.setImageBitmap(bmp) else heroBg.setImageResource(R.drawable.bg_infinity_hero)
            } else {
                heroBg.setImageResource(R.drawable.bg_infinity_hero)
            }
            heroFrame.addView(heroBg)
            heroFrame.addView(View(ctx).apply {
                setBackgroundResource(R.drawable.inf_hero_scrim)
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            })
        }

        val heroRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        // Left: Brand + Profile/Version Info + Meta pills
        val heroLeft = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val brandRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        brandRow.addView(InfinityUi.makeBadge(ctx, "INFINITY LAUNCHER", ContextCompat.getColor(ctx, R.color.inf_accent_glow)))
        brandRow.addView(TextView(ctx).apply {
            text = "  ${InfinityBranding.TAGLINE}"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 10.5f))
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
        })
        heroLeft.addView(brandRow)

        heroLeft.addView(TextView(ctx).apply {
            text = profileTitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 21f))
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = InfinityUi.marginLp(top = dp(8))
        })

        // Version / Loader / RAM / Preset pills
        val pillScroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = InfinityUi.marginLp(top = dp(7))
        }
        val pillRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun addPill(txt: String, col: Int, onClick: (() -> Unit)? = null) {
            pillRow.addView(InfinityUi.makeBadge(ctx, txt, col).apply {
                layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6))
                if (onClick != null) setOnClickListener { InfinityUi.clickFeedback(it); onClick() }
            })
        }
        addPill("MC $resolvedVer", accent) { navigate(InfinityNav.VERSIONS) }
        addPill(loader.uppercase(), ContextCompat.getColor(ctx, R.color.inf_purple)) { navigate(InfinityNav.VERSIONS, 2) }
        addPill("$ramMb MB RAM", ContextCompat.getColor(ctx, R.color.inf_success)) { navigate(InfinityNav.TOOLS, 1) }
        addPill(preset.displayName.uppercase(), ContextCompat.getColor(ctx, R.color.inf_accent_glow)) { navigate(InfinityNav.TOOLS, 0) }
        pillScroll.addView(pillRow)
        heroLeft.addView(pillScroll)

        // Selected player preview row
        val playerRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(top = dp(12))
            setOnClickListener { InfinityUi.clickFeedback(it); navigate(InfinityNav.ACCOUNTS) }
        }
        val avatarView = ImageView(ctx).apply {
            val sz = dp(34)
            layoutParams = InfinityUi.marginLp(width = sz, height = sz, right = dp(9))
            setImageBitmap(AccountStore.getAvatarBitmap(currentAccount))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        playerRow.addView(avatarView)
        val playerInfo = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val accName = currentAccount?.username ?: "No account selected — Tap to add"
        val accTypeText = when {
            currentAccount == null -> "Offline or Microsoft account required"
            currentAccount.authType == AuthType.MICROSOFT -> {
                val gt = currentAccount.gamertag?.takeIf { it.isNotBlank() }?.let { " • Xbox: $it" } ?: ""
                "Microsoft Account (Official)$gt"
            }
            currentAccount.authType == AuthType.ELY_BY -> "Ely.by Account"
            AccountStore.getMeta(currentAccount).isGuest -> "Guest Profile • Unofficial Offline"
            else -> "Offline Account • Unofficial"
        }
        playerInfo.addView(TextView(ctx).apply {
            text = accName
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 13f))
            setTypeface(null, Typeface.BOLD)
        })
        playerInfo.addView(TextView(ctx).apply {
            text = accTypeText
            setTextColor(
                when {
                    currentAccount == null -> ContextCompat.getColor(ctx, R.color.inf_warning)
                    currentAccount.authType == AuthType.MICROSOFT -> ContextCompat.getColor(ctx, R.color.inf_accent_glow)
                    else -> ContextCompat.getColor(ctx, R.color.inf_warning)
                }
            )
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 10f))
        })
        playerRow.addView(playerInfo)
        heroLeft.addView(playerRow)

        heroRow.addView(heroLeft)

        // Right: LARGE ELECTRIC-BLUE PLAY BUTTON + Quick Profile / Edit buttons
        val heroRight = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(width = dp(200), left = dp(14))
        }

        val playBtn = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = InfinityUi.gradientBg(
                accent,
                ContextCompat.getColor(ctx, R.color.inf_accent_glow),
                dp(12).toFloat(),
                InfinityUi.alphaColor(Color.WHITE, 90),
                dp(1)
            )
            setPadding(dp(18), dp(14), dp(18), dp(14))
            layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.MATCH_PARENT, height = dp(56))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                InfinityUi.clickFeedback(it)
                triggerLaunch(selectedInstance)
            }
        }
        playBtn.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.ic_inf_play)
            setColorFilter(Color.WHITE)
            layoutParams = InfinityUi.marginLp(width = dp(22), height = dp(22), right = dp(8))
        })
        playBtn.addView(TextView(ctx).apply {
            text = "PLAY"
            letterSpacing = 0.14f
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 16.5f))
            setTypeface(null, Typeface.BOLD)
        })
        heroRight.addView(playBtn)

        val quickPair = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(7))
        }
        quickPair.addView(InfinityUi.makeSecondaryButton(ctx, "Switch") {
            showQuickProfilePicker(allInstances, selectedInstance)
        }.apply {
            layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(5))
        })
        quickPair.addView(InfinityUi.makeSecondaryButton(ctx, "Edit") {
            if (selectedInstance == null) {
                InfinityToast.warn(ctx, "Create a profile first in Versions.")
            } else {
                Tools.swapFragment(requireActivity(), InstanceEditorFragment::class.java, InstanceEditorFragment.TAG, null)
            }
        }.apply {
            layoutParams = InfinityUi.marginLp(width = 0, weight = 1f)
        })
        heroRight.addView(quickPair)

        heroRow.addView(heroRight)
        heroFrame.addView(heroRow)
        rootContainer.addView(heroFrame)

        // === STATS STRIP (Last Version / Last World / Total Playtime / Download Status) ===
        val statsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(bottom = dp(12))
        }
        fun statCard(label: String, value: String, valueColor: Int, onClick: () -> Unit): LinearLayout {
            return InfinityUi.makeCard(ctx, padH = 12, padV = 9).apply {
                layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(8))
                setOnClickListener { InfinityUi.clickFeedback(it); onClick() }
                addView(TextView(ctx).apply {
                    text = label.uppercase()
                    letterSpacing = 0.06f
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 9f))
                    setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
                    setTypeface(null, Typeface.BOLD)
                })
                addView(TextView(ctx).apply {
                    text = value
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 12.5f))
                    setTextColor(valueColor)
                    setTypeface(null, Typeface.BOLD)
                    layoutParams = InfinityUi.marginLp(top = dp(2))
                })
            }
        }
        val lastVer = InfinityPrefs.getLastPlayedVersion(ctx) ?: resolvedVer
        val lastWorld = lastDetectedWorld ?: InfinityPrefs.getLastPlayedWorld(ctx) ?: "None yet"
        val totalTime = InfinityUi.formatDuration(InfinityPrefs.getTotalPlaytimeSeconds(ctx))
        val dlLabel = if (activeTasks > 0) "$activeTasks active" else "Idle"

        statsRow.addView(statCard("Last Version", lastVer, Color.WHITE) { navigate(InfinityNav.VERSIONS) })
        statsRow.addView(statCard("Last World", lastWorld, Color.WHITE) { navigate(InfinityNav.WORLDS) })
        statsRow.addView(statCard("Total Playtime", totalTime, ContextCompat.getColor(ctx, R.color.inf_accent_glow)) { navigate(InfinityNav.TOOLS, 4) })
        statsRow.addView(statCard(
            "Downloads",
            dlLabel,
            if (activeTasks > 0) ContextCompat.getColor(ctx, R.color.inf_accent_glow) else ContextCompat.getColor(ctx, R.color.inf_success)
        ) { navigate(InfinityNav.DOWNLOADS) }.apply {
            (layoutParams as LinearLayout.LayoutParams).rightMargin = 0
        })
        rootContainer.addView(statsRow)

        // === FAVORITE & RECENTLY PLAYED PROFILES CAROUSEL ===
        val favKeys = InfinityPrefs.getFavoriteInstances(ctx)
        val recentKeys = InfinityPrefs.getRecentInstances(ctx)
        val sortedProfiles = allInstances.sortedWith(
            compareByDescending<Instance> { it.directoryName in favKeys }
                .thenBy { val i = recentKeys.indexOf(it.directoryName); if (i == -1) 999 else i }
                .thenBy { it.name ?: it.versionId ?: "" }
        )
        if (sortedProfiles.isNotEmpty()) {
            val secRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = InfinityUi.marginLp(bottom = dp(6))
            }
            secRow.addView(InfinityUi.makeSectionHeader(ctx, "Quick Launch Profiles", "Favorites & recently played instances").apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            secRow.addView(InfinityUi.makeSecondaryButton(ctx, "Manage All") { navigate(InfinityNav.VERSIONS) })
            rootContainer.addView(secRow)

            val hScroll = HorizontalScrollView(ctx).apply {
                isHorizontalScrollBarEnabled = false
                layoutParams = InfinityUi.marginLp(bottom = dp(12))
            }
            val cardsRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            for (inst in sortedProfiles.take(10)) {
                val isSelected = selectedInstance?.directoryName == inst.directoryName
                val isFav = inst.directoryName in favKeys
                val iv = MoJsonExtras.normalizeVersionId(inst.versionId) ?: (inst.versionId ?: "?")
                val il = InfinityUi.detectLoaderFromVersionId(iv)
                val card = InfinityUi.makeCard(ctx, accentBorder = isSelected, padH = 12, padV = 10).apply {
                    layoutParams = InfinityUi.marginLp(width = dp(185), right = dp(8))
                    setOnClickListener {
                        InfinityUi.clickFeedback(it)
                        Instances.setSelectedInstance(inst)
                        renderDashboard()
                    }
                }
                val top = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                top.addView(TextView(ctx).apply {
                    text = inst.name?.takeIf { it.isNotBlank() } ?: "MC $iv"
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 12f))
                    setTypeface(null, Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                top.addView(TextView(ctx).apply {
                    text = if (isFav) "★" else "☆"
                    setTextColor(if (isFav) ContextCompat.getColor(ctx, R.color.inf_warning) else ContextCompat.getColor(ctx, R.color.inf_text_muted))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setPadding(dp(4), 0, 0, 0)
                    setOnClickListener {
                        InfinityPrefs.toggleFavoriteInstance(ctx, inst.directoryName)
                        renderDashboard()
                    }
                })
                card.addView(top)
                card.addView(TextView(ctx).apply {
                    text = "$iv  •  $il"
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 10f))
                    layoutParams = InfinityUi.marginLp(top = dp(3), bottom = dp(7))
                })
                card.addView(InfinityUi.makePrimaryButton(ctx, if (isSelected) "Launch" else "Quick Play") {
                    Instances.setSelectedInstance(inst)
                    triggerLaunch(inst)
                }.apply {
                    layoutParams = InfinityUi.marginLp(height = dp(30))
                    setPadding(dp(8), dp(2), dp(8), dp(2))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 10.5f))
                })
                cardsRow.addView(card)
            }
            hScroll.addView(cardsRow)
            rootContainer.addView(hScroll)
        }

        // === TWO-COLUMN BOTTOM BENTO: QUICK ACTIONS + NEWS & CHANGELOG ===
        val bottomGrid = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(bottom = dp(4))
        }

        // Left: Quick Tools & Settings
        val quickCard = InfinityUi.makeCard(ctx).apply {
            layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(10))
        }
        quickCard.addView(InfinityUi.makeSectionHeader(ctx, "Quick Settings & Tools", "Common actions"))
        val btnGrid1 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(9))
        }
        btnGrid1.addView(InfinityUi.makeSecondaryButton(ctx, "Controls Editor") {
            startActivity(Intent(ctx, CustomControlsActivity::class.java))
        }.apply { layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(6)) })
        btnGrid1.addView(InfinityUi.makeSecondaryButton(ctx, "Performance") {
            navigate(InfinityNav.TOOLS, 0)
        }.apply { layoutParams = InfinityUi.marginLp(width = 0, weight = 1f) })
        quickCard.addView(btnGrid1)

        val btnGrid2 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(6))
        }
        btnGrid2.addView(InfinityUi.makeSecondaryButton(ctx, "Install .JAR") {
            if (ProgressLayout.ensureNoOngoingTasks(ctx)) {
                jarInstallerPicker.launch(arrayOf("application/java-archive", "application/octet-stream", "*/*"))
            }
        }.apply { layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(6)) })
        btnGrid2.addView(InfinityUi.makeSecondaryButton(ctx, "Skin Studio") {
            navigate(InfinityNav.SKINS)
        }.apply { layoutParams = InfinityUi.marginLp(width = 0, weight = 1f) })
        quickCard.addView(btnGrid2)

        val btnGrid3 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(6))
        }
        btnGrid3.addView(InfinityUi.makeSecondaryButton(ctx, "Gamepad Map") {
            Tools.swapFragment(requireActivity(), GamepadMapperFragment::class.java, GamepadMapperFragment.TAG, null)
        }.apply { layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(6)) })
        btnGrid3.addView(InfinityUi.makeSecondaryButton(ctx, "About Infinity") {
            navigate(InfinityNav.SETTINGS, 2)
        }.apply { layoutParams = InfinityUi.marginLp(width = 0, weight = 1f) })
        quickCard.addView(btnGrid3)

        quickCard.addView(TextView(ctx).apply {
            text = "Device: ${stats.totalRamMb} MB RAM (${stats.availRamMb} MB free) • ${stats.abi} • ${InfinityUi.formatBytes(stats.freeStorageBytes)} free"
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 9.5f))
            layoutParams = InfinityUi.marginLp(top = dp(8))
        })
        bottomGrid.addView(quickCard)

        // Right: News & Changelog
        val newsCard = InfinityUi.makeCard(ctx).apply {
            layoutParams = InfinityUi.marginLp(width = 0, weight = 1f)
        }
        val verList = ExtraCore.getValue(ExtraConstants.RELEASE_TABLE) as? JVersionList
        val latestRel = verList?.latest?.get("release") ?: "Checking…"
        val latestSnap = verList?.latest?.get("snapshot") ?: "Checking…"

        newsCard.addView(InfinityUi.makeSectionHeader(ctx, "News & Changelog", "Infinity v${InfinityBranding.SEMVER} • Build ${BuildConfig.VERSION_CODE}"))
        newsCard.addView(TextView(ctx).apply {
            text = buildString {
                append("• Mojang Latest Release: $latestRel  |  Snapshot: $latestSnap\n")
                append("• New horizontal dark graphite & electric-blue Infinity UI\n")
                append("• Full Low-End Performance Center & safe RAM caps (2GB–6GB+ RAM)\n")
                append("• Interactive 3D Skin Studio with Steve/Alex & cape preview\n")
                append("• Mod Inspector conflict checks, NBT World Manager & live SLP Server Pinger")
            }
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 10.8f))
            setLineSpacing(dp(2).toFloat(), 1.0f)
            layoutParams = InfinityUi.marginLp(top = dp(7))
        })
        val newsActions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(8))
        }
        newsActions.addView(InfinityUi.makeSecondaryButton(ctx, "Check Updates") {
            viewLifecycleOwner.lifecycleScope.launch {
                InfinityToast.info(ctx, "Checking GitHub releases…")
                val res = InfinityBranding.checkForUpdates()
                if (!isAdded) return@launch
                if (res.updateAvailable) {
                    updateBannerText = res.message
                    updateDownloadUrl = res.downloadUrl
                    renderDashboard()
                    InfinityToast.success(ctx, res.message)
                } else {
                    InfinityToast.info(ctx, res.message)
                }
            }
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        newsActions.addView(InfinityUi.makeSecondaryButton(ctx, "MC Release Notes") {
            InfinityBranding.openExternalLink(ctx, "https://www.minecraft.net/en-us/articles", "Minecraft News")
        })
        newsCard.addView(newsActions)
        bottomGrid.addView(newsCard)

        rootContainer.addView(bottomGrid)

        // Subtle Footer (unobtrusive, bottom of scroll)
        InfinityUi.attachFooter(ctx, rootContainer)
    }

    private fun showQuickProfilePicker(instances: List<Instance>, selected: Instance?) {
        val ctx = context ?: return
        if (instances.isEmpty()) {
            InfinityToast.info(ctx, "No profiles yet — create one in Versions.")
            navigate(InfinityNav.VERSIONS)
            return
        }
        val labels = instances.map { inst ->
            val v = MoJsonExtras.normalizeVersionId(inst.versionId) ?: (inst.versionId ?: "?")
            val n = inst.name?.takeIf { it.isNotBlank() } ?: "Minecraft $v"
            "$n  ($v • ${InfinityUi.detectLoaderFromVersionId(v)})"
        }.toTypedArray()
        val checked = instances.indexOfFirst { it.directoryName == selected?.directoryName }.coerceAtLeast(0)
        AlertDialog.Builder(ctx)
            .setTitle("Select Profile")
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                Instances.setSelectedInstance(instances[which])
                dialog.dismiss()
                renderDashboard()
            }
            .setNeutralButton("Manage Profiles") { _, _ -> navigate(InfinityNav.VERSIONS) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun triggerLaunch(instance: Instance?) {
        val ctx = context ?: return
        if (instance == null) {
            InfinityToast.warn(ctx, "No profile selected. Create one in Versions.")
            navigate(InfinityNav.VERSIONS)
            return
        }
        val gamedir: File = instance.gameDirectory
        if (GameRunner.hasVkMod(gamedir)) {
            AlertDialog.Builder(ctx)
                .setTitle(R.string.vk_mod_title)
                .setMessage(R.string.vk_mod_message)
                .setPositiveButton(R.string.continue_button) { _, _ ->
                    ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        } else if (GameRunner.hasReplay(gamedir) && GameRunner.hasFfmpeg(ctx)) {
            AlertDialog.Builder(ctx)
                .setTitle(R.string.no_ffmpeg_title)
                .setMessage(R.string.no_ffmpeg_message)
                .setPositiveButton(R.string.install_button) { _, _ ->
                    InfinityBranding.openExternalLink(ctx, "https://github.com/MojoLauncher/FFmpegPlugin/releases", "FFmpeg Plugin")
                }
                .setNegativeButton(R.string.continue_button) { _, _ ->
                    ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true)
                }
                .show()
        } else {
            ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true)
        }
    }

    private fun navigate(nav: InfinityNav, subTab: Int = 0) {
        (activity as? LauncherActivity)?.navigateToTab(nav.id, subTab)
    }
}
