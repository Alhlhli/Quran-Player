"""Exercise an in-place update on a clean CI Android emulator."""
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = "com.alhlhli.quranplayer"


def adb(*args):
    return subprocess.check_output(["adb", *map(str, args)], text=True, timeout=120).strip()


def screen():
    adb("shell", "uiautomator", "dump", "/sdcard/reader.xml")
    root = ET.fromstring(adb("exec-out", "cat", "/sdcard/reader.xml"))
    return [node for node in root.iter("node") if node.get("package") == PACKAGE]


def find(labels):
    for _ in range(9):
        nodes = screen()
        for node in nodes:
            if any(s in node.get("text", "") for s in labels):
                return node
        if nodes:
            adb("shell", "input", "swipe", 520, 1480, 520, 620, 410)
        time.sleep(1)
    raise RuntimeError(f"Missing {labels}: {[n.get('text') for n in nodes][:30]}")


def launch():
    print(adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.MainActivity"))
    time.sleep(3)
    assert adb("shell", "pidof", PACKAGE)


def installed_version():
    dump = adb("shell", "dumpsys", "package", PACKAGE)
    return int(re.search(r"versionCode=(\d+)", dump)[1])


def bookmark():
    find(["الإشارات المرجعية المحفوظة", "Saved Bookmarks"])
    return find(["(0:00)", "(00:00)"]).get("text")


def test():
    adb("shell", "wm", "size", "1080x1920")
    adb("shell", "wm", "density", "400")
    adb("shell", "input", "keyevent", "82")
    print("Android API", adb("shell", "getprop", "ro.build.version.sdk"))
    print(adb("install", "--no-streaming", "previous.apk"))
    old = installed_version()
    launch()
    add = find(["إشارة مرجعية", "Bookmark"])
    x, y, right, bottom = map(int, re.findall(r"\d+", add.get("bounds")))
    adb("shell", "input", "tap", (x + right) // 2, (y + bottom) // 2)
    time.sleep(2)
    saved = bookmark()
    print("Created bookmark:", saved)
    adb("shell", "am", "force-stop", PACKAGE)
    print(adb("install", "--no-streaming", "-r", "Quran-Player-Universal.apk"))
    new = installed_version()
    assert new > old, (old, new)
    launch()
    assert bookmark() == saved
    print(f"PASS: Android upgrade {old} -> {new}, saved bookmark preserved")


if __name__ == "__main__":
    try:
        test()
    except Exception:
        print(adb("logcat", "-b", "crash", "-d")[-3000:])
        raise
