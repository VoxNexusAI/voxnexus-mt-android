#!/usr/bin/env python3
"""Builds and checks the release files of the tagged commit, in build/release/vX.Y.Z/.

  voxnexus-mt-android-vX.Y.Z.apk           signed release APK, without a model
  voxnexus-mt-android-vX.Y.Z.cdx.json      SBOM (CycloneDX 1.6, tools/release/sbom.py)
  voxnexus-mt-android-vX.Y.Z-symbols.zip   unstripped native libraries and the R8 mapping, for crash reports
  SHA256SUMS
  release-notes.md                         the CHANGELOG section of the version and download notes

Requires a clean checkout at a vX.Y.Z tag, a CHANGELOG section "## X.Y.Z - YYYY-MM-DD", the release signing key
(keystore.properties or VNMT_* variables, see the README) and the Android SDK of local.properties or ANDROID_HOME.
Publishing is a separate, manual step; the command is printed at the end (see CONTRIBUTING.md).
"""

import argparse
import hashlib
import os
import re
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
APP = ROOT / "app/build"
REPO = "VoxNexusAI/voxnexus-mt-android"
APP_ID = "ai.voxnexus.mt.demo"
MODEL_GGUF = "https://huggingface.co/voxnexusai/VoxNexus-MT-0.6B-GGUF"


def fail(msg):
    sys.exit(f"make_release: {msg}")


def run(*cmd, **kw):
    return subprocess.run([str(c) for c in cmd], cwd=ROOT, check=True, capture_output=True, text=True, **kw).stdout


def sdk_dir():
    props = ROOT / "local.properties"
    if props.is_file():
        m = re.search(r"^sdk\.dir=(.+)$", props.read_text(), re.M)
        if m:
            return Path(m.group(1).strip())
    for var in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        if os.environ.get(var):
            return Path(os.environ[var])
    fail("Android SDK not found (local.properties sdk.dir or ANDROID_HOME)")


def changelog_section(version):
    text = (ROOT / "CHANGELOG.md").read_text()
    m = re.search(rf"^## {re.escape(version)} - (\d{{4}}-\d{{2}}-\d{{2}})\n(.*?)(?=^## |\Z)", text, re.M | re.S)
    if not m:
        fail(f"CHANGELOG.md has no section '## {version} - YYYY-MM-DD'")
    return m.group(1), m.group(2).strip()


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for block in iter(lambda: f.read(1 << 20), b""):
            h.update(block)
    return h.hexdigest()


def check_apk(apk, version, sdk):
    """Signature, package, permissions, no model, 16 KB pages; returns (versionCode, certificate SHA-256)."""
    tools = sorted((sdk / "build-tools").iterdir(), key=lambda p: [int(x) for x in re.findall(r"\d+", p.name)])[-1]
    certs = run(tools / "apksigner", "verify", "--print-certs", "--verbose", apk)
    if not certs.startswith("Verifies") or "(APK Signature Scheme v3): true" not in certs:
        fail("the APK has no valid v3 signature")
    cert = re.search(r"Signer #1 certificate SHA-256 digest: ([0-9a-f]{64})", certs).group(1)
    if "Android Debug" in certs:
        fail("the APK is signed with a debug key")
    badging = run(tools / "aapt2", "dump", "badging", apk)
    m = re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging)
    if m.group(1) != APP_ID or (version and m.group(3) != version):
        fail(f"APK is {m.group(1)} {m.group(3)}, expected {APP_ID} {version}")
    if "android.permission.INTERNET" in badging:
        fail("the APK requests INTERNET")
    with zipfile.ZipFile(apk) as z:
        names = z.namelist()
    if any(n.startswith("assets/models/") for n in names):
        fail("the APK bundles a model; release builds must not (-PvoxnexusMt.model=)")
    if any(n.startswith("assets/asr/") for n in names):
        fail("the APK bundles a speech model; release builds must not (-PvoxnexusMt.asrModels=)")
    ndk = sorted((sdk / "ndk").iterdir())[-1]
    readelf = next((ndk / "toolchains/llvm/prebuilt").glob("*/bin/llvm-readelf"))
    libs = APP / "intermediates/stripped_native_libs/release/stripReleaseDebugSymbols/out/lib/arm64-v8a"
    for so in sorted(libs.glob("*.so")):
        aligns = re.findall(r"^\s+LOAD\s.*\s(0x[0-9a-f]+)$", run(readelf, "-lW", so), re.M)
        if not aligns or any(int(a, 16) < 0x4000 for a in aligns):
            fail(f"{so.name} is not aligned to 16 KB pages ({aligns})")
    return int(m.group(2)), cert


def main():
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--allow-dirty", action="store_true", help="for trying the script out; never for a release")
    args = ap.parse_args()

    tag = run("git", "describe", "--tags", "--exact-match", "--match", "v[0-9]*.[0-9]*.[0-9]*", "HEAD").strip() \
        if not args.allow_dirty else run("git", "describe", "--tags", "--abbrev=0").strip()
    version = tag[1:]
    if run("git", "status", "--porcelain") and not args.allow_dirty:
        fail("the checkout has uncommitted changes")
    date, notes = changelog_section(version)
    if not (ROOT / "keystore.properties").exists() and not os.environ.get("VNMT_KEYSTORE_FILE"):
        fail("no release signing key (keystore.properties or VNMT_KEYSTORE_FILE)")
    sdk = sdk_dir()

    print(f"building {tag} ...", flush=True)
    subprocess.run([str(ROOT / "gradlew"), "--no-daemon", "-q", ":app:assembleRelease", ":app:releaseDependencies",
                    "-PvoxnexusMt.model=", "-PvoxnexusMt.asrModels="], cwd=ROOT, check=True)
    built = APP / "outputs/apk/release/app-release.apk"
    if not built.is_file():
        fail(f"{built} not found: is the signing key configured?")
    version_code, cert = check_apk(built, None if args.allow_dirty else version, sdk)

    out = ROOT / "build/release" / tag
    shutil.rmtree(out, ignore_errors=True)
    out.mkdir(parents=True)
    name = f"voxnexus-mt-android-{tag}"
    apk = out / f"{name}.apk"
    shutil.copy2(built, apk)
    sbom = out / f"{name}.cdx.json"
    subprocess.run([sys.executable, str(ROOT / "tools/release/sbom.py"), "--apk", str(apk), "--check",
                    "--out", str(sbom)], cwd=ROOT, check=True)
    symbols = out / f"{name}-symbols.zip"
    native = APP / "intermediates/merged_native_libs/release/mergeReleaseNativeLibs/out/lib/arm64-v8a"
    with zipfile.ZipFile(symbols, "w", zipfile.ZIP_DEFLATED) as z:
        for so in sorted(native.glob("*.so")):
            z.write(so, f"lib/arm64-v8a/{so.name}")
        z.write(APP / "outputs/mapping/release/mapping.txt", "mapping.txt")
    files = [apk, sbom, symbols]
    (out / "SHA256SUMS").write_text("".join(f"{sha256(f)}  {f.name}\n" for f in files))

    pretty = ":".join(cert[i:i + 2] for i in range(0, 64, 2)).upper()
    size_mb = apk.stat().st_size / 1e6
    (out / "release-notes.md").write_text(f"""{notes}

## Download

- `{apk.name}` ({size_mb:.1f} MB): arm64-v8a phones with Android 9 or later. The APK has no model: download
  `VoxNexus-MT-0.6B-Q4_0.gguf` from [voxnexusai/VoxNexus-MT-0.6B-GGUF]({MODEL_GGUF}) (sign in and accept the
  license there first) and pick it under Import model on first launch (see [Model](https://github.com/{REPO}#model)
  in the README).
- `{sbom.name}`: software bill of materials (CycloneDX 1.6) with every component and its license.
- `{symbols.name}`: unstripped native libraries and the R8 mapping, to symbolicate crash reports.
- `SHA256SUMS`: checksums of the files above.

Version {version} (versionCode {version_code}), released {date}. Signing certificate SHA-256:
`{pretty}`

Verify a download with `sha256sum -c SHA256SUMS` and
`apksigner verify --print-certs {apk.name}`.

The app works offline and collects no data: see [PRIVACY.md](https://github.com/{REPO}/blob/{tag}/PRIVACY.md).
Licenses: [LICENSE](https://github.com/{REPO}/blob/{tag}/LICENSE) (MIT) and
[NOTICE](https://github.com/{REPO}/blob/{tag}/NOTICE). The model is released under the
[VoxNexus MT Community License 1.0]({MODEL_GGUF}/blob/main/LICENSE); it is derived from Gemma and also subject to the
[Gemma Terms of Use](https://gemma.ai/resources/terms/).
""")

    print(f"\n{out}:")
    for f in sorted(out.iterdir()):
        print(f"  {f.stat().st_size:>12,}  {f.name}")
    print(f"\nsigning certificate SHA-256 {pretty}")
    print("publish (after pushing the tag):\n"
          f"  gh release create {tag} --repo {REPO} --title 'VoxNexus MT for Android {version}' "
          f"--notes-file {out.relative_to(ROOT)}/release-notes.md \\\n    "
          + " ".join(str(f.relative_to(ROOT)) for f in files + [out / "SHA256SUMS"]))


if __name__ == "__main__":
    main()
