# Changelog

All notable changes to **Infinity Launcher** (*Made by JIGNESHGAMING*) are documented here.

## [2.1.0] — 2026-12-05

### Added
- **Three real APK variants.** The release pipeline now builds and publishes
  `Infinity-Launcher-32bit.apk` (armeabi-v7a), `Infinity-Launcher-64bit.apk`
  (arm64-v8a) and `Infinity-Launcher-Universal.apk` (both ARM ABIs, plus
  x86/x86_64 so emulators and x86 tablets can install it). Each one is compiled
  from the same sources with a per-ABI native build; none of them is a renamed
  copy of another.
- **Per-ABI native packaging.** A new `abi` product-flavor dimension feeds
  `ndk.abiFilters`, so the CMake targets (mojort, mojoawt, mobileglues_info_getter),
  SDL3, GLFW, and every bundled AAR (MobileGlues, ANGLE, SPIR-V Cross, shaderc,
  SimpleFPE, NG-GL4ES) are built or selected for exactly the ABI the APK ships.
- **Runtime architecture awareness.** Each APK embeds `assets/native_abi.txt`.
  At startup the launcher reads it, shows the installed variant in
  **Settings → About Infinity**, logs it, and refuses to offer a Java runtime
  whose architecture the installed APK cannot load (for example, a 64-bit
  runtime on a 32-bit-only install).
- **Automated ABI and runtime proof.** `scripts/verify-abi-apks.py` inspects
  every built APK: ZIP structure, ELF machine/class of every `lib/<abi>/*.so`,
  required native libraries, valid Java 8 XZ/tar payloads, every ELF inside each
  ABI runtime pack, the matching `libjvm.so` path and packed `rt.jar` classes,
  the packaged ABI marker, and the unchanged application ID. `scripts/verify-release-assets.py`
  repeats the inspection on anonymously downloaded public assets and compares
  them with the exact bytes built by CI. Unit tests cover architecture/runtime
  matching so a 32-bit package cannot select a 64-bit Java runtime (or vice versa).

### Changed
- `Process.is64Bit()` is now part of the 64-bit detection so a 32-bit install on
  a 64-bit device correctly behaves as a 32-bit process.
- The universal APK is the only build that contains x86/x86_64 libraries;
  the 32-bit and 64-bit APKs are strictly single-ABI.
- Fixed runtime ABI matching: packaged markers such as `armeabi-v7a` and
  `arm64-v8a` are now compared as Android ABI names, not the shorter `arm` /
  `arm64` runtime-server names.
- The shared Java 8 download is filtered per APK: 32-bit contains `bin-arm`,
  64-bit contains `bin-arm64`, and Universal carries all four supported ABI
  payloads. The verifier rejects mismatched runtime bundles.
- Removed the unused legacy `libtwitchsdk.so` (armeabi-v7a only, no references)
  so no APK ships a 32-bit-only library the launcher never loads.
- Runtime archives and component downloads are fetched once across variants,
  then staged into the matching flavor without a Gradle task race.

## [2.0.0] — 2026-12-05

### Added
- **Clean Full-Bleed Landscape Home Screen:** Spacious showcase featuring the large interactive 3D Minecraft character (loading the active account's skin & animation style), character name pill near the top, active version/loader pill with quick switcher, active account pill with quick switcher, and prominent **PLAY** button over full-bleed Minecraft biome, custom, or animated backgrounds.
- **Unified Single Sidebar (12 Items, No Duplicate Right Bar):** `Home`, `Versions`, `Content Hub`, `Accounts`, `Skins`, `Worlds`, `Servers`, `Downloads`, `Files`, `Tools`, `Customize Launcher`, and `Settings` — expandable/collapsible with smooth animations, custom width, icon-only vs icon+text mode, custom spacing, visual styles (`Glass`, `Solid`, `Bordered`, `Floating`), custom order, and movable left/right as a **single** bar.
- **6 Built-in Minecraft Biome Backgrounds & Background Themes:** Dedicated **Background Themes** button inside Settings → Appearance (and Customize Studio) with `Forest`, `Cherry Grove`, `Nether`, `End Dimension`, `Ocean`, and `Mountains` (1280×720), PNG/JPG/JPEG/WEBP import with saved multi-background library (apply/replace/remove), brightness, Android 12+ blur, scaling mode, focal position X/Y, and dark overlay tint & strength.
- **Animated Themes (GIF / WebP / MP4 + 8 Built-in Effects):** Separate dedicated **Animated Themes** button with `ImageDecoder` / `AnimatedImageDrawable` & `MediaPlayer` + `TextureView` playback, 8 lightweight built-in Minecraft ambient effects (`Forest Fireflies`, `Cherry Petals`, `Nether Embers`, `End Void Dust`, `Ocean Bubbles`, `Mountain Snowfall`, `Twinkling Stars`, `Aurora Ribbons`), loop/play/pause/speed/density controls, saved animation library, auto-pause when minimized, and static first-frame fallback for unsupported codecs.
- **Customize Launcher — Complete Design Studio (`CustomizeStudioFragment`):**
  - Live drag-and-drop **Home Layout Editor** with center-snap guides, resize, align, padding, show/hide, lock/unlock, undo/redo, and restore default layout.
  - Natural-language **Theme Creator** generating full palettes & biome/effect combinations with a live mini-launcher preview before applying, plus manual palette/radius/opacity tuning.
  - **Custom Button Designer** (name, built-in icon or custom uploaded icon, W×H size, shape, color, X/Y position, real launcher actions, hide/delete).
  - **Sidebar Designer** (single left/right placement, width, icon-only mode, spacing, style, custom color, custom order).
  - **Widget Studio** with 8 real live-updating Home widgets (`FPS Monitor`, `RAM Usage`, `CPU Usage`, `Minecraft Version`, `Account Info`, `Total Playtime`, `Downloads`, `Last Played World` — hidden by default to keep Home uncluttered).
  - **Animation Studio** (master toggle, speed multiplier, button/hover/click/page transition/sidebar/3D character animations).
  - **My Designs & Community Themes** (save, switch, duplicate, rename, delete, export/import/share `.infinitytheme.json` with strict schema/size/path/URL validation, browse 10 curated community themes with live visual previews, search/tag filter, and report dialog).
  - **Custom Identity & Audio:** Custom `.ttf`/`.otf` fonts, custom launcher logo, custom loading/splash screen background, and custom click / PLAY launch sound effects.
- **Unified Content Hub (`ContentHubFragment`):** Single sidebar button opening **exactly 4 equal-width horizontal tabs in one row**: `MODPACKS | MODS | TEXTURE PACKS | SHADERS`. Live Modrinth v2 Discover API (search, sort by popular/updated/downloads/relevance/newest, MC version & loader filters, project detail sheet with screenshots & dependency checks + `Install + Deps`), CurseForge bridge (when API key is supplied), SHA-1 verified `DownloadCenterManager` installs, plus full Installed managers (`.mrpack`/ZIP import & export, `ModInspector` conflict banner & SHA-1 update checker, texture pack `pack.png`/`options.txt` toggle, shader low-end RAM/renderer warning & `config/iris.properties` toggle).
- **Smart Performance Center, Auto-Backups, Global Search, Notification Center, Plugin Marketplace & Multi-Language:** Live Choreographer FPS + `/proc` CPU + `ActivityManager` RAM + `StatFs` storage + thermal/battery telemetry in Tools (no fake FPS promises); scheduled & on-demand ZIP `AutoBackupManager` with restore; topbar **Global Search** across pages, profiles, mods, worlds, themes & Modrinth; persistent **Notification Center** bell with unread counter; **Plugin Marketplace** (Modrinth Datapacks & Server Plugins + FFmpeg plugin status); and AndroidX `AppCompatDelegate` in-app language picker.

## [1.0.0] — 2026-12-05

### Added
- **Identity & Branding:** Rebranded as **Infinity Launcher** (`com.jigneshgaming.infinitylauncher`), tagline *"Minecraft Java, Anywhere."*, creator attribution *"Made by JIGNESHGAMING"*, custom electric-blue infinity logo, adaptive launcher mipmaps, Play Store icon, night-time Minecraft hero artwork, animated splash screen (`TestStorageActivity`), and branded in-game loading overlay.
- **Horizontal Gaming UI:** Unified landscape widescreen shell with collapsible 12-tab sidebar (`HOME`, `VERSIONS`, `MODS`, `MODPACKS`, `ACCOUNTS`, `SKINS`, `WORLDS`, `SERVERS`, `DOWNLOADS`, `FILES`, `TOOLS`, `SETTINGS`), AMOLED pure-black mode, Compact mode, Minimal Home mode, UI text scaling, accent color presets, optional Android 12+ blur, custom global & per-profile backgrounds, and in-app floating notification banners.
- **About Infinity Screen:** Accessible from Settings and sidebar footer with official YouTube, Instagram, and Discord links (with error fallback toast), Minecraft compatibility notes, real GitHub Release update checker, Mojang disclaimer, and open-source license acknowledgments.
- **Home Dashboard:** Hero profile card, active account avatar & verification badge, large PLAY button, quick profile switch/edit, last played version/world/total playtime/active download stats strip, quick-launch profile carousel, news/changelog card, and subtle creator footer.
- **Account Manager:** Official Microsoft OAuth with Xbox gamertag (`gtg`) capture and token expiry/refresh status, Ely.by support, and clearly labeled unofficial offline/guest profiles with validation, deterministic UUIDs, Steve/Alex/custom skin presets, duplicate, default selector, per-account RAM/linked profile, Keystore AES-256-GCM vault helper, and token-free JSON backup/restore.
- **3D Skin Studio:** Interactive software 3D character renderer with touch rotate, pinch zoom, walk animation, Steve (4px) / Alex (3px) toggle, outer overlay toggle, built-in & custom cape preview, strict PNG magic-byte & dimension validation, import/export, ZIP backup, offline avatar apply, and official Microsoft skin upload via `api.minecraftservices.com`.
- **Versions & Mod Loaders:** Mojang manifest filtering (Releases, Snapshots, Alpha/Beta, Installed, Favorites), standalone download, repair/reinstall, duplicate, profile ZIP import/export, and integrated installers for Fabric, Legacy Fabric, Forge, NeoForge, Quilt, OptiFine, BTA, and custom `.jar` installers.
- **Mods, Resource Packs, Shaders & Modpacks:** Real JAR metadata scanner (`fabric.mod.json`, `quilt.mod.json`, `neoforge.mods.toml`, `mods.toml`, `mcmod.info`), duplicate ID & mixed-loader conflict detector, enable/disable toggle, Mod Profiles, live Modrinth mod search & download, `.mrpack` & `.zip` modpack importer/exporter, resource pack `pack.mcmeta`/`pack.png` viewer, and shader manager with low-end warnings.
- **Low-End Performance, RAM & Java Runtime Center:** 6 real presets (`Potato`, `Ultra Low`, `Low`, `Balanced`, `Smooth FPS`, `Custom`) writing directly to `options.txt` and launcher scale, live device RAM/storage/battery/thermal readouts, safe RAM allocator with OS headroom ceiling, and signature-verified Java 17/21/25 downloads + `.tar.xz` JRE import.
- **Controls, Worlds, Servers, Downloads, Files & Tools:** Controls hub + auto-hide touch controls with physical QWERTY keyboards, pure-Kotlin GZIP NBT `level.dat` world manager with backups, real TCP SLP server pinger & Quick Join, resumable 2-thread HTTP download queue, SAF-backed file manager with Zip-Slip protection, crash log analyzer, integrity checker, storage analyzer, screenshot gallery, playtime session history, and JVM/game launch argument editors.
- **Unit Tests & Docs:** Added JUnit 4 unit test suite (`InfinityCoreUnitTest.kt`), `README.md`, `KNOWN_ISSUES.md`, and `THIRD_PARTY_LICENSES.md`.

### Changed
- Raised `minSdkVersion` from `23` to `28` (Android 9.0+).
- Changed `applicationId` to `com.jigneshgaming.infinitylauncher` (keeping `namespace 'net.kdt.pojavlaunch'` for full JNI compatibility).
- Updated game storage path from `games/PojavLauncher` to `games/InfinityLauncher`.
- Added safe release signing fallback to `debug.keystore` when `pojav_release.jks` is not present locally.
