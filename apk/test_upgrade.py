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
    # Derive gesture coordinates from the visible scrolling pane, not the
    # physical screen. System bars and keyboards can change the viewport.
    for attempt in range(8):
        nodes = screen()
        for node in nodes:
            if any(s in node.get("text", "") for s in labels):
                return node
        pane = next((n for n in nodes if n.get("class") == "android.widget.ScrollView"
                     and n.get("scrollable") == "true"), None)
        if pane is not None:
            left, top, right, bottom = map(int, re.findall(r"\d+", pane.get("bounds")))
            x = (left + right) // 2 if attempt % 2 == 0 else left + 20
            margin = (bottom - top) // 6
            adb("shell", "input", "swipe", x, bottom-margin, x, top+margin, 410)
        time.sleep(1)
    raise RuntimeError(f"Missing {labels}: {[(n.get('text','')[:100],n.get('bounds')) for n in nodes if n.get('text')]}")


def launch():
    print(adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.MainActivity"))
    time.sleep(3)
    assert adb("shell", "pidof", PACKAGE)
    # A freshly booted AVD can put the launcher over a cold start. Restore
    # focus only while setting up the test, never during a gesture assertion.
    if not screen():
        adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
        adb("shell", "wm", "dismiss-keyguard")
        print(adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.MainActivity"))
        time.sleep(2)
        assert screen(), adb("shell", "dumpsys", "window", "windows")[-1000:]


def installed_version():
    dump = adb("shell", "dumpsys", "package", PACKAGE)
    return int(re.search(r"versionCode=(\d+)", dump)[1])


def tap(node):
    x, y, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    adb("shell", "input", "tap", (x + right) // 2, (y + bottom) // 2)


def control(*labels):
    for _ in range(4):
        nodes = screen()
        for node in nodes:
            label = node.get("text", "")
            # Oreo appends the current state to a Switch accessibility label.
            # The checked attribute is tested independently after restarting.
            if node.get("class") == "android.widget.Switch":
                label = re.sub(r"\s+(?:ON|OFF)$", "", label)
            if label in labels or node.get("content-desc") in labels:
                return node
        time.sleep(.5)
    raise AssertionError((labels, [node.get("text", "")[:60] for node in nodes][:35]))


def bookmark():
    labels = ["الإشارات المرجعية المحفوظة", "Saved Bookmarks"]
    header = find(labels)
    folded = "▾" in header.get("text")
    if folded:
        tap(header)
    saved = find(["(0:00)", "(00:00)"]).get("text")
    if folded:
        header = find(labels)
        assert "▴" in header.get("text")
        tap(header)
        assert "▾" in find(labels).get("text")
        assert all(n.get("text") != saved for n in screen())
    return saved, folded


def languages():
    tap(control("EN"))
    tap(find(["Mushaf & Text"]))
    control("Page 1")
    tap(control("Reading options"))
    control("Dim screen 0%")
    adb("shell", "input", "keyevent", "4")
    control("Page 1")
    adb("shell", "input", "keyevent", "4")
    tap(control("ع"))
    find(["المصحف والنص"])
    print("PASS: English reading resources and return to Arabic")


def reader():
    tap(find(["المصحف والنص", "Mushaf & Text"]))
    control("صفحة 1", "Page 1")
    for start, end, expected in [(200, 880, 2), (880, 200, 1), (880, 200, 1)]:
        adb("shell", "input", "swipe", start, 960, end, 960, 350)
        control(f"صفحة {expected}", f"Page {expected}")
    print("PASS: right, left and first-page boundary")
    tap(control("صفحة 1", "Page 1"))
    control("صفحة 1 – 2", "Page 1 – 2")
    adb("shell", "input", "swipe", 200, 960, 880, 960, 350)
    control("صفحة 3 – 4", "Page 3 – 4")
    adb("shell", "input", "swipe", 880, 960, 200, 960, 350)
    tap(control("صفحة 1 – 2", "Page 1 – 2"))
    control("صفحة 1", "Page 1")
    print("PASS: facing pages, both directions and back to single page")
    menu = ("راحة القراءة", "Reading options")
    awake = ("إبقاء الشاشة مضاءة", "Keep screen awake")
    swipe = ("تقليب الصفحات بالسحب", "Swipe to turn pages")
    ignore = ("تجاهل اللمس", "Ignore taps")
    tap(control(*menu))
    tap(control(*awake))
    tap(control(*swipe))
    tap(control(*ignore))
    slider = next(n for n in screen() if n.get("class") == "android.widget.SeekBar")
    tap(slider)
    adb("shell", "input", "keyevent", "4")
    control("صفحة 1", "Page 1")
    adb("shell", "input", "swipe", 200, 960, 880, 960, 350)
    control("صفحة 1", "Page 1")
    adb("shell", "am", "force-stop", PACKAGE)
    launch()
    tap(find(["المصحف والنص", "Mushaf & Text"]))
    tap(control(*menu))
    for labels, state in [(awake, "true"), (swipe, "false"), (ignore, "true")]:
        assert control(*labels).get("checked") == state, labels
    assert any(re.search(r"[1-9]\d*%", n.get("text", "")) for n in screen())
    tap(control(*swipe))
    assert control(*swipe).get("checked") == "true"
    adb("shell", "input", "keyevent", "4")
    # A predictive-back dialog can still consume input until the reader has focus.
    control("صفحة 1", "Page 1")
    adb("shell", "input", "swipe", 200, 960, 880, 960, 350)
    control("صفحة 2", "Page 2")
    tap(control("إظهار الأدوات", "Show tools"))
    find(["النص القرآني", "Quran Text"])
    assert adb("shell", "pidof", PACKAGE)
    print("PASS: dimming preference, keep-awake, tap mode, swipe lock, persistence and tools")


def test():
    # The runner unlocks a Pixel 4 before invoking this script. Use its native
    # display to avoid restarting Android services during a density change.
    adb("wait-for-device")
    print("Android API", adb("shell", "getprop", "ro.build.version.sdk"))
    print(adb("shell", "wm", "size"), adb("shell", "wm", "density"))
    for _ in range(20):
        if adb("shell", "getprop", "sys.boot_completed") == "1" and "package:" in adb("shell", "pm", "path", "android"):
            break
        time.sleep(2)
    else:
        raise RuntimeError("Emulator package manager did not become ready")
    print(adb("install", "--no-streaming", "previous.apk"))
    old = installed_version()
    launch()
    add = find(["إشارة مرجعية", "Bookmark"])
    tap(add)
    time.sleep(2)
    saved, _ = bookmark()
    print("Created bookmark:", saved)
    adb("shell", "am", "force-stop", PACKAGE)
    print(adb("install", "--no-streaming", "-r", "Quran-Player-Universal.apk"))
    new = installed_version()
    assert new > old, (old, new)
    launch()
    assert bookmark() == (saved, True)
    print(f"PASS: Android upgrade {old} -> {new}, saved bookmark preserved")
    languages()
    reader()


if __name__ == "__main__":
    try:
        test()
    except Exception:
        print(adb("logcat", "-b", "crash", "-d")[-3000:])
        raise
