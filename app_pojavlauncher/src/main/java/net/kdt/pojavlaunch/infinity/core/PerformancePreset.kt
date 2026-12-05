package net.kdt.pojavlaunch.infinity.core

import android.content.Context
import net.kdt.pojavlaunch.Architecture
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.prefs.LauncherPreferences
import net.kdt.pojavlaunch.utils.MCOptionUtils
import java.io.File

enum class PerformancePreset(
    val displayName: String,
    val tag: String,
    val renderDistance: Int,
    val simulationDistance: Int,
    val graphicsMode: Int, // 0 = Fast, 1 = Fancy, 2 = Fabulous
    val smoothLighting: Int, // 0 = Off, 1 = Min, 2 = Max
    val clouds: String, // "false", "fast", "true"
    val particles: Int, // 0 = All, 1 = Decreased, 2 = Minimal
    val entityDistanceScaling: Float,
    val mipmapLevels: Int,
    val vsync: Boolean,
    val maxFps: Int, // 260 = Unlimited in MC options.txt
    val resolutionPercent: Int,
    val biomeBlendRadius: Int,
    val entityShadows: Boolean,
    val description: String
) {
    POTATO(
        displayName = "Potato",
        tag = "2GB RAM",
        renderDistance = 2,
        simulationDistance = 4,
        graphicsMode = 0,
        smoothLighting = 0,
        clouds = "false",
        particles = 2,
        entityDistanceScaling = 0.5f,
        mipmapLevels = 0,
        vsync = false,
        maxFps = 30,
        resolutionPercent = 50,
        biomeBlendRadius = 0,
        entityShadows = false,
        description = "Minimum chunk radius (2), 50% render scale, no clouds/shadows/mipmaps, minimal particles, 30 FPS cap to reduce CPU/GPU spikes and heat on 2GB RAM phones."
    ),
    ULTRA_LOW(
        displayName = "Ultra Low",
        tag = "2–3GB RAM",
        renderDistance = 4,
        simulationDistance = 4,
        graphicsMode = 0,
        smoothLighting = 0,
        clouds = "false",
        particles = 2,
        entityDistanceScaling = 0.6f,
        mipmapLevels = 0,
        vsync = false,
        maxFps = 40,
        resolutionPercent = 60,
        biomeBlendRadius = 0,
        entityShadows = false,
        description = "4-chunk view distance, 60% render resolution, fast graphics, no smooth lighting or clouds, minimal particles."
    ),
    LOW(
        displayName = "Low",
        tag = "3–4GB RAM",
        renderDistance = 6,
        simulationDistance = 5,
        graphicsMode = 0,
        smoothLighting = 1,
        clouds = "fast",
        particles = 1,
        entityDistanceScaling = 0.75f,
        mipmapLevels = 1,
        vsync = false,
        maxFps = 60,
        resolutionPercent = 75,
        biomeBlendRadius = 1,
        entityShadows = false,
        description = "6-chunk view distance, 75% resolution, fast graphics & clouds, minimum smooth lighting, decreased particles, 60 FPS cap."
    ),
    BALANCED(
        displayName = "Balanced",
        tag = "4–6GB RAM",
        renderDistance = 8,
        simulationDistance = 6,
        graphicsMode = 1,
        smoothLighting = 2,
        clouds = "fast",
        particles = 1,
        entityDistanceScaling = 1.0f,
        mipmapLevels = 2,
        vsync = true,
        maxFps = 60,
        resolutionPercent = 85,
        biomeBlendRadius = 2,
        entityShadows = true,
        description = "8-chunk view distance, 85% resolution, fancy graphics with smooth lighting, VSync enabled for steady frame pacing."
    ),
    SMOOTH_FPS(
        displayName = "Smooth FPS",
        tag = "Latency",
        renderDistance = 6,
        simulationDistance = 5,
        graphicsMode = 0,
        smoothLighting = 1,
        clouds = "false",
        particles = 2,
        entityDistanceScaling = 0.75f,
        mipmapLevels = 0,
        vsync = false,
        maxFps = 120,
        resolutionPercent = 70,
        biomeBlendRadius = 0,
        entityShadows = false,
        description = "Prioritizes lower GPU fill-rate (70% scale, fast graphics, no VSync/clouds/mipmaps) with 120 FPS ceiling. Actual frame rate depends on device GPU, version, and mods."
    ),
    CUSTOM(
        displayName = "Custom",
        tag = "Manual",
        renderDistance = 8,
        simulationDistance = 6,
        graphicsMode = 0,
        smoothLighting = 1,
        clouds = "fast",
        particles = 1,
        entityDistanceScaling = 1.0f,
        mipmapLevels = 1,
        vsync = false,
        maxFps = 60,
        resolutionPercent = 80,
        biomeBlendRadius = 1,
        entityShadows = true,
        description = "Manually tuned optimization values in options.txt and launcher resolution."
    );

    fun summaryChanges(): String = buildString {
        append("• Render Distance: $renderDistance chunks\n")
        append("• Simulation Distance: $simulationDistance chunks\n")
        append("• Resolution Scale: $resolutionPercent%\n")
        append("• Graphics: ${if (graphicsMode == 0) "Fast" else "Fancy"} | Smooth Lighting: ${when (smoothLighting) { 0 -> "Off"; 1 -> "Min"; else -> "Max" }}\n")
        append("• Clouds: $clouds | Particles: ${when (particles) { 2 -> "Minimal"; 1 -> "Decreased"; else -> "All" }}\n")
        append("• Entity Distance: ${(entityDistanceScaling * 100).toInt()}% | Mipmaps: $mipmapLevels | Shadows: ${if (entityShadows) "On" else "Off"}\n")
        append("• VSync: ${if (vsync) "On" else "Off"} | FPS Cap: ${if (maxFps >= 260) "Unlimited" else "$maxFps FPS"}")
    }

    fun applyTo(context: Context, gameDir: File) {
        if (!gameDir.exists()) gameDir.mkdirs()
        MCOptionUtils.load(gameDir.absolutePath)
        MCOptionUtils.set("renderDistance", renderDistance.toString())
        MCOptionUtils.set("simulationDistance", simulationDistance.toString())
        MCOptionUtils.set("graphicsMode", graphicsMode.toString())
        MCOptionUtils.set("fancyGraphics", (graphicsMode > 0).toString())
        MCOptionUtils.set("ao", smoothLighting.toString())
        MCOptionUtils.set("renderClouds", clouds)
        MCOptionUtils.set("particles", particles.toString())
        MCOptionUtils.set("entityDistanceScaling", entityDistanceScaling.toString())
        MCOptionUtils.set("mipmapLevels", mipmapLevels.toString())
        MCOptionUtils.set("enableVsync", vsync.toString())
        MCOptionUtils.set("maxFps", maxFps.toString())
        MCOptionUtils.set("biomeBlendRadius", biomeBlendRadius.toString())
        MCOptionUtils.set("entityShadows", entityShadows.toString())
        MCOptionUtils.save()

        LauncherPreferences.DEFAULT_PREF.edit()
            .putInt("resolutionRatio", resolutionPercent)
            .putBoolean("force_vsync", vsync)
            .apply()
        LauncherPreferences.loadPreferences(context)
        InfinityPrefs.setPerformancePreset(context, name)
    }

    companion object {
        fun fromName(name: String?): PerformancePreset =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: BALANCED

        /** Computes safe recommended RAM allocation in MB leaving adequate headroom for Android OS. */
        @JvmStatic
        fun recommendedRamMb(ctx: Context): Int {
            val total = Tools.getTotalDeviceMemory(ctx)
            if (Architecture.is32BitsDevice()) {
                return when {
                    total < 1536 -> 448
                    total < 2048 -> 576
                    else -> 696
                }
            }
            return when {
                total < 1536 -> 448
                total < 2300 -> 640
                total < 3300 -> 936
                total < 4400 -> 1152
                total < 6400 -> 1536
                total < 8400 -> 2048
                else -> 2560
            }
        }

        /** Maximum safe RAM that keeps Android system services from immediately OOM-killing Minecraft. */
        @JvmStatic
        fun maxSafeRamMb(ctx: Context): Int {
            val total = Tools.getTotalDeviceMemory(ctx)
            if (Architecture.is32BitsDevice()) {
                return 768.coerceAtMost((total * 0.55f).toInt().coerceAtLeast(384))
            }
            val reservedForAndroid = when {
                total <= 2300 -> 1150
                total <= 3300 -> 1400
                total <= 4400 -> 1700
                total <= 6400 -> 2200
                else -> 2800
            }
            val computed = total - reservedForAndroid
            return computed.coerceIn(384, 6144)
        }

        @JvmStatic
        fun minRamMb(): Int = 256

        @JvmStatic
        fun clampSafeRamMb(ctx: Context, requestedMb: Int): Int {
            val maxSafe = maxSafeRamMb(ctx)
            return requestedMb.coerceIn(minRamMb(), maxSafe)
        }

        fun ramAdvice(ctx: Context): String {
            val stats = InfinityUi.readDeviceStats(ctx)
            val total = stats.totalRamMb
            val rec = recommendedRamMb(ctx)
            val maxSafe = maxSafeRamMb(ctx)
            val tier = when {
                total <= 2300 -> "2GB class device — keep 512–640 MB allocated and use Potato / Ultra Low."
                total <= 3300 -> "3GB class device — 768–960 MB recommended; avoid large modpacks."
                total <= 4400 -> "4GB class device — 1024–1280 MB recommended for vanilla & light Fabric."
                total <= 6400 -> "6GB class device — 1536–2048 MB works well with most modded setups."
                else -> "8GB+ class device — 2048–3072 MB works well; over-allocating causes longer GC pauses."
            }
            return "$tier\nRecommended: $rec MB  •  Safe cap: $maxSafe MB (reserves ${total - maxSafe} MB for Android & native graphics drivers)."
        }
    }
}
