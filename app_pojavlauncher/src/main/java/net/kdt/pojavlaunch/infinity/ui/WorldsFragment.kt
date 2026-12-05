package net.kdt.pojavlaunch.infinity.ui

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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.extra.ExtraConstants
import net.kdt.pojavlaunch.extra.ExtraCore
import net.kdt.pojavlaunch.infinity.core.InfinityPrefs
import net.kdt.pojavlaunch.infinity.core.InfinityToast
import net.kdt.pojavlaunch.infinity.core.InfinityUi
import net.kdt.pojavlaunch.infinity.core.NbtWorldReader
import net.kdt.pojavlaunch.infinity.core.ZipBackupHelper
import net.kdt.pojavlaunch.instances.Instance
import net.kdt.pojavlaunch.instances.Instances
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class WorldsFragment : Fragment() {
    companion object {
        const val TAG = "WorldsFragment"
    }

    private lateinit var headerBar: LinearLayout
    private lateinit var listHost: LinearLayout
    private var sortMode = "RECENT" // RECENT, NAME, SIZE
    private var exportTargetWorld: File? = null

    private val importWorldLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            val savesDir = File(activeGameDir(), "saves").apply { mkdirs() }
            val rawName = (Tools.getFileName(ctx, uri) ?: "ImportedWorld")
                .removeSuffix(".zip")
                .replace(Regex("[^a-zA-Z0-9 _-]"), "_")
                .trim()
                .ifBlank { "World_${System.currentTimeMillis()}" }

            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val finalDir = withContext(Dispatchers.IO) {
                        val tmpDir = File(Tools.DIR_CACHE, "world_imp_${System.currentTimeMillis()}").apply { mkdirs() }
                        try {
                            ctx.contentResolver.openInputStream(uri)?.use { ins ->
                                ZipBackupHelper.unzipSafely(ins, tmpDir)
                            }
                            // Detect if ZIP wrapped the world inside a single subfolder containing level.dat
                            val worldRoot = if (File(tmpDir, "level.dat").isFile) {
                                tmpDir
                            } else {
                                tmpDir.listFiles { f -> f.isDirectory && File(f, "level.dat").isFile }?.firstOrNull()
                                    ?: tmpDir
                            }
                            var dest = File(savesDir, rawName)
                            var n = 2
                            while (dest.exists()) { dest = File(savesDir, "${rawName}_$n"); n++ }
                            worldRoot.copyRecursively(dest, overwrite = false)
                            dest
                        } finally {
                            tmpDir.deleteRecursively()
                        }
                    }
                    InfinityToast.success(ctx, "Imported world '${finalDir.name}'.")
                    renderWorlds()
                } catch (e: Exception) {
                    InfinityToast.error(ctx, "World import failed: ${e.message}")
                }
            }
        }

    private val exportWorldLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            val worldDir = exportTargetWorld ?: return@registerForActivityResult
            exportTargetWorld = null
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        ctx.contentResolver.openOutputStream(uri)?.use { os ->
                            ZipBackupHelper.zipDirectory(worldDir, os, includeRootFolder = true)
                        }
                    }
                    InfinityToast.success(ctx, "Exported '${worldDir.name}' ZIP.")
                } catch (e: Exception) {
                    InfinityToast.error(ctx, "Export failed: ${e.message}")
                }
            }
        }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val scroll = ScrollView(ctx).apply { isFillViewport = true }
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }
        headerBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        root.addView(headerBar)
        listHost = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listHost)
        scroll.addView(root)
        return scroll
    }

    override fun onResume() {
        super.onResume()
        renderWorlds()
    }

    private fun activeInstance(): Instance? = try {
        Instances.loadDisplay()
        Instances.loadSelectedInstance()
    } catch (_: Exception) { null }

    private fun activeGameDir(): File = activeInstance()?.gameDirectory ?: File(Tools.DIR_GAME_NEW)

    private fun backupsDir(): File = File(Tools.DIR_DATA, "world_backups").apply { mkdirs() }

    private fun renderWorlds() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val inst = activeInstance()
        val savesDir = File(activeGameDir(), "saves").apply { mkdirs() }

        headerBar.removeAllViews()
        headerBar.addView(InfinityUi.makePrimaryButton(ctx, "+ Import World ZIP") {
            importWorldLauncher.launch(arrayOf("application/zip", "*/*"))
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        headerBar.addView(InfinityUi.makeSecondaryButton(ctx, "Restore Backup") {
            showRestoreBackupDialog(savesDir)
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        headerBar.addView(InfinityUi.makeSecondaryButton(ctx, "Sort") {
            val labels = arrayOf("Last Played", "Name (A–Z)", "World Size")
            val keys = arrayOf("RECENT", "NAME", "SIZE")
            AlertDialog.Builder(ctx)
                .setTitle("Sort Worlds")
                .setSingleChoiceItems(labels, keys.indexOf(sortMode).coerceAtLeast(0)) { d, i ->
                    sortMode = keys[i]
                    d.dismiss()
                    renderWorlds()
                }.show()
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        headerBar.addView(InfinityUi.makeSecondaryButton(ctx, "Open saves/") {
            Tools.openPath(ctx, savesDir, false)
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        headerBar.addView(TextView(ctx).apply {
            text = "Profile: ${inst?.name ?: inst?.versionId ?: "Default"}"
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.END
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })

        viewLifecycleOwner.lifecycleScope.launch {
            val worlds = withContext(Dispatchers.IO) {
                val list = savesDir.listFiles { f -> f.isDirectory && File(f, "level.dat").isFile }
                    ?.map { NbtWorldReader.readWorld(it) }
                    .orEmpty()
                when (sortMode) {
                    "NAME" -> list.sortedBy { it.levelName.lowercase(Locale.ROOT) }
                    "SIZE" -> list.sortedByDescending { it.sizeBytes }
                    else -> list.sortedByDescending { it.lastPlayedMs }
                }
            }
            if (!isAdded) return@launch
            listHost.removeAllViews()

            val df = SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault())
            if (worlds.isEmpty()) {
                val empty = InfinityUi.makeCard(ctx).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(20), dp(28), dp(20), dp(28))
                }
                empty.addView(TextView(ctx).apply {
                    text = "No worlds found in ${savesDir.absolutePath}\nLaunch Minecraft to create a singleplayer world, or tap '+ Import World ZIP'."
                    gravity = Gravity.CENTER
                    setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                })
                listHost.addView(empty)
                return@launch
            }

            // Record newest world for Home dashboard
            worlds.maxByOrNull { it.lastPlayedMs }?.let {
                InfinityPrefs.setLastPlayedWorld(ctx, it.levelName)
            }

            for (w in worlds) {
                val card = InfinityUi.makeCard(ctx, padH = 12, padV = 10).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = InfinityUi.marginLp(bottom = dp(8))
                }
                val thumb = ImageView(ctx).apply {
                    layoutParams = InfinityUi.marginLp(width = dp(58), height = dp(58), right = dp(12))
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    val bmp = w.iconFile?.let { BitmapFactory.decodeFile(it.absolutePath) }
                    if (bmp != null) {
                        setImageBitmap(bmp)
                    } else {
                        setImageResource(R.drawable.ic_inf_worlds)
                        setPadding(dp(14), dp(14), dp(14), dp(14))
                        setBackgroundResource(R.drawable.inf_card_elevated)
                    }
                }
                card.addView(thumb)

                val col = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                val l1 = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                l1.addView(TextView(ctx).apply {
                    text = w.levelName
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 13.5f))
                    setTypeface(null, Typeface.BOLD)
                    layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(7))
                })
                val modeColor = if (w.hardcore) ContextCompat.getColor(ctx, R.color.inf_danger) else ContextCompat.getColor(ctx, R.color.inf_accent_glow)
                l1.addView(InfinityUi.makeBadge(ctx, w.gameMode.uppercase(), modeColor))
                col.addView(l1)

                val played = if (w.lastPlayedMs > 0L) df.format(Date(w.lastPlayedMs)) else "Unknown"
                val tickStr = if (w.worldTimeTicks > 0L) " • World time: ${InfinityUi.formatDuration(w.estimatedPlaytimeSec)}" else ""
                val verStr = w.versionName?.let { " • MC $it" } ?: ""
                col.addView(TextView(ctx).apply {
                    text = "Folder: ${w.folder.name} • ${InfinityUi.formatBytes(w.sizeBytes)}$verStr$tickStr"
                    setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    layoutParams = InfinityUi.marginLp(top = dp(2))
                })
                col.addView(TextView(ctx).apply {
                    text = "Last played: $played"
                    setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                })

                val btns = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = InfinityUi.marginLp(top = dp(7))
                }
                btns.addView(InfinityUi.makePrimaryButton(ctx, "Play") {
                    InfinityPrefs.setLastPlayedWorld(ctx, w.levelName)
                    ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true)
                }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })

                btns.addView(InfinityUi.makeSecondaryButton(ctx, "Backup") {
                    quickBackupWorld(w.folder)
                }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })

                btns.addView(InfinityUi.makeSecondaryButton(ctx, "Export ZIP") {
                    exportTargetWorld = w.folder
                    val safe = w.folder.name.replace(Regex("[^a-zA-Z0-9_-]"), "_")
                    exportWorldLauncher.launch("${safe}.zip")
                }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })

                btns.addView(InfinityUi.makeSecondaryButton(ctx, "Rename") {
                    renameWorld(w.folder)
                }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })

                btns.addView(InfinityUi.makeSecondaryButton(ctx, "Duplicate") {
                    duplicateWorld(w.folder)
                }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })

                btns.addView(InfinityUi.makeDangerButton(ctx, "Delete") {
                    AlertDialog.Builder(ctx)
                        .setTitle("Delete World '${w.levelName}'?")
                        .setMessage("This permanently deletes '${w.folder.name}' (${InfinityUi.formatBytes(w.sizeBytes)}). Consider tapping Backup first!")
                        .setPositiveButton("Delete") { _, _ ->
                            w.folder.deleteRecursively()
                            InfinityToast.info(ctx, "Deleted world '${w.levelName}'.")
                            renderWorlds()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                })
                col.addView(btns)
                card.addView(col)
                listHost.addView(card)
            }
        }
    }

    private fun quickBackupWorld(folder: File) {
        val ctx = context ?: return
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safe = folder.name.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val out = File(backupsDir(), "${safe}_$stamp.zip")
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    ZipBackupHelper.zipDirectoryToFile(folder, out, includeRootFolder = true)
                }
                InfinityToast.success(ctx, "Backed up to ${out.name} (${InfinityUi.formatBytes(out.length())}).")
            } catch (e: Exception) {
                InfinityToast.error(ctx, "Backup failed: ${e.message}")
            }
        }
    }

    private fun showRestoreBackupDialog(savesDir: File) {
        val ctx = context ?: return
        val files = backupsDir().listFiles { f -> f.isFile && f.name.endsWith(".zip", true) }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
        if (files.isEmpty()) {
            InfinityToast.info(ctx, "No local world backups found yet. Tap 'Backup' on any world first.")
            return
        }
        val labels = files.map { "${it.name} (${InfinityUi.formatBytes(it.length())})" }.toTypedArray()
        AlertDialog.Builder(ctx)
            .setTitle("Restore World Backup")
            .setItems(labels) { _, which ->
                val zipFile = files[which]
                viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            val stamp = SimpleDateFormat("HHmmss", Locale.US).format(Date())
                            val target = File(savesDir, "${zipFile.nameWithoutExtension}_restored_$stamp")
                            val tmp = File(Tools.DIR_CACHE, "w_rest_$stamp").apply { mkdirs() }
                            try {
                                zipFile.inputStream().use { ZipBackupHelper.unzipSafely(it, tmp) }
                                val root = if (File(tmp, "level.dat").isFile) tmp
                                else tmp.listFiles { f -> f.isDirectory && File(f, "level.dat").isFile }?.firstOrNull() ?: tmp
                                root.copyRecursively(target, overwrite = false)
                            } finally {
                                tmp.deleteRecursively()
                            }
                        }
                        InfinityToast.success(ctx, "Restored backup into saves/.")
                        renderWorlds()
                    } catch (e: Exception) {
                        InfinityToast.error(ctx, "Restore failed: ${e.message}")
                    }
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun renameWorld(folder: File) {
        val ctx = context ?: return
        val input = InfinityUi.makeInput(ctx, "New folder name", folder.name)
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val box = LinearLayout(ctx).apply { setPadding(dp(18), dp(12), dp(18), dp(6)); addView(input) }
        AlertDialog.Builder(ctx)
            .setTitle("Rename World Folder")
            .setView(box)
            .setPositiveButton("Rename") { _, _ ->
                val clean = input.text.toString().trim().replace(Regex("[^a-zA-Z0-9 _.-]"), "_")
                if (clean.isBlank()) return@setPositiveButton
                val dest = File(folder.parentFile, clean)
                if (dest.exists()) {
                    InfinityToast.warn(ctx, "A world folder named '$clean' already exists.")
                } else if (folder.renameTo(dest)) {
                    InfinityToast.success(ctx, "Renamed folder to '$clean'.")
                    renderWorlds()
                } else {
                    InfinityToast.error(ctx, "Could not rename folder.")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun duplicateWorld(folder: File) {
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val dest = withContext(Dispatchers.IO) {
                    var n = 1
                    var d = File(folder.parentFile, "${folder.name}_copy")
                    while (d.exists()) { n++; d = File(folder.parentFile, "${folder.name}_copy_$n") }
                    folder.copyRecursively(d, overwrite = false)
                    d
                }
                InfinityToast.success(ctx, "Duplicated world as '${dest.name}'.")
                renderWorlds()
            } catch (e: Exception) {
                InfinityToast.error(ctx, "Duplicate failed: ${e.message}")
            }
        }
    }
}
