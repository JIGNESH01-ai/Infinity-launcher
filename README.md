# Infinity Launcher

**Minecraft Java, Anywhere.**  
*Made by JIGNESHGAMING*

Infinity Launcher is a native Android **Minecraft: Java Edition** launcher built in **Kotlin & Java (Gradle)** for **Android 9+ (API 28+)**, featuring a dark **Black / Graphite / Electric Blue** horizontal (PC-style landscape) gaming interface and real low-end device optimization built on top of the open-source PojavLauncher / MojoLauncher OpenJDK + LWJGL + OpenLTW/GL4ES/MobileGlues runtime engine.

---

## Official Links

- **Creator:** JIGNESHGAMING
- **YouTube:** https://www.youtube.com/@JIGNESH_GAMING-k7j
- **Instagram:** https://www.instagram.com/_jignesh_734?fqnt=MWhrenJnZTMwNzdn
- **Discord:** https://discord.gg/nyn75Un9MR
- **GitHub:** https://github.com/JIGNESH01-ai/Infinity-launcher

---

## Key Features

### Interface & Branding
- Custom Infinity Launcher logo, adaptive Android icons, hero artwork, animated splash screen, and branded in-game loading overlay.
- Horizontal / landscape widescreen shell with a collapsible 12-tab sidebar (`HOME`, `VERSIONS`, `MODS`, `MODPACKS`, `ACCOUNTS`, `SKINS`, `WORLDS`, `SERVERS`, `DOWNLOADS`, `FILES`, `TOOLS`, `SETTINGS`).
- Dark Black / Graphite / Electric Blue theme with **AMOLED pure black**, **Compact**, **Minimal Home**, **UI text scale (85–120%)**, **accent color presets**, **reduced animations**, **optional Android 12+ blur**, and **custom launcher/profile backgrounds**.
- Dedicated **About Infinity** screen in Settings with logo, version info, Minecraft compatibility info, working social links with failure fallback toasts, real GitHub Release update checker, and open-source license acknowledgments.

### Home Dashboard
- Active account avatar & verification status, selected profile/version/loader, effective RAM allocation, active performance preset, large **PLAY** button, Quick Switch & Edit, stats strip (last played version, last detected world, total playtime, live download count), quick-launch profile carousel, news/changelog, and subtle creator footer.

### Account Manager (Official Microsoft + Unofficial Offline)
- **Microsoft OAuth:** Official Microsoft/Xbox/Mojang login flow (`MicrosoftLoginFragment` & `MicrosoftBackgroundLogin`), Xbox gamertag capture (`gtg` claim), Minecraft Java ownership/profile check, token expiry display & background refresh, multi-account switcher, sign-out.
- **Ely.by:** Supported online alternative auth provider.
- **Offline Accounts (Clearly Marked Unofficial):** Local username profiles with 3–16 character validation (`[A-Za-z0-9_]`), deterministic offline UUID, Steve/Alex/custom skin presets, guest quick-create, duplicate, default account selector, per-account RAM/linked-profile metadata, Android Keystore AES-256-GCM vault helper, and portable JSON backup/restore (which intentionally excludes OAuth tokens for security). Offline accounts are never presented as authenticated Microsoft accounts.

### 3D Skin Studio
- Interactive software-rendered **3D Minecraft character preview** (touch drag to rotate yaw/pitch, pinch zoom, reset camera, walk animation toggle).
- **Steve (4px classic)** & **Alex (3px slim)** model switch, outer overlay layer toggle, optional cape preview (built-in Infinity cape + custom cape PNG import).
- Strict PNG magic-byte & dimension validation (`64×64`, `64×32`, and HD multiples up to `1024×1024`), import/export PNG, library/favorites/history/presets tabs, ZIP library backup.
- Applies skins locally to offline profile avatars or uploads directly to `api.minecraftservices.com` for authenticated Microsoft accounts.

### Version & Mod Loader Manager
- Real Mojang `version_manifest_v2.json` integration: Releases, Snapshots, Historical Alpha/Beta, Installed, Favorites, custom modded versions.
- Install/download, repair/reinstall, duplicate, delete, favorite, isolated or shared game directories, per-profile RAM, custom profile backgrounds, ZIP profile export/import, and Minecraft Wiki changelog shortcuts.
- Built-in installers for **Vanilla, Fabric, Legacy Fabric, Forge, NeoForge, Quilt, OptiFine, Better than Adventure! (BTA)**, plus **custom installer `.jar`** runner via Caciocavallo AWT.

### Mod, Resource Pack, Shader & Modpack Managers
- **Mod Manager:** Reads real `fabric.mod.json`, `quilt.mod.json`, `META-INF/neoforge.mods.toml`, `META-INF/mods.toml`, and `mcmod.info` metadata inside JARs. Detects duplicate mod IDs, declared `breaks`/`conflicts`, and mixed Fabric/Forge/NeoForge loaders. Enable/disable (`.jar` ↔ `.jar.disabled`), multi-file SAF import with ZIP header validation, saved Mod Profiles, ZIP backup, search/sort/filter, plus live **Modrinth mod search & SHA-1-verified downloads**.
- **Modpack Manager:** Online Modrinth & CurseForge browser (`SearchModFragment`), local `.mrpack` installer (`ModrinthApi.installLocalModpack`), CurseForge `.zip` manifest/override extractor, generic ZIP modpack importer (with Zip-Slip protection), compatibility checker, and modpack ZIP export.
- **Resource Packs:** Reads `pack.mcmeta` + `pack.png` icon previews and writes real enabled entries to `options.txt`.
- **Shaders:** Low-end GPU/RAM advisory banner, Iris/Oculus/OptiFine detection, and `config/iris.properties` toggle — shaders are never forced automatically.

### Low-End Performance, RAM & Java Runtime Center
- **6 Real Presets:** `Potato`, `Ultra Low`, `Low`, `Balanced`, `Smooth FPS`, and `Custom` — every preset writes real settings to `options.txt` and launcher framebuffer scale (`resolutionRatio`), explaining exactly what each change does without making unguaranteed FPS promises.
- **Live Device Stats:** RAM usage/free, free storage, battery level, and Android thermal status (`PowerManager.currentThermalStatus`).
- **Safe RAM Manager:** Auto & manual allocation with a hard safe ceiling that reserves memory for Android OS and native graphics drivers to avoid OOM kills.
- **Java Runtime Manager:** Detects installed JREs, downloads official signature-verified **Java 17, 21, and 25** (Java 8 bundled in `full` flavor), supports `.tar.xz` JRE import, default runtime switching, and automatic version matching on launch.

### Controls, Worlds, Servers, Downloads, Files & Tools
- **Controls Hub:** Visual button layout editor (`CustomControlsActivity`), JSON import/export, gamepad/sensitivity/scale/opacity tuning, restore defaults, and **auto-hide touch controls when a physical QWERTY keyboard is connected**.
- **World Manager:** Pure-Kotlin GZIP binary NBT `level.dat` reader (level name, game mode/hardcore, MC version, world time, last played, `icon.png` preview), rename, duplicate, delete, local backup/restore, and ZIP import/export.
- **Server Manager:** Add/edit/remove servers, favorites, search, copy IP, JSON backup/restore, **Quick Join** (`--quickPlayMultiplayer` for 1.20+ / `--server` & `--port` for older versions), and real **TCP Server List Ping (SLP)**. Unchecked servers honestly show `NOT CHECKED`.
- **Download Manager:** Live 2-thread resumable HTTP queue (Range resume, pause/resume/cancel/retry, speed, progress bar, %, SHA-1 check, direct URL download, low-storage warning) paired with the bottom `ProgressLayout` mirror for core Minecraft/runtime tasks.
- **File Manager:** Android-supported SAF import/export + scoped directory browser (`mods`, `config`, `saves`, `resourcepacks`, `shaderpacks`, `screenshots`, `logs`, `versions`, `libraries`, `assets`), text/JSON/log quick viewer, ZIP compress/extract (Zip-Slip safe), rename, delete, folder size calculation.
- **Tools & Diagnostics:** Crash/latest log viewer with automatic error signature diagnosis (OOM, Java version mismatch, Mixin failure, OpenGL/renderer errors, corrupted JAR, SIGSEGV), copy/share log, installation integrity checker, storage usage analyzer, screenshot gallery, playtime session history, JVM & custom game argument editors, cache cleaner, and config backup ZIP.

---

## Requirements

- **OS:** Android 9.0 (Pie, API 28) or higher
- **Architecture:** ARM64 (`arm64-v8a`, recommended) or ARM32 (`armeabi-v7a`).
  x86/x86_64 devices are supported through the Universal APK.
- **Download:** use `Infinity-Launcher-64bit.apk` on most devices,
  `Infinity-Launcher-32bit.apk` on 32-bit-only ARM devices, or
  `Infinity-Launcher-Universal.apk` when unsure.
- **RAM:** 2 GB minimum (Potato / Ultra Low preset), 4 GB+ recommended for modern versions & Fabric mods
- **GPU:** OpenGL ES 2.0 minimum (OpenGL ES 3.0+ required for OpenLTW / Sodium on MC 1.17+)

---

## Building from Source

### Prerequisites
- **JDK 21** (Temurin / OpenJDK)
- **Android SDK** (`compileSdk 36`, `minSdk 28`, Build Tools)
- **Android NDK `29.0.14206865`** + **CMake**
- Git with submodules initialized (`git submodule update --init --recursive`)

### Optional Native Graphics AARs
CI fetches optional `LTW` and `mesa-unified2` `.aar` bundles into `app_pojavlauncher/libs/`. For local builds, drop those AARs into `app_pojavlauncher/libs/` or trigger the GitHub Actions workflow.

### APK variants
Every native component (mojort, mojoawt, SDL3, GLWF, MobileGlues, ANGLE, SPIR-V
Cross, shaderc, and the bundled Java 8 runtime) is built or selected per CPU
architecture. Three public release APKs are produced from those real per-ABI
builds, not from renamed copies:

| Variant | Gradle task | Native ABI | File name |
| --- | --- | --- | --- |
| 32-bit | `assembleFullArm32Release` | `armeabi-v7a` only | `Infinity-Launcher-32bit.apk` |
| 64-bit | `assembleFullArm64Release` | `arm64-v8a` only | `Infinity-Launcher-64bit.apk` |
| Universal | `assembleFullUniversalRelease` | `arm64-v8a`, `armeabi-v7a` (+ x86/x86_64 for emulators) | `Infinity-Launcher-Universal.apk` |

The Universal APK is the only build that contains more than one ABI. Each
release APK embeds the ABI it was built for in `assets/native_abi.txt`; the
launcher reads that file at startup, shows it in **Settings → About Infinity**,
writes it to the log, and refuses to offer a Java runtime whose architecture the
installed APK cannot load. The bundled Java 8 base is shared, but its native
runtime archive is filtered per package: the 32-bit APK carries only `bin-arm`,
the 64-bit APK only `bin-arm64`, and Universal carries the matching ARM plus
x86/x86_64 bundles. Java 17, 21, and 25 runtimes are downloaded on demand and
selected only when the upstream runtime feed supplies the current ABI. Minecraft
versions and third-party mods can impose additional native/Java constraints;
32-bit ARM devices are not guaranteed to run every modern Minecraft version.
`scripts/verify-abi-apks.py` re-checks every APK's ELF headers, library
inventories, Java 8 runtime tar contents (including the ABI and location of
`libjvm.so`), ABI marker, and application ID after the build.

There is no x86/x86_64-only download: those ABIs are only shipped inside the
Universal APK so that Android emulators and x86 tablets can install it.

### Gradle Commands
```bash
# Initialize native submodules
git submodule update --init --recursive

# Run JVM unit tests
./gradlew :app_pojavlauncher:testNoruntimeUniversalDebugUnitTest

# Build Debug APK (without bundled Java 8 runtime — smaller APK)
./gradlew :app_pojavlauncher:assembleNoruntimeUniversalDebug

# Build Debug APK (with bundled Java 8 runtime)
./gradlew :app_pojavlauncher:assembleFullUniversalDebug

# Build the three public release APKs (uses pojav_release.jks if present,
# otherwise falls back to the checked-in public debug keystore)
./gradlew :app_pojavlauncher:assembleFullArm32Release \
          :app_pojavlauncher:assembleFullArm64Release \
          :app_pojavlauncher:assembleFullUniversalRelease

# Verify what actually landed inside each APK
python3 scripts/verify-abi-apks.py \
  --expected 32bit=app_pojavlauncher/build/outputs/apk/fullArm32/release/Infinity-Launcher-32bit.apk \
  --expected 64bit=app_pojavlauncher/build/outputs/apk/fullArm64/release/Infinity-Launcher-64bit.apk \
  --expected universal=app_pojavlauncher/build/outputs/apk/fullUniversal/release/Infinity-Launcher-Universal.apk
```

Optional environment variables:
- `CURSEFORGE_API_KEY` — enables CurseForge search/modpack downloads (falls back gracefully when absent).
- `POJAV_KEYSTORE_PASSWORD` — password for `app_pojavlauncher/pojav_release.jks` when producing signed release APKs.

---

## Project Structure

```text
app_pojavlauncher/src/main/
├── java/net/kdt/pojavlaunch/
│   ├── infinity/
│   │   ├── core/    # Branding, prefs, UI kit, toasts, ZIP helper, NBT reader, mod inspector,
│   │   │            # SLP server pinger, download queue, 3D skin renderer, crash analyzer, etc.
│   │   └── ui/      # 12-tab horizontal fragments (Home, Versions, Mods, Modpacks, Accounts,
│   │                # Skin Studio, Worlds, Servers, Downloads, Files, Tools, Settings, About)
│   ├── authenticator/  # Official Microsoft OAuth, Ely.by, and local accounts
│   ├── game/           # GameActivity, OpenGL/Vulkan renderer integration
│   ├── instances/      # Profile/instance storage & installer hooks
│   ├── modloaders/     # Fabric, Forge, NeoForge, Quilt, OptiFine, Modrinth/CurseForge APIs
│   ├── multirt/        # Multi-version OpenJDK runtime manager
│   └── utils/jre/      # GameRunner & JVM launcher
├── jni/                # Native C/C++ launcher & JNI bridge (CMake)
└── res/                # Infinity icons, hero art, drawables, themes, layouts, strings
```

---

## License & Acknowledgments

Infinity Launcher is distributed under the **GNU Lesser General Public License v3.0 (LGPL-3.0)** — see [`LICENSE`](LICENSE).  
Built upon the open-source work of **PojavLauncherTeam**, **MojoLauncher**, and numerous open-source projects — full credits and license notices are in [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md) and inside the app under **Settings → About Infinity**.

> **Disclaimer:** NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
