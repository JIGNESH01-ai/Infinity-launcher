package net.kdt.pojavlaunch.infinity.core

import android.content.Context
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.instances.Instances
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Real automatic backup system for Infinity Launcher configurations, custom designs,
 * accounts metadata (token-free), and optional worlds, with retention pruning.
 */
object AutoBackupManager {
    private const val PREF_NAME = "infinity_autobackup"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_INTERVAL_HOURS = "interval_hours"
    private const val KEY_MAX_KEEP = "max_keep"
    private const val KEY_INCLUDE_WORLDS = "include_worlds"
    private const val KEY_LAST_BACKUP_MS = "last_backup_ms"

    data class BackupEntry(
        val file: File,
        val sizeBytes: Long,
        val modifiedMs: Long
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun backupsDir(): File = File(Tools.DIR_GAME_HOME, "infinity_backups/auto").apply { mkdirs() }

    @JvmStatic fun isEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_ENABLED, false)
    @JvmStatic fun setEnabled(ctx: Context, v: Boolean) { prefs(ctx).edit().putBoolean(KEY_ENABLED, v).apply() }

    fun getIntervalHours(ctx: Context): Int = prefs(ctx).getInt(KEY_INTERVAL_HOURS, 24).coerceIn(1, 168)
    fun setIntervalHours(ctx: Context, h: Int) { prefs(ctx).edit().putInt(KEY_INTERVAL_HOURS, h.coerceIn(1, 168)).apply() }

    fun getMaxKeep(ctx: Context): Int = prefs(ctx).getInt(KEY_MAX_KEEP, 5).coerceIn(1, 20)
    fun setMaxKeep(ctx: Context, n: Int) { prefs(ctx).edit().putInt(KEY_MAX_KEEP, n.coerceIn(1, 20)).apply() }

    fun isIncludeWorlds(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_INCLUDE_WORLDS, false)
    fun setIncludeWorlds(ctx: Context, v: Boolean) { prefs(ctx).edit().putBoolean(KEY_INCLUDE_WORLDS, v).apply() }

    fun getLastBackupMs(ctx: Context): Long = prefs(ctx).getLong(KEY_LAST_BACKUP_MS, 0L)

    fun listBackups(): List<BackupEntry> {
        val dir = backupsDir()
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".zip", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?.map { BackupEntry(it, it.length(), it.lastModified()) }
            .orEmpty()
    }

    /** Run backup if enabled and the configured interval has elapsed. Call on background thread. */
    @JvmStatic
    fun runIfDue(ctx: Context): File? {
        if (!isEnabled(ctx)) return null
        val last = getLastBackupMs(ctx)
        val intervalMs = getIntervalHours(ctx) * 3_600_000L
        if (System.currentTimeMillis() - last < intervalMs) return null
        return runCatching { runBackupNow(ctx, isIncludeWorlds(ctx)) }.getOrNull()
    }

    fun runBackupNow(ctx: Context, includeWorlds: Boolean = isIncludeWorlds(ctx)): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val outFile = File(backupsDir(), "infinity_backup_$stamp.zip")
        val staging = ArrayList<File>()

        val dataRoot = File(Tools.DIR_DATA)
        listOf(
            "infinity_designs",
            "infinity_playtime.json",
            "infinity_servers.json",
            "infinity_account_meta.json",
            "infinity_downloads.json",
            "infinity_skins"
        ).forEach { name ->
            val f = File(dataRoot, name)
            if (f.exists()) staging.add(f)
        }

        val ctrlDir = File(Tools.CTRLMAP_PATH)
        if (ctrlDir.exists()) staging.add(ctrlDir)

        val sel = runCatching { Instances.loadSelectedInstance() }.getOrNull()
        if (sel != null) {
            val opt = File(sel.gameDirectory, "options.txt")
            if (opt.isFile) staging.add(opt)
            if (includeWorlds) {
                val saves = File(sel.gameDirectory, "saves")
                if (saves.isDirectory) staging.add(saves)
            }
        }

        ZipBackupHelper.zipFiles(staging, outFile)
        prefs(ctx).edit().putLong(KEY_LAST_BACKUP_MS, System.currentTimeMillis()).apply()
        pruneOldBackups(getMaxKeep(ctx))
        NotificationCenterStore.record("Backup saved: ${outFile.name} (${InfinityUi.formatBytes(outFile.length())})", "SUCCESS")
        return outFile
    }

    fun restoreBackup(zipFile: File): Int {
        val tmp = File(Tools.DIR_CACHE, "restore_${System.currentTimeMillis()}").apply { mkdirs() }
        return try {
            zipFile.inputStream().use { ZipBackupHelper.unzipSafely(it, tmp) }
            var restored = 0
            val dataRoot = File(Tools.DIR_DATA)
            tmp.listFiles()?.forEach { child ->
                when (child.name) {
                    "infinity_designs", "infinity_skins",
                    "infinity_playtime.json", "infinity_servers.json",
                    "infinity_account_meta.json", "infinity_downloads.json" -> {
                        val dst = File(dataRoot, child.name)
                        if (child.isDirectory) child.copyRecursively(dst, overwrite = true)
                        else child.copyTo(dst, overwrite = true)
                        restored++
                    }
                    "controlmap" -> {
                        val dst = File(Tools.CTRLMAP_PATH)
                        if (child.isDirectory) child.copyRecursively(dst, overwrite = true)
                        restored++
                    }
                    "saves" -> {
                        val sel = runCatching { Instances.loadSelectedInstance() }.getOrNull()
                        if (sel != null) {
                            child.copyRecursively(File(sel.gameDirectory, "saves"), overwrite = true)
                            restored++
                        }
                    }
                    "options.txt" -> {
                        val sel = runCatching { Instances.loadSelectedInstance() }.getOrNull()
                        if (sel != null) {
                            child.copyTo(File(sel.gameDirectory, "options.txt"), overwrite = true)
                            restored++
                        }
                    }
                }
            }
            InfinityDesignStore.invalidateCache()
            restored
        } finally {
            tmp.deleteRecursively()
        }
    }

    private fun pruneOldBackups(maxKeep: Int) {
        val all = listBackups()
        if (all.size > maxKeep) {
            all.drop(maxKeep).forEach { it.file.delete() }
        }
    }
}
