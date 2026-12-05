package net.kdt.pojavlaunch.infinity.ui

import android.graphics.Bitmap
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
import net.kdt.pojavlaunch.LauncherActivity
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.authenticator.AuthType
import net.kdt.pojavlaunch.authenticator.accounts.Accounts
import net.kdt.pojavlaunch.authenticator.accounts.SkinHeadRenderer
import net.kdt.pojavlaunch.extra.ExtraConstants
import net.kdt.pojavlaunch.extra.ExtraCore
import net.kdt.pojavlaunch.infinity.core.AccountStore
import net.kdt.pojavlaunch.infinity.core.InfinityPrefs
import net.kdt.pojavlaunch.infinity.core.InfinityToast
import net.kdt.pojavlaunch.infinity.core.InfinityUi
import net.kdt.pojavlaunch.infinity.core.SkinManager
import net.kdt.pojavlaunch.infinity.core.SkinRenderer3DView
import java.io.File

class SkinStudioFragment : Fragment() {
    companion object {
        const val TAG = "SkinStudioFragment"
    }

    private lateinit var preview3D: SkinRenderer3DView
    private lateinit var selectedTitle: TextView
    private lateinit var selectedMeta: TextView
    private lateinit var favToggleBtn: TextView
    private lateinit var modelClassicBtn: TextView
    private lateinit var modelSlimBtn: TextView
    private lateinit var libraryContainer: LinearLayout
    private lateinit var filterRow: LinearLayout

    private var entries: List<SkinManager.SkinEntry> = emptyList()
    private var selected: SkinManager.SkinEntry? = null
    private var currentSkinBmp: Bitmap? = null
    private var capeBmp: Bitmap? = null
    private var showOverlays = true
    private var showCape = false
    private var walkAnim = true
    private var filterMode = "ALL" // ALL, FAVORITES, HISTORY, PRESETS

    private val importSkinLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            try {
                val name = Tools.getFileName(ctx, uri) ?: "skin.png"
                val (entry, msg) = ctx.contentResolver.openInputStream(uri)?.use {
                    SkinManager.importSkinStream(name, it, selected?.model ?: "classic")
                } ?: (null to "Unable to open file.")
                if (entry == null) {
                    InfinityToast.error(ctx, msg)
                } else {
                    InfinityToast.success(ctx, "Imported '${entry.name}' — $msg")
                    reloadSkins(selectId = entry.id)
                }
            } catch (e: Exception) {
                InfinityToast.error(ctx, "Import failed: ${e.message}")
            }
        }

    private val exportSkinLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
            val cur = selected ?: return@registerForActivityResult
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            try {
                val f = SkinManager.skinFile(cur)
                ctx.contentResolver.openOutputStream(uri)?.use { os -> f.inputStream().use { it.copyTo(os) } }
                InfinityToast.success(ctx, "Exported '${cur.name}.png'.")
            } catch (e: Exception) {
                InfinityToast.error(ctx, "Export failed: ${e.message}")
            }
        }

    private val importCapeLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            try {
                val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@registerForActivityResult
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bmp == null) {
                    InfinityToast.error(ctx, "Invalid cape PNG image.")
                    return@registerForActivityResult
                }
                val dest = File(SkinManager.capesDir(), "custom_cape.png")
                dest.writeBytes(bytes)
                capeBmp?.recycle()
                capeBmp = bmp
                showCape = true
                preview3D.setCape(capeBmp, true)
                InfinityToast.success(ctx, "Custom cape loaded for preview (${bmp.width}×${bmp.height}).")
            } catch (e: Exception) {
                InfinityToast.error(ctx, "Cape load failed: ${e.message}")
            }
        }

    private val backupSkinsLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val tmp = File(Tools.DIR_CACHE, "skins_backup.zip")
                        SkinManager.backupSkinsToZip(tmp)
                        ctx.contentResolver.openOutputStream(uri)?.use { os -> tmp.inputStream().use { it.copyTo(os) } }
                        tmp.delete()
                    }
                    InfinityToast.success(ctx, "Skin library backed up to ZIP.")
                } catch (e: Exception) {
                    InfinityToast.error(ctx, "Backup failed: ${e.message}")
                }
            }
        }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val accent = InfinityPrefs.getAccentColor(ctx)

        // Two-pane horizontal PC-style layout
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

        // === LEFT PANE: 3D INTERACTIVE VIEWPORT ===
        val leftPane = InfinityUi.makeCard(ctx, accentBorder = true, padH = 10, padV = 10).apply {
            layoutParams = InfinityUi.marginLp(width = 0, height = ViewGroup.LayoutParams.MATCH_PARENT, weight = 0.44f, right = dp(10))
        }

        val vpTop = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        vpTop.addView(TextView(ctx).apply {
            text = "3D SKIN PREVIEW"
            letterSpacing = 0.08f
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_accent_glow))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        vpTop.addView(TextView(ctx).apply {
            text = "Drag to rotate • Pinch zoom"
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
        })
        leftPane.addView(vpTop)

        preview3D = SkinRenderer3DView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        leftPane.addView(preview3D)

        // Model selector row: Steve (4px) / Alex (3px)
        val modelRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = InfinityUi.marginLp(top = dp(4))
        }
        modelClassicBtn = InfinityUi.makeChip(ctx, "Steve (4px)", true) {
            setActiveModel("classic")
        }.apply { layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(5)) }
        modelSlimBtn = InfinityUi.makeChip(ctx, "Alex (3px)", false) {
            setActiveModel("slim")
        }.apply { layoutParams = InfinityUi.marginLp(width = 0, weight = 1f) }
        modelRow.addView(modelClassicBtn)
        modelRow.addView(modelSlimBtn)
        leftPane.addView(modelRow)

        // Viewport camera & layer controls
        val camRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = InfinityUi.marginLp(top = dp(6))
        }
        fun miniCtrl(label: String, onClick: () -> Unit) = InfinityUi.makeSecondaryButton(ctx, label, onClick).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setPadding(dp(7), dp(2), dp(7), dp(2))
            minHeight = dp(28)
            minimumHeight = dp(28)
            layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(4))
        }
        camRow.addView(miniCtrl("−") { preview3D.adjustZoom(-0.18f) })
        camRow.addView(miniCtrl("+") { preview3D.adjustZoom(0.18f) })
        camRow.addView(miniCtrl("↺") { preview3D.resetCamera() })
        camRow.addView(miniCtrl("Layer") {
            showOverlays = !showOverlays
            preview3D.setShowOverlays(showOverlays)
            InfinityToast.info(ctx, if (showOverlays) "Outer layer ON" else "Outer layer OFF")
        })
        camRow.addView(miniCtrl("Cape") {
            showCape = !showCape
            ensureCapeLoaded()
            preview3D.setCape(capeBmp, showCape)
        })
        camRow.addView(miniCtrl("Walk") {
            walkAnim = !walkAnim
            preview3D.setAnimateWalk(walkAnim)
        }.apply { (layoutParams as LinearLayout.LayoutParams).rightMargin = 0 })
        leftPane.addView(camRow)

        root.addView(leftPane)

        // === RIGHT PANE: INFO, ACTIONS & SKIN LIBRARY ===
        val rightScroll = ScrollView(ctx).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.56f)
        }
        val rightPane = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        // Selected skin header card
        val infoCard = InfinityUi.makeCard(ctx, padH = 13, padV = 10).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        val hdrRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val hdrText = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        selectedTitle = TextView(ctx).apply {
            text = "Classic Steve"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 15f))
            setTypeface(null, Typeface.BOLD)
        }
        selectedMeta = TextView(ctx).apply {
            text = "64×64 Modern PNG • Validated"
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 10.5f))
        }
        hdrText.addView(selectedTitle)
        hdrText.addView(selectedMeta)
        hdrRow.addView(hdrText)

        favToggleBtn = TextView(ctx).apply {
            text = "☆"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setPadding(dp(8), dp(2), dp(4), dp(2))
            setOnClickListener {
                val cur = selected ?: return@setOnClickListener
                SkinManager.toggleFavorite(cur.id)
                reloadSkins(cur.id)
            }
        }
        hdrRow.addView(favToggleBtn)
        infoCard.addView(hdrRow)

        val actRow1 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(9))
        }
        actRow1.addView(InfinityUi.makePrimaryButton(ctx, "Apply to Active Profile") {
            applySelectedSkin()
        }.apply { layoutParams = InfinityUi.marginLp(width = 0, weight = 1.4f, right = dp(6)) })
        actRow1.addView(InfinityUi.makeSecondaryButton(ctx, "Import PNG") {
            importSkinLauncher.launch(arrayOf("image/png"))
        }.apply { layoutParams = InfinityUi.marginLp(width = 0, weight = 1f) })
        infoCard.addView(actRow1)

        val actRow2 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(6))
        }
        actRow2.addView(InfinityUi.makeSecondaryButton(ctx, "Export PNG") {
            val cur = selected ?: return@makeSecondaryButton
            val safe = cur.name.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            exportSkinLauncher.launch("$safe.png")
        }.apply { layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(5)) })
        actRow2.addView(InfinityUi.makeSecondaryButton(ctx, "Import Cape") {
            importCapeLauncher.launch(arrayOf("image/png"))
        }.apply { layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(5)) })
        actRow2.addView(InfinityUi.makeSecondaryButton(ctx, "Backup ZIP") {
            backupSkinsLauncher.launch("infinity_skins_backup.zip")
        }.apply { layoutParams = InfinityUi.marginLp(width = 0, weight = 1f) })
        infoCard.addView(actRow2)

        rightPane.addView(infoCard)

        // Filter chips
        filterRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        rightPane.addView(filterRow)

        // Library grid container
        libraryContainer = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        rightPane.addView(libraryContainer)

        rightScroll.addView(rightPane)
        root.addView(rightScroll)

        // Subtle accent hint on load
        reloadSkins(null)
        return root
    }

    override fun onDestroyView() {
        super.onDestroyView()
        currentSkinBmp?.recycle()
        currentSkinBmp = null
        capeBmp?.recycle()
        capeBmp = null
    }

    private fun ensureCapeLoaded() {
        if (capeBmp != null && !capeBmp!!.isRecycled) return
        val custom = File(SkinManager.capesDir(), "custom_cape.png")
        capeBmp = if (custom.isFile) {
            BitmapFactory.decodeFile(custom.absolutePath) ?: SkinManager.generateInfinityCapeBitmap()
        } else {
            SkinManager.generateInfinityCapeBitmap()
        }
    }

    private fun reloadSkins(selectId: String?) {
        entries = SkinManager.ensureBuiltInSkins()
        val pick = entries.firstOrNull { it.id == selectId }
            ?: entries.firstOrNull { it.id == selected?.id }
            ?: entries.firstOrNull()
        selectSkin(pick)
        renderLibrary()
    }

    private fun selectSkin(entry: SkinManager.SkinEntry?) {
        selected = entry
        val ctx = context ?: return
        if (entry == null) return
        val f = SkinManager.skinFile(entry)
        val bmp = BitmapFactory.decodeFile(f.absolutePath)
        currentSkinBmp?.recycle()
        currentSkinBmp = bmp
        preview3D.setSkin(bmp, entry.model == "slim")
        selectedTitle.text = entry.name
        val kind = if (entry.height == entry.width / 2) "Legacy" else if (entry.width > 64) "HD" else "Modern"
        val presetNote = if (entry.isBuiltIn) " • Built-in Preset" else ""
        selectedMeta.text = "${entry.width}×${entry.height} $kind PNG • ${if (entry.model == "slim") "Alex (Slim)" else "Steve (Classic)"}$presetNote"
        favToggleBtn.text = if (entry.favorite) "★" else "☆"
        favToggleBtn.setTextColor(
            if (entry.favorite) ContextCompat.getColor(ctx, R.color.inf_warning)
            else ContextCompat.getColor(ctx, R.color.inf_text_muted)
        )
        updateModelChips(entry.model == "slim")
    }

    private fun setActiveModel(model: String) {
        val cur = selected ?: return
        cur.model = model
        SkinManager.updateModel(cur.id, model)
        preview3D.setSlimModel(model == "slim")
        updateModelChips(model == "slim")
        selectSkin(cur)
    }

    private fun updateModelChips(slim: Boolean) {
        val ctx = context ?: return
        val accent = InfinityPrefs.getAccentColor(ctx)
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        fun style(tv: TextView, active: Boolean) {
            tv.setTextColor(if (active) Color.WHITE else ContextCompat.getColor(ctx, R.color.inf_text_secondary))
            tv.setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
            tv.background = if (active) {
                InfinityUi.roundedBg(InfinityUi.alphaColor(accent, 64), dp(8).toFloat(), accent, dp(1))
            } else {
                InfinityUi.roundedBg(InfinityUi.cardElevatedColor(ctx), dp(8).toFloat(), ContextCompat.getColor(ctx, R.color.inf_border_subtle), dp(1))
            }
        }
        style(modelClassicBtn, !slim)
        style(modelSlimBtn, slim)
    }

    private fun renderLibrary() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        filterRow.removeAllViews()
        listOf("ALL" to "Library", "FAVORITES" to "Favorites", "HISTORY" to "History", "PRESETS" to "Presets")
            .forEach { (k, label) ->
                filterRow.addView(InfinityUi.makeChip(ctx, label, filterMode == k) {
                    filterMode = k
                    renderLibrary()
                }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
            }

        libraryContainer.removeAllViews()
        val shown = when (filterMode) {
            "FAVORITES" -> entries.filter { it.favorite }
            "HISTORY" -> entries.filter { it.lastUsedAtMs > 0L }.sortedByDescending { it.lastUsedAtMs }
            "PRESETS" -> entries.filter { it.isBuiltIn }
            else -> entries
        }

        if (shown.isEmpty()) {
            libraryContainer.addView(TextView(ctx).apply {
                text = "No skins in this tab yet. Tap 'Import PNG' to add a 64×64 or 64×32 Minecraft skin."
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setPadding(dp(8), dp(14), dp(8), dp(14))
            })
            return
        }

        var i = 0
        while (i < shown.size) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = InfinityUi.marginLp(bottom = dp(7))
            }
            for (j in 0..1) {
                val entry = shown.getOrNull(i + j)
                if (entry != null) {
                    val isSel = selected?.id == entry.id
                    val card = InfinityUi.makeCard(ctx, accentBorder = isSel, padH = 10, padV = 8).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = if (j == 0) dp(7) else 0)
                        setOnClickListener {
                            InfinityUi.clickFeedback(it)
                            selectSkin(entry)
                            renderLibrary()
                        }
                    }
                    val thumb = ImageView(ctx).apply {
                        layoutParams = InfinityUi.marginLp(width = dp(38), height = dp(38), right = dp(9))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        val raw = BitmapFactory.decodeFile(SkinManager.skinFile(entry).absolutePath)
                        if (raw != null) {
                            val head = try { SkinHeadRenderer().render(84, raw) } catch (_: Exception) { null }
                            if (head != null) setImageBitmap(head) else setImageBitmap(raw)
                            if (head != null) raw.recycle()
                        }
                    }
                    card.addView(thumb)
                    val col = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    col.addView(TextView(ctx).apply {
                        text = entry.name
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        setTextColor(Color.WHITE)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 11.5f))
                        setTypeface(null, Typeface.BOLD)
                    })
                    col.addView(TextView(ctx).apply {
                        text = "${entry.width}×${entry.height} • ${if (entry.model == "slim") "Slim" else "Classic"}"
                        setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                    })
                    card.addView(col)

                    if (!entry.isBuiltIn) {
                        card.addView(TextView(ctx).apply {
                            text = "✕"
                            setTextColor(ContextCompat.getColor(ctx, R.color.inf_danger))
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                            setPadding(dp(6), dp(4), dp(4), dp(4))
                            setOnClickListener {
                                AlertDialog.Builder(ctx)
                                    .setTitle("Delete Skin?")
                                    .setMessage("Remove '${entry.name}' from Skin Studio?")
                                    .setPositiveButton("Delete") { _, _ ->
                                        SkinManager.deleteSkin(entry.id)
                                        reloadSkins(null)
                                    }
                                    .setNegativeButton("Cancel", null)
                                    .show()
                            }
                        })
                    }
                    row.addView(card)
                } else {
                    row.addView(View(ctx).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
                }
            }
            libraryContainer.addView(row)
            i += 2
        }
    }

    private fun applySelectedSkin() {
        val ctx = context ?: return
        val cur = selected ?: return
        val account = try { Accounts.getCurrent() } catch (_: Exception) { null }
        if (account == null) {
            InfinityToast.warn(ctx, "No active account. Add an account first in Accounts.")
            return
        }
        val file = SkinManager.skinFile(cur)
        if (account.authType == AuthType.MICROSOFT && !account.isLocal) {
            AlertDialog.Builder(ctx)
                .setTitle("Upload Skin to Microsoft Profile?")
                .setMessage("Upload '${cur.name}' (${cur.model}) to your official Minecraft profile '${account.username}' via Mojang Services API?")
                .setPositiveButton("Upload") { _, _ ->
                    viewLifecycleOwner.lifecycleScope.launch {
                        InfinityToast.info(ctx, "Uploading skin to Mojang…")
                        val (ok, msg) = SkinManager.uploadSkinToMicrosoft(account, file, cur.model)
                        if (!isAdded) return@launch
                        if (ok) {
                            account.clearSkinFaceCache()
                            SkinManager.markUsed(cur.id)
                            ExtraCore.setValue(ExtraConstants.REFRESH_ACCOUNT_SPINNER, true)
                            (activity as? LauncherActivity)?.refreshSidebarAccount()
                            InfinityToast.success(ctx, msg)
                            renderLibrary()
                        } else {
                            InfinityToast.error(ctx, msg)
                        }
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        } else {
            AccountStore.applyCustomSkinToOffline(account, file, cur.model)
            SkinManager.markUsed(cur.id)
            ExtraCore.setValue(ExtraConstants.REFRESH_ACCOUNT_SPINNER, true)
            (activity as? LauncherActivity)?.refreshSidebarAccount()
            InfinityToast.success(
                ctx,
                "Applied '${cur.name}' to offline profile '${account.username}' (launcher avatar updated; in-game offline skins require a skin mod or resource pack)."
            )
            renderLibrary()
        }
    }
}
