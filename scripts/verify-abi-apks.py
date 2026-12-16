#!/usr/bin/env python3
"""Verify that Infinity Launcher APKs are real, architecture-correct builds.

This script inspects an APK itself; it never trusts a filename or a build
report. For each APK it checks:

  * the ZIP is structurally valid; native libraries may be stored or deflated
    because the launcher ships with useLegacyPackaging, which makes Android
    extract them to the app's lib directory at install time;
  * every packaged lib/*/*.so is an ELF file whose header matches the ABI of
    the directory it lives in (a renamed copy for another CPU is rejected);
  * the zip's architecture marker (assets/native_abi.txt) agrees with the
    directories that are actually present;
  * the expected flavor content is present (32-bit / 64-bit / universal);
  * the application package is unchanged;
  * the packaged SDL, mojort, mojoawt, and mobileglues libraries exist for
    every ABI that the APK claims to support;
  * the bundled Java 8 base tar contains its packed core classes, each required
    `bin-*.tar.xz` is a readable XZ/tar archive, every embedded ELF matches the
    archive's ABI, and that ABI's `libjvm.so` is present; and
  * single-ABI APKs do not ship unrelated architecture-specific runtime bundles.

Usage:
  verify-abi-apks.py --expected 32bit=path32.apk 64bit=path64.apk universal=pathUniversal.apk
"""

from __future__ import annotations

import argparse
import json
import lzma
import os
import sys
import tarfile
import zipfile

IN_ACTIONS = os.environ.get("GITHUB_ACTIONS") == "true"


def emit(message: str) -> None:
    """Print a line, and mirror it as a GitHub Actions annotation when in CI."""
    print(message)
    if IN_ACTIONS:
        print(f"::error::{message}")


def info(message: str) -> None:
    print(message)
    if IN_ACTIONS:
        print(f"::notice::{message}")

PACKAGE_ID = "com.jigneshgaming.infinitylauncher"
# The exact ABI directories each public APK must contain. The universal APK
# also carries x86/x86_64 so it can be installed on emulators and x86 tablets;
# the per-ABI ARM APKs must contain nothing but their own architecture.
EXPECTED_ABIS = {
    "32bit": ["armeabi-v7a"],
    "64bit": ["arm64-v8a"],
    "universal": ["arm64-v8a", "armeabi-v7a", "x86", "x86_64"],
}
REQUIRED_ABIS = {
    "32bit": ["armeabi-v7a"],
    "64bit": ["arm64-v8a"],
    "universal": ["arm64-v8a", "armeabi-v7a", "x86", "x86_64"],
}
RUNTIME_ARCHIVES = {
    "32bit": {"bin-arm.tar.xz"},
    "64bit": {"bin-arm64.tar.xz"},
    "universal": {"bin-arm.tar.xz", "bin-arm64.tar.xz", "bin-x86.tar.xz", "bin-x86_64.tar.xz"},
}
ALL_RUNTIME_ARCHIVES = set().union(*RUNTIME_ARCHIVES.values())
RUNTIME_ELF = {
    "bin-arm.tar.xz": (("ARM", 32), "aarch32"),
    "bin-arm64.tar.xz": (("AArch64", 64), "aarch64"),
    "bin-x86.tar.xz": (("x86", 32), "i386"),
    "bin-x86_64.tar.xz": (("x86-64", 64), "amd64"),
}
XZ_MAGIC = b"\xfd7zXZ\x00"
# Native libraries that must be shipped for every supported ABI. The first
# four are produced by the project's own CMake build; libmobileglues.so comes
# from the bundled MobileGlues AAR; libgl4es_114.so is the built-in GL4ES
# renderer and libfreetype/libunpack200 come from the JRE tooling.
REQUIRED_LIBRARIES = [
    "libmojort.so",
    "libmojoawt.so",
    "libSDL3.so",
    "libmobileglues_info_getter.so",
    "libmobileglues.so",
    "libgl4es_114.so",
    "libfreetype.so",
    "libunpack200.so",
]
ELF_MACHINES = {
    0x28: ("ARM", 32),   # EM_ARM
    0xB7: ("AArch64", 64),  # EM_AARCH64
    0x03: ("x86", 32),   # EM_386
    0x3E: ("x86-64", 64),  # EM_X86_64
}
ABI_ELF = {
    "armeabi-v7a": ("ARM", 32),
    "arm64-v8a": ("AArch64", 64),
    "x86": ("x86", 32),
    "x86_64": ("x86-64", 64),
}


class VerificationError(Exception):
    pass


def elf_identity(data: bytes):
    if len(data) < 20 or data[:4] != b"\x7fELF":
        raise VerificationError("not an ELF file")
    elf_class = {1: 32, 2: 64}.get(data[4])
    machine = data[18] | (data[19] << 8)
    if machine not in ELF_MACHINES or elf_class is None:
        raise VerificationError(f"unknown ELF machine 0x{machine:x}")
    name, bits = ELF_MACHINES[machine]
    if bits != elf_class:
        raise VerificationError(f"{name} entry with inconsistent ELF class {elf_class}")
    return name, bits


def _normalized_tar_path(name: str) -> tuple[str, ...]:
    while name.startswith("./"):
        name = name[2:]
    return tuple(part for part in name.split("/") if part and part != ".")


def verify_java_runtime_archive(archive: zipfile.ZipFile, apk_path: str, runtime_root: str,
                               runtime_archive: str) -> int:
    """Check every ELF inside one Java 8 ABI binpack and require its JVM.

    The Java runtime ZIP uses a second layer of XZ-compressed tar files. Merely
    checking the outer filename would allow a wrongly named (or corrupt) ARM64
    runtime to be bundled into a 32-bit APK, so inspect the embedded ELF headers
    as well as the architecture-specific lib directory containing libjvm.so.
    """
    expected_elf, expected_lib_dir = RUNTIME_ELF[runtime_archive]
    asset_name = runtime_root + runtime_archive
    inspected_elfs = 0
    found_jvm = False
    try:
        with archive.open(asset_name, "r") as compressed:
            xz_stream = lzma.LZMAFile(compressed, mode="rb")
            try:
                with tarfile.open(fileobj=xz_stream, mode="r|") as runtime_tar:
                    for member in runtime_tar:
                        if not member.isfile():
                            continue
                        member_stream = runtime_tar.extractfile(member)
                        if member_stream is None:
                            continue
                        with member_stream:
                            header = member_stream.read(64)
                        if not header.startswith(b"\x7fELF"):
                            continue
                        actual_elf = elf_identity(header)
                        if actual_elf != expected_elf:
                            raise VerificationError(
                                f"{apk_path}: {asset_name} contains {member.name} as "
                                f"{actual_elf[0]}/{actual_elf[1]}-bit ELF, expected "
                                f"{expected_elf[0]}/{expected_elf[1]}-bit"
                            )
                        inspected_elfs += 1
                        parts = _normalized_tar_path(member.name)
                        if parts and parts[-1] == "libjvm.so":
                            if len(parts) < 3 or parts[0] != "lib" or parts[1] != expected_lib_dir:
                                raise VerificationError(
                                    f"{apk_path}: {asset_name} has libjvm.so outside "
                                    f"lib/{expected_lib_dir}/"
                                )
                            found_jvm = True
                # Drain after the tar end marker so the XZ stream checksum is
                # checked too, not just the bytes needed to read the files.
                while xz_stream.read(1 << 20):
                    pass
            finally:
                xz_stream.close()
    except (lzma.LZMAError, tarfile.TarError, EOFError, OSError, zipfile.BadZipFile) as exc:
        raise VerificationError(f"{apk_path}: cannot read Java runtime binpack {asset_name}: {exc}") from exc

    if not found_jvm:
        raise VerificationError(
            f"{apk_path}: {asset_name} does not contain lib/{expected_lib_dir}/.../libjvm.so"
        )
    if inspected_elfs == 0:
        raise VerificationError(f"{apk_path}: {asset_name} contains no ELF runtime files")
    return inspected_elfs


def verify_java_runtime_base(archive: zipfile.ZipFile, apk_path: str, runtime_root: str) -> None:
    """Validate the architecture-independent Java 8 base tar and core classes."""
    asset_name = runtime_root + "universal.tar.xz"
    found_rt_jar = False
    try:
        with archive.open(asset_name, "r") as compressed:
            xz_stream = lzma.LZMAFile(compressed, mode="rb")
            try:
                with tarfile.open(fileobj=xz_stream, mode="r|") as runtime_tar:
                    for member in runtime_tar:
                        parts = _normalized_tar_path(member.name)
                        if parts[-2:] == ("lib", "rt.jar.pack"):
                            found_rt_jar = True
                while xz_stream.read(1 << 20):
                    pass
            finally:
                xz_stream.close()
    except (lzma.LZMAError, tarfile.TarError, EOFError, OSError, zipfile.BadZipFile) as exc:
        raise VerificationError(f"{apk_path}: cannot read Java 8 base runtime {asset_name}: {exc}") from exc
    if not found_rt_jar:
        raise VerificationError(f"{apk_path}: {asset_name} lacks the packed Java 8 lib/rt.jar classes")


def inspect_apk(path: str, kind: str) -> dict:
    expected = EXPECTED_ABIS[kind]
    report = {
        "kind": kind,
        "path": path,
        "expected_abis": expected,
        "abi_directories": [],
        "libraries": {},
        "warnings": [],
    }
    try:
        archive = zipfile.ZipFile(path)
    except zipfile.BadZipFile as exc:
        raise VerificationError(f"{path}: not a valid zip archive ({exc})") from exc

    with archive:
        names = archive.namelist()
        if "AndroidManifest.xml" not in names:
            raise VerificationError(f"{path}: AndroidManifest.xml is missing")
        if "classes.dex" not in names:
            raise VerificationError(f"{path}: classes.dex is missing")

        abi_dirs = sorted({n.split("/")[1] for n in names if n.startswith("lib/") and n.count("/") >= 2})
        report["abi_directories"] = abi_dirs
        if not abi_dirs:
            raise VerificationError(f"{path}: contains no native libraries at all")
        if sorted(expected) != abi_dirs:
            raise VerificationError(
                f"{path}: native library ABI directories {abi_dirs} do not match the "
                f"expected {sorted(expected)} for the {kind} APK"
            )

        for name in names:
            if not (name.startswith("lib/") and name.endswith(".so")):
                continue
            abi = name.split("/")[1]
            header = archive.read(name)[:64]
            machine = elf_identity(header)
            if machine != ABI_ELF[abi]:
                raise VerificationError(
                    f"{path}: {name} is a {machine[0]}/{machine[1]}-bit ELF but is packaged "
                    f"under {abi}. This is a renamed or mis-packaged library."
                )
            report["libraries"].setdefault(abi, []).append(name.rsplit("/", 1)[-1])

        for abi in REQUIRED_ABIS[kind]:
            present = set(report["libraries"].get(abi, []))
            missing = [lib for lib in REQUIRED_LIBRARIES if lib not in present]
            if missing:
                raise VerificationError(f"{path}: {abi} is missing required native libraries: {', '.join(missing)}")

        try:
            marker = archive.read("assets/native_abi.txt").decode("utf-8").strip()
        except KeyError:
            raise VerificationError(f"{path}: assets/native_abi.txt is missing") from None
        report["declared_abi"] = marker
        expected_marker = {"32bit": "armeabi-v7a", "64bit": "arm64-v8a", "universal": "universal"}[kind]
        if marker != expected_marker:
            raise VerificationError(f"{path}: declares native ABI '{marker}', expected '{expected_marker}'")

        # full* APKs bundle the universal Java 8 base and per-architecture
        # native runtime archives. Check that every advertised process ABI has
        # its matching JRE payload and that single-ABI APKs do not also ship a
        # mismatched native runtime archive inside assets/.
        runtime_root = "assets/components/jre/"
        version_entry = runtime_root + "version"
        if version_entry not in names or not archive.read(version_entry).strip():
            raise VerificationError(f"{path}: bundled Java 8 runtime version marker is missing or empty")
        required_runtime = RUNTIME_ARCHIVES[kind]
        present_runtime = {
            name[len(runtime_root):]
            for name in names
            if name.startswith(runtime_root) and name[len(runtime_root):] in ALL_RUNTIME_ARCHIVES
        }
        missing_runtime = sorted(required_runtime - present_runtime)
        if missing_runtime:
            raise VerificationError(
                f"{path}: bundled Java 8 runtime is missing ABI archives: {', '.join(missing_runtime)}"
            )
        unexpected_runtime = sorted((present_runtime & ALL_RUNTIME_ARCHIVES) - required_runtime)
        if unexpected_runtime:
            raise VerificationError(
                f"{path}: includes incompatible Java 8 runtime archives: {', '.join(unexpected_runtime)}"
            )
        report["runtime_elf_files"] = {}
        for runtime_archive in sorted(required_runtime):
            asset_name = runtime_root + runtime_archive
            asset_size = archive.getinfo(asset_name).file_size
            if asset_size < 1024:
                raise VerificationError(f"{path}: {asset_name} is unexpectedly small ({asset_size} bytes)")
            with archive.open(asset_name, "r") as payload:
                if payload.read(len(XZ_MAGIC)) != XZ_MAGIC:
                    raise VerificationError(f"{path}: {asset_name} is not an XZ archive")
            report["runtime_elf_files"][runtime_archive] = verify_java_runtime_archive(
                archive, path, runtime_root, runtime_archive
            )

        base_name = runtime_root + "universal.tar.xz"
        if base_name not in names or archive.getinfo(base_name).file_size < 1024:
            raise VerificationError(f"{path}: bundled Java 8 universal runtime archive is missing or too small")
        with archive.open(base_name, "r") as base_runtime:
            if base_runtime.read(len(XZ_MAGIC)) != XZ_MAGIC:
                raise VerificationError(f"{path}: bundled Java 8 universal runtime archive is invalid")
        verify_java_runtime_base(archive, path, runtime_root)
        report["runtime_archives"] = sorted(required_runtime)

        # AndroidManifest.xml is binary XML; the package string is stored as a
        # UTF-16 literal. Check the needle without needing aapt2/aapt here.
        manifest = archive.read("AndroidManifest.xml")
        needle = PACKAGE_ID.encode("utf-16-le")
        if needle not in manifest:
            raise VerificationError(f"{path}: application ID {PACKAGE_ID} not found in the manifest")

    report["libraries"] = {abi: sorted(set(libs)) for abi, libs in report["libraries"].items()}
    return report


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--expected", action="append", required=True, metavar="KIND=PATH",
                        help="one of 32bit=..., 64bit=..., universal=...")
    parser.add_argument("--json-out", help="write the machine-readable report here")
    args = parser.parse_args()

    reports = []
    failures = []
    for entry in args.expected:
        if "=" not in entry:
            parser.error(f"--expected needs KIND=PATH, got {entry!r}")
        kind, path = entry.split("=", 1)
        if kind not in EXPECTED_ABIS:
            parser.error(f"unknown APK kind {kind!r}")
        try:
            report = inspect_apk(path, kind)
            reports.append(report)
            info(f"{kind} APK verified: ABIs {', '.join(report['abi_directories'])}; "
                 + "; ".join(f"{abi}: {len(libs)} libraries" for abi, libs in report["libraries"].items())
                 + "; Java 8 runtime: " + ", ".join(
                     f"{name} ({count} ELF files)" for name, count in sorted(report["runtime_elf_files"].items())
                 ))
            print(f"OK  {kind:9s} {path}")
            print(f"    ABIs: {', '.join(report['abi_directories'])}")
            for abi in report["abi_directories"]:
                print(f"    {abi}: {len(report['libraries'][abi])} libraries")
                for library in sorted(report["libraries"][abi]):
                    print(f"        {library}")
        except VerificationError as exc:
            failures.append(str(exc))
            emit(f"ABI verification failed for the {kind} APK ({path}): {exc}")

    if args.json_out:
        with open(args.json_out, "w", encoding="utf-8") as handle:
            json.dump({"reports": reports, "failures": failures}, handle, indent=2)

    if failures:
        print("\nABI verification failed:", file=sys.stderr)
        for failure in failures:
            print(f"  - {failure}", file=sys.stderr)
        return 1

    abis = [abi for report in reports for abi in report["abi_directories"]]
    print(f"\nAll {len(reports)} APKs passed ABI verification. Coverage: {', '.join(sorted(set(abis)))}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
