package net.kdt.pojavlaunch.infinity.ui

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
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
import net.kdt.pojavlaunch.infinity.core.InfinityToast
import net.kdt.pojavlaunch.infinity.core.InfinityUi
import net.kdt.pojavlaunch.infinity.core.ZipBackupHelper
import net.kdt.pojavlaunch.instances.Instances
import java.io.File
import java.util.Locale

class FileManagerFragment : Fragment() {
    companion object {
        const val TAG = "FileManagerFragment"
    }

    private lateinit var currentDir: File
    private lateinit var rootAllowed: File
    private lateinit var pathLabel: TextView
    private lateinit var shortcutsRow: LinearLayout
    private lateinit var listHost: LinearLayout
    private var exportFileTarget: File? = null

    private val importFilesLauncher =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isEmpty()) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            var ok = 0
            for (uri in uris) {
                val name = Tools.getFileName(ctx, uri) ?: "file_${System.currentTimeMillis()}"
                val dest = File(currentDir, name)
                try {
                    ctx.contentResolver.openInputStream(uri)?.use { ins -> dest.outputStream().use { ins.copyTo(it) } }
                    ok++
                } catch (_: Exception) {}
            }
            InfinityToast.success(ctx, "Imported $ok file(s) into ${currentDir.name}/.")
            renderDir()
        }

    private val exportFileLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
            val src = exportFileTarget ?: return@registerForActivityResult
            exportFileTarget = null
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        ctx.contentResolver.openOutputStream(uri)?.use { os ->
                            if (src.isDirectory) ZipBackupHelper.zipDirectory(src, os, includeRootFolder = true)
                            else src.inputStream().use { it.copyTo(os) }
                        }
                    }
                    InfinityToast.success(ctx, "Exported ${src.name}.")
                } catch (e: Exception) {
                    InfinityToast.error(ctx, "Export failed: ${e.message}")
                }
            }
        }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        rootAllowed = File(Tools.DIR_GAME_HOME).apply { mkdirs() }
        currentDir = activeGameDir().apply { mkdirs() }

        val scroll = ScrollView(ctx).apply { isFillViewport = true }
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }

        // Quick directory shortcuts
        val scScroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        shortcutsRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        scScroll.addView(shortcutsRow)
        root.addView(scScroll)

        // Action bar
        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        actions.addView(InfinityUi.makeSecondaryButton(ctx, "↑ Up") {
            val parent = currentDir.parentFile
            if (parent != null && parent.canonicalPath.startsWith(rootAllowed.canonicalPath)) {
                currentDir = parent
                renderDir()
            } else {
                InfinityToast.info(ctx, "At Infinity Launcher storage root.")
            }
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })

        actions.addView(InfinityUi.makePrimaryButton(ctx, "+ Import") {
            importFilesLauncher.launch(arrayOf("*/*"))
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })

        actions.addView(InfinityUi.makeSecondaryButton(ctx, "+ Folder") {
            showNewFolderDialog()
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })

        actions.addView(InfinityUi.makeSecondaryButton(ctx, "Open in Android Files") {
            Tools.openPath(ctx, currentDir, false)
        })
        root.addView(actions)

        pathLabel = TextView(ctx).apply {
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_accent_glow))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.MONOSPACE
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = InfinityUi.roundedBg(InfinityUi.cardElevatedColor(ctx), dp(7).toFloat(), ContextCompat.getColor(ctx, R.color.inf_border_subtle), dp(1))
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        root.addView(pathLabel)

        listHost = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listHost)
        scroll.addView(root)
        return scroll
    }

    override fun onResume() {
        super.onResume()
        renderShortcuts()
        renderDir()
    }

    private fun activeGameDir(): File = try {
        Instances.loadSelectedInstance()?.gameDirectory ?: File(Tools.DIR_GAME_NEW)
    } catch (_: Exception) { File(Tools.DIR_GAME_NEW) }

    private fun renderShortcuts() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val gd = activeGameDir()
        val shortcuts = listOf(
            "Home" to rootAllowed,
            "mods" to File(gd, "mods"),
            "config" to File(gd, "config"),
            "saves" to File(gd, "saves"),
            "resourcepacks" to File(gd, "resourcepacks"),
            "shaderpacks" to File(gd, "shaderpacks"),
            "screenshots" to File(gd, "screenshots"),
            "logs" to File(gd, "logs"),
            "versions" to File(Tools.DIR_HOME_VERSION),
            "libraries" to File(Tools.DIR_HOME_LIBRARY),
            "assets" to File(Tools.ASSETS_PATH)
        )
        shortcutsRow.removeAllViews()
        for ((label, dir) in shortcuts) {
            val active = currentDir.absolutePath == dir.absolutePath
            shortcutsRow.addView(InfinityUi.makeChip(ctx, label, active) {
                dir.mkdirs()
                currentDir = dir
                renderShortcuts()
                renderDir()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })
        }
    }

    private fun renderDir() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        if (!currentDir.exists()) currentDir.mkdirs()
        pathLabel.text = currentDir.absolutePath
        listHost.removeAllViews()

        val items = currentDir.listFiles()
            ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
            .orEmpty()

        if (items.isEmpty()) {
            listHost.addView(TextView(ctx).apply {
                text = "Folder is empty."
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                setPadding(dp(8), dp(18), dp(8), dp(18))
            })
            return
        }

        for (f in items.take(250)) {
            val isZip = f.isFile && (f.name.endsWith(".zip", true) || f.name.endsWith(".mrpack", true))
            val isText = f.isFile && (f.name.endsWith(".txt", true) || f.name.endsWith(".log", true) || f.name.endsWith(".json", true) || f.name.endsWith(".properties", true) || f.name.endsWith(".toml", true) || f.name.endsWith(".cfg", true))

            val row = InfinityUi.makeCard(ctx, padH = 11, padV = 8).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = InfinityUi.marginLp(bottom = dp(5))
                setOnClickListener {
                    if (f.isDirectory) {
                        currentDir = f
                        renderShortcuts()
                        renderDir()
                    } else if (isText) {
                        showTextPreview(f)
                    } else {
                        showFileActions(f, isZip)
                    }
                }
            }
            row.addView(TextView(ctx).apply {
                text = if (f.isDirectory) "📁" else if (isZip) "🗜" else if (f.name.endsWith(".jar", true)) "☕" else "📄"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(9))
            })

            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(ctx).apply {
                text = f.name
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(null, if (f.isDirectory) Typeface.BOLD else Typeface.NORMAL)
            })
            col.addView(TextView(ctx).apply {
                text = if (f.isDirectory) "${f.list()?.size ?: 0} item(s)" else InfinityUi.formatBytes(f.length())
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            })
            row.addView(col)

            row.addView(InfinityUi.makeSecondaryButton(ctx, "•••") {
                showFileActions(f, isZip)
            })
            listHost.addView(row)
        }
    }

    private fun showFileActions(f: File, isZip: Boolean) {
        val ctx = context ?: return
        val opts = mutableListOf("Export / Share", "Rename")
        if (f.isDirectory) opts.add("Compress to .ZIP")
        if (isZip) opts.add("Extract ZIP Here")
        opts.add("Calculate Size")
        opts.add("Delete")

        AlertDialog.Builder(ctx)
            .setTitle(f.name)
            .setItems(opts.toTypedArray()) { _, idx ->
                when (opts[idx]) {
                    "Export / Share" -> {
                        exportFileTarget = f
                        exportFileLauncher.launch(if (f.isDirectory) "${f.name}.zip" else f.name)
                    }
                    "Rename" -> {
                        val input = InfinityUi.makeInput(ctx, "New name", f.name)
                        AlertDialog.Builder(ctx)
                            .setTitle("Rename")
                            .setView(input)
                            .setPositiveButton("OK") { _, _ ->
                                val nn = input.text.toString().trim()
                                if (nn.isNotBlank() && !nn.contains("/")) {
                                    f.renameTo(File(f.parentFile, nn))
                                    renderDir()
                                }
                            }
                            .setNegativeButton("Cancel", null)
                            .show()
                    }
                    "Compress to .ZIP" -> {
                        viewLifecycleOwner.lifecycleScope.launch {
                            try {
                                val out = File(f.parentFile, "${f.name}.zip")
                                withContext(Dispatchers.IO) { ZipBackupHelper.zipDirectoryToFile(f, out, true) }
                                InfinityToast.success(ctx, "Created ${out.name}.")
                                renderDir()
                            } catch (e: Exception) {
                                InfinityToast.error(ctx, "ZIP failed: ${e.message}")
                            }
                        }
                    }
                    "Extract ZIP Here" -> {
                        viewLifecycleOwner.lifecycleScope.launch {
                            try {
                                val out = File(f.parentFile, f.nameWithoutExtension)
                                withContext(Dispatchers.IO) {
                                    f.inputStream().use { ZipBackupHelper.unzipSafely(it, out) }
                                }
                                InfinityToast.success(ctx, "Extracted to ${out.name}/.")
                                renderDir()
                            } catch (e: Exception) {
                                InfinityToast.error(ctx, "Extract failed: ${e.message}")
                            }
                        }
                    }
                    "Calculate Size" -> {
                        viewLifecycleOwner.lifecycleScope.launch {
                            val bytes = withContext(Dispatchers.IO) { InfinityUi.folderSizeBytes(f) }
                            InfinityToast.info(ctx, "${f.name}: ${InfinityUi.formatBytes(bytes)}")
                        }
                    }
                    "Delete" -> {
                        AlertDialog.Builder(ctx)
                            .setTitle("Delete '${f.name}'?")
                            .setMessage("This cannot be undone.")
                            .setPositiveButton("Delete") { _, _ ->
                                f.deleteRecursively()
                                renderDir()
                            }
                            .setNegativeButton("Cancel", null)
                            .show()
                    }
                }
            }
            .show()
    }

    private fun showTextPreview(f: File) {
        val ctx = context ?: return
        val content = try {
            val raw = f.readText()
            if (raw.length > 24_000) raw.takeLast(24_000) else raw
        } catch (e: Exception) { "Unable to read: ${e.message}" }
        val tv = TextView(ctx).apply {
            text = content
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            setTextColor(Color.WHITE)
            setPadding(InfinityUi.dp(ctx, 12), InfinityUi.dp(ctx, 10), InfinityUi.dp(ctx, 12), InfinityUi.dp(ctx, 10))
            setTextIsSelectable(true)
        }
        AlertDialog.Builder(ctx)
            .setTitle(f.name)
            .setView(ScrollView(ctx).apply { addView(tv) })
            .setPositiveButton("Close", null)
            .show()
    }

    private fun showNewFolderDialog() {
        val ctx = context ?: return
        val input = InfinityUi.makeInput(ctx, "Folder name")
        AlertDialog.Builder(ctx)
            .setTitle("New Folder")
            .setView(input)
            .setPositiveButton("Create") { _, _ ->
                val nn = input.text.toString().trim()
                if (nn.isNotBlank() && !nn.contains("/")) {
                    File(currentDir, nn).mkdirs()
                    renderDir()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
