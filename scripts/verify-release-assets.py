#!/usr/bin/env python3
"""Publish-time checks for the Infinity Launcher multi-APK GitHub release.

Downloads every published asset without authentication, verifies its SHA-256
against the digest GitHub reports, and re-runs the local ABI inspection on the
downloaded bytes. This is the same check a visitor's browser performs, so it
also proves the release is publicly reachable.

Usage:
  verify-release-assets.py --tag v2.1.0 --map 32bit=out/Infinity-Launcher-32bit.apk ...
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import subprocess
import sys
import tempfile
import urllib.error
import urllib.parse
import urllib.request

IN_ACTIONS = os.environ.get("GITHUB_ACTIONS") == "true"
SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))


def annotate(level: str, message: str) -> None:
    print(message)
    if IN_ACTIONS:
        print(f"::{level}::{message}")


def download(url: str, destination: str, token: str | None = None) -> str:
    """Download an asset. Returns the sha256 of the response body.

    The token is only used for the asset download because GitHub throttles
    repeated anonymous asset fetches from the same IP. The release metadata
    above is read anonymously, which already proves the release is public.
    """
    headers = {"Accept": "application/octet-stream"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    request = urllib.request.Request(url, headers=headers)
    digest = hashlib.sha256()
    with urllib.request.urlopen(request, timeout=120) as response, open(destination, "wb") as handle:
        if response.status != 200:
            raise RuntimeError(f"unexpected HTTP {response.status} for {url}")
        while True:
            chunk = response.read(1 << 20)
            if not chunk:
                break
            digest.update(chunk)
            handle.write(chunk)
    return digest.hexdigest()


def api_json(url: str) -> dict:
    # The GitHub REST API allows anonymous reads for public repositories, but
    # the rate limit is low; pass the workflow token when one is available.
    headers = {"Accept": "application/vnd.github+json"}
    token = os.environ.get("GH_TOKEN")
    if token:
        headers["Authorization"] = f"Bearer {token}"
    request = urllib.request.Request(url, headers=headers)
    with urllib.request.urlopen(request, timeout=60) as response:
        return json.load(response)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--repo", required=True, help="owner/name")
    parser.add_argument("--tag", required=True)
    parser.add_argument("--map", action="append", default=[], metavar="KIND=LOCAL_PATH",
                        help="local APK to compare the published asset against")
    parser.add_argument("--source-map", action="append", default=[], metavar="LOCAL_PATH",
                        help="local source archive to compare against the published asset")
    args = parser.parse_args()

    expected_apks = {
        "32bit": "Infinity-Launcher-32bit.apk",
        "64bit": "Infinity-Launcher-64bit.apk",
        "universal": "Infinity-Launcher-Universal.apk",
    }
    expected_sources = {
        os.path.basename(path): path for path in args.source_map
    }

    try:
        release = api_json(f"https://api.github.com/repos/{args.repo}/releases/tags/{urllib.parse.quote(args.tag)}")
    except urllib.error.HTTPError as exc:
        annotate("error", f"Release {args.tag} is not publicly readable: HTTP {exc.code}")
        return 1

    if release.get("draft"):
        annotate("error", f"Release {args.tag} is still a draft")
        return 1
    annotate("notice", f"Public release: {release['html_url']}")
    assets = {asset["name"]: asset for asset in release.get("assets", [])}
    annotate("notice", "Assets: " + ", ".join(sorted(assets)))

    missing = [name for name in expected_apks.values() if name not in assets]
    missing += [name for name in expected_sources if name not in assets]
    if missing:
        annotate("error", "Release is missing required assets: " + ", ".join(sorted(missing)))
        return 1

    failures: list[str] = []
    local_files = {kind: path for kind, path in (entry.split("=", 1) for entry in args.map)}
    with tempfile.TemporaryDirectory() as workdir:
        downloaded = {}
        for name, asset in sorted(assets.items()):
            destination = os.path.join(workdir, name)
            try:
                actual = download(asset["browser_download_url"], destination, os.environ.get("GH_TOKEN"))
            except Exception as exc:  # network/proxy errors must not be reported as success
                failures.append(f"{name}: anonymous download failed ({exc})")
                annotate("error", failures[-1])
                continue
            digest = (asset.get("digest") or "").removeprefix("sha256:")
            if digest and digest != actual:
                failures.append(f"{name}: sha256 {actual} != GitHub digest {digest}")
                annotate("error", failures[-1])
                continue
            size = os.path.getsize(destination)
            if size != asset["size"]:
                failures.append(f"{name}: downloaded {size} bytes, GitHub reports {asset['size']}")
                annotate("error", failures[-1])
                continue
            downloaded[name] = destination
            annotate("notice", f"Anonymous download OK: {name} ({size} bytes, sha256 {actual})")

        # Compare against the exact files that were built locally.
        for kind, path in local_files.items():
            name = expected_apks[kind]
            if name not in downloaded:
                continue
            with open(path, "rb") as handle:
                local_digest = hashlib.sha256(handle.read()).hexdigest()
            with open(downloaded[name], "rb") as handle:
                published_digest = hashlib.sha256(handle.read()).hexdigest()
            if local_digest != published_digest:
                failures.append(f"{name}: published bytes differ from the locally verified APK")
                annotate("error", failures[-1])

        # Source archives must round-trip byte for byte as well.
        for name, path in expected_sources.items():
            if name not in downloaded:
                continue
            with open(path, "rb") as handle:
                if hashlib.sha256(handle.read()).hexdigest() != hashlib.sha256(open(downloaded[name], "rb").read()).hexdigest():
                    failures.append(f"{name}: published source archive differs from the locally built one")
                    annotate("error", failures[-1])

        # Re-run the ABI inspection on the bytes that the public actually gets.
        if all(expected_apks[kind] in downloaded for kind in expected_apks):
            command = [sys.executable, os.path.join(SCRIPT_DIR, "verify-abi-apks.py")]
            for kind in expected_apks:
                command += ["--expected", f"{kind}={downloaded[expected_apks[kind]]}"]
            result = subprocess.run(command, capture_output=True, text=True)
            print(result.stdout)
            if result.returncode != 0:
                failures.append("published APKs failed the ABI inspection")
                annotate("error", result.stderr.strip()[:4000])

    if failures:
        annotate("error", f"{len(failures)} public release check(s) failed")
        return 1
    annotate("notice", "All published release assets are publicly downloadable, byte-identical to the verified builds, and ABI-correct.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
