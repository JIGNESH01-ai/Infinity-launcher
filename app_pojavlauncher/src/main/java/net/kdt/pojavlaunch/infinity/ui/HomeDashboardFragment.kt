package net.kdt.pojavlaunch.infinity.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.kdt.mcgui.ProgressLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.kdt.pojavlaunch.LauncherActivity
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.authenticator.AuthType
import net.kdt.pojavlaunch.authenticator.accounts.Account
import net.kdt.pojavlaunch.authenticator.accounts.Accounts
import net.kdt.pojavlaunch.extra.ExtraConstants
import net.kdt.pojavlaunch.extra.ExtraCore
import net.kdt.pojavlaunch.infinity.core.AccountStore
import net.kdt.pojavlaunch.infinity.core.DownloadCenterManager
import net.kdt.pojavlaunch.infinity.core.InfinityBranding
import net.kdt.pojavlaunch.infinity.core.InfinityDesignStore
import net.kdt.pojavlaunch.infinity.core.InfinityPrefs
import net.kdt.pojavlaunch.infinity.core.InfinityToast
import net.kdt.pojavlaunch.infinity.core.InfinityUi
import net.kdt.pojavlaunch.infinity.core.PlaytimeTracker
import net.kdt.pojavlaunch.infinity.core.SkinManager
import net.kdt.pojavlaunch.infinity.core.SkinRenderer3DView
import net.kdt.pojavlaunch.infinity.core.SystemMetricsMonitor
import net.kdt.pojavlaunch.instances.Instance
import net.kdt.pojavlaunch.instances.Instances
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import net.kdt.pojavlaunch.tasks.MoJsonExtras
import net.kdt.pojavlaunch.utils.jre.GameRunner
import java.io.File
import kotlin.math.abs

/**
 * Clean, spacious, premium Minecraft landscape Home Screen.
 * Shows only:
 *  - Large interactive 3D Minecraft character in the center
 *  - Full-bleed Minecraft biome / custom / animated background (hosted by LauncherActivity)
 *  - Character name near the top
 *  - Selected account pill
 *  - Selected Minecraft version & mod loader pill
 *  - Large prominent PLAY button
 * Plus any optional user-enabled Widgets / Custom Buttons from Customize Launcher,
 * and a live drag-and-drop Layout Editor overlay mode with Undo/Redo & resize controls.
 */
open class HomeDashboardFragment : Fragment() {
    companion object {
        const val TAG = "HomeDashboardFragment"
        const val ARG_EDIT_LAYOUT = "arg_edit_layout"
    }

    private lateinit var canvasRoot: FrameLayout
    private lateinit var guideView: EditorGuideOverlay
    private lateinit var editorBarHost: FrameLayout
    private var skinView: SkinRenderer3DView? = null

    private var layoutEditMode: Boolean = false
    private var selectedTargetKind: String = "EL" // EL, WIDGET, BTN
    private var selectedTargetId: String = InfinityDesignStore.EL_PLAY_BTN

    private var cachedSkinBitmap: Bitmap? = null
    private var cachedSkinSlim: Boolean = false
    private var cachedCapeBitmap: Bitmap? = null
    private var cachedSkinAccountKey: String? = null

    private val widgetValueViews = LinkedHashMap<String, TextView>()
    private val uiHandler = Handler(Looper.getMainLooper())
    private var metricsActive = false

    private val metricsTicker = object : Runnable {
        override fun run() {
            if (!metricsActive || !isAdded) return
            updateLiveWidgetValues()
            uiHandler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        layoutEditMode = arguments?.getBoolean(ARG_EDIT_LAYOUT, false) ?: false
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        val outer = FrameLayout(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.TRANSPARENT)
        }

        // Subtle atmospheric top/bottom vignette so floating text stays crisp over any biome
        val vignette = View(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.argb(95, 4, 7, 14),
                    Color.TRANSPARENT,
                    Color.TRANSPARENT,
                    Color.argb(150, 4, 7, 14)
                )
            )
        }
        outer.addView(vignette)

        guideView = EditorGuideOverlay(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            visibility = View.GONE
        }
        outer.addView(guideView)

        canvasRoot = FrameLayout(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            clipChildren = false
            clipToPadding = false
        }
        outer.addView(canvasRoot)

        editorBarHost = FrameLayout(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            )
            visibility = View.GONE
        }
        outer.addView(editorBarHost)

        canvasRoot.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if ((r - l) != (or - ol) || (b - t) != (ob - ot)) {
                canvasRoot.post { if (isAdded) renderCanvas() }
            }
        }

        return outer
    }

    override fun onResume() {
        super.onResume()
        skinView?.setPaused(false)
        renderCanvas()
        loadActiveCharacterSkin()
        startMetricsIfNeeded()
    }

    override fun onPause() {
        super.onPause()
        skinView?.setPaused(true)
        stopMetrics()
    }

    override fun onDestroyView() {
        stopMetrics()
        skinView = null
        super.onDestroyView()
    }

    fun setLayoutEditMode(enabled: Boolean) {
        layoutEditMode = enabled
        if (isAdded) renderCanvas()
    }

    private fun startMetricsIfNeeded() {
        val hasLiveWidgets = InfinityDesignStore.active().widgets.any { it.visible }
        if (hasLiveWidgets) {
            if (!metricsActive) {
                metricsActive = true
                if (InfinityDesignStore.active().widgets.any { it.visible && it.type == InfinityDesignStore.WidgetType.FPS_MONITOR.id }) {
                    SystemMetricsMonitor.startFps(this)
                }
                uiHandler.post(metricsTicker)
            }
        } else {
            stopMetrics()
        }
    }

    private fun stopMetrics() {
        metricsActive = false
        uiHandler.removeCallbacks(metricsTicker)
        SystemMetricsMonitor.stopFps(this)
    }

    private fun loadActiveCharacterSkin() {
        val acc = runCatching { Accounts.getCurrent() }.getOrNull()
        val metaSnap = acc?.let { runCatching { AccountStore.getMeta(it) }.getOrNull() }
        val key = "${acc?.username ?: "Steve"}|${acc?.getSaveFileName() ?: ""}|${metaSnap?.skinPreset ?: ""}|${metaSnap?.customSkinPath ?: ""}|${metaSnap?.skinModel ?: ""}"
        if (key == cachedSkinAccountKey && cachedSkinBitmap != null && !cachedSkinBitmap!!.isRecycled) {
            skinView?.setSkin(cachedSkinBitmap, cachedSkinSlim)
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val triple = withContext(Dispatchers.IO) {
                var bmp: Bitmap? = null
                var slim = false
                if (acc != null) {
                    val meta = AccountStore.getMeta(acc)
                    slim = meta.skinModel.equals("slim", true)
                    val customPath = meta.customSkinPath
                    if (!customPath.isNullOrBlank() && File(customPath).isFile) {
                        bmp = BitmapFactory.decodeFile(customPath)
                    }
                    if (bmp == null) {
                        val saved = SkinManager.loadIndex()
                        val matched = saved.firstOrNull {
                            it.id == meta.skinPreset || it.name.equals(acc.username, true)
                        }
                        if (matched != null) {
                            val sf = SkinManager.skinFile(matched)
                            if (sf.isFile) {
                                bmp = BitmapFactory.decodeFile(sf.absolutePath)
                                slim = matched.model.equals("slim", true)
                            }
                        }
                    }
                    if (bmp == null) {
                        when {
                            meta.skinPreset.equals("alex", true) -> {
                                bmp = SkinManager.generateAlexSkinBitmap()
                                slim = true
                            }
                            meta.skinPreset.equals("infinity", true) -> {
                                bmp = SkinManager.generateInfinitySkinBitmap()
                                slim = false
                            }
                            else -> {
                                val localSkin = File(SkinManager.skinsDir(), "active_${acc.username}.png")
                                if (localSkin.isFile) bmp = BitmapFactory.decodeFile(localSkin.absolutePath)
                            }
                        }
                    }
                }
                if (bmp == null) {
                    bmp = SkinManager.generateInfinitySkinBitmap()
                    slim = false
                }
                val cape = runCatching { SkinManager.generateInfinityCapeBitmap() }.getOrNull()
                Triple(bmp, slim, cape)
            }
            if (!isAdded) return@launch
            cachedSkinAccountKey = key
            cachedSkinBitmap = triple.first
            cachedSkinSlim = triple.second
            cachedCapeBitmap = triple.third
            skinView?.setSkin(triple.first, triple.second)
            skinView?.setCape(triple.third, false)
        }
    }

    private fun renderCanvas() {
        val ctx = context ?: return
        val cw = canvasRoot.width
        val ch = canvasRoot.height
        if (cw <= 0 || ch <= 0) {
            canvasRoot.post { if (isAdded && canvasRoot.width > 0) renderCanvas() }
            return
        }

        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val design = InfinityDesignStore.active()
        val theme = design.theme
        val anim = design.animation
        val tf = InfinityDesignStore.resolveTypeface()

        val allInstances = runCatching {
            Instances.loadDisplay()
            Instances.loadAllInstances()
        }.getOrDefault(emptyList())
        val selectedInstance = runCatching { Instances.loadSelectedInstance() }.getOrNull()
            ?: allInstances.firstOrNull()
        val currentAccount = runCatching { Accounts.getCurrent() }.getOrNull()

        val rawVer = selectedInstance?.versionId ?: Instance.VERSION_LATEST_RELEASE
        val resolvedVer = runCatching { MoJsonExtras.normalizeVersionId(rawVer) }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: rawVer
        val loader = InfinityUi.detectLoaderFromVersionId(resolvedVer)
        val profileName = selectedInstance?.name?.takeIf { it.isNotBlank() } ?: "Minecraft $resolvedVer"

        canvasRoot.removeAllViews()
        widgetValueViews.clear()
        guideView.visibility = if (layoutEditMode) View.VISIBLE else View.GONE

        // Helper to place a view centered at (xPct, yPct) with clamped margins
        fun placeBox(
            view: View,
            xPct: Float,
            yPct: Float,
            wDp: Int,
            hDp: Int,
            scale: Float = 1f,
            align: String = "CENTER",
            kind: String,
            id: String,
            locked: Boolean,
            onMoved: (Float, Float) -> Unit
        ) {
            val pw = dp(wDp).coerceIn(dp(44), (cw * 0.92f).toInt())
            val ph = dp(hDp).coerceIn(dp(28), (ch * 0.85f).toInt())
            val left = when (align) {
                "LEFT" -> (xPct * cw - pw * 0.5f)
                "RIGHT" -> (xPct * cw - pw * 0.5f)
                else -> (xPct * cw - pw * 0.5f)
            }.toInt().coerceIn(dp(4), (cw - pw - dp(4)).coerceAtLeast(dp(4)))
            val top = (yPct * ch - ph * 0.5f)
                .toInt()
                .coerceIn(if (layoutEditMode) dp(48) else dp(4), (ch - ph - dp(4)).coerceAtLeast(dp(4)))

            val container = FrameLayout(ctx).apply {
                layoutParams = FrameLayout.LayoutParams(pw, ph).apply {
                    leftMargin = left
                    topMargin = top
                }
                scaleX = scale
                scaleY = scale
                clipChildren = false
                clipToPadding = false
            }
            view.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            container.addView(view)

            if (layoutEditMode) {
                val isSelected = selectedTargetKind == kind && selectedTargetId == id
                val handleOverlay = View(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(10).toFloat()
                        setColor(if (isSelected) InfinityUi.alphaColor(theme.accentColor, 40) else Color.argb(24, 255, 255, 255))
                        setStroke(
                            dp(if (isSelected) 2 else 1),
                            if (locked) Color.parseColor("#F59E0B")
                            else if (isSelected) theme.accentGlowColor
                            else Color.argb(145, 255, 255, 255),
                            dp(6).toFloat(),
                            dp(4).toFloat()
                        )
                    }
                }
                attachDragBehavior(handleOverlay, container, cw, ch, locked, kind, id, onMoved)
                container.addView(handleOverlay)
            }
            canvasRoot.addView(container)
        }

        // 1. LARGE 3D MINECRAFT CHARACTER (CENTER)
        val elChar = design.element(InfinityDesignStore.EL_CHAR_3D)
        if (elChar.visible || layoutEditMode) {
            val sView = SkinRenderer3DView(ctx).apply {
                setShowPedestal(false)
                setGlowColor(theme.accentColor)
                val style = if (anim.enabled) anim.characterAnim else "STATIC"
                setAnimationStyle(style, anim.speedMultiplier)
                setTouchInteractive(!layoutEditMode)
                setZoom(1.14f)
                cachedSkinBitmap?.let { if (!it.isRecycled) setSkin(it, cachedSkinSlim) }
                alpha = if (!elChar.visible) 0.25f else 1f
            }
            skinView = sView
            placeBox(
                sView, elChar.xPct, elChar.yPct, elChar.wDp, elChar.hDp,
                elChar.scale, elChar.align, "EL", elChar.id, elChar.locked
            ) { nx, ny ->
                InfinityDesignStore.updateActive(ctx, recordUndo = true) { d ->
                    d.element(elChar.id).apply { xPct = nx; yPct = ny }
                }
            }
        }

        // 2. CHARACTER NAME NEAR THE TOP
        val elName = design.element(InfinityDesignStore.EL_CHAR_NAME)
        if (elName.visible || layoutEditMode) {
            val isOnline = currentAccount != null && !currentAccount.isLocal()
            val dotColor = when {
                currentAccount == null -> Color.parseColor("#94A3B8")
                currentAccount.authType == AuthType.MICROSOFT && isOnline -> Color.parseColor("#22C55E")
                isOnline -> theme.accentGlowColor
                else -> Color.parseColor("#F59E0B")
            }
            val namePill = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = when (elName.align) {
                    "LEFT" -> Gravity.CENTER_VERTICAL or Gravity.START
                    "RIGHT" -> Gravity.CENTER_VERTICAL or Gravity.END
                    else -> Gravity.CENTER
                }
                setPadding(dp(elName.paddingDp + 10), dp(4), dp(elName.paddingDp + 10), dp(4))
                background = InfinityUi.roundedBg(
                    Color.argb(128, Color.red(theme.bgColor), Color.green(theme.bgColor), Color.blue(theme.bgColor)),
                    dp(20).toFloat(),
                    InfinityUi.alphaColor(theme.borderColor, 130),
                    dp(1)
                )
                alpha = if (!elName.visible) 0.25f else 1f
                isClickable = !layoutEditMode
                setOnClickListener {
                    InfinityUi.clickFeedback(it)
                    navigate(InfinityNav.SKINS)
                }
            }
            namePill.addView(View(ctx).apply {
                layoutParams = InfinityUi.marginLp(width = dp(8), height = dp(8), right = dp(8))
                background = InfinityUi.roundedBg(dotColor, dp(4).toFloat())
            })
            namePill.addView(TextView(ctx).apply {
                text = currentAccount?.username ?: "Steve"
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                letterSpacing = 0.04f
                setTextColor(theme.textPrimaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 16f))
                setTypeface(tf, Typeface.BOLD)
                setShadowLayer(6f, 0f, 2f, Color.argb(170, 0, 0, 0))
            })
            placeBox(
                namePill, elName.xPct, elName.yPct, elName.wDp, elName.hDp,
                elName.scale, elName.align, "EL", elName.id, elName.locked
            ) { nx, ny ->
                InfinityDesignStore.updateActive(ctx, recordUndo = true) { d ->
                    d.element(elName.id).apply { xPct = nx; yPct = ny }
                }
            }
        }

        // 3. SELECTED ACCOUNT PILL
        val elAcc = design.element(InfinityDesignStore.EL_ACCOUNT_PILL)
        if (elAcc.visible || layoutEditMode) {
            val accPill = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(elAcc.paddingDp + 2), dp(6), dp(elAcc.paddingDp + 4), dp(6))
                background = InfinityUi.roundedBg(
                    InfinityUi.alphaColor(theme.cardColor, 205),
                    dp(theme.buttonRadiusDp).toFloat(),
                    InfinityUi.alphaColor(theme.borderColor, 175),
                    dp(1)
                )
                alpha = if (!elAcc.visible) 0.25f else 1f
                isClickable = !layoutEditMode
                InfinityUi.applyHoverEffect(this)
                setOnClickListener {
                    InfinityUi.clickFeedback(it)
                    showQuickAccountPicker()
                }
            }
            accPill.addView(ImageView(ctx).apply {
                layoutParams = InfinityUi.marginLp(width = dp(28), height = dp(28), right = dp(8))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(AccountStore.getAvatarBitmap(currentAccount))
            })
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(ctx).apply {
                text = currentAccount?.username ?: "Add Account"
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(theme.textPrimaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 11.5f))
                setTypeface(tf, Typeface.BOLD)
            })
            col.addView(TextView(ctx).apply {
                text = when {
                    currentAccount == null -> "Tap to sign in"
                    currentAccount.authType == AuthType.MICROSOFT && !currentAccount.isLocal() -> "Microsoft"
                    currentAccount.authType == AuthType.ELY_BY && !currentAccount.isLocal() -> "Ely.by"
                    else -> "Offline Account"
                }
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(theme.textSecondaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 9.5f))
                typeface = tf
            })
            accPill.addView(col)
            placeBox(
                accPill, elAcc.xPct, elAcc.yPct, elAcc.wDp, elAcc.hDp,
                elAcc.scale, elAcc.align, "EL", elAcc.id, elAcc.locked
            ) { nx, ny ->
                InfinityDesignStore.updateActive(ctx, recordUndo = true) { d ->
                    d.element(elAcc.id).apply { xPct = nx; yPct = ny }
                }
            }
        }

        // 4. LARGE PROMINENT PLAY BUTTON
        val elPlay = design.element(InfinityDesignStore.EL_PLAY_BTN)
        if (elPlay.visible || layoutEditMode) {
            val playBtn = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                elevation = dp(8).toFloat()
                setPadding(dp(elPlay.paddingDp + 6), dp(8), dp(elPlay.paddingDp + 6), dp(8))
                background = InfinityUi.gradientBg(
                    theme.playButtonColor,
                    theme.playButtonEndColor,
                    dp(theme.buttonRadiusDp + 2).toFloat(),
                    InfinityUi.alphaColor(Color.WHITE, 95),
                    dp(1)
                )
                alpha = if (!elPlay.visible) 0.25f else 1f
                isClickable = !layoutEditMode
                isFocusable = !layoutEditMode
                InfinityUi.applyHoverEffect(this)
                setOnClickListener {
                    InfinityUi.clickFeedback(it)
                    if (theme.customLaunchSoundPath.isNotBlank()) {
                        InfinityDesignStore.playCustomSoundIfSet(theme.customLaunchSoundPath)
                    }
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
                letterSpacing = 0.16f
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 17f))
                setTypeface(tf, Typeface.BOLD)
            })
            if (anim.enabled && anim.buttonAnim == "BOUNCE" && !layoutEditMode) {
                playBtn.animate().scaleX(1.02f).scaleY(1.02f).setDuration(900L).withEndAction {
                    if (playBtn.isAttachedToWindow) playBtn.animate().scaleX(1f).scaleY(1f).setDuration(900L).start()
                }.start()
            }
            placeBox(
                playBtn, elPlay.xPct, elPlay.yPct, elPlay.wDp, elPlay.hDp,
                elPlay.scale, elPlay.align, "EL", elPlay.id, elPlay.locked
            ) { nx, ny ->
                InfinityDesignStore.updateActive(ctx, recordUndo = true) { d ->
                    d.element(elPlay.id).apply { xPct = nx; yPct = ny }
                }
            }
        }

        // 5. SELECTED MINECRAFT VERSION & MOD LOADER PILL
        val elVer = design.element(InfinityDesignStore.EL_VERSION_PILL)
        if (elVer.visible || layoutEditMode) {
            val verPill = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(elVer.paddingDp + 4), dp(6), dp(elVer.paddingDp + 4), dp(6))
                background = InfinityUi.roundedBg(
                    InfinityUi.alphaColor(theme.cardColor, 205),
                    dp(theme.buttonRadiusDp).toFloat(),
                    InfinityUi.alphaColor(theme.borderColor, 175),
                    dp(1)
                )
                alpha = if (!elVer.visible) 0.25f else 1f
                isClickable = !layoutEditMode
                InfinityUi.applyHoverEffect(this)
                setOnClickListener {
                    InfinityUi.clickFeedback(it)
                    showQuickProfilePicker(allInstances, selectedInstance)
                }
            }
            val vCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            vCol.addView(TextView(ctx).apply {
                text = profileName
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(theme.textPrimaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 11.5f))
                setTypeface(tf, Typeface.BOLD)
            })
            vCol.addView(TextView(ctx).apply {
                text = "MC $resolvedVer  •  $loader"
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(theme.accentGlowColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 9.5f))
                setTypeface(tf, Typeface.BOLD)
            })
            verPill.addView(vCol)
            verPill.addView(TextView(ctx).apply {
                text = "▾"
                setTextColor(theme.textSecondaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(dp(4), 0, 0, 0)
            })
            placeBox(
                verPill, elVer.xPct, elVer.yPct, elVer.wDp, elVer.hDp,
                elVer.scale, elVer.align, "EL", elVer.id, elVer.locked
            ) { nx, ny ->
                InfinityDesignStore.updateActive(ctx, recordUndo = true) { d ->
                    d.element(elVer.id).apply { xPct = nx; yPct = ny }
                }
            }
        }

        // 6. OPTIONAL USER-ENABLED WIDGETS (default hidden so Home stays clean!)
        for (w in design.widgets) {
            if (!w.visible) continue
            val wType = InfinityDesignStore.WidgetType.fromId(w.type) ?: continue
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(5), dp(10), dp(5))
                background = InfinityUi.roundedBg(
                    InfinityUi.alphaColor(theme.cardColor, w.bgAlpha),
                    dp(theme.cardRadiusDp.coerceAtMost(14)).toFloat(),
                    InfinityUi.alphaColor(theme.borderColor, 170),
                    dp(1)
                )
            }
            card.addView(TextView(ctx).apply {
                text = wType.label.uppercase()
                letterSpacing = 0.06f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(theme.textSecondaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f)
                setTypeface(tf, Typeface.BOLD)
            })
            val valTv = TextView(ctx).apply {
                text = "…"
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(theme.textPrimaryColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 11.5f))
                setTypeface(tf, Typeface.BOLD)
            }
            card.addView(valTv)
            widgetValueViews[w.id] = valTv

            placeBox(
                card, w.xPct, w.yPct, w.wDp, w.hDp,
                1f, "CENTER", "WIDGET", w.id, w.locked
            ) { nx, ny ->
                InfinityDesignStore.updateActive(ctx, recordUndo = true) { d ->
                    d.widgets.firstOrNull { it.id == w.id }?.apply { xPct = nx; yPct = ny }
                }
            }
        }
        if (widgetValueViews.isNotEmpty()) updateLiveWidgetValues()

        // 7. OPTIONAL USER-CREATED CUSTOM BUTTONS
        for (cb in design.customButtons) {
            if (!cb.visible && !layoutEditMode) continue
            val radiusPx = when (cb.shape) {
                "PILL" -> dp(cb.hDp).toFloat()
                "SQUARE" -> dp(2).toFloat()
                else -> dp(theme.buttonRadiusDp).toFloat()
            }
            val btn = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(5), dp(10), dp(5))
                background = InfinityUi.roundedBg(
                    cb.bgColor,
                    radiusPx,
                    InfinityUi.alphaColor(theme.accentGlowColor, 110),
                    dp(1)
                )
                alpha = if (!cb.visible) 0.25f else 1f
                isClickable = !layoutEditMode
                InfinityUi.applyHoverEffect(this)
                setOnClickListener {
                    InfinityUi.clickFeedback(it)
                    executeCustomButtonAction(cb, selectedInstance)
                }
            }
            val iconView = ImageView(ctx).apply {
                layoutParams = InfinityUi.marginLp(width = dp(16), height = dp(16), right = dp(6))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            if (cb.customIconPath.isNotBlank() && File(cb.customIconPath).isFile) {
                runCatching { BitmapFactory.decodeFile(cb.customIconPath) }.getOrNull()?.let {
                    iconView.setImageBitmap(it)
                } ?: run {
                    iconView.setImageResource(InfinityNav.iconForKey(cb.iconKey))
                    iconView.setColorFilter(cb.textColor)
                }
            } else {
                iconView.setImageResource(InfinityNav.iconForKey(cb.iconKey))
                iconView.setColorFilter(cb.textColor)
            }
            btn.addView(iconView)
            btn.addView(TextView(ctx).apply {
                text = cb.label
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(cb.textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 11f))
                setTypeface(tf, Typeface.BOLD)
            })
            placeBox(
                btn, cb.xPct, cb.yPct, cb.wDp, cb.hDp,
                1f, "CENTER", "BTN", cb.id, cb.locked
            ) { nx, ny ->
                InfinityDesignStore.updateActive(ctx, recordUndo = true) { d ->
                    d.customButtons.firstOrNull { it.id == cb.id }?.apply { xPct = nx; yPct = ny }
                }
            }
        }

        renderEditorToolbar()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragBehavior(
        handle: View,
        target: FrameLayout,
        canvasW: Int,
        canvasH: Int,
        locked: Boolean,
        kind: String,
        id: String,
        onMoved: (Float, Float) -> Unit
    ) {
        var downRawX = 0f
        var downRawY = 0f
        var startLeft = 0
        var startTop = 0
        var moved = false

        handle.setOnTouchListener { _, ev ->
            val lp = target.layoutParams as FrameLayout.LayoutParams
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    startLeft = lp.leftMargin
                    startTop = lp.topMargin
                    moved = false
                    selectedTargetKind = kind
                    selectedTargetId = id
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (locked) return@setOnTouchListener true
                    val dx = ev.rawX - downRawX
                    val dy = ev.rawY - downRawY
                    if (abs(dx) > 4f || abs(dy) > 4f) moved = true
                    var newLeft = (startLeft + dx).toInt().coerceIn(0, (canvasW - lp.width).coerceAtLeast(0))
                    var newTop = (startTop + dy).toInt().coerceIn(0, (canvasH - lp.height).coerceAtLeast(0))
                    // Gentle center snap guide
                    val cx = newLeft + lp.width * 0.5f
                    val cy = newTop + lp.height * 0.5f
                    if (abs(cx - canvasW * 0.5f) < 14f) newLeft = ((canvasW - lp.width) * 0.5f).toInt()
                    if (abs(cy - canvasH * 0.5f) < 14f) newTop = ((canvasH - lp.height) * 0.5f).toInt()
                    lp.leftMargin = newLeft
                    lp.topMargin = newTop
                    target.layoutParams = lp
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (moved && !locked) {
                        val xPct = ((lp.leftMargin + lp.width * 0.5f) / canvasW.toFloat()).coerceIn(0.05f, 0.95f)
                        val yPct = ((lp.topMargin + lp.height * 0.5f) / canvasH.toFloat()).coerceIn(0.05f, 0.95f)
                        onMoved(xPct, yPct)
                    }
                    renderCanvas()
                    true
                }
                else -> false
            }
        }
    }

    private fun renderEditorToolbar() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        if (!layoutEditMode) {
            editorBarHost.visibility = View.GONE
            editorBarHost.removeAllViews()
            return
        }
        editorBarHost.visibility = View.VISIBLE
        editorBarHost.removeAllViews()

        val d = InfinityDesignStore.active()
        val label = when (selectedTargetKind) {
            "WIDGET" -> d.widgets.firstOrNull { it.id == selectedTargetId }?.let {
                InfinityDesignStore.WidgetType.fromId(it.type)?.label
            } ?: "Widget"
            "BTN" -> d.customButtons.firstOrNull { it.id == selectedTargetId }?.label ?: "Button"
            else -> d.element(selectedTargetId).label
        }
        val isLocked = when (selectedTargetKind) {
            "WIDGET" -> d.widgets.firstOrNull { it.id == selectedTargetId }?.locked ?: false
            "BTN" -> d.customButtons.firstOrNull { it.id == selectedTargetId }?.locked ?: false
            else -> d.element(selectedTargetId).locked
        }
        val isVis = when (selectedTargetKind) {
            "WIDGET" -> d.widgets.firstOrNull { it.id == selectedTargetId }?.visible ?: true
            "BTN" -> d.customButtons.firstOrNull { it.id == selectedTargetId }?.visible ?: true
            else -> d.element(selectedTargetId).visible
        }

        val hsv = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.argb(235, 10, 14, 24))
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun toolBtn(txt: String, active: Boolean = false, onClick: () -> Unit) {
            row.addView(InfinityUi.makeChip(ctx, txt, active, onClick).apply {
                setPadding(dp(9), dp(4), dp(9), dp(4))
                layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5))
            })
        }

        row.addView(TextView(ctx).apply {
            text = "EDIT: $label"
            setTextColor(d.theme.accentGlowColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(4), 0, dp(10), 0)
        })

        fun resizeSelected(dw: Int, dh: Int) {
            InfinityDesignStore.updateActive(ctx, true) { st ->
                when (selectedTargetKind) {
                    "WIDGET" -> st.widgets.firstOrNull { it.id == selectedTargetId }?.let {
                        if (!it.locked) { it.wDp = (it.wDp + dw).coerceIn(76, 300); it.hDp = (it.hDp + dh).coerceIn(32, 120) }
                    }
                    "BTN" -> st.customButtons.firstOrNull { it.id == selectedTargetId }?.let {
                        if (!it.locked) { it.wDp = (it.wDp + dw).coerceIn(44, 280); it.hDp = (it.hDp + dh).coerceIn(28, 96) }
                    }
                    else -> st.element(selectedTargetId).let {
                        if (!it.locked) { it.wDp = (it.wDp + dw).coerceIn(60, 440); it.hDp = (it.hDp + dh).coerceIn(30, 380) }
                    }
                }
            }
            renderCanvas()
        }

        toolBtn("W−") { resizeSelected(-16, 0) }
        toolBtn("W+") { resizeSelected(16, 0) }
        toolBtn("H−") { resizeSelected(0, -10) }
        toolBtn("H+") { resizeSelected(0, 10) }
        toolBtn("Center X") {
            InfinityDesignStore.updateActive(ctx, true) { st ->
                when (selectedTargetKind) {
                    "WIDGET" -> st.widgets.firstOrNull { it.id == selectedTargetId }?.let { if (!it.locked) it.xPct = 0.5f }
                    "BTN" -> st.customButtons.firstOrNull { it.id == selectedTargetId }?.let { if (!it.locked) it.xPct = 0.5f }
                    else -> st.element(selectedTargetId).let { if (!it.locked) it.xPct = 0.5f }
                }
            }
            renderCanvas()
        }
        toolBtn(if (isLocked) "Unlock" else "Lock", isLocked) {
            InfinityDesignStore.updateActive(ctx, true) { st ->
                when (selectedTargetKind) {
                    "WIDGET" -> st.widgets.firstOrNull { it.id == selectedTargetId }?.let { it.locked = !it.locked }
                    "BTN" -> st.customButtons.firstOrNull { it.id == selectedTargetId }?.let { it.locked = !it.locked }
                    else -> st.element(selectedTargetId).let { it.locked = !it.locked }
                }
            }
            renderCanvas()
        }
        toolBtn(if (isVis) "Hide" else "Show", !isVis) {
            InfinityDesignStore.updateActive(ctx, true) { st ->
                when (selectedTargetKind) {
                    "WIDGET" -> st.widgets.firstOrNull { it.id == selectedTargetId }?.let { it.visible = !it.visible }
                    "BTN" -> st.customButtons.firstOrNull { it.id == selectedTargetId }?.let { it.visible = !it.visible }
                    else -> st.element(selectedTargetId).let { it.visible = !it.visible }
                }
            }
            renderCanvas()
        }
        toolBtn("Undo") {
            if (InfinityDesignStore.undo(ctx)) renderCanvas() else InfinityToast.info(ctx, "Nothing to undo.")
        }
        toolBtn("Redo") {
            if (InfinityDesignStore.redo(ctx)) renderCanvas() else InfinityToast.info(ctx, "Nothing to redo.")
        }
        toolBtn("Reset") {
            InfinityDesignStore.restoreDefaultLayout(ctx)
            InfinityToast.success(ctx, "Default Home layout restored.")
            renderCanvas()
        }
        row.addView(InfinityUi.makePrimaryButton(ctx, "Done") {
            layoutEditMode = false
            InfinityToast.success(ctx, "Home layout saved.")
            renderCanvas()
        }.apply {
            setPadding(dp(12), dp(3), dp(12), dp(3))
            minHeight = dp(28); minimumHeight = dp(28)
        })
        hsv.addView(row)
        editorBarHost.addView(hsv)
    }

    private fun updateLiveWidgetValues() {
        val ctx = context ?: return
        if (widgetValueViews.isEmpty()) return
        val design = InfinityDesignStore.active()
        val snap = SystemMetricsMonitor.readSnapshot(ctx)
        val sel = runCatching { Instances.loadSelectedInstance() }.getOrNull()
        val acc = runCatching { Accounts.getCurrent() }.getOrNull()
        val qActive = DownloadCenterManager.snapshot().count {
            it.status == DownloadCenterManager.Status.DOWNLOADING || it.status == DownloadCenterManager.Status.QUEUED
        } + ProgressKeeper.getTaskCount()

        for (w in design.widgets) {
            val tv = widgetValueViews[w.id] ?: continue
            tv.text = when (w.type) {
                InfinityDesignStore.WidgetType.FPS_MONITOR.id ->
                    if (snap.uiFps > 0) "${snap.uiFps} FPS (UI)" else "Measuring…"
                InfinityDesignStore.WidgetType.RAM_USAGE.id ->
                    "${snap.usedRamMb}/${snap.totalRamMb} MB (${snap.ramPercent}%)"
                InfinityDesignStore.WidgetType.CPU_USAGE.id ->
                    snap.cpuPercent?.let { "$it% (${snap.cpuSource})" } ?: snap.cpuSource
                InfinityDesignStore.WidgetType.MC_VERSION.id ->
                    sel?.versionId?.let { MoJsonExtras.normalizeVersionId(it) ?: it } ?: "None"
                InfinityDesignStore.WidgetType.ACCOUNT_INFO.id ->
                    acc?.username ?: "Not signed in"
                InfinityDesignStore.WidgetType.PLAYTIME.id ->
                    InfinityUi.formatDuration(InfinityPrefs.getTotalPlaytimeSeconds(ctx))
                InfinityDesignStore.WidgetType.DOWNLOAD_PROGRESS.id ->
                    if (qActive > 0) "$qActive active task(s)" else "Idle"
                InfinityDesignStore.WidgetType.LAST_WORLD.id ->
                    InfinityPrefs.getLastPlayedWorld(ctx) ?: "None yet"
                else -> "—"
            }
        }
    }

    private fun executeCustomButtonAction(cb: InfinityDesignStore.CustomButtonDef, selectedInstance: Instance?) {
        val ctx = context ?: return
        when (cb.action) {
            "LAUNCH_GAME" -> triggerLaunch(selectedInstance)
            "OPEN_VERSIONS" -> navigate(InfinityNav.VERSIONS)
            "OPEN_CONTENT_HUB", "OPEN_MODPACKS" -> navigate(InfinityNav.CONTENT_HUB, ContentHubFragment.TAB_MODPACKS)
            "OPEN_MODS" -> navigate(InfinityNav.CONTENT_HUB, ContentHubFragment.TAB_MODS)
            "OPEN_TEXTURES" -> navigate(InfinityNav.CONTENT_HUB, ContentHubFragment.TAB_TEXTURES)
            "OPEN_SHADERS" -> navigate(InfinityNav.CONTENT_HUB, ContentHubFragment.TAB_SHADERS)
            "OPEN_ACCOUNTS" -> navigate(InfinityNav.ACCOUNTS)
            "OPEN_SKINS" -> navigate(InfinityNav.SKINS)
            "OPEN_WORLDS" -> navigate(InfinityNav.WORLDS)
            "OPEN_SERVERS" -> navigate(InfinityNav.SERVERS)
            "OPEN_DOWNLOADS" -> navigate(InfinityNav.DOWNLOADS)
            "OPEN_FILES" -> navigate(InfinityNav.FILES)
            "OPEN_TOOLS" -> navigate(InfinityNav.TOOLS)
            "OPEN_CUSTOMIZE" -> navigate(InfinityNav.CUSTOMIZE)
            "OPEN_SETTINGS" -> navigate(InfinityNav.SETTINGS)
            "OPEN_GLOBAL_SEARCH" -> (activity as? LauncherActivity)?.openGlobalSearchDialog()
            "OPEN_URL" -> {
                if (cb.actionArg.startsWith("https://")) {
                    InfinityBranding.openExternalLink(ctx, cb.actionArg, cb.label)
                } else {
                    InfinityToast.warn(ctx, "Invalid HTTPS URL configured on '${cb.label}'.")
                }
            }
            else -> navigate(InfinityNav.HOME)
        }
    }

    private fun showQuickProfilePicker(all: List<Instance>, selected: Instance?) {
        val ctx = context ?: return
        if (all.isEmpty()) {
            navigate(InfinityNav.VERSIONS)
            return
        }
        val labels = all.map { inst ->
            val v = runCatching { MoJsonExtras.normalizeVersionId(inst.versionId) }.getOrNull() ?: (inst.versionId ?: "?")
            val l = InfinityUi.detectLoaderFromVersionId(v)
            val mark = if (inst.directoryName == selected?.directoryName) "✓ " else ""
            "$mark${inst.name?.takeIf { it.isNotBlank() } ?: "Minecraft $v"}  ($v • $l)"
        }.toTypedArray()
        AlertDialog.Builder(ctx)
            .setTitle("Select Minecraft Version / Profile")
            .setItems(labels) { _, idx ->
                val chosen = all[idx]
                Instances.setSelectedInstance(chosen)
                renderCanvas()
                (activity as? LauncherActivity)?.refreshTopStats()
            }
            .setNeutralButton("Manage Versions") { _, _ -> navigate(InfinityNav.VERSIONS) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showQuickAccountPicker() {
        val ctx = context ?: return
        val accounts = runCatching { Accounts.load().accounts }.getOrDefault(emptyList())
        if (accounts.isEmpty()) {
            navigate(InfinityNav.ACCOUNTS)
            return
        }
        val current = runCatching { Accounts.getCurrent() }.getOrNull()
        val labels = accounts.map { acc ->
            val tag = when {
                acc.authType == AuthType.MICROSOFT && !acc.isLocal() -> "Microsoft"
                acc.authType == AuthType.ELY_BY && !acc.isLocal() -> "Ely.by"
                else -> "Offline"
            }
            val mark = if (acc.getSaveFileName() == current?.getSaveFileName()) "✓ " else ""
            "$mark${acc.username}  ($tag)"
        }.toTypedArray()
        AlertDialog.Builder(ctx)
            .setTitle("Switch Account")
            .setItems(labels) { _, idx ->
                val chosen = accounts[idx]
                Accounts.setCurrent(chosen)
                cachedSkinAccountKey = null
                (activity as? LauncherActivity)?.refreshSidebarAccount()
                renderCanvas()
                loadActiveCharacterSkin()
            }
            .setNeutralButton("Manage Accounts") { _, _ -> navigate(InfinityNav.ACCOUNTS) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun triggerLaunch(instance: Instance?) {
        val ctx = context ?: return
        if (!ProgressLayout.ensureNoOngoingTasks(ctx)) return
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
        } else if (GameRunner.hasReplay(gamedir) && !GameRunner.hasFfmpeg(ctx)) {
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

    /** Subtle alignment crosshair guide drawn while editing Home layout. */
    private class EditorGuideOverlay(context: android.content.Context) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(72, 56, 189, 248)
            strokeWidth = 2f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(12f, 10f), 0f)
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            canvas.drawLine(w * 0.5f, 0f, w * 0.5f, h, p)
            canvas.drawLine(0f, h * 0.5f, w, h * 0.5f, p)
        }
    }
}
