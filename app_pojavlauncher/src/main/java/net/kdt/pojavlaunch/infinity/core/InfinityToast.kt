package net.kdt.pojavlaunch.infinity.core

import android.content.Context
import android.widget.Toast
import net.kdt.pojavlaunch.LauncherActivity
import net.kdt.pojavlaunch.Tools

object InfinityToast {
    enum class Level { INFO, SUCCESS, WARNING, ERROR }

    @JvmStatic
    fun show(context: Context?, message: String, level: Level = Level.INFO) {
        NotificationCenterStore.record(message, level.name)
        if (context == null) return
        Tools.runOnUiThread {
            if (context is LauncherActivity && InfinityPrefs.isBannerNotificationsEnabled(context)) {
                context.showNotificationBanner(message, level.name)
            } else {
                val duration = if (level == Level.ERROR || level == Level.WARNING) Toast.LENGTH_LONG else Toast.LENGTH_SHORT
                Toast.makeText(context.applicationContext, message, duration).show()
            }
        }
    }

    @JvmStatic fun info(ctx: Context?, msg: String) = show(ctx, msg, Level.INFO)
    @JvmStatic fun success(ctx: Context?, msg: String) = show(ctx, msg, Level.SUCCESS)
    @JvmStatic fun warn(ctx: Context?, msg: String) = show(ctx, msg, Level.WARNING)
    @JvmStatic fun error(ctx: Context?, msg: String) = show(ctx, msg, Level.ERROR)
}
