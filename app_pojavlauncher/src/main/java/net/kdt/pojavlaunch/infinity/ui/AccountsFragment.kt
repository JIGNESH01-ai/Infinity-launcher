package net.kdt.pojavlaunch.infinity.ui

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.kdt.mcgui.ProgressLayout
import net.kdt.pojavlaunch.LauncherActivity
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.authenticator.AuthType
import net.kdt.pojavlaunch.authenticator.accounts.Account
import net.kdt.pojavlaunch.authenticator.accounts.Accounts
import net.kdt.pojavlaunch.extra.ExtraConstants
import net.kdt.pojavlaunch.extra.ExtraCore
import net.kdt.pojavlaunch.fragments.ElyByLoginFragment
import net.kdt.pojavlaunch.fragments.MicrosoftLoginFragment
import net.kdt.pojavlaunch.infinity.core.AccountStore
import net.kdt.pojavlaunch.infinity.core.InfinityPrefs
import net.kdt.pojavlaunch.infinity.core.InfinityToast
import net.kdt.pojavlaunch.infinity.core.InfinityUi
import net.kdt.pojavlaunch.infinity.core.PerformancePreset
import net.kdt.pojavlaunch.infinity.core.SkinManager
import net.kdt.pojavlaunch.instances.Instances
import java.io.File
import java.util.Locale

class AccountsFragment : Fragment() {
    companion object {
        const val TAG = "AccountsFragment"
    }

    private lateinit var listContainer: LinearLayout
    private lateinit var filterBar: LinearLayout
    private var searchQuery = ""
    private var typeFilter = "ALL" // ALL, MICROSOFT, OFFLINE, ELYBY
    private var sortMode = "RECENT" // RECENT, NAME, TYPE
    private var skinTargetAccount: Account? = null

    private val exportBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            try {
                val json = AccountStore.exportPortableBackupJson()
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                InfinityToast.success(ctx, "Accounts exported (OAuth tokens excluded for security).")
            } catch (e: Exception) {
                InfinityToast.error(ctx, "Export failed: ${e.message}")
            }
        }

    private val importBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            try {
                val json = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return@registerForActivityResult
                val (imported, skippedOnline) = AccountStore.importPortableBackupJson(json)
                val note = if (skippedOnline > 0) " ($skippedOnline Microsoft/Ely.by entry skipped — sign in officially)" else ""
                InfinityToast.success(ctx, "Restored $imported offline profile(s)$note.")
                notifyAccountChanged()
                refreshList()
            } catch (e: Exception) {
                InfinityToast.error(ctx, "Import failed: ${e.message}")
            }
        }

    private val customSkinPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val target = skinTargetAccount ?: return@registerForActivityResult
            skinTargetAccount = null
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            try {
                val fileName = Tools.getFileName(ctx, uri) ?: "skin.png"
                val (entry, msg) = ctx.contentResolver.openInputStream(uri)?.use {
                    SkinManager.importSkinStream(fileName, it, AccountStore.getMeta(target).skinModel)
                } ?: (null to "Unable to open file")
                if (entry == null) {
                    InfinityToast.error(ctx, msg)
                    return@registerForActivityResult
                }
                AccountStore.applyCustomSkinToOffline(target, SkinManager.skinFile(entry), entry.model)
                InfinityToast.success(ctx, "Custom skin applied to ${target.username}.")
                notifyAccountChanged()
                refreshList()
            } catch (e: Exception) {
                InfinityToast.error(ctx, "Skin import failed: ${e.message}")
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

        // Unofficial offline clarity banner
        val warnCol = ContextCompat.getColor(ctx, R.color.inf_warning)
        root.addView(TextView(ctx).apply {
            text = "ℹ  Official Microsoft accounts authenticate securely via Microsoft OAuth & Xbox Live. " +
                ctx.getString(R.string.inf_offline_disclaimer)
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 10.5f))
            background = InfinityUi.roundedBg(InfinityUi.alphaColor(warnCol, 28), dp(9).toFloat(), InfinityUi.alphaColor(warnCol, 110), dp(1))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        })

        // Action Buttons Row
        val actionsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        actionsRow.addView(InfinityUi.makePrimaryButton(ctx, "+ Microsoft / Xbox") {
            if (!ProgressLayout.ensureNoOngoingTasks(ctx, ProgressLayout.AUTHENTICATE)) return@makePrimaryButton
            Tools.swapFragment(requireActivity(), MicrosoftLoginFragment::class.java, MicrosoftLoginFragment.TAG, null)
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        actionsRow.addView(InfinityUi.makeSecondaryButton(ctx, "+ Offline Account") {
            showAddOfflineDialog()
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        actionsRow.addView(InfinityUi.makeSecondaryButton(ctx, "+ Guest") {
            val guest = AccountStore.createGuestAccount()
            InfinityToast.info(ctx, "Created unofficial guest profile: ${guest.username}")
            notifyAccountChanged()
            refreshList()
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        actionsRow.addView(InfinityUi.makeSecondaryButton(ctx, "+ Ely.by") {
            if (!ProgressLayout.ensureNoOngoingTasks(ctx, ProgressLayout.AUTHENTICATE)) return@makeSecondaryButton
            Tools.swapFragment(requireActivity(), ElyByLoginFragment::class.java, ElyByLoginFragment.TAG, null)
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        actionsRow.addView(InfinityUi.makeSecondaryButton(ctx, "Backup / Restore") {
            showBackupDialog()
        })
        root.addView(actionsRow)

        // Search + Filter + Sort Row
        val searchRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        val searchInput = InfinityUi.makeInput(ctx, "Search username or Xbox gamertag…").apply {
            layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(8))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchQuery = s?.toString().orEmpty().trim()
                    refreshList()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        searchRow.addView(searchInput)
        searchRow.addView(InfinityUi.makeSecondaryButton(ctx, "Sort") {
            val modes = arrayOf("Recently Used", "Username (A–Z)", "Account Type")
            val keys = arrayOf("RECENT", "NAME", "TYPE")
            AlertDialog.Builder(ctx)
                .setTitle("Sort Accounts")
                .setSingleChoiceItems(modes, keys.indexOf(sortMode).coerceAtLeast(0)) { d, i ->
                    sortMode = keys[i]
                    d.dismiss()
                    refreshList()
                }.show()
        })
        root.addView(searchRow)

        filterBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        }
        root.addView(filterBar)

        listContainer = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listContainer)

        scroll.addView(root)
        return scroll
    }

    override fun onResume() {
        super.onResume()
        refreshList()
    }

    private fun renderFilters() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        filterBar.removeAllViews()
        listOf("ALL" to "All", "MICROSOFT" to "Microsoft / Xbox", "OFFLINE" to "Offline (Unofficial)", "ELYBY" to "Ely.by")
            .forEach { (key, label) ->
                filterBar.addView(InfinityUi.makeChip(ctx, label, typeFilter == key) {
                    typeFilter = key
                    refreshList()
                }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
            }
    }

    fun refreshList() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        renderFilters()
        listContainer.removeAllViews()

        val loaded = try { Accounts.load() } catch (_: Exception) { null }
        val current = try { Accounts.getCurrent() } catch (_: Exception) { null }
        val currentKey = current?.let { AccountStore.getAccountKey(it) }

        var accounts = loaded?.accounts.orEmpty()
        accounts = accounts.filter { acc ->
            val typeOk = when (typeFilter) {
                "MICROSOFT" -> acc.authType == AuthType.MICROSOFT
                "OFFLINE" -> acc.authType == AuthType.LOCAL
                "ELYBY" -> acc.authType == AuthType.ELY_BY
                else -> true
            }
            val meta = AccountStore.getMeta(acc)
            val q = searchQuery.lowercase(Locale.ROOT)
            val qOk = q.isEmpty() ||
                acc.username.lowercase(Locale.ROOT).contains(q) ||
                (acc.gamertag ?: meta.gamertag ?: "").lowercase(Locale.ROOT).contains(q)
            typeOk && qOk
        }

        accounts = when (sortMode) {
            "NAME" -> accounts.sortedBy { it.username.lowercase(Locale.ROOT) }
            "TYPE" -> accounts.sortedWith(compareBy<Account> { it.authType.ordinal }.thenBy { it.username.lowercase(Locale.ROOT) })
            else -> accounts.sortedByDescending { AccountStore.getMeta(it).lastLoginAtMs }
        }

        if (accounts.isEmpty()) {
            val empty = InfinityUi.makeCard(ctx).apply { gravity = Gravity.CENTER; setPadding(dp(20), dp(26), dp(20), dp(26)) }
            empty.addView(TextView(ctx).apply {
                text = if (searchQuery.isNotEmpty()) "No accounts match '$searchQuery'." else "No accounts added yet."
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 13.5f))
                setTypeface(null, Typeface.BOLD)
            })
            empty.addView(TextView(ctx).apply {
                text = "Sign in with an official Microsoft account or create an unofficial Offline profile to launch Minecraft."
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 11f))
                gravity = Gravity.CENTER
                layoutParams = InfinityUi.marginLp(top = dp(4))
            })
            listContainer.addView(empty)
            return
        }

        val accent = InfinityPrefs.getAccentColor(ctx)
        for (acc in accounts) {
            val key = AccountStore.getAccountKey(acc)
            val isActive = key == currentKey
            val isDefault = AccountStore.isDefaultAccount(ctx, acc)
            val meta = AccountStore.getMeta(acc)
            val (tokenText, tokenHealthy) = AccountStore.tokenStatusLabel(acc)

            val card = InfinityUi.makeCard(ctx, accentBorder = isActive, padH = 14, padV = 11).apply {
                layoutParams = InfinityUi.marginLp(bottom = dp(8))
            }

            val topRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            topRow.addView(ImageView(ctx).apply {
                setImageBitmap(AccountStore.getAvatarBitmap(acc))
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = InfinityUi.marginLp(width = dp(44), height = dp(44), right = dp(12))
            })

            val info = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }

            val titleLine = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            titleLine.addView(TextView(ctx).apply {
                text = acc.username
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 14f))
                setTypeface(null, Typeface.BOLD)
                layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(8))
            })

            val (badgeLabel, badgeColor) = when {
                acc.authType == AuthType.MICROSOFT -> "MICROSOFT • OFFICIAL" to ContextCompat.getColor(ctx, R.color.inf_accent_glow)
                acc.authType == AuthType.ELY_BY -> "ELY.BY" to ContextCompat.getColor(ctx, R.color.inf_purple)
                meta.isGuest -> "GUEST • UNOFFICIAL" to ContextCompat.getColor(ctx, R.color.inf_warning)
                else -> "OFFLINE • UNOFFICIAL" to ContextCompat.getColor(ctx, R.color.inf_warning)
            }
            titleLine.addView(InfinityUi.makeBadge(ctx, badgeLabel, badgeColor).apply {
                layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5))
            })
            if (isActive) {
                titleLine.addView(InfinityUi.makeBadge(ctx, "ACTIVE", ContextCompat.getColor(ctx, R.color.inf_success)).apply {
                    layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5))
                })
            }
            if (isDefault) {
                titleLine.addView(InfinityUi.makeBadge(ctx, "DEFAULT", accent))
            }
            info.addView(titleLine)

            val xboxTag = acc.gamertag ?: meta.gamertag
            val detailLine = buildString {
                if (acc.authType == AuthType.MICROSOFT) {
                    append(if (!xboxTag.isNullOrBlank()) "Xbox Gamertag: $xboxTag  •  " else "Xbox Live Identity  •  ")
                    if (!acc.xuid.isNullOrBlank()) append("XUID: ${acc.xuid.take(8)}…  •  ")
                }
                append(tokenText)
                if (meta.lastLoginAtMs > 0L) {
                    append("  •  Last used: ${InfinityUi.formatRelativeTime(meta.lastLoginAtMs)}")
                }
                if (!meta.linkedInstanceDir.isNullOrBlank()) {
                    append("  •  Custom Profile Linked")
                }
                if (meta.preferredRamMb >= 256) {
                    append("  •  ${meta.preferredRamMb} MB RAM")
                }
            }
            info.addView(TextView(ctx).apply {
                text = detailLine
                setTextColor(
                    if (tokenHealthy) ContextCompat.getColor(ctx, R.color.inf_text_secondary)
                    else ContextCompat.getColor(ctx, R.color.inf_danger)
                )
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 10.5f))
                layoutParams = InfinityUi.marginLp(top = dp(3))
            })
            topRow.addView(info)
            card.addView(topRow)

            // Action strip
            val btnRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = InfinityUi.marginLp(top = dp(9))
            }
            if (!isActive) {
                btnRow.addView(InfinityUi.makeSecondaryButton(ctx, "Select") {
                    Accounts.setCurrent(acc)
                    AccountStore.recordLogin(acc)
                    notifyAccountChanged()
                    refreshList()
                    InfinityToast.info(ctx, "Switched to ${acc.username}")
                }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
            }
            btnRow.addView(InfinityUi.makePrimaryButton(ctx, "Launch") {
                launchWithAccount(acc)
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

            if (!isDefault) {
                btnRow.addView(InfinityUi.makeSecondaryButton(ctx, "Set Default") {
                    InfinityPrefs.setDefaultAccountFile(ctx, key)
                    refreshList()
                    InfinityToast.info(ctx, "${acc.username} set as default account.")
                }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
            }

            if (acc.authType == AuthType.MICROSOFT) {
                btnRow.addView(InfinityUi.makeSecondaryButton(ctx, "Reauth") {
                    if (ProgressLayout.ensureNoOngoingTasks(ctx, ProgressLayout.AUTHENTICATE)) {
                        (activity as? LauncherActivity)?.refreshOnlineAccount(acc)
                    }
                }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
            } else if (acc.authType == AuthType.LOCAL) {
                btnRow.addView(InfinityUi.makeSecondaryButton(ctx, "Duplicate") {
                    showDuplicateOfflineDialog(acc)
                }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
            }

            btnRow.addView(InfinityUi.makeSecondaryButton(ctx, "Settings") {
                showAccountSettingsDialog(acc)
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

            btnRow.addView(InfinityUi.makeDangerButton(ctx, if (acc.isLocal) "Remove" else "Sign Out") {
                AlertDialog.Builder(ctx)
                    .setTitle(if (acc.isLocal) "Remove Offline Profile?" else "Sign Out?")
                    .setMessage("Remove '${acc.username}' from Infinity Launcher?")
                    .setPositiveButton("Remove") { _, _ ->
                        AccountStore.removeMeta(acc)
                        if (isDefault) InfinityPrefs.setDefaultAccountFile(ctx, null)
                        Accounts.delete(acc)
                        notifyAccountChanged()
                        refreshList()
                        InfinityToast.info(ctx, "Removed ${acc.username}.")
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            })

            card.addView(btnRow)
            listContainer.addView(card)
        }
    }

    private fun launchWithAccount(acc: Account) {
        val ctx = context ?: return
        Accounts.setCurrent(acc)
        AccountStore.recordLogin(acc)
        val meta = AccountStore.getMeta(acc)
        if (!meta.linkedInstanceDir.isNullOrBlank()) {
            try {
                val target = Instances.loadAllInstances().firstOrNull { it.directoryName == meta.linkedInstanceDir }
                if (target != null) Instances.setSelectedInstance(target)
            } catch (_: Exception) {}
        }
        if (meta.preferredRamMb >= 256) {
            Instances.loadSelectedInstance()?.let { inst ->
                InfinityPrefs.setInstanceRamMb(ctx, inst.directoryName, meta.preferredRamMb)
            }
        }
        notifyAccountChanged()
        ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true)
    }

    private fun showAddOfflineDialog() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(6))
        }
        box.addView(TextView(ctx).apply {
            text = "UNOFFICIAL OFFLINE PROFILE — Not verified with Microsoft. Only works in singleplayer or offline-mode servers."
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_warning))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            layoutParams = InfinityUi.marginLp(bottom = dp(10))
        })
        val input = InfinityUi.makeInput(ctx, "Username (3–16 chars: A-Z, 0-9, _)")
        box.addView(input)

        val errLabel = TextView(ctx).apply {
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_danger))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            visibility = View.GONE
            layoutParams = InfinityUi.marginLp(top = dp(4))
        }
        box.addView(errLabel)

        val radioGroup = RadioGroup(ctx).apply {
            orientation = RadioGroup.HORIZONTAL
            layoutParams = InfinityUi.marginLp(top = dp(10))
        }
        val rbSteve = RadioButton(ctx).apply { text = "Steve preset"; isChecked = true; setTextColor(Color.WHITE) }
        val rbAlex = RadioButton(ctx).apply { text = "Alex preset"; setTextColor(Color.WHITE) }
        radioGroup.addView(rbSteve)
        radioGroup.addView(rbAlex)
        box.addView(radioGroup)

        val rememberCb = CheckBox(ctx).apply {
            text = "Remember account"
            isChecked = true
            setTextColor(Color.WHITE)
            layoutParams = InfinityUi.marginLp(top = dp(6))
        }
        box.addView(rememberCb)

        val dlg = AlertDialog.Builder(ctx)
            .setTitle("Add Offline Account")
            .setView(box)
            .setPositiveButton("Create", null)
            .setNegativeButton("Cancel", null)
            .create()
        dlg.show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name = input.text.toString().trim()
            val hint = AccountStore.validationHint(name)
            if (hint != null) {
                errLabel.text = hint
                errLabel.visibility = View.VISIBLE
                return@setOnClickListener
            }
            try {
                if (Accounts.getCurrent() == null) Tools.maybeShowLicenseNag(ctx)
                val preset = if (rbAlex.isChecked) "alex" else "steve"
                AccountStore.createOfflineAccount(name, preset, isGuest = false, remember = rememberCb.isChecked)
                dlg.dismiss()
                notifyAccountChanged()
                refreshList()
                InfinityToast.success(ctx, "Offline profile '$name' created (unofficial).")
            } catch (e: Exception) {
                errLabel.text = e.message ?: "Failed to create profile"
                errLabel.visibility = View.VISIBLE
            }
        }
    }

    private fun showDuplicateOfflineDialog(source: Account) {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val input = InfinityUi.makeInput(ctx, "New username", "${source.username.take(13)}_2")
        val wrap = LinearLayout(ctx).apply { setPadding(dp(18), dp(12), dp(18), dp(4)); addView(input) }
        AlertDialog.Builder(ctx)
            .setTitle("Duplicate '${source.username}'")
            .setView(wrap)
            .setPositiveButton("Duplicate") { _, _ ->
                val newName = input.text.toString().trim()
                val hint = AccountStore.validationHint(newName)
                if (hint != null) {
                    InfinityToast.error(ctx, hint)
                } else {
                    AccountStore.duplicateOfflineAccount(source, newName)
                    notifyAccountChanged()
                    refreshList()
                    InfinityToast.success(ctx, "Duplicated offline profile as '$newName'.")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAccountSettingsDialog(acc: Account) {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val meta = AccountStore.getMeta(acc)
        val instances = try { Instances.loadAllInstances() } catch (_: Exception) { emptyList() }

        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(8))
        }
        val safeMax = PerformancePreset.maxSafeRamMb(ctx)
        val ramInput = InfinityUi.makeInput(
            ctx,
            "RAM override MB (0 = default, max $safeMax)",
            if (meta.preferredRamMb > 0) meta.preferredRamMb.toString() else "0"
        )
        box.addView(TextView(ctx).apply {
            text = "Preferred RAM override (MB, 0 = use global/profile setting):"
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        })
        box.addView(ramInput.apply { layoutParams = InfinityUi.marginLp(top = dp(4), bottom = dp(10)) })

        var selectedInstDir = meta.linkedInstanceDir
        val instBtn = InfinityUi.makeSecondaryButton(
            ctx,
            "Game Profile / Dir: " + (instances.firstOrNull { it.directoryName == selectedInstDir }?.let { it.name ?: it.versionId } ?: "Use Active")
        ) {
            val labels = arrayOf("Use Active Profile") + instances.map { "${it.name ?: it.versionId} (${it.versionId})" }.toTypedArray()
            AlertDialog.Builder(ctx)
                .setTitle("Separate Profile / Game Directory")
                .setItems(labels) { _, which ->
                    selectedInstDir = if (which == 0) null else instances[which - 1].directoryName
                    AccountStore.updateMeta(acc) { it.linkedInstanceDir = selectedInstDir }
                    InfinityToast.info(ctx, "Linked game profile updated.")
                }.show()
        }
        box.addView(instBtn.apply { layoutParams = InfinityUi.marginLp(bottom = dp(8)) })

        if (acc.isLocal) {
            val skinRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            skinRow.addView(InfinityUi.makeSecondaryButton(ctx, "Steve") {
                AccountStore.updateMeta(acc) { it.skinPreset = "steve"; it.skinModel = "classic" }
                AccountStore.renderAndCacheOfflineHead(acc)
                notifyAccountChanged(); refreshList()
                InfinityToast.info(ctx, "Avatar set to Steve preset.")
            }.apply { layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(5)) })
            skinRow.addView(InfinityUi.makeSecondaryButton(ctx, "Alex") {
                AccountStore.updateMeta(acc) { it.skinPreset = "alex"; it.skinModel = "slim" }
                AccountStore.renderAndCacheOfflineHead(acc)
                notifyAccountChanged(); refreshList()
                InfinityToast.info(ctx, "Avatar set to Alex preset.")
            }.apply { layoutParams = InfinityUi.marginLp(width = 0, weight = 1f, right = dp(5)) })
            skinRow.addView(InfinityUi.makePrimaryButton(ctx, "Custom PNG") {
                skinTargetAccount = acc
                customSkinPicker.launch(arrayOf("image/png"))
            }.apply { layoutParams = InfinityUi.marginLp(width = 0, weight = 1.2f) })
            box.addView(skinRow)
        }

        AlertDialog.Builder(ctx)
            .setTitle("Account Settings — ${acc.username}")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val rawRam = ramInput.text.toString().trim().toIntOrNull() ?: 0
                val clamped = if (rawRam <= 0) 0 else PerformancePreset.clampSafeRamMb(ctx, rawRam)
                AccountStore.updateMeta(acc) {
                    it.preferredRamMb = clamped
                    it.linkedInstanceDir = selectedInstDir
                }
                refreshList()
                InfinityToast.success(ctx, "Saved settings for ${acc.username}.")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showBackupDialog() {
        val ctx = context ?: return
        AlertDialog.Builder(ctx)
            .setTitle("Account Backup & Restore")
            .setMessage("Backups store profile names, avatar presets, and per-account preferences in JSON. Raw Microsoft OAuth tokens are excluded for security — sign in officially on a new device.")
            .setPositiveButton("Export JSON") { _, _ ->
                exportBackupLauncher.launch("infinity_accounts_backup.json")
            }
            .setNeutralButton("Restore JSON") { _, _ ->
                importBackupLauncher.launch(arrayOf("application/json", "*/*"))
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun notifyAccountChanged() {
        ExtraCore.setValue(ExtraConstants.REFRESH_ACCOUNT_SPINNER, true)
        (activity as? LauncherActivity)?.refreshSidebarAccount()
    }
}
