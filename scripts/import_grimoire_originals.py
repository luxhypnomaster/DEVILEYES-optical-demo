#!/usr/bin/env python3
"""Import the five unchanged reference pages authorized for PK-016."""
import argparse
import hashlib
import pathlib
import zipfile

ARCHIVES = {
    "598d70afd32065607e95741d9b11f41b1212d127cc0dbc1d2ad5fb389f9c188b": "reference_only/",
    "dc48ab9cdc6e6330f317877f56dc6f59eb4167026a90817e775ba3b4f191020c": "pages/",
}
PAGES = {
    "01_art_of_magic.png": "69384646c266c7d7a18e4363a9e1444bf54d70d48d101f39040fb1a5dd105d0c",
    "02_light.png": "9cbac4929750714ae6e6de2ab089bc7aeabd73c6c7da816a7aad68dd9004fa84",
    "03_life.png": "31beca9dfd0903ffac416d9a1d5b0dbd9c5407edccd6e4dbf3ec5ccc3255db15",
    "04_darkness.png": "854cec3f33bd7280d32a71d8d413808fdae71c1e73f77e22b729528863d0f56d",
    "05_death.png": "0958e82445910246d89511e8dcf409818e18be472cd61aa950c6d520a20684b7",
}

def sha(data):
    return hashlib.sha256(data).hexdigest()

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("archive", type=pathlib.Path)
    args = parser.parse_args()
    root = pathlib.Path(__file__).resolve().parents[1]
    if not (root / "app/build.gradle.kts").is_file():
        raise SystemExit("Run from the DEVILEYES repository")
    prefix = ARCHIVES.get(sha(args.archive.read_bytes()))
    if prefix is None:
        raise SystemExit("Archive SHA-256 mismatch")
    with zipfile.ZipFile(args.archive) as source:
        if source.testzip() is not None:
            raise SystemExit("Archive CRC mismatch")
        pages = {name: source.read(prefix + name) for name in PAGES}
    for name, data in pages.items():
        if sha(data) != PAGES[name]:
            raise SystemExit("Page SHA-256 mismatch: " + name)
    dest = root / "app/src/main/assets/art09/grimoire/full"
    for name, data in pages.items():
        existing = dest / name
        if existing.exists() and sha(existing.read_bytes()) != PAGES[name]:
            raise SystemExit("Conflicting existing page: " + name)
    dest.mkdir(parents=True, exist_ok=True)
    for name, data in pages.items():
        (dest / name).write_bytes(data)
        print(name, PAGES[name])
    print("Imported five verified original PNGs; review page content against K-001 before acceptance.")

if __name__ == "__main__":
    main()
