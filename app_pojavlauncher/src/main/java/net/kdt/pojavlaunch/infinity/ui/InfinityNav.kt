package net.kdt.pojavlaunch.infinity.ui

import androidx.annotation.DrawableRes
import androidx.fragment.app.Fragment
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.infinity.core.InfinityDesignStore

/**
 * Unified 12-item single-sidebar navigation for Infinity Launcher.
 * Order matches the requested default and supports live user reordering via Sidebar Designer.
 */
enum class InfinityNav(
    val id: String,
    val label: String,
    @DrawableRes val iconRes: Int,
    val fragmentClass: Class<out Fragment>
) {
    HOME("HOME", "Home", R.drawable.ic_inf_home, HomeDashboardFragment::class.java),
    VERSIONS("VERSIONS", "Versions", R.drawable.ic_inf_versions, VersionsFragment::class.java),
    CONTENT_HUB("CONTENT_HUB", "Content Hub", R.drawable.ic_inf_content_hub, ContentHubFragment::class.java),
    ACCOUNTS("ACCOUNTS", "Accounts", R.drawable.ic_inf_accounts, AccountsFragment::class.java),
    SKINS("SKINS", "Skins", R.drawable.ic_inf_skins, SkinStudioFragment::class.java),
    WORLDS("WORLDS", "Worlds", R.drawable.ic_inf_worlds, WorldsFragment::class.java),
    SERVERS("SERVERS", "Servers", R.drawable.ic_inf_servers, ServersFragment::class.java),
    DOWNLOADS("DOWNLOADS", "Downloads", R.drawable.ic_inf_downloads, DownloadsFragment::class.java),
    FILES("FILES", "Files", R.drawable.ic_inf_files, FileManagerFragment::class.java),
    TOOLS("TOOLS", "Tools", R.drawable.ic_inf_tools, ToolsCenterFragment::class.java),
    CUSTOMIZE("CUSTOMIZE", "Customize Launcher", R.drawable.ic_inf_customize, CustomizeStudioFragment::class.java),
    SETTINGS("SETTINGS", "Settings", R.drawable.ic_inf_settings, SettingsHubFragment::class.java);

    companion object {
        @JvmStatic
        fun fromId(id: String?): InfinityNav {
            if (id.equals("MODS", ignoreCase = true) || id.equals("MODPACKS", ignoreCase = true)) {
                return CONTENT_HUB
            }
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: HOME
        }

        @JvmStatic
        fun fromFragment(fragment: Fragment?): InfinityNav? {
            if (fragment == null) return null
            if (fragment is AboutInfinityFragment) return SETTINGS
            if (fragment is ModsFragment || fragment is ModpacksFragment) return CONTENT_HUB
            return entries.firstOrNull { it.fragmentClass.isInstance(fragment) }
        }

        @JvmStatic
        fun orderedEntries(): List<InfinityNav> {
            val order = InfinityDesignStore.active().sidebar.customOrder
            val out = ArrayList<InfinityNav>(entries.size)
            for (id in order) {
                entries.firstOrNull { it.id == id }?.let { if (it !in out) out.add(it) }
            }
            for (e in entries) if (e !in out) out.add(e)
            return out
        }

        @JvmStatic
        @DrawableRes
        fun iconForKey(key: String?): Int = when (key?.lowercase()) {
            "home" -> R.drawable.ic_inf_home
            "play" -> R.drawable.ic_inf_play
            "versions" -> R.drawable.ic_inf_versions
            "content", "hub" -> R.drawable.ic_inf_content_hub
            "mods" -> R.drawable.ic_inf_mods
            "modpacks" -> R.drawable.ic_inf_modpacks
            "accounts" -> R.drawable.ic_inf_accounts
            "skins" -> R.drawable.ic_inf_skins
            "worlds" -> R.drawable.ic_inf_worlds
            "servers" -> R.drawable.ic_inf_servers
            "downloads" -> R.drawable.ic_inf_downloads
            "files" -> R.drawable.ic_inf_files
            "tools" -> R.drawable.ic_inf_tools
            "customize", "theme" -> R.drawable.ic_inf_customize
            "settings" -> R.drawable.ic_inf_settings
            "search" -> R.drawable.ic_inf_search
            "bolt", "fps" -> R.drawable.ic_inf_bolt
            "shield" -> R.drawable.ic_inf_shield
            "plugin" -> R.drawable.ic_inf_plugin
            else -> R.drawable.ic_inf_star
        }
    }
}
