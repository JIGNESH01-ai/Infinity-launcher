# Infinity Launcher 2.1.0 — 32-bit, 64-bit & Universal

Minecraft Java, Anywhere. Infinity Launcher brings a landscape-first launcher
experience to Android 9 and newer.

This release ships **three real APK builds**, compiled from the same sources
with a different native build for each CPU architecture:

| Download | CPU architecture | Use it when |
| --- | --- | --- |
| `Infinity-Launcher-32bit.apk` | `armeabi-v7a` (32-bit ARM) | Older 32-bit ARM phones and tablets |
| `Infinity-Launcher-64bit.apk` | `arm64-v8a` (64-bit ARM) | Most devices from 2017 onward (recommended) |
| `Infinity-Launcher-Universal.apk` | `arm64-v8a` + `armeabi-v7a` (+ `x86`, `x86_64`) | When you are unsure, or for emulators and x86 tablets |

All three are built by Gradle, signed, and verified before publication. None
is a renamed copy of another: the verifier opens each APK and checks its actual
`lib/` directories and ELF machine headers against the advertised architectures.

## What's new in 2.1.0

- 32-bit, 64-bit and Universal APK variants with per-ABI native builds.
- The launcher now knows which variant is installed and shows it in
  **Settings → About Infinity**.
- It refuses to offer a Java runtime that the installed APK cannot load, instead
  of failing halfway through an install.
- Automated ABI verification (`scripts/verify-abi-apks.py`) runs on every
  release build and again on the public downloads. It checks native ELF headers,
  required libraries, and the Java 8 XZ/tar payloads: every embedded runtime ELF
  must match its ABI, `libjvm.so` must be present in the right runtime directory,
  and the architecture-independent base must include packed Java 8 core classes.
- ARM32/ARM64 runtime selection now maps APK ABI markers to Android ABI names
  correctly, so each build can use only a compatible Java runtime.
- Removed an unused 32-bit-only legacy library (`libtwitchsdk.so`).

See [CHANGELOG.md](https://github.com/JIGNESH01-ai/Infinity-launcher/blob/v2.1.0/CHANGELOG.md)
for the full changelog and [KNOWN_ISSUES.md](https://github.com/JIGNESH01-ai/Infinity-launcher/blob/v2.1.0/KNOWN_ISSUES.md)
for limitations.

## Installation

1. Check your device architecture if you are unsure: most Android phones made
   since 2017 are 64-bit ARM. If in doubt, download the Universal APK.
2. Download the matching APK.
3. Open it and allow installs from your browser or file manager when Android
   asks.
4. Install and open the launcher. A Minecraft: Java Edition account and
   additional game downloads are required to play.

Android 9 (API 28) or newer is required. The launcher downloads Minecraft,
native libraries, and the Java runtime for your device on first use.

## What is genuinely verified

- Every APK is inspected after building: each `lib/<abi>/*.so` must be an ELF
  file whose machine and class match its directory; required native libraries
  and the correct Java 8 runtime archive must be present for every advertised
  ABI; incompatible ABI libraries/runtime bundles and any change to the
  application ID are rejected.
- The Universal APK is installed on an Android 9 x86_64 emulator; the CI smoke
  test waits for the bundled Java 8 x86_64 runtime to extract and prepare, then
  checks that `LauncherActivity` remains in the foreground. ARM-only APKs pass
  the build-time ABI/runtime checks, but this CI environment does not provide
  a compatible Android 9 ARM32 or ARM64 device for installation and launch
  testing; those tests are not claimed as completed.
- After publication, every release asset is downloaded without signing in and
  its SHA-256 is compared with GitHub's digest and with the locally verified
  build.

## Known limitations (honest list)

- **32-bit ARM:** the launcher and its required Android native libraries are
  built for `armeabi-v7a`; the APK bundles the matching Java 8 runtime payload.
  CI validates the ELF ABI and runtime archive, but cannot install this ARM-only
  APK on its x86_64 emulator. Launching a Minecraft world on older 32-bit
  hardware also depends on RAM, GPU drivers, Minecraft-version natives, and
  upstream game support, so this release cannot guarantee every version runs.
- **Java runtimes:** Java 17/21/25 are downloaded on demand. The upstream
  MojoLauncher runtime feed currently provides `arm` and `arm64` payloads for
  all three; its x86 build supports Java 17/21, while x86_64 supports Java
  17/21/25. ARM64 devices should use the 64-bit or Universal APK; a 32-bit
  process intentionally cannot use a 64-bit runtime.
- **x86/x86_64** devices are only supported through the Universal APK.
- **Signing:** this APK is signed with the repository's public debug key, not a
  private production key. That does not protect against publisher
  impersonation. Verify the SHA-256 shown on the release page.

## Source and changelog

- `Infinity-Launcher-Source.zip`
- `Infinity-Launcher-Source.tar.gz`
- `CHANGELOG.md` (also attached as a release asset)

Both source archives contain the tracked project files including submodules.
They are attached assets, so GitHub counts their downloads separately from the
automatic "Source code" archives GitHub generates for every release. Release
notes are shown in this release page's description.

## Build from source

```bash
git clone --recursive https://github.com/JIGNESH01-ai/Infinity-launcher.git
cd Infinity-launcher
./gradlew :app_pojavlauncher:assembleFullArm32Release \
          :app_pojavlauncher:assembleFullArm64Release \
          :app_pojavlauncher:assembleFullUniversalRelease
python3 scripts/verify-abi-apks.py \
  --expected 32bit=app_pojavlauncher/build/outputs/apk/fullArm32/release/Infinity-Launcher-32bit.apk \
  --expected 64bit=app_pojavlauncher/build/outputs/apk/fullArm64/release/Infinity-Launcher-64bit.apk \
  --expected universal=app_pojavlauncher/build/outputs/apk/fullUniversal/release/Infinity-Launcher-Universal.apk
```

Requires JDK 21, Android SDK 36, and NDK `29.0.14206865`. See
[README.md](https://github.com/JIGNESH01-ai/Infinity-launcher/blob/v2.1.0/README.md#building-from-source)
for details.
