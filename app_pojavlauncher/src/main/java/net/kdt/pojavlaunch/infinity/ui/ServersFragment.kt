package net.kdt.pojavlaunch.infinity.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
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
import kotlinx.coroutines.launch
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.extra.ExtraConstants
import net.kdt.pojavlaunch.extra.ExtraCore
import net.kdt.pojavlaunch.infinity.core.InfinityPrefs
import net.kdt.pojavlaunch.infinity.core.InfinityToast
import net.kdt.pojavlaunch.infinity.core.InfinityUi
import net.kdt.pojavlaunch.infinity.core.MinecraftServerPinger
import net.kdt.pojavlaunch.instances.Instances
import java.util.Locale

class ServersFragment : Fragment() {
    companion object {
        const val TAG = "ServersFragment"
    }

    private val pingResults = HashMap<String, MinecraftServerPinger.PingResult>()
    private val pingingIds = HashSet<String>()
    private var filterMode = "ALL" // ALL, FAVORITES, RECENT
    private var searchQuery = ""
    private lateinit var listHost: LinearLayout
    private lateinit var chipRow: LinearLayout

    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            try {
                ctx.contentResolver.openOutputStream(uri)?.use {
                    it.write(MinecraftServerPinger.exportBackupJson().toByteArray())
                }
                InfinityToast.success(ctx, "Server list exported.")
            } catch (e: Exception) {
                InfinityToast.error(ctx, "Export failed: ${e.message}")
            }
        }

    private val importLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            try {
                val json = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
                val added = MinecraftServerPinger.importBackupJson(json)
                InfinityToast.success(ctx, "Imported $added new server(s).")
                renderList()
            } catch (e: Exception) {
                InfinityToast.error(ctx, "Import failed: ${e.message}")
            }
        }

    private fun displayAddr(server: MinecraftServerPinger.SavedServer): String =
        if (server.port == 25565) server.address else "${server.address}:${server.port}"

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val scroll = ScrollView(ctx).apply { isFillViewport = true }
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }

        val topBtns = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        topBtns.addView(InfinityUi.makePrimaryButton(ctx, "+ Add Server") {
            showAddOrEditDialog(null)
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        topBtns.addView(InfinityUi.makeSecondaryButton(ctx, "Ping All") {
            pingAllServers()
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        topBtns.addView(InfinityUi.makeSecondaryButton(ctx, "Backup JSON") {
            exportLauncher.launch("infinity_servers_backup.json")
        }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })

        topBtns.addView(InfinityUi.makeSecondaryButton(ctx, "Restore JSON") {
            importLauncher.launch(arrayOf("application/json", "*/*"))
        })
        root.addView(topBtns)

        root.addView(TextView(ctx).apply {
            text = "Status is verified via real Minecraft Server List Ping (TCP). Unchecked servers display 'Not checked' — status is never faked."
            setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        })

        val search = InfinityUi.makeInput(ctx, "Search server name or IP…", searchQuery).apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchQuery = s?.toString().orEmpty().trim()
                    renderList()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        root.addView(search)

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

    override fun onResume() {
        super.onResume()
        renderList()
    }

    private fun renderList() {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }

        chipRow.removeAllViews()
        listOf("ALL" to "All", "FAVORITES" to "Favorites", "RECENT" to "Recently Joined").forEach { (k, label) ->
            chipRow.addView(InfinityUi.makeChip(ctx, label, filterMode == k) {
                filterMode = k
                renderList()
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(6)) })
        }

        listHost.removeAllViews()
        val all = MinecraftServerPinger.loadServers()
        val q = searchQuery.lowercase(Locale.ROOT)
        val filtered = all.filter { s ->
            val fOk = when (filterMode) {
                "FAVORITES" -> s.favorite
                "RECENT" -> s.lastJoinedMs > 0L
                else -> true
            }
            val qOk = q.isEmpty() || s.name.lowercase(Locale.ROOT).contains(q) || s.address.lowercase(Locale.ROOT).contains(q)
            fOk && qOk
        }.sortedWith(compareByDescending<MinecraftServerPinger.SavedServer> { it.favorite }.thenByDescending { it.lastJoinedMs })

        if (filtered.isEmpty()) {
            val empty = InfinityUi.makeCard(ctx).apply {
                gravity = Gravity.CENTER
                setPadding(dp(20), dp(28), dp(20), dp(28))
            }
            empty.addView(TextView(ctx).apply {
                text = if (all.isEmpty()) "No saved servers yet.\nTap '+ Add Server' to save a Minecraft Java server address." else "No servers match your filter."
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
            })
            listHost.addView(empty)
            return
        }

        for (server in filtered) {
            val ping = pingResults[server.id]
            val isPinging = server.id in pingingIds
            val isOnline = ping?.state == MinecraftServerPinger.PingState.ONLINE
            val addrStr = displayAddr(server)

            val card = InfinityUi.makeCard(ctx, padH = 12, padV = 10).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = InfinityUi.marginLp(bottom = dp(8))
            }

            val icon = ImageView(ctx).apply {
                layoutParams = InfinityUi.marginLp(width = dp(46), height = dp(46), right = dp(11))
                scaleType = ImageView.ScaleType.FIT_CENTER
                val favBmp = ping?.decodeFavicon()
                if (favBmp != null) {
                    setImageBitmap(favBmp)
                } else {
                    setImageResource(R.drawable.ic_inf_servers)
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    setBackgroundResource(R.drawable.inf_card_elevated)
                }
            }
            card.addView(icon)

            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val l1 = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            l1.addView(TextView(ctx).apply {
                text = server.name
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, InfinityUi.spScaled(ctx, 13.5f))
                setTypeface(null, Typeface.BOLD)
                layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(7))
            })

            val (statusLabel, statusColor) = when {
                isPinging -> "CHECKING…" to ContextCompat.getColor(ctx, R.color.inf_accent_glow)
                ping == null || ping.state == MinecraftServerPinger.PingState.NOT_CHECKED ->
                    "NOT CHECKED" to ContextCompat.getColor(ctx, R.color.inf_text_muted)
                isOnline -> "ONLINE • ${ping.latencyMs}ms" to ContextCompat.getColor(ctx, R.color.inf_success)
                else -> "OFFLINE / UNREACHABLE" to ContextCompat.getColor(ctx, R.color.inf_danger)
            }
            l1.addView(InfinityUi.makeBadge(ctx, statusLabel, statusColor))
            col.addView(l1)

            val details = buildString {
                append(addrStr)
                if (isOnline && ping != null) {
                    append("  •  ${ping.onlinePlayers}/${ping.maxPlayers} players")
                    if (ping.versionName.isNotBlank()) append("  •  ${ping.versionName}")
                } else if (ping != null && ping.state == MinecraftServerPinger.PingState.OFFLINE && !ping.errorMessage.isNullOrBlank()) {
                    append("  •  ${ping.errorMessage}")
                }
            }
            col.addView(TextView(ctx).apply {
                text = details
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_secondary))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                layoutParams = InfinityUi.marginLp(top = dp(2))
            })

            if (isOnline && ping != null && ping.motd.isNotBlank()) {
                col.addView(TextView(ctx).apply {
                    text = ping.motd.replace("\n", " ")
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextColor(ContextCompat.getColor(ctx, R.color.inf_text_muted))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                })
            }

            val btns = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = InfinityUi.marginLp(top = dp(7))
            }
            btns.addView(InfinityUi.makePrimaryButton(ctx, "Quick Join") {
                quickJoinServer(server)
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })

            btns.addView(InfinityUi.makeSecondaryButton(ctx, "Ping") {
                pingSingle(server)
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })

            btns.addView(InfinityUi.makeSecondaryButton(ctx, "Copy IP") {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Server IP", addrStr))
                InfinityToast.info(ctx, "Copied $addrStr")
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })

            btns.addView(InfinityUi.makeSecondaryButton(ctx, "Edit") {
                showAddOrEditDialog(server)
            }.apply { layoutParams = InfinityUi.marginLp(width = ViewGroup.LayoutParams.WRAP_CONTENT, right = dp(5)) })

            btns.addView(InfinityUi.makeDangerButton(ctx, "Remove") {
                val updated = MinecraftServerPinger.loadServers().filterNot { it.id == server.id }
                MinecraftServerPinger.saveServers(updated)
                pingResults.remove(server.id)
                renderList()
            })
            col.addView(btns)
            card.addView(col)

            card.addView(TextView(ctx).apply {
                text = if (server.favorite) "★" else "☆"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                setTextColor(if (server.favorite) ContextCompat.getColor(ctx, R.color.inf_warning) else ContextCompat.getColor(ctx, R.color.inf_text_muted))
                setPadding(dp(8), dp(4), dp(4), dp(4))
                setOnClickListener {
                    val list = MinecraftServerPinger.loadServers()
                    list.firstOrNull { it.id == server.id }?.let { it.favorite = !it.favorite }
                    MinecraftServerPinger.saveServers(list)
                    renderList()
                }
            })
            listHost.addView(card)
        }
    }

    private fun pingSingle(server: MinecraftServerPinger.SavedServer) {
        if (server.id in pingingIds) return
        pingingIds.add(server.id)
        renderList()
        viewLifecycleOwner.lifecycleScope.launch {
            val res = MinecraftServerPinger.pingServer(server.address, server.port)
            pingingIds.remove(server.id)
            pingResults[server.id] = res
            if (isAdded) renderList()
        }
    }

    private fun pingAllServers() {
        val all = MinecraftServerPinger.loadServers()
        if (all.isEmpty()) {
            InfinityToast.info(context, "Add a server first to check its status.")
            return
        }
        all.forEach { pingSingle(it) }
    }

    private fun quickJoinServer(server: MinecraftServerPinger.SavedServer) {
        val ctx = context ?: return
        val list = MinecraftServerPinger.loadServers()
        list.firstOrNull { it.id == server.id }?.lastJoinedMs = System.currentTimeMillis()
        MinecraftServerPinger.saveServers(list)

        if (!server.linkedInstanceDir.isNullOrBlank()) {
            val allInst = try { Instances.loadAllInstances() } catch (_: Exception) { emptyList() }
            allInst.firstOrNull { it.directoryName == server.linkedInstanceDir }?.let {
                Instances.setSelectedInstance(it)
            }
        }
        InfinityPrefs.setPendingQuickJoinServer(ctx, server.address, server.port)
        InfinityToast.info(ctx, "Launching Minecraft to join ${displayAddr(server)}…")
        ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true)
    }

    private fun showAddOrEditDialog(existing: MinecraftServerPinger.SavedServer?) {
        val ctx = context ?: return
        val dp = { v: Int -> InfinityUi.dp(ctx, v) }
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(6))
        }
        val nameIn = InfinityUi.makeInput(ctx, "Server Name (e.g. My SMP)", existing?.name ?: "").apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        val addrIn = InfinityUi.makeInput(ctx, "Server Address / IP (e.g. play.example.net)", existing?.address ?: "").apply {
            layoutParams = InfinityUi.marginLp(bottom = dp(8))
        }
        val portIn = InfinityUi.makeInput(ctx, "Port (default 25565)", (existing?.port ?: 25565).toString())
        box.addView(nameIn)
        box.addView(addrIn)
        box.addView(portIn)

        AlertDialog.Builder(ctx)
            .setTitle(if (existing == null) "Add Minecraft Server" else "Edit Server")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val rawAddr = addrIn.text.toString().trim()
                if (rawAddr.isBlank()) {
                    InfinityToast.warn(ctx, "Server address is required.")
                    return@setPositiveButton
                }
                val (host, parsedPort) = if (rawAddr.contains(":") && !rawAddr.startsWith("[")) {
                    val p = rawAddr.substringAfterLast(':').toIntOrNull()
                    if (p != null) rawAddr.substringBeforeLast(':') to p else rawAddr to 25565
                } else rawAddr to (portIn.text.toString().trim().toIntOrNull() ?: 25565)

                val finalPort = parsedPort.coerceIn(1, 65535)
                val finalName = nameIn.text.toString().trim().ifBlank { host }
                val list = MinecraftServerPinger.loadServers()
                if (existing == null) {
                    list.add(MinecraftServerPinger.SavedServer(name = finalName, address = host, port = finalPort))
                } else {
                    list.firstOrNull { it.id == existing.id }?.apply {
                        name = finalName
                        address = host
                        port = finalPort
                    }
                }
                MinecraftServerPinger.saveServers(list)
                renderList()
                InfinityToast.success(ctx, "Saved server '$finalName'.")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
