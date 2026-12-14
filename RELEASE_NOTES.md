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

All three are built by Gradle, signed, and verified before publication. None of
them is a renamed copy of another: each APK's `lib/` directory contains only the
architectures it advertises, and GitHub's own file listing shows the same.

## What's new in 2.1.0

- 32-bit, 64-bit and Universal APK variants with per-ABI native builds.
- The launcher now knows which variant is installed and shows it in
  **Settings → About Infinity**.
- It refuses to offer a Java runtime that the installed APK cannot load, instead
  of failing halfway through an install.
- Automated ABI verification (`scripts/verify-abi-apks.py`) runs on every build
  and again on the public downloads.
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
  file whose machine and class match its directory, the expected native
  libraries must be present for every advertised ABI, and the application ID
  must remain `com.jigneshgaming.infinitylauncher`.
- Each APK is installed on an Android 9 emulator whose CPU matches the variant
  before publication, and the 64-bit APK is used to launch the launcher UI.
- After publication, every asset is downloaded anonymously and its SHA-256 is
  compared with GitHub's digest and with the locally verified build.

## Known limitations (honest list)

- **32-bit ARM:** the launcher, its native libraries, the bundled Java 8 runtime
  and the 32-bit Minecraft natives are all built and shipped for `armeabi-v7a`.
  Installing and opening the launcher is tested on a 32-bit ARM emulator where
  one can be booted in CI. Launching an actual Minecraft world on very old
  32-bit hardware is limited by RAM, GPU drivers, and Mojang's own 32-bit
  support, and is not something this release can guarantee.
- **Java runtimes:** Java 17/21/25 are downloaded on demand and are published by
  the upstream MojoLauncher project for `arm`, `arm64`, `x86` and `x86_64`. On
  ARM64 devices use the 64-bit or Universal APK; the 32-bit APK intentionally
  refuses 64-bit runtimes.
- **x86/x86_64** devices are only supported through the Universal APK.
- **Signing:** this APK is signed with the repository's public debug key, not a
  private production key. That does not protect against publisher
  impersonation. Verify the SHA-256 shown on the release page.

## Source code

- `Infinity-Launcher-Source.zip`
- `Infinity-Launcher-Source.tar.gz`

Both archives contain the tracked project files including submodules. They are
attached assets, so GitHub counts their downloads separately from the automatic
"Source code" archives GitHub generates for every release.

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
