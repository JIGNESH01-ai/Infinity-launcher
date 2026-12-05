package net.kdt.pojavlaunch.infinity.ui

import androidx.annotation.DrawableRes
import androidx.fragment.app.Fragment
import net.kdt.pojavlaunch.R

enum class InfinityNav(
    val id: String,
    val label: String,
    @DrawableRes val iconRes: Int,
    val fragmentClass: Class<out Fragment>
) {
    HOME("HOME", "HOME", R.drawable.ic_inf_home, HomeDashboardFragment::class.java),
    VERSIONS("VERSIONS", "VERSIONS", R.drawable.ic_inf_versions, VersionsFragment::class.java),
    MODS("MODS", "MODS", R.drawable.ic_inf_mods, ModsFragment::class.java),
    MODPACKS("MODPACKS", "MODPACKS", R.drawable.ic_inf_modpacks, ModpacksFragment::class.java),
    ACCOUNTS("ACCOUNTS", "ACCOUNTS", R.drawable.ic_inf_accounts, AccountsFragment::class.java),
    SKINS("SKINS", "SKINS", R.drawable.ic_inf_skins, SkinStudioFragment::class.java),
    WORLDS("WORLDS", "WORLDS", R.drawable.ic_inf_worlds, WorldsFragment::class.java),
    SERVERS("SERVERS", "SERVERS", R.drawable.ic_inf_servers, ServersFragment::class.java),
    DOWNLOADS("DOWNLOADS", "DOWNLOADS", R.drawable.ic_inf_downloads, DownloadsFragment::class.java),
    FILES("FILES", "FILES", R.drawable.ic_inf_files, FileManagerFragment::class.java),
    TOOLS("TOOLS", "TOOLS", R.drawable.ic_inf_tools, ToolsCenterFragment::class.java),
    SETTINGS("SETTINGS", "SETTINGS", R.drawable.ic_inf_settings, SettingsHubFragment::class.java);

    companion object {
        @JvmStatic
        fun fromId(id: String?): InfinityNav =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: HOME

        @JvmStatic
        fun fromFragment(fragment: Fragment?): InfinityNav? {
            if (fragment == null) return null
            if (fragment is AboutInfinityFragment) return SETTINGS
            return entries.firstOrNull { it.fragmentClass.isInstance(fragment) }
        }
    }
}
