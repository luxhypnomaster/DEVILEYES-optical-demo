#!/usr/bin/env python3
"""Import the existing, unchanged WP-04 animation candidates used by the episode controller."""
import argparse
import hashlib
import json
from pathlib import Path
import zipfile

ARCHIVE_SHA = "ee70ac4b84eb85019ecfcbd91f6c76563683d76adf95d9f241723cebe21b3e06"
CLIPS = ("01_crawl", "03_hit", "04_dematerialization", "05_essence_transition",
         "06_essence_idle", "07_essence_absorption", "09_spawn", "10_shield_hit")

def sha(data):
    return hashlib.sha256(data).hexdigest()

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("archive", type=Path)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    if not (root / "app/build.gradle.kts").is_file():
        raise SystemExit("DEVILEYES repository required")
    if sha(args.archive.read_bytes()) != ARCHIVE_SHA:
        raise SystemExit("WP-04 archive SHA-256 mismatch")
    dest = root / "app/src/main/assets/wp04"
    with zipfile.ZipFile(args.archive) as source:
        if source.testzip() is not None:
            raise SystemExit("ZIP CRC mismatch")
        manifest = json.loads(source.read("manifest.json"))
        verified = []
        for clip in CLIPS:
            info = manifest["clips"][clip]
            for i, expected in enumerate(info["frame_file_sha256"]):
                relative = "frames/%s/%03d.png" % (clip, i)
                data = source.read(relative)
                if sha(data) != expected:
                    raise SystemExit("Frame checksum mismatch: " + relative)
                target = dest / relative
                if target.exists() and sha(target.read_bytes()) != expected:
                    raise SystemExit("Conflicting frame: " + relative)
                verified.append((relative, target))
        for relative, target in verified:
            if not target.exists():
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(source.read(relative))
    print("Verified %d original frames; no optional clips imported." % len(verified))

if __name__ == "__main__":
    main()
