# Changelog

All notable changes to **Infinity Launcher** (*Made by JIGNESHGAMING*) are documented here.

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
