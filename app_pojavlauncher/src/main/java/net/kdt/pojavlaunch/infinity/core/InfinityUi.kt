package net.kdt.pojavlaunch.infinity.core

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.SoundEffectConstants
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.core.content.ContextCompat
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.Tools
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object InfinityUi {

    data class DeviceStats(
        val totalRamMb: Int,
        val availRamMb: Int,
        val lowMemory: Boolean,
        val totalStorageBytes: Long,
        val freeStorageBytes: Long,
        val batteryPercent: Int,
        val isCharging: Boolean,
        val isPowerSaveMode: Boolean,
        val thermalStatusLabel: String,
        val thermalWarning: Boolean,
        val abi: String,
        val cpuCores: Int,
        val deviceModel: String,
        val androidVersion: String
    )

    fun dp(ctx: Context, value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, ctx.resources.displayMetrics).toInt()

    fun dp(ctx: Context, value: Int): Int = dp(ctx, value.toFloat())

    fun spScaled(ctx: Context, baseSp: Float): Float = baseSp * InfinityPrefs.getUiScale(ctx)

    fun clickFeedback(view: View) {
        val ctx = view.context
        if (InfinityPrefs.isSoundEffectsEnabled(ctx)) {
            val customSnd = InfinityDesignStore.active().theme.customClickSoundPath
            if (customSnd.isNotBlank()) {
                InfinityDesignStore.playCustomSoundIfSet(customSnd)
            } else {
                view.playSoundEffect(SoundEffectConstants.CLICK)
            }
        }
        val anim = InfinityDesignStore.active().animation
        if (anim.enabled && anim.clickEffect != "NONE") {
            val dur = (75f / anim.speedMultiplier.coerceIn(0.3f, 2.5f)).toLong().coerceIn(30L, 200L)
            val targetScale = when (anim.clickEffect) {
                "SPRING" -> 0.91f
                else -> 0.95f
            }
            view.animate().cancel()
            view.animate().scaleX(targetScale).scaleY(targetScale).setDuration(dur).withEndAction {
                view.animate().scaleX(1f).scaleY(1f).setDuration(dur).start()
            }.start()
        }
    }

    fun applyHoverEffect(view: View) {
        view.setOnHoverListener { v, ev ->
            val anim = InfinityDesignStore.active().animation
            if (!anim.enabled || anim.hoverEffect == "NONE") return@setOnHoverListener false
            val dur = (90f / anim.speedMultiplier.coerceIn(0.3f, 2.5f)).toLong().coerceIn(35L, 200L)
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_HOVER_ENTER -> {
                    if (anim.hoverEffect == "LIFT") v.animate().scaleX(1.04f).scaleY(1.04f).translationY(-dp(v.context, 1).toFloat()).setDuration(dur).start()
                    else v.animate().alpha(0.92f).setDuration(dur).start()
                }
                android.view.MotionEvent.ACTION_HOVER_EXIT -> {
                    v.animate().scaleX(1f).scaleY(1f).translationY(0f).alpha(1f).setDuration(dur).start()
                }
            }
            false
        }
    }

    fun isLightTheme(): Boolean {
        val bg = InfinityDesignStore.active().theme.bgColor
        val lum = 0.299 * Color.red(bg) + 0.587 * Color.green(bg) + 0.114 * Color.blue(bg)
        return lum > 155.0
    }

    fun textPrimaryColor(): Int = InfinityDesignStore.active().theme.textPrimaryColor
    fun textSecondaryColor(): Int = InfinityDesignStore.active().theme.textSecondaryColor
    fun borderColor(): Int = InfinityDesignStore.active().theme.borderColor
    fun accentColor(ctx: Context): Int = InfinityDesignStore.active().theme.accentColor
    fun cardRadiusPx(ctx: Context): Float = dp(ctx, InfinityDesignStore.active().theme.cardRadiusDp).toFloat()
    fun btnRadiusPx(ctx: Context): Float = dp(ctx, InfinityDesignStore.active().theme.buttonRadiusDp).toFloat()

    /** Recursively apply active custom font across any view subtree. */
    fun applyTypefaceTree(root: View) {
        val tf = InfinityDesignStore.resolveTypeface()
        if (tf == Typeface.DEFAULT) return
        if (root is TextView) {
            val style = root.typeface?.style ?: Typeface.NORMAL
            root.setTypeface(tf, style)
        } else if (root is ViewGroup) {
            for (i in 0 until root.childCount) applyTypefaceTree(root.getChildAt(i))
        }
    }

    fun roundedBg(
        @ColorInt fill: Int,
        radiusPx: Float,
        @ColorInt strokeColor: Int = Color.TRANSPARENT,
        strokeWidthPx: Int = 0
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(fill)
        cornerRadius = radiusPx
        if (strokeWidthPx > 0 && strokeColor != Color.TRANSPARENT) {
            setStroke(strokeWidthPx, strokeColor)
        }
    }

    fun gradientBg(
        @ColorInt start: Int,
        @ColorInt end: Int,
        radiusPx: Float,
        @ColorInt strokeColor: Int = Color.TRANSPARENT,
        strokeWidthPx: Int = 0
    ): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(start, end)
    ).apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusPx
        if (strokeWidthPx > 0 && strokeColor != Color.TRANSPARENT) {
            setStroke(strokeWidthPx, strokeColor)
        }
    }

    fun alphaColor(@ColorInt color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    fun darkenColor(@ColorInt color: Int, factor: Float = 0.72f): Int =
        Color.argb(
            Color.alpha(color),
            (Color.red(color) * factor).toInt().coerceIn(0, 255),
            (Color.green(color) * factor).toInt().coerceIn(0, 255),
            (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        )

    fun surfaceBg(ctx: Context): Int =
        if (InfinityPrefs.isAmoledMode(ctx)) Color.BLACK
        else InfinityDesignStore.active().theme.bgColor

    fun cardBgColor(ctx: Context): Int {
        val t = InfinityDesignStore.active().theme
        return if (InfinityPrefs.isAmoledMode(ctx)) Color.argb(t.cardAlpha, 11, 14, 20)
        else alphaColor(t.cardColor, t.cardAlpha)
    }

    fun cardElevatedColor(ctx: Context): Int {
        val t = InfinityDesignStore.active().theme
        return if (InfinityPrefs.isAmoledMode(ctx)) Color.argb(t.cardAlpha, 18, 23, 34)
        else alphaColor(t.cardElevatedColor, t.cardAlpha)
    }

    fun makeCard(
        ctx: Context,
        accentBorder: Boolean = false,
        padH: Int = 14,
        padV: Int = 12
    ): LinearLayout {
        val compact = InfinityPrefs.isCompactMode(ctx)
        val pH = dp(ctx, if (compact) (padH * 0.78f) else padH.toFloat())
        val pV = dp(ctx, if (compact) (padV * 0.75f) else padV.toFloat())
        val t = InfinityDesignStore.active().theme
        val stroke = if (accentBorder) alphaColor(t.accentColor, 170) else alphaColor(t.borderColor, 180)
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(cardBgColor(ctx), cardRadiusPx(ctx), stroke, dp(ctx, 1))
            setPadding(pH, pV, pH, pV)
        }
    }

    fun makeBadge(
        ctx: Context,
        text: String,
        @ColorInt color: Int
    ): TextView = TextView(ctx).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, spScaled(ctx, 9.5f))
        setTypeface(null, Typeface.BOLD)
        setTextColor(color)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        background = roundedBg(alphaColor(color, 36), dp(ctx, 6).toFloat(), alphaColor(color, 110), dp(ctx, 1))
        setPadding(dp(ctx, 7), dp(ctx, 2), dp(ctx, 7), dp(ctx, 2))
    }

    fun makePrimaryButton(ctx: Context, label: String, onClick: () -> Unit): Button {
        val t = InfinityDesignStore.active().theme
        val accent = t.accentColor
        return Button(ctx).apply {
            text = label
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, spScaled(ctx, 12f))
            setTypeface(InfinityDesignStore.resolveTypeface(), Typeface.BOLD)
            setTextColor(Color.WHITE)
            minHeight = dp(ctx, 36)
            minimumHeight = dp(ctx, 36)
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(ctx, 14), dp(ctx, 6), dp(ctx, 14), dp(ctx, 6))
            background = gradientBg(accent, darkenColor(accent, 0.82f), btnRadiusPx(ctx), alphaColor(Color.WHITE, 60), dp(ctx, 1))
            applyHoverEffect(this)
            setOnClickListener {
                clickFeedback(it)
                onClick()
            }
        }
    }

    fun makeSecondaryButton(ctx: Context, label: String, onClick: () -> Unit): Button {
        val t = InfinityDesignStore.active().theme
        return Button(ctx).apply {
            text = label
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, spScaled(ctx, 11.5f))
            setTypeface(InfinityDesignStore.resolveTypeface(), Typeface.BOLD)
            setTextColor(t.textPrimaryColor)
            minHeight = dp(ctx, 34)
            minimumHeight = dp(ctx, 34)
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(ctx, 12), dp(ctx, 5), dp(ctx, 12), dp(ctx, 5))
            background = roundedBg(
                cardElevatedColor(ctx),
                btnRadiusPx(ctx),
                t.borderColor,
                dp(ctx, 1)
            )
            applyHoverEffect(this)
            setOnClickListener {
                clickFeedback(it)
                onClick()
            }
        }
    }

    fun makeDangerButton(ctx: Context, label: String, onClick: () -> Unit): Button {
        val danger = ContextCompat.getColor(ctx, R.color.inf_danger)
        return Button(ctx).apply {
            text = label
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, spScaled(ctx, 11.5f))
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FCA5A5"))
            minHeight = dp(ctx, 34)
            minimumHeight = dp(ctx, 34)
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(ctx, 11), dp(ctx, 5), dp(ctx, 11), dp(ctx, 5))
            background = roundedBg(alphaColor(danger, 38), dp(ctx, 8).toFloat(), alphaColor(danger, 120), dp(ctx, 1))
            setOnClickListener {
                clickFeedback(it)
                onClick()
            }
        }
    }

    fun makeChip(ctx: Context, label: String, active: Boolean, onClick: () -> Unit): TextView {
        val t = InfinityDesignStore.active().theme
        val accent = t.accentColor
        return TextView(ctx).apply {
            text = label
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, spScaled(ctx, 11f))
            setTypeface(InfinityDesignStore.resolveTypeface(), if (active) Typeface.BOLD else Typeface.NORMAL)
            setTextColor(if (active) Color.WHITE else t.textSecondaryColor)
            background = if (active) {
                roundedBg(alphaColor(accent, 110), btnRadiusPx(ctx), accent, dp(ctx, 1))
            } else {
                roundedBg(cardElevatedColor(ctx), btnRadiusPx(ctx), alphaColor(t.borderColor, 160), dp(ctx, 1))
            }
            setPadding(dp(ctx, 12), dp(ctx, 6), dp(ctx, 12), dp(ctx, 6))
            applyHoverEffect(this)
            setOnClickListener {
                clickFeedback(it)
                onClick()
            }
        }
    }

    fun makeInput(ctx: Context, hintText: String, initialValue: String = ""): EditText =
        EditText(ctx).apply {
            hint = hintText
            setText(initialValue)
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_primary))
            setHintTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, spScaled(ctx, 12.5f))
            isSingleLine = true
            background = roundedBg(
                ContextCompat.getColor(ctx, R.color.inf_bg_input),
                dp(ctx, 9).toFloat(),
                ContextCompat.getColor(ctx, R.color.inf_border),
                dp(ctx, 1)
            )
            setPadding(dp(ctx, 12), dp(ctx, 9), dp(ctx, 12), dp(ctx, 9))
        }

    fun makeSectionHeader(ctx: Context, title: String, subtitle: String? = null): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(ctx).apply {
                text = title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, spScaled(ctx, 14f))
                setTypeface(null, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_primary))
            })
            if (!subtitle.isNullOrBlank()) {
                addView(TextView(ctx).apply {
                    text = subtitle
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, spScaled(ctx, 11f))
                    setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                })
            }
        }

    fun marginLp(
        width: Int = ViewGroup.LayoutParams.MATCH_PARENT,
        height: Int = ViewGroup.LayoutParams.WRAP_CONTENT,
        left: Int = 0,
        top: Int = 0,
        right: Int = 0,
        bottom: Int = 0,
        weight: Float = 0f
    ): LinearLayout.LayoutParams = LinearLayout.LayoutParams(width, height, weight).apply {
        setMargins(left, top, right, bottom)
    }

    fun readDeviceStats(ctx: Context): DeviceStats {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(mi)
        val totalRamMb = (mi.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(512)
        val availRamMb = (mi.availMem / (1024L * 1024L)).toInt().coerceAtLeast(0)

        var totalStorage = 0L
        var freeStorage = 0L
        try {
            val root = File(Tools.DIR_GAME_HOME).let { if (it.exists()) it else ctx.filesDir }
            val stat = StatFs(root.absolutePath)
            totalStorage = stat.totalBytes
            freeStorage = stat.availableBytes
        } catch (_: Exception) {}

        var batteryPct = -1
        var charging = false
        try {
            val batt = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (batt != null) {
                val lvl = batt.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = batt.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                if (lvl >= 0 && scale > 0) batteryPct = (lvl * 100) / scale
                val status = batt.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
            }
        } catch (_: Exception) {}

        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val powerSave = pm?.isPowerSaveMode == true
        var thermalLabel = "Normal"
        var thermalWarn = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null) {
            when (pm.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> thermalLabel = "Cool"
                PowerManager.THERMAL_STATUS_LIGHT -> thermalLabel = "Warm (Light)"
                PowerManager.THERMAL_STATUS_MODERATE -> { thermalLabel = "Moderate Heat"; thermalWarn = true }
                PowerManager.THERMAL_STATUS_SEVERE -> { thermalLabel = "Hot (Severe)"; thermalWarn = true }
                PowerManager.THERMAL_STATUS_CRITICAL -> { thermalLabel = "Critical Heat"; thermalWarn = true }
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> { thermalLabel = "Overheating!"; thermalWarn = true }
            }
        }

        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
        return DeviceStats(
            totalRamMb = totalRamMb,
            availRamMb = availRamMb,
            lowMemory = mi.lowMemory || availRamMb < 450,
            totalStorageBytes = totalStorage,
            freeStorageBytes = freeStorage,
            batteryPercent = batteryPct,
            isCharging = charging,
            isPowerSaveMode = powerSave,
            thermalStatusLabel = thermalLabel,
            thermalWarning = thermalWarn,
            abi = abi,
            cpuCores = Runtime.getRuntime().availableProcessors(),
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        )
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var v = bytes.toDouble()
        var idx = 0
        while (v >= 1024.0 && idx < units.lastIndex) {
            v /= 1024.0
            idx++
        }
        return if (idx == 0) "${bytes} B" else String.format(Locale.US, "%.1f %s", v, units[idx])
    }

    fun formatDuration(seconds: Long): String {
        if (seconds <= 0L) return "0m"
        val h = seconds / 3600L
        val m = (seconds % 3600L) / 60L
        val s = seconds % 60L
        return when {
            h > 0 -> "${h}h ${m}m"
            m > 0 -> "${m}m ${s}s"
            else -> "${s}s"
        }
    }

    fun formatRelativeTime(epochMs: Long): String {
        if (epochMs <= 0L) return "Never"
        val diff = System.currentTimeMillis() - epochMs
        if (diff < 60_000L) return "Just now"
        if (diff < 3_600_000L) return "${diff / 60_000L}m ago"
        if (diff < 86_400_000L) return "${diff / 3_600_000L}h ago"
        if (diff < 7L * 86_400_000L) return "${diff / 86_400_000L}d ago"
        return SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(epochMs))
    }

    fun folderSizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        var total = 0L
        val stack = ArrayDeque<File>()
        stack.add(dir)
        while (stack.isNotEmpty()) {
            val cur = stack.removeFirst()
            val children = cur.listFiles() ?: continue
            for (c in children) {
                if (c.isDirectory) stack.add(c) else total += c.length()
            }
        }
        return total
    }

    fun detectLoaderFromVersionId(versionId: String?): String {
        val v = (versionId ?: "").lowercase(Locale.ROOT)
        return when {
            v.contains("neoforge") -> "NeoForge"
            v.contains("forge") -> "Forge"
            v.contains("quilt") -> "Quilt"
            v.contains("legacyfabric") || v.contains("legacy-fabric") -> "Legacy Fabric"
            v.contains("fabric") -> "Fabric"
            v.contains("optifine") -> "OptiFine"
            v.contains("bta") -> "BTA"
            v.isBlank() -> "Unset"
            else -> "Vanilla"
        }
    }

    fun inferRequiredJava(versionId: String?): Int {
        val v = (versionId ?: "").lowercase(Locale.ROOT)
        val match = Regex("""1\.(\d+)(?:\.(\d+))?""").find(v)
        if (match != null) {
            val minor = match.groupValues[1].toIntOrNull() ?: 8
            val patch = match.groupValues[2].toIntOrNull() ?: 0
            return when {
                minor >= 21 -> 21
                minor == 20 && patch >= 5 -> 21
                minor >= 17 -> 17
                else -> 8
            }
        }
        val snapMatch = Regex("""(\d{2})w(\d{2})""").find(v)
        if (snapMatch != null) {
            val year = snapMatch.groupValues[1].toIntOrNull() ?: 16
            val week = snapMatch.groupValues[2].toIntOrNull() ?: 1
            return when {
                year >= 25 -> 21
                year == 24 && week >= 14 -> 21
                year >= 21 -> 17
                else -> 8
            }
        }
        return 8
    }

    fun attachFooter(ctx: Context, container: LinearLayout) {
        val footer = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(ctx, 12), dp(ctx, 14), dp(ctx, 12), dp(ctx, 6))
        }
        val left = TextView(ctx).apply {
            text = "${InfinityBranding.LAUNCHER_NAME}  •  ${InfinityBranding.MADE_BY}"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, spScaled(ctx, 10.5f))
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        footer.addView(left)

        fun link(label: String, url: String) = TextView(ctx).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, spScaled(ctx, 10.5f))
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
            setPadding(dp(ctx, 6), dp(ctx, 2), dp(ctx, 6), dp(ctx, 2))
            setOnClickListener {
                clickFeedback(it)
                InfinityBranding.openExternalLink(ctx, url, label)
            }
        }
        fun dot() = TextView(ctx).apply {
            text = "•"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
        }
        footer.addView(link("YouTube", InfinityBranding.URL_YOUTUBE))
        footer.addView(dot())
        footer.addView(link("Instagram", InfinityBranding.URL_INSTAGRAM))
        footer.addView(dot())
        footer.addView(link("Discord", InfinityBranding.URL_DISCORD))
        container.addView(footer)
    }
}
