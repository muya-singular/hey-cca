#!/usr/bin/env python3
"""Installs the APK next to the real Shizuku app on an emulator, then restarts the emulator through
Hey P. Also takes the README screenshots. Usage: emulator_check.py hey-p.apk shizuku.apk out_dir"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

APK, SHIZUKU, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
APP = "ke.co.converters.heycca"
OUT.mkdir(parents=True, exist_ok=True)


def adb(*args, check=True, timeout=120):
    result = subprocess.run(["adb", *args], capture_output=True, text=True, timeout=timeout)
    if check and result.returncode:
        raise RuntimeError(f"adb {' '.join(args)}: {result.stdout} {result.stderr}")
    return result.stdout.strip()


def shell(command, **kwargs):
    return adb("shell", command, **kwargs)


def nodes():
    shell("uiautomator dump /sdcard/ui.xml", check=False)
    text = shell("cat /sdcard/ui.xml", check=False)
    try:
        return list(ET.fromstring(text[text.index("<"):]).iter("node"))
    except (ValueError, ET.ParseError):
        return []


def find(pattern, seconds=30):
    end = time.time() + seconds
    while time.time() < end:
        for node in nodes():
            if re.search(pattern, node.get("text", "") + "|" + node.get("content-desc", "")):
                return node
        time.sleep(1)
    screenshot("failure")
    raise RuntimeError(f"Not on screen: {pattern}. Saw: {[n.get('text') for n in nodes() if n.get('text')]}")


def tap(node):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    shell(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")


def screenshot(name):
    with open(OUT / f"{name}.png", "wb") as f:
        subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f, check=False, timeout=60)


def boot_id():
    try:
        return shell("cat /proc/sys/kernel/random/boot_id", check=False, timeout=10)
    except subprocess.TimeoutExpired:
        return ""


def say(text):
    tap(find("Or type"))
    time.sleep(1)
    shell(f"input text '{text.replace(' ', '%s')}'")
    shell("input keyevent ENTER")


adb("install", "-r", APK)
adb("install", "-r", SHIZUKU)
print("Installed:", shell(f"dumpsys package {APP} | grep -m2 -E 'versionName|targetSdk'"))
print("Android", shell("getprop ro.build.version.release"), "API", shell("getprop ro.build.version.sdk"))

shell(f"am start -W -n {APP}/.MainActivity")
find("Phone restart")
find("Tap to speak", 60)
screenshot("home")

say("restart my phone")
find("Shizuku isn't running\\.|because Shizuku isn")
print("PASS: with Shizuku stopped, Hey P reports the reason")
screenshot("shizuku-stopped")

apk_dir = shell("pm path moe.shizuku.privileged.api").split("package:")[1].rsplit("/", 1)[0]
print(shell(f"{apk_dir}/lib/x86_64/libshizuku.so", check=False)[-400:])
tap(find("Tap to allow in Shizuku", 40))
tap(find("(?i)allow all the time"))
find("^Ready", 20)
print("PASS: Shizuku connected and authorized")
screenshot("ready")

shell("input swipe 540 700 540 1700 300")
tap(find("^\\|Settings$"))
find("Wake phrase|Phone restart")
time.sleep(1)
screenshot("settings")
shell("input keyevent BACK")
find("Tap to speak|That didn't work", 60)

for permission in ("RECORD_AUDIO", "POST_NOTIFICATIONS"):
    shell(f"pm grant {APP} android.permission.{permission}")
tap(next(n for n in nodes() if n.get("checkable") == "true"))
find("Listening on this phone only", 40)
screenshot("listening")
shell("input keyevent HOME")
time.sleep(8)
service = shell(f"dumpsys activity services {APP}/.voice.WakeWordService")
if "isForeground=true" not in service:
    raise SystemExit("FAIL: background listening stopped\n" + service)
shell(f"am start -W -n {APP}/.MainActivity")
find("Listening on this phone only", 20)
print("PASS: background listening keeps running on Android 16")

before = boot_id()
print("Boot id before:", before)
log = open(OUT / "restart.log", "w+")
subprocess.Popen(["adb", "logcat", "-s", "HeyP"], stdout=log)
time.sleep(2)
say("restart my phone")
deadline = time.time() + 240
while time.time() < deadline:
    now = boot_id()
    if len(now) == 36 and now != before:
        print("Boot id after: ", now)
        log.seek(0)
        lines = log.read()
        print(lines)
        if "Direct restart failed" in lines or "Asking Shizuku to run" not in lines:
            raise SystemExit("FAIL: the restart did not use the direct method")
        print("PASS: Hey P restarted the device through Shizuku's direct method")
        adb("wait-for-device")
        while time.time() < deadline + 120:
            if "Turn P back on" in shell("dumpsys notification --noredact", check=False):
                print("PASS: after the restart, Hey P offers to resume listening")
                break
            time.sleep(5)
        else:
            print(adb("logcat", "-d", "-t", "300", check=False))
            raise SystemExit("FAIL: no reminder after the restart")
        break
    time.sleep(2)
else:
    screenshot("failure")
    print(adb("logcat", "-d", "-t", "300", check=False))
    raise SystemExit("FAIL: the device did not restart")
