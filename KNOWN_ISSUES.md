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
   The 32-bit APK really is a 32-bit build: the launcher, its native libraries,
   the bundled Java 8 runtime and the 32-bit Minecraft natives are all
   `armeabi-v7a`. A 32-bit device is limited to roughly 4 GB of address space and
   Mojang itself no longer ships 32-bit Java natives for newer game versions, so
   old 32-bit hardware can install and open Infinity Launcher but may not run
   modern Minecraft versions. Use the 64-bit APK on any device that supports it.

10. **ARM Emulator Testing in CI:**
   GitHub-hosted x86_64 Linux runners cannot boot ARM Android emulator images,
   and there is no ARM32 system image newer than API 25. The release therefore
   proves the 32-bit and 64-bit APKs by inspecting every packaged `.so` (ELF
   machine and class, required library set per ABI, application ID) and installs
   and launches the Universal APK on an Android 9 x86_64 emulator. Installing the
   two ARM-only APKs on physical ARM hardware has not been performed by the
   automated pipeline.

11. **Local Build Verification Environment:**  
   The initial development sandbox did not have a local JDK, Android SDK, Android NDK (`29.0.14206865`), or outbound Maven Central/Google Maven access, so full APK assembly (`./gradlew assembleFullDebug`) must run on GitHub Actions or a developer machine with Android Studio / SDK+NDK installed.
