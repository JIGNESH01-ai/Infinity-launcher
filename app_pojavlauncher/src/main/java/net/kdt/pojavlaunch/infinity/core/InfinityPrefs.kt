package net.kdt.pojavlaunch.infinity.core

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.prefs.LauncherPreferences
import java.io.File

object InfinityPrefs {
    private const val PREF_FILE = "infinity_launcher_prefs"

    private const val KEY_AMOLED = "inf_amoled_mode"
    private const val KEY_COMPACT = "inf_compact_mode"
    private const val KEY_MINIMAL = "inf_minimal_mode"
    private const val KEY_ANIMATIONS = "inf_animations_enabled"
    private const val KEY_BLUR = "inf_blur_enabled"
    private const val KEY_SOUNDS = "inf_sound_effects"
    private const val KEY_NOTIFICATIONS = "inf_notifications_banner"
    private const val KEY_UI_SCALE = "inf_ui_scale"
    private const val KEY_ACCENT_COLOR = "inf_accent_color"
    private const val KEY_ORIENTATION = "inf_orientation_mode"
    private const val KEY_CUSTOM_BG = "inf_custom_bg_path"
    private const val KEY_PERF_PRESET = "inf_perf_preset"
    private const val KEY_AUTO_RAM = "inf_auto_ram"
    private const val KEY_BATTERY_SAVER = "inf_battery_saver"
    private const val KEY_REDUCE_BG_TASKS = "inf_reduce_bg_tasks"
    private const val KEY_HIDE_TOUCH_KB = "inf_hide_touch_with_keyboard"
    private const val KEY_GAME_ARGS = "inf_custom_game_args"
    private const val KEY_DEFAULT_ACCOUNT = "inf_default_account_file"
    private const val KEY_FAV_INSTANCES = "inf_favorite_instances"
    private const val KEY_RECENT_INSTANCES = "inf_recent_instances"
    private const val KEY_FAV_VERSIONS = "inf_favorite_versions"
    private const val KEY_RECENT_VERSIONS = "inf_recent_versions"
    private const val KEY_PENDING_SERVER_HOST = "inf_pending_server_host"
    private const val KEY_PENDING_SERVER_PORT = "inf_pending_server_port"
    private const val KEY_LAST_VERSION = "inf_last_played_version"
    private const val KEY_LAST_INSTANCE = "inf_last_played_instance"
    private const val KEY_LAST_WORLD = "inf_last_played_world"
    private const val KEY_TOTAL_PLAYTIME_SEC = "inf_total_playtime_sec"
    private const val KEY_SESSION_START_MS = "inf_active_session_start_ms"
    private const val KEY_SESSION_VERSION = "inf_active_session_version"
    private const val KEY_SESSION_INSTANCE = "inf_active_session_instance"
    private const val KEY_LAST_UPDATE_TAG = "inf_last_known_release_tag"

    const val ORIENTATION_LANDSCAPE = "landscape"
    const val ORIENTATION_AUTO = "auto"

    val ACCENT_PRESETS: List<Pair<String, Int>> = listOf(
        "Electric Blue" to Color.parseColor("#1E88FF"),
        "Neon Cyan" to Color.parseColor("#06B6D4"),
        "Arctic Indigo" to Color.parseColor("#6366F1"),
        "Emerald" to Color.parseColor("#10B981"),
        "Violet" to Color.parseColor("#8B5CF6"),
        "Crimson" to Color.parseColor("#EF4444")
    )

    @Volatile
    private var prefs: SharedPreferences? = null

    @JvmStatic
    fun get(context: Context): SharedPreferences {
        return prefs ?: synchronized(this) {
            prefs ?: context.applicationContext.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
                .also { prefs = it }
        }
    }

    @JvmStatic fun isAmoledMode(ctx: Context): Boolean = get(ctx).getBoolean(KEY_AMOLED, false)
    @JvmStatic fun setAmoledMode(ctx: Context, v: Boolean) { get(ctx).edit().putBoolean(KEY_AMOLED, v).apply() }

    @JvmStatic fun isCompactMode(ctx: Context): Boolean = get(ctx).getBoolean(KEY_COMPACT, false)
    @JvmStatic fun setCompactMode(ctx: Context, v: Boolean) { get(ctx).edit().putBoolean(KEY_COMPACT, v).apply() }

    @JvmStatic fun isMinimalMode(ctx: Context): Boolean {
        val sp = get(ctx)
        if (!sp.contains(KEY_MINIMAL)) {
            return Tools.getTotalDeviceMemory(ctx) <= 2200
        }
        return sp.getBoolean(KEY_MINIMAL, false)
    }
    @JvmStatic fun setMinimalMode(ctx: Context, v: Boolean) { get(ctx).edit().putBoolean(KEY_MINIMAL, v).apply() }

    @JvmStatic fun isAnimationsEnabled(ctx: Context): Boolean = get(ctx).getBoolean(KEY_ANIMATIONS, true)
    @JvmStatic fun setAnimationsEnabled(ctx: Context, v: Boolean) { get(ctx).edit().putBoolean(KEY_ANIMATIONS, v).apply() }

    @JvmStatic fun isBlurEnabled(ctx: Context): Boolean = get(ctx).getBoolean(KEY_BLUR, false)
    @JvmStatic fun setBlurEnabled(ctx: Context, v: Boolean) { get(ctx).edit().putBoolean(KEY_BLUR, v).apply() }

    @JvmStatic fun isSoundEffectsEnabled(ctx: Context): Boolean = get(ctx).getBoolean(KEY_SOUNDS, true)
    @JvmStatic fun setSoundEffectsEnabled(ctx: Context, v: Boolean) { get(ctx).edit().putBoolean(KEY_SOUNDS, v).apply() }

    @JvmStatic fun isBannerNotificationsEnabled(ctx: Context): Boolean = get(ctx).getBoolean(KEY_NOTIFICATIONS, true)
    @JvmStatic fun setBannerNotificationsEnabled(ctx: Context, v: Boolean) { get(ctx).edit().putBoolean(KEY_NOTIFICATIONS, v).apply() }

    @JvmStatic fun getUiScale(ctx: Context): Float = get(ctx).getFloat(KEY_UI_SCALE, 1.0f).coerceIn(0.85f, 1.2f)
    @JvmStatic fun setUiScale(ctx: Context, scale: Float) { get(ctx).edit().putFloat(KEY_UI_SCALE, scale.coerceIn(0.85f, 1.2f)).apply() }

    @JvmStatic fun getAccentColor(ctx: Context): Int = get(ctx).getInt(KEY_ACCENT_COLOR, Color.parseColor("#1E88FF"))
    @JvmStatic fun setAccentColor(ctx: Context, color: Int) { get(ctx).edit().putInt(KEY_ACCENT_COLOR, color).apply() }

    @JvmStatic fun getOrientationMode(ctx: Context): String = get(ctx).getString(KEY_ORIENTATION, ORIENTATION_LANDSCAPE) ?: ORIENTATION_LANDSCAPE
    @JvmStatic fun setOrientationMode(ctx: Context, mode: String) { get(ctx).edit().putString(KEY_ORIENTATION, mode).apply() }

    @JvmStatic fun getCustomBackgroundPath(ctx: Context): String? {
        val p = get(ctx).getString(KEY_CUSTOM_BG, null)
        return if (!p.isNullOrBlank() && File(p).isFile) p else null
    }
    @JvmStatic fun setCustomBackgroundPath(ctx: Context, path: String?) {
        val e = get(ctx).edit()
        if (path == null) e.remove(KEY_CUSTOM_BG) else e.putString(KEY_CUSTOM_BG, path)
        e.apply()
    }

    @JvmStatic fun getPerformancePreset(ctx: Context): String = get(ctx).getString(KEY_PERF_PRESET, "BALANCED") ?: "BALANCED"
    @JvmStatic fun setPerformancePreset(ctx: Context, preset: String) { get(ctx).edit().putString(KEY_PERF_PRESET, preset).apply() }

    @JvmStatic fun isAutoRamEnabled(ctx: Context): Boolean = get(ctx).getBoolean(KEY_AUTO_RAM, true)
    @JvmStatic fun setAutoRamEnabled(ctx: Context, v: Boolean) { get(ctx).edit().putBoolean(KEY_AUTO_RAM, v).apply() }

    @JvmStatic fun isBatterySaverEnabled(ctx: Context): Boolean = get(ctx).getBoolean(KEY_BATTERY_SAVER, false)
    @JvmStatic fun setBatterySaverEnabled(ctx: Context, v: Boolean) { get(ctx).edit().putBoolean(KEY_BATTERY_SAVER, v).apply() }

    @JvmStatic fun isReduceBgTasksEnabled(ctx: Context): Boolean = get(ctx).getBoolean(KEY_REDUCE_BG_TASKS, false)
    @JvmStatic fun setReduceBgTasksEnabled(ctx: Context, v: Boolean) { get(ctx).edit().putBoolean(KEY_REDUCE_BG_TASKS, v).apply() }

    @JvmStatic fun isHideTouchWithKeyboard(ctx: Context): Boolean = get(ctx).getBoolean(KEY_HIDE_TOUCH_KB, true)
    @JvmStatic fun setHideTouchWithKeyboard(ctx: Context, v: Boolean) { get(ctx).edit().putBoolean(KEY_HIDE_TOUCH_KB, v).apply() }

    @JvmStatic fun getCustomGameArgs(ctx: Context): String = get(ctx).getString(KEY_GAME_ARGS, "") ?: ""
    @JvmStatic fun setCustomGameArgs(ctx: Context, args: String) { get(ctx).edit().putString(KEY_GAME_ARGS, args.trim()).apply() }

    @JvmStatic fun getDefaultAccountFile(ctx: Context): String? = get(ctx).getString(KEY_DEFAULT_ACCOUNT, null)
    @JvmStatic fun setDefaultAccountFile(ctx: Context, fileName: String?) {
        val e = get(ctx).edit()
        if (fileName == null) e.remove(KEY_DEFAULT_ACCOUNT) else e.putString(KEY_DEFAULT_ACCOUNT, fileName)
        e.apply()
    }

    // Per-instance RAM override (0 = use global/auto RAM)
    @JvmStatic fun getInstanceRamMb(ctx: Context, instanceKey: String): Int =
        get(ctx).getInt("inf_ram_inst_$instanceKey", 0)

    @JvmStatic fun setInstanceRamMb(ctx: Context, instanceKey: String, ramMb: Int) {
        val e = get(ctx).edit()
        if (ramMb <= 0) e.remove("inf_ram_inst_$instanceKey") else e.putInt("inf_ram_inst_$instanceKey", ramMb)
        e.apply()
    }

    // Per-version RAM override (0 = use instance/global RAM)
    @JvmStatic fun getVersionRamMb(ctx: Context, versionId: String): Int =
        get(ctx).getInt("inf_ram_ver_$versionId", 0)

    @JvmStatic fun setVersionRamMb(ctx: Context, versionId: String, ramMb: Int) {
        val e = get(ctx).edit()
        if (ramMb <= 0) e.remove("inf_ram_ver_$versionId") else e.putInt("inf_ram_ver_$versionId", ramMb)
        e.apply()
    }

    @JvmStatic fun getInstanceBgPath(ctx: Context, instanceKey: String): String? {
        val p = get(ctx).getString("inf_bg_inst_$instanceKey", null)
        return if (!p.isNullOrBlank() && File(p).isFile) p else null
    }
    @JvmStatic fun setInstanceBgPath(ctx: Context, instanceKey: String, path: String?) {
        val e = get(ctx).edit()
        if (path == null) e.remove("inf_bg_inst_$instanceKey") else e.putString("inf_bg_inst_$instanceKey", path)
        e.apply()
    }

    @JvmStatic fun resolveEffectiveRamMb(ctx: Context, instanceKey: String?, versionId: String?): Int {
        if (!instanceKey.isNullOrBlank()) {
            val instRam = getInstanceRamMb(ctx, instanceKey)
            if (instRam >= 256) return PerformancePreset.clampSafeRamMb(ctx, instRam)
        }
        if (!versionId.isNullOrBlank()) {
            val verRam = getVersionRamMb(ctx, versionId)
            if (verRam >= 256) return PerformancePreset.clampSafeRamMb(ctx, verRam)
        }
        if (isAutoRamEnabled(ctx)) {
            return PerformancePreset.recommendedRamMb(ctx)
        }
        return PerformancePreset.clampSafeRamMb(ctx, LauncherPreferences.PREF_RAM_ALLOCATION)
    }

    // Favorites & recents (ordered CSV)
    fun getFavoriteInstances(ctx: Context): Set<String> = readOrderedList(ctx, KEY_FAV_INSTANCES).toSet()
    fun toggleFavoriteInstance(ctx: Context, key: String): Boolean {
        val list = readOrderedList(ctx, KEY_FAV_INSTANCES).toMutableList()
        val added = if (list.contains(key)) { list.remove(key); false } else { list.add(0, key); true }
        writeOrderedList(ctx, KEY_FAV_INSTANCES, list)
        return added
    }

    fun getRecentInstances(ctx: Context): List<String> = readOrderedList(ctx, KEY_RECENT_INSTANCES)
    @JvmStatic fun pushRecentInstance(ctx: Context, key: String) {
        val list = readOrderedList(ctx, KEY_RECENT_INSTANCES).toMutableList()
        list.remove(key)
        list.add(0, key)
        writeOrderedList(ctx, KEY_RECENT_INSTANCES, list.take(12))
    }

    fun getFavoriteVersions(ctx: Context): Set<String> = readOrderedList(ctx, KEY_FAV_VERSIONS).toSet()
    fun toggleFavoriteVersion(ctx: Context, verId: String): Boolean {
        val list = readOrderedList(ctx, KEY_FAV_VERSIONS).toMutableList()
        val added = if (list.contains(verId)) { list.remove(verId); false } else { list.add(0, verId); true }
        writeOrderedList(ctx, KEY_FAV_VERSIONS, list)
        return added
    }

    fun getRecentVersions(ctx: Context): List<String> = readOrderedList(ctx, KEY_RECENT_VERSIONS)
    @JvmStatic fun pushRecentVersion(ctx: Context, verId: String) {
        val list = readOrderedList(ctx, KEY_RECENT_VERSIONS).toMutableList()
        list.remove(verId)
        list.add(0, verId)
        writeOrderedList(ctx, KEY_RECENT_VERSIONS, list.take(15))
    }

    // Quick join server handoff across :launcher -> :game process (uses commit() for cross-process safety)
    @JvmStatic fun setPendingQuickJoinServer(ctx: Context, host: String, port: Int) {
        get(ctx).edit()
            .putString(KEY_PENDING_SERVER_HOST, host.trim())
            .putInt(KEY_PENDING_SERVER_PORT, port.coerceIn(1, 65535))
            .commit()
    }

    @JvmStatic fun consumePendingQuickJoinServer(ctx: Context): String? {
        val sp = ctx.applicationContext.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
        val host = sp.getString(KEY_PENDING_SERVER_HOST, null)
        val port = sp.getInt(KEY_PENDING_SERVER_PORT, 25565)
        if (host.isNullOrBlank()) return null
        sp.edit().remove(KEY_PENDING_SERVER_HOST).remove(KEY_PENDING_SERVER_PORT).commit()
        return "$host:$port"
    }

    // Playtime & last played metadata
    @JvmStatic fun getLastPlayedVersion(ctx: Context): String? = get(ctx).getString(KEY_LAST_VERSION, null)
    @JvmStatic fun getLastPlayedInstance(ctx: Context): String? = get(ctx).getString(KEY_LAST_INSTANCE, null)
    @JvmStatic fun getLastPlayedWorld(ctx: Context): String? = get(ctx).getString(KEY_LAST_WORLD, null)
    @JvmStatic fun setLastPlayedWorld(ctx: Context, worldName: String?) {
        get(ctx).edit().putString(KEY_LAST_WORLD, worldName).apply()
    }
    @JvmStatic fun getTotalPlaytimeSeconds(ctx: Context): Long = get(ctx).getLong(KEY_TOTAL_PLAYTIME_SEC, 0L)

    @JvmStatic fun markSessionStart(ctx: Context, instanceName: String, versionId: String) {
        get(ctx).edit()
            .putLong(KEY_SESSION_START_MS, System.currentTimeMillis())
            .putString(KEY_SESSION_INSTANCE, instanceName)
            .putString(KEY_SESSION_VERSION, versionId)
            .putString(KEY_LAST_INSTANCE, instanceName)
            .putString(KEY_LAST_VERSION, versionId)
            .commit()
    }

    @JvmStatic fun flushSessionEnd(ctx: Context): Long {
        val sp = get(ctx)
        val start = sp.getLong(KEY_SESSION_START_MS, 0L)
        if (start <= 0L) return 0L
        val elapsedSec = ((System.currentTimeMillis() - start) / 1000L).coerceIn(0L, 60L * 60L * 24L)
        val total = sp.getLong(KEY_TOTAL_PLAYTIME_SEC, 0L) + elapsedSec
        val inst = sp.getString(KEY_SESSION_INSTANCE, "Default") ?: "Default"
        val ver = sp.getString(KEY_SESSION_VERSION, "Unknown") ?: "Unknown"
        sp.edit()
            .putLong(KEY_TOTAL_PLAYTIME_SEC, total)
            .remove(KEY_SESSION_START_MS)
            .commit()
        if (elapsedSec >= 3L) {
            PlaytimeTracker.appendSession(inst, ver, start, elapsedSec)
        }
        return elapsedSec
    }

    fun getLastKnownReleaseTag(ctx: Context): String? = get(ctx).getString(KEY_LAST_UPDATE_TAG, null)
    fun setLastKnownReleaseTag(ctx: Context, tag: String?) {
        get(ctx).edit().putString(KEY_LAST_UPDATE_TAG, tag).apply()
    }

    fun resetLauncherUiSettings(ctx: Context) {
        get(ctx).edit()
            .remove(KEY_AMOLED)
            .remove(KEY_COMPACT)
            .remove(KEY_MINIMAL)
            .remove(KEY_ANIMATIONS)
            .remove(KEY_BLUR)
            .remove(KEY_SOUNDS)
            .remove(KEY_NOTIFICATIONS)
            .remove(KEY_UI_SCALE)
            .remove(KEY_ACCENT_COLOR)
            .remove(KEY_ORIENTATION)
            .remove(KEY_CUSTOM_BG)
            .apply()
    }

    private fun readOrderedList(ctx: Context, key: String): List<String> {
        val raw = get(ctx).getString(key, "") ?: ""
        if (raw.isEmpty()) return emptyList()
        return raw.split("\u001F").filter { it.isNotEmpty() }
    }

    private fun writeOrderedList(ctx: Context, key: String, items: List<String>) {
        get(ctx).edit().putString(key, items.joinToString("\u001F")).apply()
    }
}
