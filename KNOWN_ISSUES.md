# Known Issues & Honest Limitations

Infinity Launcher avoids fake features or silent workarounds. Below are real, known limitations and platform constraints:

1. **CurseForge API Key Requirement:**  
   Online CurseForge modpack search and automatic mod downloads inside CurseForge `.zip` manifests require a valid `CURSEFORGE_API_KEY` at Gradle build time. When importing a CurseForge `.zip` without a key, Infinity extracts the `overrides/` folder and creates an isolated profile with the target Minecraft version, while notifying you to install the matching mod loader and referenced mods manually.

2. **Offline Account Skins In-Game:**  
   Applying a custom PNG skin to an **offline (unofficial)** profile updates the launcher avatar and Skin Studio preview immediately. Because offline profiles do not authenticate with Mojang session servers, Vanilla Minecraft Java renders Steve/Alex in-game unless you install a client-side skin mod (e.g., OfflineSkins / CustomSkinLoader) or a resource pack. Official **Microsoft** accounts upload skins directly to `api.minecraftservices.com`.

3. **Offline Accounts & Online-Mode Servers:**  
   Offline accounts are strictly unofficial local profiles and cannot join online-mode multiplayer servers or Realms. Use an official Microsoft account with Minecraft: Java Edition entitlement for online servers.

4. **Release APK Signing:**  
   Production Play Store / distribution release APKs require your own private keystore (`app_pojavlauncher/pojav_release.jks` + `POJAV_KEYSTORE_PASSWORD`). When no private keystore is present, `build.gradle` falls back to `debug.keystore` so automated builds still produce installable test APKs.

5. **Native Graphics AARs (`LTW` / `Mesa`):**  
   In GitHub Actions, optional OpenLTW and Mesa AARs are fetched from upstream MojoLauncher workflow artifacts (`continue-on-error: true`). For older Android devices or GPUs lacking OpenGL ES 3.0+, Sodium on MC 1.17+ cannot run under GL4ES.

6. **Low-End Devices & Shaders:**  
   Shader packs require Iris (Fabric), Oculus (Forge/NeoForge), or OptiFine plus capable OpenGL ES 3+ drivers. On 2–4 GB RAM devices, shaders may fail to compile or run very slowly; Infinity never enables shaders automatically.

7. **GitHub Actions Build Status on Fork:**  
   On newly forked GitHub repositories, GitHub disables Actions workflows until the repository owner explicitly clicks **"I understand my workflows, go ahead and enable them"** in the **Actions** tab on GitHub.

8. **Legacy `PojavLauncher` Storage Folder Migration:**  
   Infinity Launcher uses `games/InfinityLauncher` (and `Android/data/com.jigneshgaming.infinitylauncher/files`) so it can be installed side-by-side with other launchers without overwriting their files. Existing worlds or mods can be imported cleanly via the **Worlds**, **Mods**, or **Files** tabs.

9. **32-bit ARM Support Boundaries:**
   The 32-bit APK contains only `armeabi-v7a` Android libraries and the matching
   `bin-arm` Java 8 runtime payload. A 32-bit device has a limited address space,
   and Minecraft versions, mod loaders, or mods may require native artifacts that
   are not available for 32-bit ARM. The launcher itself can install on a
   compatible Android 9+ device, but running every modern Minecraft version is
   not guaranteed. Prefer the 64-bit APK when the device supports it.

10. **ARM Device Installation Testing:**
   GitHub-hosted x86_64 Linux runners cannot boot ARM Android system images, and
   the available ARM32 Android emulator image is older than this app's API 28
   minimum. CI verifies the 32-bit and 64-bit APKs by checking each native ELF
   machine/class, required per-ABI libraries, ABI marker, and matching Java 8
   runtime payload. It installs the Universal APK on an Android 9 x86_64
   emulator, verifies the bundled Java 8 runtime extracts, and smoke-launches
   the launcher UI. Installation/launch of the ARM-only APKs on
   physical ARM hardware has not been performed by the automated pipeline.

11. **Local Build Verification Environment:**  
   The initial development sandbox did not have a local JDK, Android SDK, Android NDK (`29.0.14206865`), or outbound Maven Central/Google Maven access, so full APK assembly (`./gradlew assembleFullDebug`) must run on GitHub Actions or a developer machine with Android Studio / SDK+NDK installed.
