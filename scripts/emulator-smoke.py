"""Exercise a fresh GPT娘 installation on the connected Android emulator."""

import argparse
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = "io.github.gptniang"
COMPONENT = PACKAGE + "/.MainActivity"
SERVICE = PACKAGE + "/.OverlayService"
PET = "GPT娘 桌宠"
MENU = "GPT娘 菜单"
BOUNDS = re.compile(r"\[(-?\d+),\s*(-?\d+)\]\[(-?\d+),\s*(-?\d+)\]")


def adb(*args):
    result = subprocess.run(
        ["adb", *args], check=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=45
    )
    return result.stdout.decode(errors="replace")


def shell(*args):
    return adb("shell", *map(str, args))


def wait_for(description, predicate, timeout=35):
    end = time.monotonic() + timeout
    while time.monotonic() < end:
        result = predicate()
        if result:
            return result
        time.sleep(0.4)
    raise AssertionError(description)


def center(bounds):
    left, top, right, bottom = bounds
    return (left + right) // 2, (top + bottom) // 2


def window(title, *, visible=True):
    output = shell("dumpsys", "window", "windows")
    sections = re.split(r"(?m)^\s*Window #\d+ ", output)
    for section in sections[1:]:
        if title in section.splitlines()[0]:
            if visible and re.search(r"isVisible=false|isReadyForDisplay\(\)=false|mViewVisibility=0x[48]\b", section):
                return None
            match = re.search(r"(?:\bmFrame|\bframe)=" + BOUNDS.pattern, section)
            if match:
                left, top, right, bottom = map(int, match.groups())
                if not visible or (right > left and bottom > top):
                    return left, top, right, bottom
    return None


def view(text):
    remote_path = "/sdcard/gptniang-smoke.xml"
    result = shell("uiautomator", "dump", remote_path)
    if "dumped to" not in result:
        return None
    xml = shell("cat", remote_path)
    for item in ET.fromstring(xml).iter("node"):
        label = item.attrib.get("text", "")
        # Older Android adds the checked state to the accessibility text of a Switch.
        switch_label = item.attrib.get("class") == "android.widget.Switch" and label.startswith(text + " ")
        if text in (label, item.attrib.get("content-desc")) or switch_label:
            return tuple(map(int, BOUNDS.fullmatch(item.attrib["bounds"]).groups()))
    return None


def tap(x, y):
    shell("input", "tap", x, y)


def tap_text(text):
    bounds = wait_for(f"Missing control: {text}", lambda: view(text))
    x, y = center(bounds)
    pet = window(PET)
    if pet and pet[1] <= y < pet[3] and pet[0] <= x < pet[2]:
        left, _, right, _ = bounds
        # The floating pet itself can receive input over the center of a settings button.
        for candidate in (left + 8, right - 9):
            if left <= candidate < right and not pet[0] <= candidate < pet[2]:
                tap(candidate, y)
                return
        raise AssertionError(f"The pet covers the entire control: {text}")
    tap(x, y)


def swipe(x, y, end_x, end_y, milliseconds):
    shell("input", "swipe", x, y, end_x, end_y, milliseconds)


def open_app():
    shell("am", "start", "-W", "-n", COMPONENT)


def animation_state(active, fps):
    expected = f"Pet animationActive={str(active).lower()} targetFps={fps}"
    return expected in shell("dumpsys", "activity", "service", SERVICE)


def check_power_controls():
    services = shell("dumpsys", "activity", "services", PACKAGE)
    assert "isForeground=true" in services, "The pet service must run in the foreground"
    wait_for("Standard mode should target 20 FPS", lambda: animation_state(True, 20))
    _, height = map(int, re.findall(r"(\d+)x(\d+)", shell("wm", "size"))[-1])
    if not view("低功耗模式"):
        swipe(16, height * 4 // 5, 16, height // 3, 360)
    tap_text("低功耗模式")
    wait_for("Low power should target 15 FPS", lambda: animation_state(True, 15))

    if not view("后台运行设置"):
        swipe(16, height * 4 // 5, 16, height // 3, 360)
    tap_text("后台运行设置")
    wait_for("Background guidance must open", lambda: view("电池优化设置"))
    tap_text("关闭")
    swipe(16, height // 4, 16, height * 4 // 5, 360)
    print("PASS API 27 foreground service, background guidance and low-power mode", flush=True)


def check(apk, captures):
    shell("input", "keyevent", "KEYCODE_WAKEUP")
    shell("wm", "dismiss-keyguard")
    adb("install", "-r", apk)
    shell("pm", "clear", PACKAGE)
    shell("appops", "set", PACKAGE, "SYSTEM_ALERT_WINDOW", "deny")
    shell("settings", "put", "system", "accelerometer_rotation", 0)
    shell("settings", "put", "system", "user_rotation", 0)
    shell("settings", "put", "system", "screen_off_timeout", 600_000)
    api = int(shell("getprop", "ro.build.version.sdk").strip())
    print(f"Android API {api}", flush=True)

    open_app()
    tap_text("开启悬浮权限")
    wait_for("Overlay permission settings should open",
             lambda: re.search(r"(?:topResumedActivity|mResumedActivity).*com.android.settings/",
                               shell("dumpsys", "activity", "activities")))
    # Clear the permission screen from the task before reopening the pet controls.
    shell("am", "start", "--activity-clear-top", "--activity-single-top", "-n", COMPONENT)
    try:
        wait_for("Returning without granting permission must leave the pet hidden",
                 lambda: view("开启悬浮权限"))
    except AssertionError:
        print(shell("appops", "get", PACKAGE, "SYSTEM_ALERT_WINDOW"), flush=True)
        print("\n".join(line.strip() for line in shell("dumpsys", "window").splitlines()
                        if "mCurrentFocus=" in line), flush=True)
        raise
    assert window(PET, visible=False) is None
    print("PASS permission request and return without a grant", flush=True)
    check_overlay(api, captures)


def check_overlay(api, captures):
    shell("input", "keyevent", "KEYCODE_HOME")
    shell("appops", "set", PACKAGE, "SYSTEM_ALERT_WINDOW", "allow")
    if api >= 33:
        shell("pm", "set-permission-flags", PACKAGE,
              "android.permission.POST_NOTIFICATIONS", "user-set", "user-fixed")
    open_app()
    tap_text("显示桌宠")
    original = wait_for("Overlay must attach after permission grant", lambda: window(PET))

    if api == 27:
        check_power_controls()

    shell("input", "keyevent", "KEYCODE_HOME")
    wait_for("Overlay must be visible outside the app", lambda: window(PET))
    cx, cy = center(original)
    tap(cx, cy)
    swipe(cx, original[1] + 30, cx - 12, original[1] + 30, 160)
    swipe(cx, cy + 15, cx - 90, cy - 90, 450)
    position = wait_for("Dragging the pet must move its window",
                        lambda: (current := window(PET)) and current != original and current)
    print("PASS cross-app overlay, tap and head-stroke input, drag", flush=True)

    x, y = center(position)
    swipe(x, y, x, y, 820)
    menu = wait_for("Long press must open the overlay menu", lambda: window(MENU))
    tap((menu[0] + menu[2]) // 2, menu[1] + (menu[3] - menu[1]) // 4)
    wait_for("Menu settings action must open the app", lambda: view("角色大小"))
    assert window(MENU) is None
    slider = wait_for("Slider missing", lambda: view("角色大小"))
    tap(slider[0] + (slider[2] - slider[0]) * 4 // 5, center(slider)[1])
    resized = wait_for("Resizing must change the overlay height",
                       lambda: (current := window(PET)) and
                       current[3] - current[1] != position[3] - position[1] and current)

    shell("settings", "put", "system", "user_rotation", 1)
    rotated = wait_for("Overlay should move after screen rotation",
                       lambda: (current := window(PET)) and current != resized and current)
    display = re.search(r"mUnrestrictedScreen=\(0,0\) (\d+)x(\d+)", shell("dumpsys", "window"))
    if display:
        left, top, right, bottom = rotated
        assert 0 <= left < right <= int(display[1])
        assert 0 <= top < bottom <= int(display[2])
    shell("settings", "put", "system", "user_rotation", 0)
    print("PASS long press, menu, sizing, rotation", flush=True)

    if captures:
        for name, command in [
            ("settings.png", ["adb", "exec-out", "screencap", "-p"]),
            ("overlay.png", ["adb", "exec-out", "screencap", "-p"]),
        ]:
            if name == "overlay.png":
                shell("input", "keyevent", "KEYCODE_HOME")
                time.sleep(1)
            with open(captures / name, "wb") as output:
                subprocess.run(command, stdout=output, check=True, timeout=20)

    shell("input", "keyevent", "KEYCODE_SLEEP")
    time.sleep(1)
    assert window(PET, visible=False) is not None
    if api == 27:
        wait_for("Animation must be suspended with the screen off", lambda: animation_state(False, 15))
        assert window(PET) is None
    shell("input", "keyevent", "KEYCODE_WAKEUP")
    shell("wm", "dismiss-keyguard")
    open_app()
    if api == 27:
        wait_for("Animation must resume after wake", lambda: animation_state(True, 15))
    tap_text("隐藏桌宠")
    wait_for("Hiding must remove the overlay and stop the service",
             lambda: window(PET, visible=False) is None and not
             re.search(r"ServiceRecord\{[^\n]+io.github.gptniang/\.OverlayService",
                       shell("dumpsys", "activity", "services", PACKAGE)))

    tap_text("显示桌宠")
    wait_for("Pet must be recoverable after hiding", lambda: window(PET))
    if api == 27:
        wait_for("Low-power preference must survive restarting the pet", lambda: animation_state(True, 15))
    shell("appops", "set", PACKAGE, "SYSTEM_ALERT_WINDOW", "deny")
    wait_for("Revoking permission must remove the overlay", lambda: window(PET, visible=False) is None)
    print("PASS screen off/on, hide, restore, permission revocation", flush=True)
    crash = shell("logcat", "-d", "-b", "crash")
    assert f"Process: {PACKAGE}," not in crash, crash


if __name__ == "__main__":
    from pathlib import Path

    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk")
    parser.add_argument("--captures", type=Path)
    options = parser.parse_args()
    if options.captures:
        options.captures.mkdir(parents=True, exist_ok=True)
    check(options.apk, options.captures)
