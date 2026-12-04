#!/usr/bin/env python3
"""Downloads the prebuilt VoxNexus-sherpa-mnn speech recognition runtime that the app links for speech input.

The release package is pinned by version and SHA-256 below and unpacked to third_party/sherpa-mnn/ (not committed):

  third_party/sherpa-mnn/VERSION
  third_party/sherpa-mnn/include/sherpa-mnn/c-api/c-api.h
  third_party/sherpa-mnn/jniLibs/arm64-v8a/libMNN.so, libsherpa-mnn-c-api.so
  third_party/sherpa-mnn/LICENSE, NOTICE, licenses/mnn-sherpa-third-party.txt

  python tools/asr/fetch_sherpa_mnn.py          # once after cloning, and after a version change
  python tools/asr/fetch_sherpa_mnn.py --check  # exit 1 unless the pinned version is in place

Only the Python standard library is used.
"""

import argparse
import hashlib
import io
import shutil
import sys
import tarfile
import urllib.request
from pathlib import Path

VERSION = "v0.1.1"
PACKAGE = f"VoxNexus-sherpa-mnn-{VERSION}-android-arm64-v8a"
SHA256 = "125bb4b3c1d2213192bee5a82746f82489bc3300709b6ab752a311c36f93f7d6"
URL = f"https://github.com/VoxNexusAI/VoxNexus-sherpa-mnn/releases/download/{VERSION}/{PACKAGE}.tar.gz"

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "third_party/sherpa-mnn"

# package path -> path under OUT; everything else in the package (static libraries, examples) is left out
FILES = {
    "include/sherpa-mnn/c-api/c-api.h": "include/sherpa-mnn/c-api/c-api.h",
    "lib/libMNN.so": "jniLibs/arm64-v8a/libMNN.so",
    "lib/libsherpa-mnn-c-api.so": "jniLibs/arm64-v8a/libsherpa-mnn-c-api.so",
    "LICENSE": "LICENSE",
    "NOTICE": "NOTICE",
    "licenses/mnn-sherpa-third-party.txt": "licenses/mnn-sherpa-third-party.txt",
}


def installed():
    v = OUT / "VERSION"
    return v.is_file() and v.read_text().strip() == VERSION and all((OUT / p).is_file() for p in FILES.values())


def main():
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--check", action="store_true", help="only check that the pinned version is unpacked")
    args = ap.parse_args()
    if installed():
        print(f"sherpa-mnn {VERSION} is in {OUT.relative_to(ROOT)}")
        return
    if args.check:
        sys.exit(f"sherpa-mnn {VERSION} is missing: run python tools/asr/fetch_sherpa_mnn.py")

    print(f"downloading {URL}")
    req = urllib.request.Request(URL, headers={"User-Agent": "fetch_sherpa_mnn.py"})
    with urllib.request.urlopen(req, timeout=120) as r:
        data = r.read()
    digest = hashlib.sha256(data).hexdigest()
    if digest != SHA256:
        sys.exit(f"SHA-256 mismatch for {PACKAGE}.tar.gz: {digest}, expected {SHA256}")

    shutil.rmtree(OUT, ignore_errors=True)
    with tarfile.open(fileobj=io.BytesIO(data), mode="r:gz") as tar:
        members = {m.name: m for m in tar.getmembers()}
        for src, dst in FILES.items():
            m = members.get(f"{PACKAGE}/{src}")
            if m is None or not m.isfile():
                sys.exit(f"{PACKAGE}.tar.gz has no regular file {src}")
            target = OUT / dst
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(tar.extractfile(m).read())
    (OUT / "VERSION").write_text(VERSION + "\n")
    print(f"sherpa-mnn {VERSION} unpacked to {OUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
