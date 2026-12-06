package net.kdt.pojavlaunch.infinity.core

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.media.MediaPlayer
import android.net.Uri
import net.kdt.pojavlaunch.R
import net.kdt.pojavlaunch.Tools
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Complete persistent Design Studio data store for Infinity Launcher.
 * Persists active design, Undo/Redo history, My Designs library, saved static & animated
 * background libraries, community theme presets + report flags, strict JSON schema validation,
 * and natural-language Theme Creator generator.
 */
object InfinityDesignStore {
    const val SCHEMA_VERSION = 1
    private const val MAX_UNDO = 30
    private const val PREF_FILE = "infinity_design_meta"
    private const val KEY_ACTIVE_ID = "active_design_id"

    enum class BiomeBg(val id: String, val label: String, val drawableRes: Int, val accentHint: Int, val desc: String) {
        MOUNTAINS("mountains", "Mountains", R.drawable.bg_biome_mountains, 0xFF1E88FF.toInt(), "Snowy aurora alpine valley"),
        FOREST("forest", "Forest", R.drawable.bg_biome_forest, 0xFF22C55E.toInt(), "Golden twilight oak & pine clearing"),
        CHERRY("cherry", "Cherry Grove", R.drawable.bg_biome_cherry, 0xFFF472B6.toInt(), "Pink sakura evening meadow"),
        NETHER("nether", "Nether", R.drawable.bg_biome_nether, 0xFFF97316.toInt(), "Crimson basalt cavern & lava glow"),
        END("end", "End Dimension", R.drawable.bg_biome_end, 0xFFA855F7.toInt(), "Floating islands & cosmic void"),
        OCEAN("ocean", "Ocean", R.drawable.bg_biome_ocean, 0xFF06B6D4.toInt(), "Moonlit prismarine coral cove"),
        HERO("default_hero", "Infinity Classic", R.drawable.bg_infinity_hero, 0xFF1E88FF.toInt(), "Original Infinity night horizon");

        companion object {
            fun fromId(id: String?): BiomeBg = entries.firstOrNull { it.id == id } ?: MOUNTAINS
        }
    }

    enum class BuiltinAnimEffect(val id: String, val label: String, val desc: String) {
        NONE("none", "None (Static)", "Best battery & lowest RAM usage"),
        FIREFLIES("fireflies", "Forest Fireflies", "Warm gently drifting twilight lights"),
        CHERRY_PETALS("cherry_petals", "Cherry Petals", "Floating pink sakura blossom petals"),
        NETHER_EMBERS("nether_embers", "Nether Embers", "Rising glowing lava sparks"),
        END_VOID("end_void", "End Void Dust", "Floating purple cosmic particles"),
        OCEAN_BUBBLES("ocean_bubbles", "Ocean Bubbles", "Rising translucent underwater bubbles"),
        SNOWFALL("snowfall", "Mountain Snowfall", "Crisp drifting alpine snowflakes"),
        STARFIELD("starfield", "Twinkling Stars", "Minimal low-CPU starry night shimmer"),
        AURORA("aurora", "Aurora Ribbons", "Soft swaying polar light bands");

        companion object {
            fun fromId(id: String?): BuiltinAnimEffect = entries.firstOrNull { it.id == id } ?: NONE
        }
    }

    data class SavedMediaItem(
        val id: String,
        val name: String,
        val filePath: String,
        val format: String, // PNG, JPG, WEBP, GIF, MP4
        val addedAtMs: Long
    ) {
        fun toJson() = JSONObject()
            .put("id", id)
            .put("name", name)
            .put("filePath", filePath)
            .put("format", format)
            .put("addedAtMs", addedAtMs)

        companion object {
            fun fromJson(o: JSONObject) = SavedMediaItem(
                id = o.optString("id", UUID.randomUUID().toString().take(8)),
                name = o.optString("name", "Background"),
                filePath = o.optString("filePath", ""),
                format = o.optString("format", "JPG"),
                addedAtMs = o.optLong("addedAtMs", 0L)
            )
        }
    }

    data class ThemeConfig(
        var accentColor: Int = 0xFF1E88FF.toInt(),
        var accentGlowColor: Int = 0xFF38BDF8.toInt(),
        var bgColor: Int = 0xFF0A0E16.toInt(),
        var sidebarColor: Int = 0xE6090C14.toInt(),
        var topbarColor: Int = 0xCC0D121D.toInt(),
        var cardColor: Int = 0xFF151C2B.toInt(),
        var cardElevatedColor: Int = 0xFF1D263A.toInt(),
        var borderColor: Int = 0xFF26334D.toInt(),
        var textPrimaryColor: Int = 0xFFF8FAFC.toInt(),
        var textSecondaryColor: Int = 0xFF94A3B8.toInt(),
        var playButtonColor: Int = 0xFF22C55E.toInt(),
        var playButtonEndColor: Int = 0xFF16A34A.toInt(),
        var iconTintColor: Int = 0xFFE2E8F0.toInt(),
        var cardRadiusDp: Int = 12,
        var buttonRadiusDp: Int = 10,
        var cardAlpha: Int = 228,
        var fontStyle: String = "DEFAULT", // DEFAULT, SANS, SERIF, MONO, CUSTOM
        var customFontPath: String = "",
        var customLogoPath: String = "",
        var customLoadingBgPath: String = "",
        var customClickSoundPath: String = "",
        var customLaunchSoundPath: String = "",
        var languageCode: String = "system"
    ) {
        fun toJson() = JSONObject()
            .put("accentColor", accentColor)
            .put("accentGlowColor", accentGlowColor)
            .put("bgColor", bgColor)
            .put("sidebarColor", sidebarColor)
            .put("topbarColor", topbarColor)
            .put("cardColor", cardColor)
            .put("cardElevatedColor", cardElevatedColor)
            .put("borderColor", borderColor)
            .put("textPrimaryColor", textPrimaryColor)
            .put("textSecondaryColor", textSecondaryColor)
            .put("playButtonColor", playButtonColor)
            .put("playButtonEndColor", playButtonEndColor)
            .put("iconTintColor", iconTintColor)
            .put("cardRadiusDp", cardRadiusDp)
            .put("buttonRadiusDp", buttonRadiusDp)
            .put("cardAlpha", cardAlpha)
            .put("fontStyle", fontStyle)
            .put("customFontPath", customFontPath)
            .put("customLogoPath", customLogoPath)
            .put("customLoadingBgPath", customLoadingBgPath)
            .put("customClickSoundPath", customClickSoundPath)
            .put("customLaunchSoundPath", customLaunchSoundPath)
            .put("languageCode", languageCode)

        companion object {
            fun fromJson(o: JSONObject?) = if (o == null) ThemeConfig() else ThemeConfig(
                accentColor = o.optInt("accentColor", 0xFF1E88FF.toInt()),
                accentGlowColor = o.optInt("accentGlowColor", 0xFF38BDF8.toInt()),
                bgColor = o.optInt("bgColor", 0xFF0A0E16.toInt()),
                sidebarColor = o.optInt("sidebarColor", 0xE6090C14.toInt()),
                topbarColor = o.optInt("topbarColor", 0xCC0D121D.toInt()),
                cardColor = o.optInt("cardColor", 0xFF151C2B.toInt()),
                cardElevatedColor = o.optInt("cardElevatedColor", 0xFF1D263A.toInt()),
                borderColor = o.optInt("borderColor", 0xFF26334D.toInt()),
                textPrimaryColor = o.optInt("textPrimaryColor", 0xFFF8FAFC.toInt()),
                textSecondaryColor = o.optInt("textSecondaryColor", 0xFF94A3B8.toInt()),
                playButtonColor = o.optInt("playButtonColor", 0xFF22C55E.toInt()),
                playButtonEndColor = o.optInt("playButtonEndColor", 0xFF16A34A.toInt()),
                iconTintColor = o.optInt("iconTintColor", 0xFFE2E8F0.toInt()),
                cardRadiusDp = o.optInt("cardRadiusDp", 12).coerceIn(0, 28),
                buttonRadiusDp = o.optInt("buttonRadiusDp", 10).coerceIn(0, 32),
                cardAlpha = o.optInt("cardAlpha", 228).coerceIn(60, 255),
                fontStyle = o.optString("fontStyle", "DEFAULT"),
                customFontPath = o.optString("customFontPath", ""),
                customLogoPath = o.optString("customLogoPath", ""),
                customLoadingBgPath = o.optString("customLoadingBgPath", ""),
                customClickSoundPath = o.optString("customClickSoundPath", ""),
                customLaunchSoundPath = o.optString("customLaunchSoundPath", ""),
                languageCode = o.optString("languageCode", "system")
            )
        }
    }

    data class BackgroundConfig(
        var mode: String = "BIOME", // BIOME, CUSTOM_IMAGE, ANIMATED_CUSTOM, SOLID
        var biomeId: String = BiomeBg.MOUNTAINS.id,
        var customImagePath: String = "",
        var brightness: Float = 0.92f, // 0.2..1.5
        var blurRadius: Float = 0f,    // 0..25 (API 31+ RenderEffect)
        var scaleMode: String = "CROP", // CROP, FIT, FILL, CENTER
        var posX: Float = 0.5f,        // 0..1
        var posY: Float = 0.5f,        // 0..1
        var overlayAlpha: Int = 78,    // 0..225
        var overlayColor: Int = 0xFF060911.toInt()
    ) {
        fun toJson() = JSONObject()
            .put("mode", mode)
            .put("biomeId", biomeId)
            .put("customImagePath", customImagePath)
            .put("brightness", brightness.toDouble())
            .put("blurRadius", blurRadius.toDouble())
            .put("scaleMode", scaleMode)
            .put("posX", posX.toDouble())
            .put("posY", posY.toDouble())
            .put("overlayAlpha", overlayAlpha)
            .put("overlayColor", overlayColor)

        companion object {
            fun fromJson(o: JSONObject?) = if (o == null) BackgroundConfig() else BackgroundConfig(
                mode = o.optString("mode", "BIOME"),
                biomeId = o.optString("biomeId", BiomeBg.MOUNTAINS.id),
                customImagePath = o.optString("customImagePath", ""),
                brightness = o.optDouble("brightness", 0.92).toFloat().coerceIn(0.2f, 1.5f),
                blurRadius = o.optDouble("blurRadius", 0.0).toFloat().coerceIn(0f, 25f),
                scaleMode = o.optString("scaleMode", "CROP"),
                posX = o.optDouble("posX", 0.5).toFloat().coerceIn(0f, 1f),
                posY = o.optDouble("posY", 0.5).toFloat().coerceIn(0f, 1f),
                overlayAlpha = o.optInt("overlayAlpha", 78).coerceIn(0, 225),
                overlayColor = o.optInt("overlayColor", 0xFF060911.toInt())
            )
        }
    }

    data class AnimatedThemeConfig(
        var builtinEffect: String = BuiltinAnimEffect.STARFIELD.id,
        var customAnimPath: String = "",
        var customAnimFormat: String = "", // GIF, WEBP, MP4
        var useCustomAnim: Boolean = false,
        var playing: Boolean = true,
        var loop: Boolean = true,
        var speed: Float = 1.0f, // 0.25..2.5
        var pauseOnMinimize: Boolean = true,
        var density: String = "LOW" // LOW, MEDIUM, HIGH (low-end friendly default!)
    ) {
        fun toJson() = JSONObject()
            .put("builtinEffect", builtinEffect)
            .put("customAnimPath", customAnimPath)
            .put("customAnimFormat", customAnimFormat)
            .put("useCustomAnim", useCustomAnim)
            .put("playing", playing)
            .put("loop", loop)
            .put("speed", speed.toDouble())
            .put("pauseOnMinimize", pauseOnMinimize)
            .put("density", density)

        companion object {
            fun fromJson(o: JSONObject?) = if (o == null) AnimatedThemeConfig() else AnimatedThemeConfig(
                builtinEffect = o.optString("builtinEffect", BuiltinAnimEffect.STARFIELD.id),
                customAnimPath = o.optString("customAnimPath", ""),
                customAnimFormat = o.optString("customAnimFormat", ""),
                useCustomAnim = o.optBoolean("useCustomAnim", false),
                playing = o.optBoolean("playing", true),
                loop = o.optBoolean("loop", true),
                speed = o.optDouble("speed", 1.0).toFloat().coerceIn(0.25f, 2.5f),
                pauseOnMinimize = o.optBoolean("pauseOnMinimize", true),
                density = o.optString("density", "LOW")
            )
        }
    }

    data class ElementBox(
        val id: String,
        val label: String,
        var xPct: Float, // center X ratio 0..1 of Home canvas
        var yPct: Float, // center Y ratio 0..1 of Home canvas
        var wDp: Int,
        var hDp: Int,
        var scale: Float = 1.0f,
        var visible: Boolean = true,
        var locked: Boolean = false,
        var align: String = "CENTER", // LEFT, CENTER, RIGHT
        var paddingDp: Int = 8
    ) {
        fun toJson() = JSONObject()
            .put("id", id)
            .put("label", label)
            .put("xPct", xPct.toDouble())
            .put("yPct", yPct.toDouble())
            .put("wDp", wDp)
            .put("hDp", hDp)
            .put("scale", scale.toDouble())
            .put("visible", visible)
            .put("locked", locked)
            .put("align", align)
            .put("paddingDp", paddingDp)

        companion object {
            fun fromJson(o: JSONObject) = ElementBox(
                id = o.optString("id", "el"),
                label = o.optString("label", "Element"),
                xPct = o.optDouble("xPct", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                yPct = o.optDouble("yPct", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                wDp = o.optInt("wDp", 180).coerceIn(48, 520),
                hDp = o.optInt("hDp", 52).coerceIn(28, 420),
                scale = o.optDouble("scale", 1.0).toFloat().coerceIn(0.5f, 2.0f),
                visible = o.optBoolean("visible", true),
                locked = o.optBoolean("locked", false),
                align = o.optString("align", "CENTER"),
                paddingDp = o.optInt("paddingDp", 8).coerceIn(0, 32)
            )
        }
    }

    data class CustomButtonDef(
        val id: String,
        var label: String,
        var iconKey: String = "star", // play, versions, content, accounts, skins, worlds, servers, downloads, files, tools, customize, settings, search, star, bolt
        var customIconPath: String = "",
        var xPct: Float = 0.84f,
        var yPct: Float = 0.22f,
        var wDp: Int = 124,
        var hDp: Int = 38,
        var bgColor: Int = 0xCC1E2638.toInt(),
        var textColor: Int = 0xFFF8FAFC.toInt(),
        var shape: String = "ROUNDED", // ROUNDED, PILL, SQUARE
        var action: String = "OPEN_CONTENT_HUB",
        var actionArg: String = "",
        var visible: Boolean = true,
        var locked: Boolean = false
    ) {
        fun toJson() = JSONObject()
            .put("id", id)
            .put("label", label)
            .put("iconKey", iconKey)
            .put("customIconPath", customIconPath)
            .put("xPct", xPct.toDouble())
            .put("yPct", yPct.toDouble())
            .put("wDp", wDp)
            .put("hDp", hDp)
            .put("bgColor", bgColor)
            .put("textColor", textColor)
            .put("shape", shape)
            .put("action", action)
            .put("actionArg", actionArg)
            .put("visible", visible)
            .put("locked", locked)

        companion object {
            fun fromJson(o: JSONObject) = CustomButtonDef(
                id = o.optString("id", UUID.randomUUID().toString().take(8)),
                label = o.optString("label", "Shortcut").take(28),
                iconKey = o.optString("iconKey", "star"),
                customIconPath = o.optString("customIconPath", ""),
                xPct = o.optDouble("xPct", 0.84).toFloat().coerceIn(0.05f, 0.95f),
                yPct = o.optDouble("yPct", 0.22).toFloat().coerceIn(0.05f, 0.95f),
                wDp = o.optInt("wDp", 124).coerceIn(44, 280),
                hDp = o.optInt("hDp", 38).coerceIn(28, 96),
                bgColor = o.optInt("bgColor", 0xCC1E2638.toInt()),
                textColor = o.optInt("textColor", 0xFFF8FAFC.toInt()),
                shape = o.optString("shape", "ROUNDED"),
                action = o.optString("action", "OPEN_CONTENT_HUB"),
                actionArg = o.optString("actionArg", ""),
                visible = o.optBoolean("visible", true),
                locked = o.optBoolean("locked", false)
            )
        }
    }

    data class SidebarConfig(
        var position: String = "LEFT", // LEFT or RIGHT (strictly ONE sidebar, never duplicated!)
        var widthDp: Int = 168,
        var iconOnly: Boolean = false,
        var itemSpacingDp: Int = 2,
        var style: String = "GLASS", // SOLID, GLASS, BORDERED, FLOATING
        var customOrder: MutableList<String> = defaultNavOrder().toMutableList()
    ) {
        fun toJson() = JSONObject()
            .put("position", position)
            .put("widthDp", widthDp)
            .put("iconOnly", iconOnly)
            .put("itemSpacingDp", itemSpacingDp)
            .put("style", style)
            .put("customOrder", JSONArray(customOrder))

        companion object {
            fun fromJson(o: JSONObject?): SidebarConfig {
                if (o == null) return SidebarConfig()
                val arr = o.optJSONArray("customOrder")
                val parsed = ArrayList<String>()
                val defaults = defaultNavOrder()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val id = arr.optString(i, "")
                        if (id in defaults && id !in parsed) parsed.add(id)
                    }
                }
                for (d in defaults) if (d !in parsed) parsed.add(d)
                return SidebarConfig(
                    position = if (o.optString("position") == "RIGHT") "RIGHT" else "LEFT",
                    widthDp = o.optInt("widthDp", 168).coerceIn(58, 240),
                    iconOnly = o.optBoolean("iconOnly", false),
                    itemSpacingDp = o.optInt("itemSpacingDp", 2).coerceIn(0, 14),
                    style = o.optString("style", "GLASS"),
                    customOrder = parsed
                )
            }
        }
    }

    enum class WidgetType(val id: String, val label: String, val defaultW: Int, val defaultH: Int) {
        FPS_MONITOR("FPS_MONITOR", "FPS Monitor", 118, 46),
        RAM_USAGE("RAM_USAGE", "RAM Usage", 148, 46),
        CPU_USAGE("CPU_USAGE", "CPU Usage", 128, 46),
        MC_VERSION("MC_VERSION", "Minecraft Version", 156, 46),
        ACCOUNT_INFO("ACCOUNT_INFO", "Account Info", 156, 46),
        PLAYTIME("PLAYTIME", "Total Playtime", 136, 46),
        DOWNLOAD_PROGRESS("DOWNLOAD_PROGRESS", "Downloads", 150, 46),
        LAST_WORLD("LAST_WORLD", "Last Played World", 164, 46);

        companion object {
            fun fromId(id: String?): WidgetType? = entries.firstOrNull { it.id == id }
        }
    }

    data class WidgetConfig(
        val id: String,
        val type: String,
        var xPct: Float,
        var yPct: Float,
        var wDp: Int,
        var hDp: Int,
        var visible: Boolean = false, // Clean Home Screen by default — user turns on any widget!
        var locked: Boolean = false,
        var bgAlpha: Int = 175
    ) {
        fun toJson() = JSONObject()
            .put("id", id)
            .put("type", type)
            .put("xPct", xPct.toDouble())
            .put("yPct", yPct.toDouble())
            .put("wDp", wDp)
            .put("hDp", hDp)
            .put("visible", visible)
            .put("locked", locked)
            .put("bgAlpha", bgAlpha)

        companion object {
            fun fromJson(o: JSONObject) = WidgetConfig(
                id = o.optString("id", UUID.randomUUID().toString().take(8)),
                type = o.optString("type", WidgetType.FPS_MONITOR.id),
                xPct = o.optDouble("xPct", 0.14).toFloat().coerceIn(0.05f, 0.95f),
                yPct = o.optDouble("yPct", 0.16).toFloat().coerceIn(0.05f, 0.95f),
                wDp = o.optInt("wDp", 136).coerceIn(76, 300),
                hDp = o.optInt("hDp", 46).coerceIn(32, 120),
                visible = o.optBoolean("visible", false),
                locked = o.optBoolean("locked", false),
                bgAlpha = o.optInt("bgAlpha", 175).coerceIn(0, 255)
            )
        }
    }

    data class AnimationConfig(
        var enabled: Boolean = true,
        var speedMultiplier: Float = 1.0f, // 0.3..2.5
        var buttonAnim: String = "SCALE",  // SCALE, BOUNCE, GLOW, NONE
        var hoverEffect: String = "LIFT",  // LIFT, BORDER_GLOW, NONE
        var clickEffect: String = "PRESS", // PRESS, SPRING, NONE
        var pageTransition: String = "FADE", // FADE, SLIDE, ZOOM, NONE
        var sidebarAnim: String = "SMOOTH", // SMOOTH, SNAP
        var characterAnim: String = "IDLE_WALK" // IDLE_WALK, SLOW_SPIN, BREATHE, STATIC
    ) {
        fun toJson() = JSONObject()
            .put("enabled", enabled)
            .put("speedMultiplier", speedMultiplier.toDouble())
            .put("buttonAnim", buttonAnim)
            .put("hoverEffect", hoverEffect)
            .put("clickEffect", clickEffect)
            .put("pageTransition", pageTransition)
            .put("sidebarAnim", sidebarAnim)
            .put("characterAnim", characterAnim)

        companion object {
            fun fromJson(o: JSONObject?) = if (o == null) AnimationConfig() else AnimationConfig(
                enabled = o.optBoolean("enabled", true),
                speedMultiplier = o.optDouble("speedMultiplier", 1.0).toFloat().coerceIn(0.3f, 2.5f),
                buttonAnim = o.optString("buttonAnim", "SCALE"),
                hoverEffect = o.optString("hoverEffect", "LIFT"),
                clickEffect = o.optString("clickEffect", "PRESS"),
                pageTransition = o.optString("pageTransition", "FADE"),
                sidebarAnim = o.optString("sidebarAnim", "SMOOTH"),
                characterAnim = o.optString("characterAnim", "IDLE_WALK")
            )
        }
    }

    data class DesignPreset(
        val id: String = "default",
        var name: String = "Infinity Aurora",
        var creator: String = "JIGNESHGAMING",
        var description: String = "Clean dark gaming launcher over misty aurora mountain peaks.",
        var tags: List<String> = listOf("dark", "blue", "minimal", "official"),
        var createdAtMs: Long = System.currentTimeMillis(),
        var theme: ThemeConfig = ThemeConfig(),
        var background: BackgroundConfig = BackgroundConfig(),
        var animated: AnimatedThemeConfig = AnimatedThemeConfig(),
        var homeElements: MutableList<ElementBox> = defaultHomeElements(),
        var customButtons: MutableList<CustomButtonDef> = mutableListOf(),
        var sidebar: SidebarConfig = SidebarConfig(),
        var widgets: MutableList<WidgetConfig> = defaultWidgets(),
        var animation: AnimationConfig = AnimationConfig()
    ) {
        fun deepCopy(newId: String = id, newName: String = name): DesignPreset {
            val parsed = fromJson(toJson())
            return parsed.copy(id = newId, name = newName)
        }

        fun element(id: String): ElementBox {
            return homeElements.firstOrNull { it.id == id }
                ?: defaultHomeElements().first { it.id == id }.also { homeElements.add(it) }
        }

        fun toJson(): JSONObject = JSONObject()
            .put("format", "infinity-theme")
            .put("schemaVersion", SCHEMA_VERSION)
            .put("id", id)
            .put("name", name)
            .put("creator", creator)
            .put("description", description)
            .put("tags", JSONArray(tags))
            .put("createdAtMs", createdAtMs)
            .put("theme", theme.toJson())
            .put("background", background.toJson())
            .put("animated", animated.toJson())
            .put("homeElements", JSONArray().apply { homeElements.forEach { put(it.toJson()) } })
            .put("customButtons", JSONArray().apply { customButtons.forEach { put(it.toJson()) } })
            .put("sidebar", sidebar.toJson())
            .put("widgets", JSONArray().apply { widgets.forEach { put(it.toJson()) } })
            .put("animation", animation.toJson())

        companion object {
            fun fromJson(o: JSONObject): DesignPreset {
                val elArr = o.optJSONArray("homeElements")
                val els = ArrayList<ElementBox>()
                if (elArr != null) {
                    for (i in 0 until elArr.length()) {
                        elArr.optJSONObject(i)?.let { els.add(ElementBox.fromJson(it)) }
                    }
                }
                for (def in defaultHomeElements()) {
                    if (els.none { it.id == def.id }) els.add(def)
                }

                val btnArr = o.optJSONArray("customButtons")
                val btns = ArrayList<CustomButtonDef>()
                if (btnArr != null) {
                    for (i in 0 until btnArr.length()) {
                        btnArr.optJSONObject(i)?.let { btns.add(CustomButtonDef.fromJson(it)) }
                    }
                }

                val wArr = o.optJSONArray("widgets")
                val ws = ArrayList<WidgetConfig>()
                if (wArr != null) {
                    for (i in 0 until wArr.length()) {
                        wArr.optJSONObject(i)?.let { ws.add(WidgetConfig.fromJson(it)) }
                    }
                }
                for (dw in defaultWidgets()) {
                    if (ws.none { it.type == dw.type }) ws.add(dw)
                }

                val tagArr = o.optJSONArray("tags")
                val tags = ArrayList<String>()
                if (tagArr != null) {
                    for (i in 0 until tagArr.length()) {
                        tagArr.optString(i, "").takeIf { it.isNotBlank() }?.let { tags.add(it.take(24)) }
                    }
                }

                return DesignPreset(
                    id = o.optString("id", UUID.randomUUID().toString().take(8)).take(48),
                    name = o.optString("name", "Custom Design").take(48),
                    creator = o.optString("creator", "Player").take(32),
                    description = o.optString("description", "").take(200),
                    tags = tags,
                    createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                    theme = ThemeConfig.fromJson(o.optJSONObject("theme")),
                    background = BackgroundConfig.fromJson(o.optJSONObject("background")),
                    animated = AnimatedThemeConfig.fromJson(o.optJSONObject("animated")),
                    homeElements = els,
                    customButtons = btns,
                    sidebar = SidebarConfig.fromJson(o.optJSONObject("sidebar")),
                    widgets = ws,
                    animation = AnimationConfig.fromJson(o.optJSONObject("animation"))
                )
            }
        }
    }

    const val EL_CHAR_NAME = "char_name"
    const val EL_CHAR_3D = "char_3d"
    const val EL_PLAY_BTN = "play_btn"
    const val EL_VERSION_PILL = "version_pill"
    const val EL_ACCOUNT_PILL = "account_pill"

    fun defaultNavOrder(): List<String> = listOf(
        "HOME", "VERSIONS", "CONTENT_HUB", "ACCOUNTS", "SKINS", "WORLDS",
        "SERVERS", "DOWNLOADS", "FILES", "TOOLS", "CUSTOMIZE", "SETTINGS"
    )

    fun defaultHomeElements(): MutableList<ElementBox> = mutableListOf(
        ElementBox(EL_CHAR_NAME, "Character Name", xPct = 0.50f, yPct = 0.11f, wDp = 240, hDp = 42, paddingDp = 6),
        ElementBox(EL_CHAR_3D, "3D Character", xPct = 0.50f, yPct = 0.46f, wDp = 220, hDp = 230, paddingDp = 0),
        ElementBox(EL_ACCOUNT_PILL, "Selected Account", xPct = 0.21f, yPct = 0.84f, wDp = 175, hDp = 46, align = "LEFT", paddingDp = 8),
        ElementBox(EL_PLAY_BTN, "PLAY Button", xPct = 0.50f, yPct = 0.84f, wDp = 196, hDp = 54, paddingDp = 12),
        ElementBox(EL_VERSION_PILL, "Version & Loader", xPct = 0.79f, yPct = 0.84f, wDp = 188, hDp = 46, align = "RIGHT", paddingDp = 8)
    )

    fun defaultWidgets(): MutableList<WidgetConfig> = mutableListOf(
        WidgetConfig("w_fps", WidgetType.FPS_MONITOR.id, 0.12f, 0.14f, 116, 44, visible = false),
        WidgetConfig("w_ram", WidgetType.RAM_USAGE.id, 0.13f, 0.28f, 146, 44, visible = false),
        WidgetConfig("w_cpu", WidgetType.CPU_USAGE.id, 0.12f, 0.42f, 126, 44, visible = false),
        WidgetConfig("w_ver", WidgetType.MC_VERSION.id, 0.86f, 0.14f, 152, 44, visible = false),
        WidgetConfig("w_acc", WidgetType.ACCOUNT_INFO.id, 0.86f, 0.28f, 152, 44, visible = false),
        WidgetConfig("w_play", WidgetType.PLAYTIME.id, 0.86f, 0.42f, 134, 44, visible = false),
        WidgetConfig("w_dl", WidgetType.DOWNLOAD_PROGRESS.id, 0.86f, 0.56f, 148, 44, visible = false),
        WidgetConfig("w_world", WidgetType.LAST_WORLD.id, 0.14f, 0.56f, 158, 44, visible = false)
    )

    // ==================== Storage ====================
    @Volatile
    private var cachedActive: DesignPreset? = null
    private val undoStack = ArrayDeque<String>()
    private val redoStack = ArrayDeque<String>()
    private var cachedFontPath: String? = null
    private var cachedTypeface: Typeface? = null

    fun rootDir(): File = File(Tools.DIR_DATA ?: "/tmp", "infinity_designs").apply { mkdirs() }
    fun savedDesignsDir(): File = File(rootDir(), "saved").apply { mkdirs() }
    fun mediaBgDir(): File = File(rootDir(), "backgrounds").apply { mkdirs() }
    fun mediaAnimDir(): File = File(rootDir(), "animations").apply { mkdirs() }
    fun mediaAssetsDir(): File = File(rootDir(), "assets").apply { mkdirs() }
    private fun activeFile(): File = File(rootDir(), "active_design.json")
    private fun bgIndexFile(): File = File(rootDir(), "bg_library.json")
    private fun animIndexFile(): File = File(rootDir(), "anim_library.json")
    private fun reportsFile(): File = File(rootDir(), "reported_themes.json")

    fun invalidateCache() {
        cachedActive = null
        cachedFontPath = null
        cachedTypeface = null
    }

    @JvmStatic
    fun active(): DesignPreset {
        cachedActive?.let { return it }
        val f = activeFile()
        val loaded = if (f.isFile) {
            runCatching { DesignPreset.fromJson(JSONObject(f.readText())) }.getOrNull()
        } else null
        return (loaded ?: DesignPreset()).also { cachedActive = it }
    }

    @JvmStatic
    fun updateActive(context: Context? = null, recordUndo: Boolean = true, mutator: (DesignPreset) -> Unit): DesignPreset {
        val current = active()
        if (recordUndo) {
            pushUndo(current.toJson().toString())
        }
        mutator(current)
        saveActiveFile(current)
        if (context != null) {
            // Keep legacy InfinityPrefs accent & animation toggle synced so existing screens match!
            InfinityPrefs.setAccentColor(context, current.theme.accentColor)
            InfinityPrefs.setAnimationsEnabled(context, current.animation.enabled)
        }
        return current
    }

    @JvmStatic
    fun replaceActive(preset: DesignPreset, context: Context? = null, recordUndo: Boolean = true) {
        if (recordUndo) {
            pushUndo(active().toJson().toString())
        }
        val copy = preset.deepCopy()
        cachedActive = copy
        saveActiveFile(copy)
        if (context != null) {
            InfinityPrefs.setAccentColor(context, copy.theme.accentColor)
            InfinityPrefs.setAnimationsEnabled(context, copy.animation.enabled)
            context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
                .edit().putString(KEY_ACTIVE_ID, copy.id).apply()
        }
    }

    private fun saveActiveFile(preset: DesignPreset) {
        runCatching {
            activeFile().parentFile?.mkdirs()
            activeFile().writeText(preset.toJson().toString(2))
        }
    }

    private fun pushUndo(json: String) {
        if (undoStack.lastOrNull() == json) return
        undoStack.addLast(json)
        while (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        redoStack.clear()
    }

    fun canUndo(): Boolean = undoStack.isNotEmpty()
    fun canRedo(): Boolean = redoStack.isNotEmpty()

    fun undo(context: Context? = null): Boolean {
        if (undoStack.isEmpty()) return false
        redoStack.addLast(active().toJson().toString())
        val prev = undoStack.removeLast()
        val parsed = runCatching { DesignPreset.fromJson(JSONObject(prev)) }.getOrNull() ?: return false
        cachedActive = parsed
        saveActiveFile(parsed)
        context?.let {
            InfinityPrefs.setAccentColor(it, parsed.theme.accentColor)
            InfinityPrefs.setAnimationsEnabled(it, parsed.animation.enabled)
        }
        return true
    }

    fun redo(context: Context? = null): Boolean {
        if (redoStack.isEmpty()) return false
        undoStack.addLast(active().toJson().toString())
        val next = redoStack.removeLast()
        val parsed = runCatching { DesignPreset.fromJson(JSONObject(next)) }.getOrNull() ?: return false
        cachedActive = parsed
        saveActiveFile(parsed)
        context?.let {
            InfinityPrefs.setAccentColor(it, parsed.theme.accentColor)
            InfinityPrefs.setAnimationsEnabled(it, parsed.animation.enabled)
        }
        return true
    }

    fun restoreDefaultLayout(context: Context? = null) {
        updateActive(context, recordUndo = true) { d ->
            d.homeElements = defaultHomeElements()
        }
    }

    // ==================== My Designs CRUD ====================
    fun listSavedDesigns(): List<DesignPreset> {
        return savedDesignsDir().listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.mapNotNull { f -> runCatching { DesignPreset.fromJson(JSONObject(f.readText())) }.getOrNull() }
            ?.sortedByDescending { it.createdAtMs }
            .orEmpty()
    }

    fun saveDesign(preset: DesignPreset): DesignPreset {
        val safeId = preset.id.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { UUID.randomUUID().toString().take(8) }
        val stored = preset.deepCopy(newId = safeId)
        stored.createdAtMs = System.currentTimeMillis()
        File(savedDesignsDir(), "$safeId.json").writeText(stored.toJson().toString(2))
        return stored
    }

    fun saveCurrentAsDesign(name: String, creator: String = "Player", description: String = ""): DesignPreset {
        val id = "design_${System.currentTimeMillis().toString(36)}"
        val copy = active().deepCopy(newId = id, newName = name.trim().ifBlank { "My Design" })
        copy.creator = creator.trim().ifBlank { "Player" }
        copy.description = description.trim()
        return saveDesign(copy)
    }

    fun duplicateDesign(design: DesignPreset): DesignPreset {
        val id = "design_${System.currentTimeMillis().toString(36)}"
        val copy = design.deepCopy(newId = id, newName = "${design.name} (Copy)")
        return saveDesign(copy)
    }

    fun renameDesign(design: DesignPreset, newName: String): DesignPreset {
        val clean = newName.trim().ifBlank { design.name }
        val updated = design.deepCopy(newName = clean)
        File(savedDesignsDir(), "${updated.id}.json").writeText(updated.toJson().toString(2))
        return updated
    }

    fun deleteDesign(id: String): Boolean {
        return File(savedDesignsDir(), "$id.json").delete()
    }

    /** Strict validation when importing any external or community `.infinitytheme.json` file. */
    fun validateAndParseThemeJson(rawJson: String): Result<DesignPreset> {
        if (rawJson.isBlank() || rawJson.length > 512 * 1024) {
            return Result.failure(IllegalArgumentException("Theme file is empty or exceeds 512 KB limit."))
        }
        return try {
            val obj = JSONObject(rawJson)
            val fmt = obj.optString("format", "")
            if (fmt.isNotEmpty() && fmt != "infinity-theme") {
                return Result.failure(IllegalArgumentException("Unsupported theme format: '$fmt'."))
            }
            if (obj.optJSONObject("theme") == null && obj.optJSONObject("background") == null) {
                return Result.failure(IllegalArgumentException("Missing 'theme' or 'background' section in theme JSON."))
            }
            val version = obj.optInt("schemaVersion", 1)
            if (version < 1 || version > SCHEMA_VERSION + 2) {
                return Result.failure(IllegalArgumentException("Incompatible schema version: $version."))
            }
            val parsed = DesignPreset.fromJson(obj)
            // Sanitize any external filesystem paths so imported themes cannot reference arbitrary local paths
            val safeRoot = rootDir().canonicalPath
            if (parsed.background.customImagePath.isNotBlank() &&
                !parsed.background.customImagePath.startsWith(safeRoot)) {
                parsed.background.customImagePath = ""
                if (parsed.background.mode == "CUSTOM_IMAGE") parsed.background.mode = "BIOME"
            }
            if (parsed.animated.customAnimPath.isNotBlank() &&
                !parsed.animated.customAnimPath.startsWith(safeRoot)) {
                parsed.animated.customAnimPath = ""
                parsed.animated.useCustomAnim = false
            }
            if (parsed.theme.customFontPath.isNotBlank() && !parsed.theme.customFontPath.startsWith(safeRoot)) {
                parsed.theme.customFontPath = ""
                if (parsed.theme.fontStyle == "CUSTOM") parsed.theme.fontStyle = "DEFAULT"
            }
            if (parsed.theme.customLogoPath.isNotBlank() && !parsed.theme.customLogoPath.startsWith(safeRoot)) {
                parsed.theme.customLogoPath = ""
            }
            if (parsed.theme.customLoadingBgPath.isNotBlank() && !parsed.theme.customLoadingBgPath.startsWith(safeRoot)) {
                parsed.theme.customLoadingBgPath = ""
            }
            if (parsed.theme.customClickSoundPath.isNotBlank() && !parsed.theme.customClickSoundPath.startsWith(safeRoot)) {
                parsed.theme.customClickSoundPath = ""
            }
            if (parsed.theme.customLaunchSoundPath.isNotBlank() && !parsed.theme.customLaunchSoundPath.startsWith(safeRoot)) {
                parsed.theme.customLaunchSoundPath = ""
            }
            parsed.customButtons.forEach { b ->
                if (b.customIconPath.isNotBlank() && !b.customIconPath.startsWith(safeRoot)) b.customIconPath = ""
                if (b.action == "OPEN_URL" && !b.actionArg.startsWith("https://")) b.actionArg = ""
            }
            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Invalid JSON theme file: ${e.message ?: "parse error"}"))
        }
    }

    // ==================== Static & Animated Background Libraries ====================
    fun listSavedBackgrounds(): List<SavedMediaItem> = readMediaIndex(bgIndexFile()).filter { File(it.filePath).isFile }
    fun listSavedAnimations(): List<SavedMediaItem> = readMediaIndex(animIndexFile()).filter { File(it.filePath).isFile }

    fun importStaticBackground(ctx: Context, uri: Uri, displayName: String, replaceId: String? = null): Result<SavedMediaItem> {
        return try {
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return Result.failure(IllegalStateException("Could not read selected file."))
            if (bytes.size > 20 * 1024 * 1024) {
                return Result.failure(IllegalArgumentException("Image exceeds 20 MB limit."))
            }
            val fmt = detectImageFormat(bytes)
                ?: return Result.failure(IllegalArgumentException("Unsupported format. Use PNG, JPG, JPEG, or WEBP."))
            val id = replaceId ?: "bg_${System.currentTimeMillis().toString(36)}"
            val out = File(mediaBgDir(), "$id.${fmt.lowercase()}")
            out.writeBytes(bytes)
            val list = listSavedBackgrounds().filterNot { it.id == id }.toMutableList()
            val item = SavedMediaItem(id, displayName.substringBeforeLast('.').ifBlank { "Custom BG" }, out.absolutePath, fmt, System.currentTimeMillis())
            list.add(0, item)
            writeMediaIndex(bgIndexFile(), list)
            Result.success(item)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun removeSavedBackground(id: String) {
        val all = readMediaIndex(bgIndexFile())
        all.filter { it.id == id }.forEach { File(it.filePath).delete() }
        writeMediaIndex(bgIndexFile(), all.filterNot { it.id == id })
    }

    fun importAnimatedBackground(ctx: Context, uri: Uri, displayName: String): Result<SavedMediaItem> {
        return try {
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return Result.failure(IllegalStateException("Could not read selected file."))
            if (bytes.size > 40 * 1024 * 1024) {
                return Result.failure(IllegalArgumentException("Animated file exceeds 40 MB limit for low-end safety."))
            }
            val fmt = detectAnimatedFormat(bytes, displayName)
                ?: return Result.failure(IllegalArgumentException("Unsupported format. Select a compatible GIF, animated WEBP, or MP4 file."))
            val id = "anim_${System.currentTimeMillis().toString(36)}"
            val out = File(mediaAnimDir(), "$id.${fmt.lowercase()}")
            out.writeBytes(bytes)
            val list = listSavedAnimations().toMutableList()
            val item = SavedMediaItem(id, displayName.substringBeforeLast('.').ifBlank { "Animated BG" }, out.absolutePath, fmt, System.currentTimeMillis())
            list.add(0, item)
            writeMediaIndex(animIndexFile(), list)
            Result.success(item)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun removeSavedAnimation(id: String) {
        val all = readMediaIndex(animIndexFile())
        all.filter { it.id == id }.forEach { File(it.filePath).delete() }
        writeMediaIndex(animIndexFile(), all.filterNot { it.id == id })
    }

    fun importAssetFile(ctx: Context, uri: Uri, prefix: String, ext: String, maxMb: Int = 10): Result<File> {
        return try {
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return Result.failure(IllegalStateException("Unable to read file."))
            if (bytes.size > maxMb * 1024 * 1024) {
                return Result.failure(IllegalArgumentException("File exceeds ${maxMb} MB limit."))
            }
            val out = File(mediaAssetsDir(), "${prefix}_${System.currentTimeMillis().toString(36)}.$ext")
            out.writeBytes(bytes)
            Result.success(out)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun detectImageFormat(bytes: ByteArray): String? {
        if (bytes.size < 12) return null
        // PNG: 89 50 4E 47
        if (bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()) return "PNG"
        // JPEG: FF D8 FF
        if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()) return "JPG"
        // WEBP: RIFF....WEBP
        if (bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() && bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()) return "WEBP"
        return null
    }

    fun detectAnimatedFormat(bytes: ByteArray, fileName: String): String? {
        if (bytes.size < 12) return null
        // GIF87a / GIF89a
        if (bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte()) return "GIF"
        // WEBP (RIFF....WEBP)
        if (bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() && bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()) return "WEBP"
        // MP4 / ISO BMFF: ....ftyp
        if (bytes[4] == 'f'.code.toByte() && bytes[5] == 't'.code.toByte() && bytes[6] == 'y'.code.toByte() && bytes[7] == 'p'.code.toByte()) return "MP4"
        if (fileName.endsWith(".mp4", true) && bytes.size > 64) return "MP4"
        return null
    }

    private fun readMediaIndex(file: File): List<SavedMediaItem> {
        if (!file.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let { o -> SavedMediaItem.fromJson(o) } }
        }.getOrDefault(emptyList())
    }

    private fun writeMediaIndex(file: File, items: List<SavedMediaItem>) {
        runCatching {
            file.parentFile?.mkdirs()
            val arr = JSONArray()
            items.forEach { arr.put(it.toJson()) }
            file.writeText(arr.toString(2))
        }
    }

    // ==================== Font & Sound helpers ====================
    @JvmStatic
    fun resolveTypeface(): Typeface {
        val t = active().theme
        return when (t.fontStyle) {
            "SANS" -> Typeface.SANS_SERIF
            "SERIF" -> Typeface.SERIF
            "MONO" -> Typeface.MONOSPACE
            "CUSTOM" -> {
                if (t.customFontPath.isNotBlank() && File(t.customFontPath).isFile) {
                    if (cachedFontPath != t.customFontPath || cachedTypeface == null) {
                        cachedTypeface = runCatching { Typeface.createFromFile(t.customFontPath) }.getOrNull()
                        cachedFontPath = t.customFontPath
                    }
                    cachedTypeface ?: Typeface.DEFAULT
                } else Typeface.DEFAULT
            }
            else -> Typeface.DEFAULT
        }
    }

    @JvmStatic
    fun playCustomSoundIfSet(path: String) {
        if (path.isBlank() || !File(path).isFile) return
        runCatching {
            val mp = MediaPlayer()
            mp.setDataSource(path)
            mp.setOnPreparedListener { it.start() }
            mp.setOnCompletionListener { it.release() }
            mp.setOnErrorListener { m, _, _ -> m.release(); true }
            mp.prepareAsync()
        }
    }

    // ==================== Natural-Language Theme Creator ====================
    fun generateThemeFromPrompt(prompt: String): DesignPreset {
        val p = prompt.lowercase().trim()
        val base = active().deepCopy(
            newId = "gen_${System.currentTimeMillis().toString(36)}",
            newName = prompt.trim().take(36).replaceFirstChar { it.uppercase() }.ifBlank { "Custom Generated" }
        )
        base.creator = "Theme Creator"
        base.description = "Generated from: \"${prompt.trim().take(120)}\""

        when {
            ("black" in p || "dark" in p || "luxury" in p || "royal" in p) && ("gold" in p || "amber" in p || "yellow" in p) -> {
                base.theme.apply {
                    accentColor = 0xFFF59E0B.toInt(); accentGlowColor = 0xFFFDE047.toInt()
                    bgColor = 0xFF070709.toInt(); sidebarColor = 0xEE08080A.toInt()
                    topbarColor = 0xCC0D0C09.toInt(); cardColor = 0xFF14120D.toInt()
                    cardElevatedColor = 0xFF1E1A12.toInt(); borderColor = 0xFF524117.toInt()
                    textPrimaryColor = 0xFFFEFCE8.toInt(); textSecondaryColor = 0xFFD6C596.toInt()
                    playButtonColor = 0xFFEAB308.toInt(); playButtonEndColor = 0xFFB45309.toInt()
                    iconTintColor = 0xFFFDE68A.toInt(); cardRadiusDp = 12; buttonRadiusDp = 10
                }
                base.background.apply { mode = "BIOME"; biomeId = BiomeBg.FOREST.id; brightness = 0.72f; overlayAlpha = 135; overlayColor = 0xFF080704.toInt() }
                base.animated.apply { useCustomAnim = false; builtinEffect = BuiltinAnimEffect.FIREFLIES.id }
                base.tags = listOf("dark", "gold", "luxury")
            }
            "nether" in p || "lava" in p || "crimson" in p || "fire" in p || "magma" in p || "redstone" in p -> {
                base.theme.apply {
                    accentColor = 0xFFF97316.toInt(); accentGlowColor = 0xFFFDBA74.toInt()
                    bgColor = 0xFF120706.toInt(); sidebarColor = 0xEC160807.toInt()
                    topbarColor = 0xCC1E0B09.toInt(); cardColor = 0xFF23100E.toInt()
                    cardElevatedColor = 0xFF301613.toInt(); borderColor = 0xFF6B281B.toInt()
                    textPrimaryColor = 0xFFFFF7ED.toInt(); textSecondaryColor = 0xFFFECAA0.toInt()
                    playButtonColor = 0xFFEA580C.toInt(); playButtonEndColor = 0xFFDC2626.toInt()
                    iconTintColor = 0xFFFED7AA.toInt(); cardRadiusDp = 10; buttonRadiusDp = 8
                }
                base.background.apply { mode = "BIOME"; biomeId = BiomeBg.NETHER.id; brightness = 0.94f; overlayAlpha = 88; overlayColor = 0xFF140504.toInt() }
                base.animated.apply { useCustomAnim = false; builtinEffect = BuiltinAnimEffect.NETHER_EMBERS.id }
                base.tags = listOf("nether", "fire", "minecraft")
            }
            "cherry" in p || "sakura" in p || "pink" in p || "blossom" in p || "pastel" in p -> {
                base.theme.apply {
                    accentColor = 0xFFF472B6.toInt(); accentGlowColor = 0xFFFBCFE8.toInt()
                    bgColor = 0xFF170E18.toInt(); sidebarColor = 0xE61A0F1D.toInt()
                    topbarColor = 0xCC221326.toInt(); cardColor = 0xFF26172A.toInt()
                    cardElevatedColor = 0xFF332038.toInt(); borderColor = 0xFF6D3962.toInt()
                    textPrimaryColor = 0xFFFDF2F8.toInt(); textSecondaryColor = 0xFFE9BFD8.toInt()
                    playButtonColor = 0xFFEC4899.toInt(); playButtonEndColor = 0xFFBE185D.toInt()
                    iconTintColor = 0xFFFBCFE8.toInt(); cardRadiusDp = 16; buttonRadiusDp = 18
                }
                base.background.apply { mode = "BIOME"; biomeId = BiomeBg.CHERRY.id; brightness = 0.96f; overlayAlpha = 68; overlayColor = 0xFF180A18.toInt() }
                base.animated.apply { useCustomAnim = false; builtinEffect = BuiltinAnimEffect.CHERRY_PETALS.id }
                base.tags = listOf("cherry", "pink", "pastel")
            }
            "purple" in p || "neon" in p || "cyber" in p || "end" in p || "void" in p || "amethyst" in p -> {
                base.theme.apply {
                    accentColor = 0xFFA855F7.toInt(); accentGlowColor = 0xFFE879F9.toInt()
                    bgColor = 0xFF0C0716.toInt(); sidebarColor = 0xE80D0819.toInt()
                    topbarColor = 0xCC130C24.toInt(); cardColor = 0xFF19102D.toInt()
                    cardElevatedColor = 0xFF241740.toInt(); borderColor = 0xFF6B21A8.toInt()
                    textPrimaryColor = 0xFFFAF5FF.toInt(); textSecondaryColor = 0xFFD8B4FE.toInt()
                    playButtonColor = 0xFF9333EA.toInt(); playButtonEndColor = 0xFFEC4899.toInt()
                    iconTintColor = 0xFFE9D5FF.toInt(); cardRadiusDp = 14; buttonRadiusDp = 12
                }
                base.background.apply { mode = "BIOME"; biomeId = BiomeBg.END.id; brightness = 0.95f; overlayAlpha = 74; overlayColor = 0xFF0A0415.toInt() }
                base.animated.apply { useCustomAnim = false; builtinEffect = BuiltinAnimEffect.END_VOID.id }
                base.tags = listOf("neon", "purple", "end")
            }
            "white" in p || "light" in p || "snow" in p || "clean" in p && "minimal" in p -> {
                base.theme.apply {
                    accentColor = 0xFF2563EB.toInt(); accentGlowColor = 0xFF3B82F6.toInt()
                    bgColor = 0xFFEFF3F8.toInt(); sidebarColor = 0xEBF8FAFC.toInt()
                    topbarColor = 0xE6FFFFFF.toInt(); cardColor = 0xFFF1F5F9.toInt()
                    cardElevatedColor = 0xFFFFFFFF.toInt(); borderColor = 0xFFCBD5E1.toInt()
                    textPrimaryColor = 0xFF0F172A.toInt(); textSecondaryColor = 0xFF475569.toInt()
                    playButtonColor = 0xFF0F172A.toInt(); playButtonEndColor = 0xFF2563EB.toInt()
                    iconTintColor = 0xFF334155.toInt(); cardRadiusDp = 16; buttonRadiusDp = 20
                }
                base.background.apply { mode = "BIOME"; biomeId = BiomeBg.MOUNTAINS.id; brightness = 1.25f; overlayAlpha = 115; overlayColor = 0xFFE2E8F0.toInt() }
                base.animated.apply { useCustomAnim = false; builtinEffect = BuiltinAnimEffect.SNOWFALL.id }
                base.tags = listOf("light", "white", "minimal")
            }
            "ocean" in p || "water" in p || "aqua" in p || "cyan" in p || "sculk" in p || "ice" in p -> {
                base.theme.apply {
                    accentColor = 0xFF06B6D4.toInt(); accentGlowColor = 0xFF67E8F9.toInt()
                    bgColor = 0xFF05131B.toInt(); sidebarColor = 0xE806161F.toInt()
                    topbarColor = 0xCC09202D.toInt(); cardColor = 0xFF0C2634.toInt()
                    cardElevatedColor = 0xFF123446.toInt(); borderColor = 0xFF155E75.toInt()
                    textPrimaryColor = 0xFFECFEFF.toInt(); textSecondaryColor = 0xFFA5F3FC.toInt()
                    playButtonColor = 0xFF0891B2.toInt(); playButtonEndColor = 0xFF0284C7.toInt()
                    iconTintColor = 0xFFA5F3FC.toInt(); cardRadiusDp = 14; buttonRadiusDp = 14
                }
                base.background.apply { mode = "BIOME"; biomeId = BiomeBg.OCEAN.id; brightness = 0.96f; overlayAlpha = 72; overlayColor = 0xFF031018.toInt() }
                base.animated.apply { useCustomAnim = false; builtinEffect = BuiltinAnimEffect.OCEAN_BUBBLES.id }
                base.tags = listOf("ocean", "cyan", "calm")
            }
            "forest" in p || "emerald" in p || "green" in p || "nature" in p || "jungle" in p || "creeper" in p -> {
                base.theme.apply {
                    accentColor = 0xFF22C55E.toInt(); accentGlowColor = 0xFF86EFAC.toInt()
                    bgColor = 0xFF08120B.toInt(); sidebarColor = 0xE80A160D.toInt()
                    topbarColor = 0xCC0E1F13.toInt(); cardColor = 0xFF122618.toInt()
                    cardElevatedColor = 0xFF193422.toInt(); borderColor = 0xFF166534.toInt()
                    textPrimaryColor = 0xFFF0FDF4.toInt(); textSecondaryColor = 0xFFBBF7D0.toInt()
                    playButtonColor = 0xFF22C55E.toInt(); playButtonEndColor = 0xFF15803D.toInt()
                    iconTintColor = 0xFFBBF7D0.toInt(); cardRadiusDp = 12; buttonRadiusDp = 10
                }
                base.background.apply { mode = "BIOME"; biomeId = BiomeBg.FOREST.id; brightness = 0.94f; overlayAlpha = 76; overlayColor = 0xFF061008.toInt() }
                base.animated.apply { useCustomAnim = false; builtinEffect = BuiltinAnimEffect.FIREFLIES.id }
                base.tags = listOf("forest", "green", "emerald")
            }
            "red" in p || "blood" in p || "ruby" in p || "crimson" in p -> {
                base.theme.apply {
                    accentColor = 0xFFEF4444.toInt(); accentGlowColor = 0xFFFCA5A5.toInt()
                    bgColor = 0xFF110708.toInt(); sidebarColor = 0xEC140809.toInt()
                    topbarColor = 0xCC1C0B0D.toInt(); cardColor = 0xFF221012.toInt()
                    cardElevatedColor = 0xFF2E1619.toInt(); borderColor = 0xFF7F1D1D.toInt()
                    textPrimaryColor = 0xFFFEF2F2.toInt(); textSecondaryColor = 0xFFFECACA.toInt()
                    playButtonColor = 0xFFEF4444.toInt(); playButtonEndColor = 0xFFB91C1C.toInt()
                    iconTintColor = 0xFFFECACA.toInt()
                }
                base.background.apply { mode = "BIOME"; biomeId = BiomeBg.NETHER.id; brightness = 0.85f; overlayAlpha = 105; overlayColor = 0xFF120506.toInt() }
                base.animated.apply { useCustomAnim = false; builtinEffect = BuiltinAnimEffect.NETHER_EMBERS.id }
                base.tags = listOf("red", "dark")
            }
            "amoled" in p || "obsidian" in p || "stealth" in p || "pitch" in p -> {
                base.theme.apply {
                    accentColor = 0xFF38BDF8.toInt(); accentGlowColor = 0xFF7DD3FC.toInt()
                    bgColor = 0xFF000000.toInt(); sidebarColor = 0xF5000000.toInt()
                    topbarColor = 0xE6000000.toInt(); cardColor = 0xFF0A0D12.toInt()
                    cardElevatedColor = 0xFF121720.toInt(); borderColor = 0xFF1E293B.toInt()
                    textPrimaryColor = 0xFFF8FAFC.toInt(); textSecondaryColor = 0xFF94A3B8.toInt()
                    playButtonColor = 0xFF1E88FF.toInt(); playButtonEndColor = 0xFF0284C7.toInt()
                    iconTintColor = 0xFFCBD5E1.toInt()
                }
                base.background.apply { mode = "SOLID"; overlayAlpha = 0 }
                base.animated.apply { useCustomAnim = false; builtinEffect = BuiltinAnimEffect.STARFIELD.id }
                base.tags = listOf("amoled", "black", "minimal")
            }
            else -> {
                // Deterministic vibrant dark theme keyed by user's prompt words
                val hue = ((p.hashCode().toLong() and 0x7FFFFFFFL) % 360L).toFloat()
                val accent = Color.HSVToColor(floatArrayOf(hue, 0.78f, 0.95f))
                val glow = Color.HSVToColor(floatArrayOf((hue + 18f) % 360f, 0.55f, 1.0f))
                val playEnd = Color.HSVToColor(floatArrayOf((hue + 28f) % 360f, 0.82f, 0.72f))
                val bg = Color.HSVToColor(floatArrayOf(hue, 0.42f, 0.08f))
                val card = Color.HSVToColor(floatArrayOf(hue, 0.36f, 0.14f))
                val elev = Color.HSVToColor(floatArrayOf(hue, 0.34f, 0.19f))
                val border = Color.HSVToColor(floatArrayOf(hue, 0.50f, 0.34f))
                base.theme.apply {
                    accentColor = accent; accentGlowColor = glow
                    bgColor = bg; sidebarColor = Color.argb(232, Color.red(bg), Color.green(bg), Color.blue(bg))
                    topbarColor = Color.argb(206, Color.red(card), Color.green(card), Color.blue(card))
                    cardColor = card; cardElevatedColor = elev; borderColor = border
                    textPrimaryColor = 0xFFF8FAFC.toInt(); textSecondaryColor = 0xFFCBD5E1.toInt()
                    playButtonColor = accent; playButtonEndColor = playEnd
                }
                base.background.apply { mode = "BIOME"; biomeId = BiomeBg.MOUNTAINS.id; overlayAlpha = 95; overlayColor = bg }
                base.animated.apply { useCustomAnim = false; builtinEffect = BuiltinAnimEffect.AURORA.id }
                base.tags = listOf("custom", "generated")
            }
        }
        if ("square" in p || "retro" in p || "pixel" in p || "blocky" in p) {
            base.theme.cardRadiusDp = 2
            base.theme.buttonRadiusDp = 2
            base.theme.fontStyle = "MONO"
        } else if ("round" in p || "pill" in p || "soft" in p) {
            base.theme.cardRadiusDp = 20
            base.theme.buttonRadiusDp = 24
        }
        if ("minimal" in p || "static" in p || "low" in p) {
            base.animated.builtinEffect = BuiltinAnimEffect.NONE.id
            base.background.blurRadius = 0f
        }
        return base
    }

    // ==================== Curated Community Themes + Report Flags ====================
    fun curatedCommunityThemes(): List<DesignPreset> = listOf(
        DesignPreset(
            id = "comm_infinity_aurora",
            name = "Infinity Aurora",
            creator = "JIGNESHGAMING",
            description = "Official flagship look: electric blue accents over snowy aurora mountains & crisp green PLAY.",
            tags = listOf("official", "dark", "blue", "mountains"),
            theme = ThemeConfig(),
            background = BackgroundConfig(mode = "BIOME", biomeId = BiomeBg.MOUNTAINS.id, overlayAlpha = 72),
            animated = AnimatedThemeConfig(builtinEffect = BuiltinAnimEffect.AURORA.id, density = "LOW")
        ),
        generateThemeFromPrompt("Black and Gold luxury theme").copy(
            id = "comm_obsidian_gold",
            name = "Obsidian & Gold",
            creator = "AureliusMC",
            description = "Pitch-dark graphite panels with warm gilded borders and golden forest fireflies."
        ),
        generateThemeFromPrompt("Minecraft Nether crimson theme").copy(
            id = "comm_nether_forge",
            name = "Nether Forge",
            creator = "BlazeCraft",
            description = "Molten orange-crimson Nether basalt backdrop with rising ember sparks."
        ),
        generateThemeFromPrompt("Cherry Grove sakura pink theme").copy(
            id = "comm_cherry_dusk",
            name = "Cherry Blossom Dusk",
            creator = "SakuraVoxel",
            description = "Cozy pink evening Cherry Grove with softly drifting blossom petals."
        ),
        generateThemeFromPrompt("Purple Neon End Dimension theme").copy(
            id = "comm_end_neon",
            name = "End Void Neon",
            creator = "EnderPulse",
            description = "Vibrant purple & magenta neon framing the cosmic End dimension."
        ),
        generateThemeFromPrompt("Ocean prismarine cyan theme").copy(
            id = "comm_deep_prismarine",
            name = "Deep Prismarine",
            creator = "CoralDiver",
            description = "Tranquil turquoise ocean cove with gentle rising underwater bubbles."
        ),
        generateThemeFromPrompt("Forest emerald green theme").copy(
            id = "comm_emerald_glade",
            name = "Emerald Glade",
            creator = "MossyBlock",
            description = "Classic Minecraft twilight forest with warm sunlit accents and fireflies."
        ),
        generateThemeFromPrompt("White minimal clean theme").copy(
            id = "comm_alpine_minimal",
            name = "Alpine White Minimal",
            creator = "FrostUI",
            description = "Airy high-contrast snow palette with rounded pill buttons and gentle snowfall."
        ),
        generateThemeFromPrompt("Retro blocky pixel emerald dark").copy(
            id = "comm_retro_block",
            name = "Classic Pixel Mono",
            creator = "Beta173",
            description = "Sharp 2dp voxel corners and crisp monospace typography for old-school Java fans."
        ),
        generateThemeFromPrompt("AMOLED pitch black stealth").copy(
            id = "comm_amoled_stealth",
            name = "AMOLED Zero Battery",
            creator = "LowEndLab",
            description = "Pure #000000 black background engineered for OLED battery life & 2 GB RAM phones."
        )
    )

    fun reportedThemeIds(): Set<String> {
        val f = reportsFile()
        if (!f.isFile) return emptySet()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("id") }.toSet()
        }.getOrDefault(emptySet())
    }

    fun reportCommunityTheme(id: String, name: String, reason: String) {
        runCatching {
            val f = reportsFile()
            val arr = if (f.isFile) JSONArray(f.readText()) else JSONArray()
            arr.put(
                JSONObject()
                    .put("id", id)
                    .put("name", name)
                    .put("reason", reason.take(300))
                    .put("ts", System.currentTimeMillis())
            )
            f.writeText(arr.toString(2))
        }
    }
}
