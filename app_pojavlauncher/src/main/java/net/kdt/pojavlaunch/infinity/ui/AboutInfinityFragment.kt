package net.kdt.pojavlaunch.infinity.ui

import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import net.kdt.pojavlaunch.BuildConfig
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.infinity.core.InfinityBranding
import net.kdt.pojavlaunch.infinity.core.InfinityPrefs
import net.kdt.pojavlaunch.infinity.core.InfinityToast
import net.kdt.pojavlaunch.infinity.core.InfinityUi

class AboutInfinityFragment : Fragment() {
    companion object {
        const val TAG = "AboutInfinityFragment"
    }

    private var updateStatusView: TextView? = null
    private var openReleaseBtn: View? = null
    private var latestReleaseUrl: String = InfinityBranding.URL_RELEASES_PAGE

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        val scroll = ScrollView(ctx).apply {
            isFillViewport = true
            setBackgroundColor(InfinityUi.surfaceBg(ctx))
        }
        scroll.addView(buildAboutContent(ctx))
        return scroll
    }

    fun buildAboutContent(ctx: android.content.Context): LinearLayout {
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val accent = InfinityPrefs.getAccentColor(ctx)
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
        }

        // Two-column hero card: Identity on left, Official Socials & Updates on right
        val topCard = InfinityUi.makeCard(ctx, accentBorder = true, padH = 18, padV = 16).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(bottom = dp(12))
        }

        val logo = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_infinity_emblem)
            layoutParams = InfinityUi.marginLp(width = dp(84), height = dp(84), right = dp(16))
        }
        topCard.addView(logo)

        val infoCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        infoCol.addView(TextView(ctx).apply {
            text = InfinityBranding.LAUNCHER_NAME
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 20f))
            setTypeface(null, Typeface.BOLD)
        })
        infoCol.addView(TextView(ctx).apply {
            text = InfinityBranding.TAGLINE
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_accent_glow))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 12.5f))
            setTypeface(null, Typeface.BOLD)
            layoutParams = InfinityUi.marginLp(top = dp(2))
        })
        infoCol.addView(TextView(ctx).apply {
            text = InfinityBranding.MADE_BY
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_primary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 12f))
            layoutParams = InfinityUi.marginLp(top = dp(6))
        })
        val badgeRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(8))
        }
        badgeRow.addView(InfinityUi.makeBadge(ctx, "v${InfinityBranding.SEMVER} (${BuildConfig.VERSION_CODE})", accent).apply {
            layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6))
        })
        val packagedAbi = when (net.kdt.pojavlaunch.Architecture.PACKAGE_ARCHITECTURE) {
            "arm64-v8a" -> "64-bit ARM"
            "armeabi-v7a" -> "32-bit ARM"
            "universal" -> "Universal"
            else -> Build.SUPPORTED_ABIS.firstOrNull() ?: "ARM64"
        }
        badgeRow.addView(InfinityUi.makeBadge(ctx, packagedAbi, ContextCompat.getColor(ctx, R.color.inf_success)).apply {
            layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6))
        })
        badgeRow.addView(InfinityUi.makeBadge(ctx, "Android ${Build.VERSION.RELEASE}", ContextCompat.getColor(ctx, R.color.inf_text_secondary)))
        infoCol.addView(badgeRow)
        infoCol.addView(TextView(ctx).apply {
            text = "Build ID: ${BuildConfig.VERSION_NAME}"
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 9.5f))
            layoutParams = InfinityUi.marginLp(top = dp(5))
        })
        topCard.addView(infoCol)
        root.addView(topCard)

        // Official Social Links Card
        val socialCard = InfinityUi.makeCard(ctx).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(12))
        }
        socialCard.addView(InfinityUi.makeSectionHeader(ctx, "Official Creator & Community", "Follow ${InfinityBranding.CREATOR_NAME} and join the Infinity community"))

        val socialRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(10))
        }
        socialRow.addView(makeSocialButton(
            ctx,
            "YouTube",
            "JIGNESHGAMING",
            R.drawable.ic_inf_youtube,
            ContextCompat.getColor(ctx, R.color.inf_social_youtube),
            InfinityBranding.URL_YOUTUBE
        ).apply { layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(8)) })

        socialRow.addView(makeSocialButton(
            ctx,
            "Instagram",
            "@_jignesh_734",
            R.drawable.ic_inf_instagram,
            ContextCompat.getColor(ctx, R.color.inf_social_instagram),
            InfinityBranding.URL_INSTAGRAM
        ).apply { layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(8)) })

        socialRow.addView(makeSocialButton(
            ctx,
            "Discord Community",
            "Official Server",
            R.drawable.ic_inf_discord,
            ContextCompat.getColor(ctx, R.color.inf_social_discord),
            InfinityBranding.URL_DISCORD
        ).apply { layoutParams = InfinityUi.marginLp(width = 0, weight = 1f) })
        socialCard.addView(socialRow)
        root.addView(socialCard)

        // Two-column row: Compatibility + Updates
        val midRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(bottom = dp(12))
        }

        val compatCard = InfinityUi.makeCard(ctx).apply {
            layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(10))
        }
        compatCard.addView(InfinityUi.makeSectionHeader(ctx, "Minecraft Compatibility", "Supported versions & device targets"))
        compatCard.addView(TextView(ctx).apply {
            text = InfinityBranding.MINECRAFT_COMPAT_INFO
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 11f))
            setLineSpacing(dp(3).toFloat(), 1f)
            layoutParams = InfinityUi.marginLp(top = dp(7))
        })
        midRow.addView(compatCard)

        val updCard = InfinityUi.makeCard(ctx).apply {
            layoutParams = InfinityUi.marginLp(width = 0, weight = 1f)
        }
        updCard.addView(InfinityUi.makeSectionHeader(ctx, "Launcher Updates", "Checks GitHub Releases API"))
        val statusTv = TextView(ctx).apply {
            text = "Installed: v${InfinityBranding.SEMVER}. Tap below to query official releases."
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 11f))
            layoutParams = InfinityUi.marginLp(top = dp(7), bottom = dp(10))
        }
        updateStatusView = statusTv
        updCard.addView(statusTv)

        val updBtns = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        updBtns.addView(InfinityUi.makePrimaryButton(ctx, "Check for Updates") {
            runUpdateCheck(ctx)
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(8)) })

        val relBtn = InfinityUi.makeSecondaryButton(ctx, "Open GitHub Releases") {
            InfinityBranding.openExternalLink(ctx, latestReleaseUrl, "GitHub Releases")
        }
        openReleaseBtn = relBtn
        updBtns.addView(relBtn)
        updCard.addView(updBtns)
        midRow.addView(updCard)
        root.addView(midRow)

        // Credits & Open-Source Licenses Card
        val licCard = InfinityUi.makeCard(ctx).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        val licHeader = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        licHeader.addView(InfinityUi.makeSectionHeader(
            ctx,
            "Credits & Open-Source Licenses",
            "Infinity Launcher is licensed under GNU LGPL-3.0 and builds on the PojavLauncher / MojoLauncher Android runtime ecosystem."
        ).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        licHeader.addView(InfinityUi.makeSecondaryButton(ctx, "Source Repo") {
            InfinityBranding.openExternalLink(ctx, InfinityBranding.URL_GITHUB, "GitHub Repository")
        })
        licCard.addView(licHeader)

        for (entry in InfinityBranding.OPEN_SOURCE_LICENSES) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
                setOnClickListener {
                    InfinityUi.clickFeedback(it)
                    AlertDialog.Builder(ctx)
                        .setTitle(entry.name)
                        .setMessage("Author: ${entry.author}\nLicense: ${entry.license}\nURL: ${entry.url}")
                        .setPositiveButton("Open URL") { _, _ ->
                            InfinityBranding.openExternalLink(ctx, entry.url, entry.name)
                        }
                        .setNegativeButton("Close", null)
                        .show()
                }
            }
            val left = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            left.addView(TextView(ctx).apply {
                text = entry.name
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 11.5f))
                setTypeface(null, Typeface.BOLD)
            })
            left.addView(TextView(ctx).apply {
                text = entry.author
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 10f))
            })
            row.addView(left)
            row.addView(InfinityUi.makeBadge(ctx, entry.license, ContextCompat.getColor(ctx, R.color.inf_text_secondary)))
            licCard.addView(row)
            licCard.addView(View(ctx).apply {
                setBackgroundColor(ContextCompat.getColor(ctx, R.color.inf_border_subtle))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
            })
        }
        root.addView(licCard)

        // Mojang / Microsoft Disclaimer
        root.addView(TextView(ctx).apply {
            text = InfinityBranding.MOJANG_DISCLAIMER
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 9.5f))
            setPadding(dp(8), dp(6), dp(8), dp(4))
        })

        InfinityUi.attachFooter(ctx, root)
        return root
    }

    private fun makeSocialButton(
        ctx: android.content.Context,
        title: String,
        subtitle: String,
        @DrawableRes iconRes: Int,
        @ColorInt brandColor: Int,
        url: String
    ): LinearLayout {
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            background = InfinityUi.roundedBg(
                InfinityUi.alphaColor(brandColor, 40),
                dp(10).toFloat(),
                InfinityUi.alphaColor(brandColor, 165),
                dp(1)
            )
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener {
                InfinityUi.clickFeedback(it)
                InfinityBranding.openExternalLink(ctx, url, title)
            }
            addView(ImageView(ctx).apply {
                setImageResource(iconRes)
                setColorFilter(Color.WHITE)
                background = InfinityUi.roundedBg(brandColor, dp(7).toFloat())
                setPadding(dp(6), dp(6), dp(6), dp(6))
                layoutParams = InfinityUi.marginLp(width = dp(32), height = dp(32), right = dp(10))
            })
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            col.addView(TextView(ctx).apply {
                text = title
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 11.5f))
                setTypeface(null, Typeface.BOLD)
            })
            col.addView(TextView(ctx).apply {
                text = subtitle
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 9.5f))
            })
            addView(col)
        }
    }

    private fun runUpdateCheck(ctx: android.content.Context) {
        updateStatusView?.text = "Contacting GitHub Releases API…"
        lifecycleScope.launch {
            val res = InfinityBranding.checkForUpdates()
            if (!isAdded) return@launch
            latestReleaseUrl = res.downloadUrl ?: InfinityBranding.URL_RELEASES_PAGE
            val notesSnippet = res.releaseNotes?.take(220)?.takeIf { it.isNotBlank() }?.let { "\n\n$it" } ?: ""
            updateStatusView?.text = res.message + notesSnippet
            updateStatusView?.setTextColor(
                when {
                    !res.success -> ContextCompat.getColor(ctx, R.color.inf_warning)
                    res.updateAvailable -> ContextCompat.getColor(ctx, R.color.inf_success)
                    else -> ContextCompat.getColor(ctx, R.color.inf_accent_glow)
                }
            )
            if (res.updateAvailable) {
                InfinityToast.success(ctx, res.message)
            } else {
                InfinityToast.info(ctx, res.message)
            }
        }
    }
}
