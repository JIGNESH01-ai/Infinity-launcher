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
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.infinity.core.DownloadCenterManager
import net.kdt.pojavlaunch.infinity.core.InfinityPrefs
import net.kdt.pojavlaunch.infinity.core.InfinityToast
import net.kdt.pojavlaunch.infinity.core.InfinityUi
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import java.io.File

class DownloadsFragment : Fragment() {
    companion object {
        const val TAG = "DownloadsFragment"
    }

    private lateinit var storageLabel: TextView
    private lateinit var activeEngineBanner: TextView
    private lateinit var listHost: LinearLayout
    private lateinit var chipRow: LinearLayout
    private var filterMode = "ALL" // ALL, ACTIVE, COMPLETED, FAILED

    private val queueListener = object : DownloadCenterManager.Listener {
        override fun onDownloadsChanged(items: List<DownloadCenterManager.DownloadItem>) {
            if (isAdded) {
                renderItems(items)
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

        val topBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        topBar.addView(InfinityUi.makePrimaryButton(ctx, "+ Direct URL Download") {
            showAddUrlDialog()
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        topBar.addView(InfinityUi.makeSecondaryButton(ctx, "Clear Finished") {
            DownloadCenterManager.clearFinished()
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        storageLabel = TextView(ctx).apply {
            gravity = Gravity.END
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        topBar.addView(storageLabel)
        root.addView(topBar)

        activeEngineBanner = TextView(ctx).apply {
            visibility = View.GONE
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        root.addView(activeEngineBanner)

        chipRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        root.addView(chipRow)

        listHost = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listHost)
        scroll.addView(root)
        return scroll
    }

    override fun onStart() {
        super.onStart()
        DownloadCenterManager.addListener(queueListener)
    }

    override fun onStop() {
        DownloadCenterManager.removeListener(queueListener)
        super.onStop()
    }

    private fun renderItems(all: List<DownloadCenterManager.DownloadItem>) {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val stats = InfinityUi.readDeviceStats(ctx)
        val lowSpace = stats.freeStorageBytes < 1_000_000_000L
        storageLabel.text = "Free storage: ${InfinityUi.formatBytes(stats.freeStorageBytes)}" +
            if (lowSpace) " ⚠ LOW" else ""
        storageLabel.setTextColor(
            if (lowSpace) ContextCompat.getColor(ctx, R.color.inf_warning)
            else ContextCompat.getColor(ctx, R.color.inf_text_secondary)
        )

        val engineTasks = ProgressKeeper.getTaskCount()
        if (engineTasks > 0) {
            val accent = InfinityPrefs.getAccentColor(ctx)
            activeEngineBanner.visibility = View.VISIBLE
            activeEngineBanner.background = InfinityUi.roundedBg(
                InfinityUi.alphaColor(accent, 42), dp(9).toFloat(), accent, dp(1)
            )
            activeEngineBanner.text = "⬇ $engineTasks core Minecraft task(s) actively downloading (see bottom progress bar for live version / library / asset / runtime status)."
        } else {
            activeEngineBanner.visibility = View.GONE
        }

        chipRow.removeAllViews()
        listOf(
            "ALL" to "All (${all.size})",
            "ACTIVE" to "Active (${all.count { it.status == DownloadCenterManager.Status.DOWNLOADING || it.status == DownloadCenterManager.Status.QUEUED || it.status == DownloadCenterManager.Status.PAUSED }})",
            "COMPLETED" to "Completed (${all.count { it.status == DownloadCenterManager.Status.COMPLETED }})",
            "FAILED" to "Failed (${all.count { it.status == DownloadCenterManager.Status.FAILED || it.status == DownloadCenterManager.Status.CANCELED }})"
        ).forEach { (k, label) ->
            chipRow.addView(InfinityUi.makeChip(ctx, label, filterMode == k) {
                filterMode = k
                renderItems(DownloadCenterManager.snapshot())
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        }

        listHost.removeAllViews()
        val shown = all.filter {
            when (filterMode) {
                "ACTIVE" -> it.status == DownloadCenterManager.Status.DOWNLOADING || it.status == DownloadCenterManager.Status.QUEUED || it.status == DownloadCenterManager.Status.PAUSED
                "COMPLETED" -> it.status == DownloadCenterManager.Status.COMPLETED
                "FAILED" -> it.status == DownloadCenterManager.Status.FAILED || it.status == DownloadCenterManager.Status.CANCELED
                else -> true
            }
        }

        if (shown.isEmpty()) {
            val empty = InfinityUi.makeCard(ctx).apply {
                gravity = Gravity.CENTER
                setPadding(dp(20), dp(26), dp(20), dp(26))
            }
            empty.addView(TextView(ctx).apply {
                text = "No queued downloads in this category.\nMods installed from Modrinth, packs, Java runtimes, and direct URLs appear here with pause/resume/cancel/retry."
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            })
            listHost.addView(empty)
            return
        }

        for (item in shown) {
            val card = InfinityUi.makeCard(ctx, padH = 12, padV = 10).apply {
                layoutParams = InfinityUi.marginLp(bottom = dp(7))
            }
            val top = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            top.addView(TextView(ctx).apply {
                text = item.title
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            top.addView(InfinityUi.makeBadge(ctx, item.category.label.uppercase(), ContextCompat.getColor(ctx, R.color.inf_purple)).apply {
                layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5))
            })
            val stCol = when (item.status) {
                DownloadCenterManager.Status.DOWNLOADING -> ContextCompat.getColor(ctx, R.color.inf_accent_glow)
                DownloadCenterManager.Status.COMPLETED -> ContextCompat.getColor(ctx, R.color.inf_success)
                DownloadCenterManager.Status.PAUSED -> ContextCompat.getColor(ctx, R.color.inf_warning)
                DownloadCenterManager.Status.FAILED, DownloadCenterManager.Status.CANCELED -> ContextCompat.getColor(ctx, R.color.inf_danger)
                DownloadCenterManager.Status.QUEUED -> ContextCompat.getColor(ctx, R.color.inf_text_secondary)
            }
            top.addView(InfinityUi.makeBadge(ctx, item.status.name, stCol))
            card.addView(top)

            val pct = item.progressPercent()
            val bar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                isIndeterminate = item.status == DownloadCenterManager.Status.DOWNLOADING && item.totalBytes <= 0L
                progress = if (item.status == DownloadCenterManager.Status.COMPLETED) 100 else pct.coerceAtLeast(0)
                layoutParams = InfinityUi.marginLp(height = dp(6), top = dp(7), bottom = dp(5))
            }
            card.addView(bar)

            val meta = buildString {
                append(InfinityUi.formatBytes(item.downloadedBytes))
                if (item.totalBytes > 0) append(" / ${InfinityUi.formatBytes(item.totalBytes)} ($pct%)")
                if (item.status == DownloadCenterManager.Status.DOWNLOADING && item.speedBytesPerSec > 0) {
                    append("  •  ${InfinityUi.formatBytes(item.speedBytesPerSec)}/s")
                }
                if (!item.errorMessage.isNullOrBlank()) append("  •  ${item.errorMessage}")
            }
            card.addView(TextView(ctx).apply {
                text = meta
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            })

            val btns = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = InfinityUi.marginLp(top = dp(7))
            }
            when (item.status) {
                DownloadCenterManager.Status.DOWNLOADING, DownloadCenterManager.Status.QUEUED -> {
                    btns.addView(InfinityUi.makeSecondaryButton(ctx, "Pause") {
                        DownloadCenterManager.pause(item.id)
                    }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
                    btns.addView(InfinityUi.makeDangerButton(ctx, "Cancel") {
                        DownloadCenterManager.cancel(item.id)
                    })
                }
                DownloadCenterManager.Status.PAUSED -> {
                    btns.addView(InfinityUi.makePrimaryButton(ctx, "Resume") {
                        DownloadCenterManager.resume(item.id)
                    }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
                    btns.addView(InfinityUi.makeDangerButton(ctx, "Cancel") {
                        DownloadCenterManager.cancel(item.id)
                    })
                }
                DownloadCenterManager.Status.FAILED, DownloadCenterManager.Status.CANCELED -> {
                    btns.addView(InfinityUi.makePrimaryButton(ctx, "Retry") {
                        DownloadCenterManager.retry(item.id)
                    }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
                    btns.addView(InfinityUi.makeSecondaryButton(ctx, "Remove") {
                        DownloadCenterManager.removeItem(item.id)
                    })
                }
                DownloadCenterManager.Status.COMPLETED -> {
                    btns.addView(InfinityUi.makeSecondaryButton(ctx, "Open Folder") {
                        File(item.destPath).parentFile?.let { Tools.openPath(ctx, it, false) }
                    }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
                    btns.addView(InfinityUi.makeSecondaryButton(ctx, "Remove") {
                        DownloadCenterManager.removeItem(item.id)
                    })
                }
            }
            card.addView(btns)
            listHost.addView(card)
        }
    }

    private fun showAddUrlDialog() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val urlIn = InfinityUi.makeInput(ctx, "https://... (direct .jar / .zip / .mrpack URL)").apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        val nameIn = InfinityUi.makeInput(ctx, "Filename (optional)")
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(6))
            addView(urlIn); addView(nameIn)
        }
        AlertDialog.Builder(ctx)
            .setTitle("Queue Direct Download")
            .setView(box)
            .setPositiveButton("Download") { _, _ ->
                val url = urlIn.text.toString().trim()
                if (!url.startsWith("https://") && !url.startsWith("http://")) {
                    InfinityToast.warn(ctx, "Enter a valid HTTP/HTTPS URL.")
                    return@setPositiveButton
                }
                val fname = nameIn.text.toString().trim().ifBlank {
                    url.substringAfterLast('/').substringBefore('?').ifBlank { "download_${System.currentTimeMillis()}.bin" }
                }
                val folder = File(Tools.DIR_GAME_HOME, "downloads").apply { mkdirs() }
                DownloadCenterManager.enqueue(
                    title = fname,
                    url = url,
                    destFile = File(folder, fname),
                    category = DownloadCenterManager.Category.OTHER
                )
                InfinityToast.info(ctx, "Queued $fname.")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
