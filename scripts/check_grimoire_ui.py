#!/usr/bin/env python3
"""PR-only UI smoke check, exclusively on a fresh isolated Android emulator."""
import pathlib
import io
import json
import hashlib
import math
import struct
import shlex
import zipfile
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PACKAGE = "io.github.devileyes.opticaldemo"
ACTIVITY = PACKAGE + "/.MainActivity"
PAGES = ("Искусство магии", "Свет", "Жизнь", "Тьма", "Смерть")
PREVIOUS = "Предыдущая страница"
NEXT = "Следующая страница"
MENU = "В главное меню"
BOOK = "Книга заклинаний"
HAPTICS = "Вибрация интерфейса"
SCREEN = "Экранный световой эффект"

def main():
    if len(sys.argv) != 3:
        raise SystemExit("usage: check_grimoire_ui.py APK OUTPUT_DIR")
    apk, output = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
    # Text-only terminology guard: do not rename internal mana identifiers or assets.
    source = pathlib.Path(__file__).resolve().parents[1] / "app" / "src" / "main"
    activity = (source / "java/io/github/devileyes/opticaldemo/MainActivity.kt").read_text(encoding="utf-8")
    portrait_source = (source / "java/io/github/devileyes/opticaldemo/EntityPortraitCard.kt").read_text(encoding="utf-8")
    assert '"Прана существа"' in portrait_source and "values?.manaHalf" in portrait_source
    assert "MAX_CARDS = 10" in portrait_source
    assert '"Прана игрока"' in activity
    assert ' · Прана: ' in activity
    resources = ET.parse(source / "res/values/strings.xml").getroot()
    resource_label = resources.find("string[@name='game_resources']")
    assert resource_label is not None and "Прана %3$d/%4$d" in resource_label.text
    for folder in ("java", "res"):
        for path in (source / folder).rglob("*"):
            if path.suffix in (".kt", ".java", ".xml"):
                assert not re.search(r"\bмана\b", path.read_text(encoding="utf-8"), re.IGNORECASE), str(path)
    print("PASS: Prana terminology source labels; internal mana identifiers retained.", flush=True)
    output.mkdir(parents=True, exist_ok=True)
    # Digest the actual diagnostic APK, not the surrounding artifact ZIP.
    with apk.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    (output / "diagnostic-apk-sha256.txt").write_text(digest + "\n", encoding="utf-8")
    print("DIAGNOSTIC APK SHA-256: " + digest, flush=True)
    # Verify the exact original HUD source archive and each PNG actually in the APK.
    library = source.parent.parent / "hud-library" / "v0.2"
    hud_zip = b"".join((library / f"part{i:02d}.bin").read_bytes() for i in range(4))
    assert hashlib.sha256(hud_zip).hexdigest() == "3fc22e01d4bfaef7356c761ef36593654ad79fc550b4d0f1d44303cdc0b527e8"
    with zipfile.ZipFile(io.BytesIO(hud_zip)) as original, zipfile.ZipFile(apk) as packaged:
        manifest = json.loads(original.read("manifest.json"))
        items = manifest["assets"]
        assert len(items) == len({item["sha256"] for item in items}) == 14
        prefix = "assets/art09/hud_minimal/v0.2/"
        expected = {prefix + item["path"].removeprefix("assets/") for item in items}
        assert {name for name in packaged.namelist() if name.startswith(prefix) and not name.endswith("/")} == expected
        for item in items:
            png = original.read(item["path"])
            assert hashlib.sha256(png).hexdigest() == item["sha256"]
            assert packaged.read(prefix + item["path"].removeprefix("assets/")) == png
            assert list(struct.unpack(">II", png[16:24])) == item["size_px"]
            assert png[24:26] == bytes((8, 6))
    print("PASS: 14 original minimal HUD PNG bytes in APK, exact manifest and dimensions.", flush=True)
    # Check the resource actually packaged into the diagnostic APK, not only
    # the reconstructed source. Android must receive the original PNG bytes.
    with zipfile.ZipFile(apk) as archive:
        png = archive.read("assets/art09/bestiary/rysminog_v02.png")
        assert hashlib.sha256(png).hexdigest() == "b5e7fbda9175f0035f0d291596bb64d3c1903e49a834d671c9e00d516cd28831"
        assert png[:8] == b"\x89PNG\r\n\x1a\n" and png[12:16] == b"IHDR"
        assert struct.unpack(">II", png[16:24]) == (936, 1664)
    devices = subprocess.check_output(["adb", "devices"], text=True).splitlines()[1:]
    ready = [line.split()[0] for line in devices if line.split()[1:] == ["device"]]
    if len(ready) != 1 or not ready[0].startswith("emulator-"):
        raise SystemExit("Refusing to run outside a single isolated emulator")
    serial = ready[0]

    def adb(*args, binary=False):
        result = subprocess.check_output(["adb", "-s", serial, *args], timeout=45)
        return result if binary else result.decode("utf-8", errors="replace")

    if adb("shell", "getprop", "ro.kernel.qemu").strip() != "1":
        raise SystemExit("Not a virtual Android device")
    if "package:" + PACKAGE in adb("shell", "pm", "list", "packages", PACKAGE).splitlines():
        raise SystemExit("Existing app detected; refuse to touch its data")

    def capture_failure():
        # Persist evidence even if the first expected label is absent.
        for filename, args in (
            ("failure.png", ("exec-out", "screencap", "-p")),
            ("failure-window.txt", ("shell", "dumpsys", "window")),
            ("failure-activity.txt", ("shell", "dumpsys", "activity", "activities")),
            ("failure-crash.txt", ("logcat", "-d", "-b", "crash")),
        ):
            try:
                (output / filename).write_bytes(adb(*args, binary=True))
            except (subprocess.SubprocessError, OSError) as exc:
                (output / (filename + ".error.txt")).write_text(str(exc), encoding="utf-8")

    def snapshot(label=None, expected=None):
        last = ""
        for _ in range(10):
            try:
                adb("shell", "uiautomator", "dump", "/sdcard/devileyes-smoke.xml")
                raw = adb("exec-out", "cat", "/sdcard/devileyes-smoke.xml", binary=True)
                (output / "last-hierarchy.xml").write_bytes(raw)
                root = ET.fromstring(raw)
                if expected and not find_all(root, expected):
                    labels = [(n.get("package"), n.get("text"), n.get("content-desc"))
                              for n in root.iter("node") if n.get("text") or n.get("content-desc")]
                    raise ValueError("Missing expected label: " + expected + "; actual labels: " + repr(labels))
                if label:
                    (output / (label + ".xml")).write_bytes(raw)
                    (output / (label + ".png")).write_bytes(adb("exec-out", "screencap", "-p", binary=True))
                return root
            except (subprocess.SubprocessError, ET.ParseError, ValueError) as e:
                last = str(e)
                time.sleep(1)
        capture_failure()
        raise AssertionError(last)

    def find_all(root, label):
        def normalized(value):
            return " ".join((value or "").split())
        return [n for n in root.iter("node")
                if n.get("package") == PACKAGE and normalized(label) in
                (normalized(n.get("text")), normalized(n.get("content-desc")))]

    def node(root, label):
        matches = find_all(root, label)
        assert matches, "Missing " + label
        return matches[0]

    def bounds(n):
        nums = list(map(int, re.findall(r"\d+", n.attrib["bounds"])))
        assert len(nums) == 4 and nums[2] > nums[0] and nums[3] > nums[1], n.attrib
        return nums

    def tap(root, label):
        n = node(root, label)
        assert n.attrib.get("enabled") == "true", "Disabled: " + label
        x1, y1, x2, y2 = bounds(n)
        adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
        time.sleep(0.35)

    def swipe(root, index, direction):
        x1, y1, x2, y2 = bounds(node(root, title(index)))
        w, h = x2-x1, y2-y1
        left, right = x1+w//5, x2-w//5
        middle = (y1+y2)//2
        if direction == "left":
            start, end = (right, middle), (left, middle)
        elif direction == "right":
            start, end = (left, middle), (right, middle)
        else:
            start, end = ((x1+x2)//2, y1+h//5), ((x1+x2)//2, y2-h//5)
        adb("shell", "input", "swipe", str(start[0]), str(start[1]), str(end[0]), str(end[1]), "350")
        time.sleep(0.35)

    def assert_direction(root, label, enabled):
        matches = find_all(root, label)
        if enabled:
            assert matches and any(n.attrib.get("enabled") == "true" for n in matches), label
        else:
            assert not any(n.attrib.get("enabled") == "true" for n in matches), label

    def title(index):
        return f"{PAGES[index]}, {index+1} из 5"

    def check_page(index):
        root = snapshot(f"page-{index+1}", title(index))
        picture = node(root, title(index))
        assert picture.attrib.get("class") == "android.widget.ImageView", picture.attrib
        picture_bounds = bounds(picture)
        assert_direction(root, PREVIOUS, index > 0)
        assert_direction(root, NEXT, index < 4)
        for label in (PREVIOUS, MENU, NEXT):
            for control in find_all(root, label):
                assert bounds(control)[1] >= picture_bounds[3], "Control overlays page: " + label
        assert node(root, MENU).attrib.get("enabled") == "true"
        return root

    def settings():
        root = snapshot(expected="Настройки")
        tap(root, "Настройки")
        return snapshot(expected=HAPTICS)

    def checked(root, label):
        v = node(root, label).attrib.get("checked")
        assert v in ("true", "false"), label
        return v == "true"

    def launch():
        result = adb("shell", "am", "start", "-W", "-n", ACTIVITY)
        (output / "launch.txt").write_text(result, encoding="utf-8")
        print(result, flush=True)
        if "Status: ok" not in result or "Error:" in result:
            capture_failure()
            raise AssertionError("Activity did not start: " + result)

    install = adb("install", str(apk)).strip()
    (output / "install.txt").write_text(install, encoding="utf-8")
    print(install, flush=True)
    assert install.endswith("Success"), install
    launch()
    root = snapshot("main-menu", BOOK)
    tap(root, BOOK)
    for i in range(5):
        root = check_page(i)
        if i < 4:
            tap(root, NEXT)
    for i in range(4, 0, -1):
        tap(root, PREVIOUS)
        root = snapshot(expected=title(i-1))
    # The same page area supports swipes, without changing button behavior.
    swipe(root, 0, "right")
    root = snapshot(expected=title(0))
    swipe(root, 0, "vertical")
    root = snapshot(expected=title(0))
    tap(root, title(0))
    root = snapshot(expected=title(0))
    for i in range(4):
        swipe(root, i, "left")
        root = snapshot(f"swipe-next-{i+2}", title(i+1))
    swipe(root, 4, "left")
    root = snapshot(expected=title(4))
    for i in range(4, 0, -1):
        swipe(root, i, "right")
        root = snapshot(f"swipe-previous-{i}", title(i-1))
    tap(root, MENU)
    root = snapshot(expected=BOOK)
    tap(root, BOOK)
    root = snapshot(expected=title(0))
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    snapshot(expected=BOOK)

    # PK-042: check the real navigation entry and both return paths.
    bestiary = "Бестиарий"
    bestiary_page = "Рысьминог — страница бестиария"
    root = snapshot(expected=bestiary)
    tap(root, bestiary)
    root = snapshot("bestiary-v02", bestiary_page)
    picture = node(root, bestiary_page)
    assert picture.attrib.get("class") == "android.widget.ImageView", picture.attrib
    return_button = node(root, MENU)
    assert return_button.attrib.get("class") == "android.widget.ImageButton", return_button.attrib
    assert return_button.attrib.get("clickable") == "true", return_button.attrib
    picture_bounds = bounds(picture)
    button_bounds = bounds(return_button)
    assert button_bounds[1] >= picture_bounds[3], "Bestiary return overlays artwork"
    assert button_bounds[2] == picture_bounds[2], "Bestiary pentagram is not right-aligned"
    assert not find_all(root, "В меню"), "Legacy grey return button remains"
    for n in root.iter("node"):
        if n.get("package") == PACKAGE:
            label = n.get("text") or ""
            assert not any(term in label for term in (
                "Текущие показатели", "Справочные значения", "HP:", "Щит:", "Мана:", "Прана:"
            )), "Duplicate bestiary resources: " + label
    assert not find_all(root, title(0))
    tap(root, MENU)
    root = snapshot(expected=bestiary)
    tap(root, bestiary)
    snapshot(expected=bestiary_page)
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    snapshot(expected=bestiary)
    print("PASS: PK-042 original PNG hash/dimensions in APK, bestiary image, no duplicate resources, right-aligned pentagram, menu and system back.", flush=True)

    root = settings()
    h, s = checked(root, HAPTICS), checked(root, SCREEN)
    tap(root, HAPTICS)
    root = snapshot("settings-haptics", HAPTICS)
    assert checked(root, HAPTICS) != h and checked(root, SCREEN) == s
    tap(root, SCREEN)
    root = snapshot("settings-both", SCREEN)
    assert checked(root, HAPTICS) != h and checked(root, SCREEN) != s
    adb("shell", "am", "force-stop", PACKAGE)
    launch()
    root = settings()
    assert checked(root, HAPTICS) != h and checked(root, SCREEN) != s
    # Restore the diagnostic emulator's preferences without touching real devices.
    tap(root, HAPTICS)
    root = snapshot(expected=SCREEN)
    tap(root, SCREEN)
    root = snapshot("settings-restored", HAPTICS)
    assert checked(root, HAPTICS) == h and checked(root, SCREEN) == s
    # Upgrade-data fixture, NOT an install over the real signed APK. The old
    # value uses the exact v16 schema and legacy curve, with allocated ranks
    # and a credited episode. The script already requires a fresh emulator
    # with no preinstalled app and installs only the diagnostic candidate.
    old = "1|4|100|2|1|1|1|1|7|8"
    migrated = "2|6|0|6|1|1|1|1|7|8"
    spent = "2|6|0|5|2|1|1|1|7|8"
    primary_path = "shared_prefs/character_profile.xml"
    backup_path = "shared_prefs/character_profile_migration_backup.xml"

    def profile_value(path, key):
        raw = adb("exec-out", "run-as", PACKAGE, "cat", path, binary=True)
        value = ET.fromstring(raw).find("string[@name='" + key + "']")
        assert value is not None, "Missing " + key
        return value.text

    def stop():
        adb("shell", "am", "force-stop", PACKAGE)

    stop()
    # Do not destroy an existing record, even on the fresh test device.
    existing = adb("shell", "run-as", PACKAGE, "ls", "shared_prefs")
    assert "character_profile.xml" not in existing
    assert "character_profile_migration_backup.xml" not in existing
    xml = '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><string name="profile">' + old + '</string></map>'
    command = "mkdir -p shared_prefs && printf '%s' " + shlex.quote(xml) + " > " + primary_path
    adb("shell", "run-as " + PACKAGE + " sh -c " + shlex.quote(command))
    assert profile_value(primary_path, "profile") == old
    launch()
    root = snapshot(expected="Персонаж")
    assert profile_value(primary_path, "profile") == migrated
    assert profile_value(backup_path, "schema1_original") == old
    for _ in range(2):
        stop()
        launch()
        root = snapshot(expected="Персонаж")
        assert profile_value(primary_path, "profile") == migrated
        assert profile_value(backup_path, "schema1_original") == old
    tap(root, "Персонаж")
    root = snapshot("profile-migrated", "Уровень 6")
    assert find_all(root, "Опыт 0 / 162")
    health = "Повысить: Здоровье, +1, 1 очко"
    root = snapshot(expected=health)
    tap(root, health)
    root = snapshot("profile-spent", "Уровень 6")
    assert profile_value(primary_path, "profile") == spent
    assert profile_value(backup_path, "schema1_original") == old
    stop()
    launch()
    root = snapshot(expected="Персонаж")
    tap(root, "Персонаж")
    root = snapshot("profile-restarted", "Уровень 6")
    assert profile_value(primary_path, "profile") == spent
    assert profile_value(backup_path, "schema1_original") == old
    assert find_all(root, "Очки развития 5") or find_all(root, "Свободные очки 5")
    print("PASS: schema-1 v16 fixture migrated once, original backup retained, ranks/points/reward ledger preserved, two process restarts, one spend persisted across restart.", flush=True)
    (output / "profile-migration-result.txt").write_text(
        "PASS: diagnostic schema-1 fixture, not signed APK update\noriginal: " + old +
        "\nmigrated: " + migrated + "\nafter spend and restart: " + spent + "\n", encoding="utf-8")
    # Explicitly verify the new rank-rate label on the existing narrow layout.
    regen = "Повысить: Реген. праны, +0,2/с, 1 очко"
    assert find_all(root, regen), "New rank increment not exposed after restart"
    assert find_all(root, "1,2/с Естественное восстановление") or find_all(root, "1,2/с")
    # The compact artistic page requires sufficient dp per row. The ordinary
    # 320px emulator uses the fallback, so a separate large-display probe is
    # needed to verify that the immutable artwork contract still loads.
    # This is an isolated emulator display override, not a profile mutation.
    size_info = adb("shell", "wm", "size")
    density_info = adb("shell", "wm", "density")
    old_size = re.search(r"Override size:\s*(\d+x\d+)", size_info)
    old_density = re.search(r"Override density:\s*(\d+)", density_info)
    try:
        stop()
        adb("shell", "wm", "size", "936x1664")
        adb("shell", "wm", "density", "160")
        launch()
        root = snapshot(expected="Персонаж")
        tap(root, "Персонаж")
        compact = snapshot("profile-artwork-v19", "Очки развития 5")
        assert find_all(compact, "1,2/с"), "Compact page missing updated actual rate"
        assert find_all(compact, regen), "Compact page missing updated increment"
        assert not find_all(compact, "Свободные очки 5"), "Fallback rendered instead of original artwork"
        assert profile_value(primary_path, "profile") == spent
        assert profile_value(backup_path, "schema1_original") == old
        # The two original glyphs are rendered by the artwork view. Keep the
        # full-size PNG and XML for actual visual acceptance; color math is
        # independently checked by DevelopmentIconPaletteTest.
        print("PASS: large-display artwork page loads, new regeneration rate/label visible, profile unchanged.", flush=True)
    finally:
        stop()
        adb("shell", "wm", "size", old_size.group(1) if old_size else "reset")
        adb("shell", "wm", "density", old_density.group(1) if old_density else "reset")
    launch()
    root = snapshot(expected="Персонаж")
    tap(root, "Персонаж")
    root = snapshot(expected="Уровень 6")
    assert profile_value(primary_path, "profile") == spent
    # Player HUD: test after the migration fixture, on this isolated emulator only.
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    root = snapshot(expected="Начать игру")
    # Keep the optional camera disabled; no real camera or device is used.
    adb("shell", "pm", "set-permission-flags", PACKAGE, "android.permission.CAMERA", "user-set", "user-fixed")
    tap(root, "Начать игру")
    root = snapshot("player-hud", "Шкалы игрока")
    bars = bounds(node(root, "Шкалы игрока"))
    assert bars[2] - bars[0] == 24, "Player bars must measure exactly 24 physical pixels"
    light = bounds(node(root, "Свет"))
    life = bounds(node(root, "Жизнь"))
    seals = [n for n in root.iter("node") if n.get("class") == "android.view.ViewGroup"
             and any(child.get("content-desc") == "Свет" for child in n.findall("node"))]
    assert len(seals) == 1
    seal_bounds = bounds(seals[0])
    assert bars[0] >= seal_bounds[2] and bars[0] >= max(light[2], life[2]), "Resource rail overlaps central HUD"
    density = int(re.findall(r"\d+", adb("shell", "wm", "density").splitlines()[-1])[-1])
    nominal = int(96 * density / 160 + .5) * 2
    assert bars[3] - bars[1] == min(nominal, seal_bounds[3] - seal_bounds[1]), "Resource rail height not doubled"
    assert abs(bars[1] + bars[3] - seal_bounds[1] - seal_bounds[3]) <= 1
    menu = bounds(node(root, "Меню"))
    assert not find_all(root, "Подтвердить формулу") and not find_all(root, "Подтвердить"), "Old visible confirmation control remains"
    for label in ("Здоровье игрока", "Щит игрока", "Прана игрока"):
        matches = [n for n in root.iter("node") if n.get("package") == PACKAGE
                   and (n.get("content-desc") or "").startswith(label + ": ")]
        assert len(matches) == 1, label
        assert "/" in (matches[0].get("text") or ""), label
        number = bounds(matches[0])
        assert number[2] <= menu[0] and number[3] <= menu[3], "Numbers overlap controls"
    assert menu[1] >= life[3], "Menu overlaps the central seal"
    # Wait for the existing creature to spawn; the card never fabricates resource values.
    root = snapshot("entity-portrait", "20/20")
    portrait = bounds(node(root, "Портрет Рысьминога"))
    title = bounds(node(root, "Рысьминог"))
    assert len(find_all(root, "Портрет Рысьминога")) == 1
    strip = bounds(node(root, "Портретный ряд"))
    card = bounds(node(root, "Карточка: Рысьминог"))
    gap = int(4 * density / 160 + .5)
    assert 3 * (card[2] - card[0]) + 2 * gap <= strip[2] - strip[0], "Three cards cannot fit"
    assert card[2] - card[0] <= int(144 * density / 160 + .5)
    assert card[0] <= portrait[0] < portrait[2] <= card[2]
    assert portrait[2] <= title[0] and max(portrait[3], title[3]) <= bounds(node(root, "Свет"))[1]
    for label, maximum in (("Здоровье существа", "20"), ("Щит существа", "10"), ("Прана существа", "100")):
        matches = [n for n in root.iter("node") if n.get("package") == PACKAGE
                   and (n.get("content-desc") or "").startswith(label + ": ")]
        assert len(matches) == 1, label
        assert (matches[0].get("text") or "").endswith("/" + maximum), label
        assert bounds(matches[0])[3] <= bounds(node(root, "Свет"))[1], "Card overlaps seal"
    mini = bounds(node(root, "Шкалы существа"))
    assert mini[2] > mini[0] and mini[3] <= bounds(node(root, "Свет"))[1]
    assert portrait[3] <= mini[1], "Mini bars overlap portrait"
    entity_effects = bounds(node(root, "Эффекты существа: нет"))
    assert mini[2] <= entity_effects[0] and entity_effects[3] <= bounds(node(root, "Свет"))[1]
    player_effects = bounds(node(root, "Эффекты игрока: нет"))
    death = bounds(node(root, "Смерть"))
    darkness = bounds(node(root, "Тьма"))
    assert death[3] <= player_effects[1] < player_effects[3] <= darkness[1]
    assert player_effects[0] == min(death[0], darkness[0])
    print("PASS: original creature mini-bars, distinct entity/player effect indicators, no medallion overlap.", flush=True)
    print("PASS: one live portrait card, projected three cards plus gaps fit the viewport; 10-card presentation reserve, central seal unobstructed.", flush=True)
    # A real screen input with no completed contour must leave confirmation disabled.
    tap(root, "Свет")
    root = snapshot("formula-incomplete", "Нарисуйте виртуальную фигуру")
    assert not find_all(root, "Подтвердить формулу")
    a,b,c,d = seal_bounds
    adb("shell", "input", "tap", str((a+c)//2), str((b+d)//2))
    root = snapshot("formula-timeout", "Формула не распознана")
    assert not find_all(root, "Подтвердить формулу")
    print("PASS: confirmation disabled without a recognized formula, existing automatic timeout retained.", flush=True)
    # Real touch input, isolated emulator only. The prior timeout and the new
    # drawing prompt occupy one text line; use the live SealHud hierarchy.
    def completion_logs():
        return [line for line in adb("logcat", "-d", "-s", "DEVILEYES-Formula:D", "*:S").splitlines()
                if "finish mode=" in line]
    before_completions = completion_logs()
    assert any("finish mode=deadline recognized=false" in line for line in before_completions)
    seals = [n for n in root.iter("node") if n.get("class") == "android.view.ViewGroup"
             and any(child.get("content-desc") == "Свет" for child in n.findall("node"))]
    assert len(seals) == 1, "Expected one existing screen seal"
    x1, y1, x2, y2 = bounds(seals[0])
    cx, cy = (x1 + x2) / 2, (y1 + y2) / 2
    radius = min(x2 - x1, y2 - y1) * .29
    def center(n):
        a, b, c, d = bounds(n)
        return (a + c) // 2, (b + d) // 2
    def vertex(index):
        angle = -math.pi / 2 + index * 2 * math.pi / 5
        return round(cx + radius * math.cos(angle)), round(cy + radius * math.sin(angle))
    confirm = (round(cx), round(cy))
    # No visible button. Use only deliberate screen touches on the virtual puzzle.
    points = [center(node(root, "Свет"))] + [vertex(i) for i in (0, 2, 4, 1, 3, 0)]
    def visit_logs():
        return [line for line in adb("logcat", "-d", "-s", "DEVILEYES-Formula:D", "*:S").splitlines()
                if "visit element=" in line]
    before_visits = visit_logs()
    # Give the main looper time to process each distinct DOWN/UP pair and
    # recognize each visit before the next tap. The sequence remains below 5s.
    # No game clock manipulation and no direct calls to game methods.
    commands = []
    for index, point in enumerate(points):
        commands.append("cmd input tap %d %d" % point)
        if index < len(points) - 1:
            commands.append("sleep 0.30" if index == 0 else "sleep 0.18")
    # Probe outside the smaller area and a center-start drag that stays away
    # from all vertices. Neither may confirm the recognized formula.
    # A shell log marker distinguishes the probes from the final intentional tap.
    outside = (round(cx + min(x2-x1, y2-y1) * .11), round(cy))
    commands += ["sleep 0.18", "cmd input tap %d %d" % outside,
                 "sleep 0.12", "cmd input swipe %d %d %d %d 160" % (*confirm, *outside),
                 "sleep 0.18", "log -t DEVILEYES-Formula ui-gesture-probes-done",
                 "cmd input tap %d %d" % confirm, "sleep 0.18", "cmd input tap %d %d" % confirm]
    adb("shell", " && ".join(commands))
    # Input injection returning does not guarantee completion callbacks have
    # executed. Poll the log rather than waiting for the UI to become idle.
    end = time.monotonic() + 6.0
    immediate = completion_logs()
    while len(immediate) == len(before_completions) and time.monotonic() < end:
        time.sleep(0.10)
        immediate = completion_logs()
    (output / "formula-early-immediate.png").write_bytes(adb("exec-out", "screencap", "-p", binary=True))
    (output / "formula-completion-immediate.txt").write_text("\n".join(immediate) + "\n", encoding="utf-8")
    visits = visit_logs()[len(before_visits):]
    (output / "formula-visits.txt").write_text("\n".join(visits) + "\n", encoding="utf-8")
    accepted = [re.search(r"visit element=(\w+)", line).group(1) for line in visits]
    assert accepted == ["AETHER", "FIRE", "AIR", "WATER", "EARTH", "AETHER"], visits
    assert "ready=true" in visits[-1], visits
    assert immediate[:len(before_completions)] == before_completions
    new = immediate[len(before_completions):]
    assert len(new) == 1, new
    record = new[0]
    ordered = adb("logcat", "-d", "-s", "DEVILEYES-Formula:D", "*:S").splitlines()
    markers = [i for i,line in enumerate(ordered) if "ui-gesture-probes-done" in line]
    assert markers and ordered.index(record) > markers[-1], "Formula completed during gesture probes"
    (output / "formula-gesture-order.txt").write_text("\n".join(ordered) + "\n", encoding="utf-8")
    assert "finish mode=early recognized=true spell=FLOW" in record, record
    assert "active=FLOW:30000" in record, record
    assert "hud=Эффекты игрока: 1" in record, record
    assert "enabled=false ledger=0" in record, record
    time.sleep(5.2)
    after_completions = completion_logs()
    (output / "formula-completion-evidence.txt").write_text("\n".join(after_completions) + "\n", encoding="utf-8")
    assert after_completions == immediate, after_completions
    # Late hierarchy is only a stable-result check; an expired effect is valid.
    root = snapshot("formula-after-original-deadline", "Результат виртуальной формулы: Поток · стоимость 7")
    assert not find_all(root, "Подтвердить формулу") and not find_all(root, "Подтвердить")
    assert completion_logs() == immediate
    print("PASS: invisible local screen confirmation; off-center tap and center-start drag did not commit, deliberate tap applied once, repeat/deadline do not replay.", flush=True)
    tap(root, "Меню")
    snapshot(expected=BOOK)
    print("PASS: original player HUD, 24 physical pixels, doubled nominal height, separate rail, resource numbers and menu return.", flush=True)
    message = "PASS: five original image views, ordered non-cyclic navigation, no overlapping controls, both returns to menu, independent persistent UI preferences; swipes both ways, no wrap, tap/vertical gesture unchanged."
    print(message)
    (output / "result.txt").write_text(message + "\n", encoding="utf-8")

if __name__ == "__main__":
    main()
