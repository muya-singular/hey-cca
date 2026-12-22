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


def find(pattern, seconds=30, package=None):
    end = time.time() + seconds
    while time.time() < end:
        screen = nodes()
        # A slow emulator sometimes shows "isn't responding" for its own system screens.
        if any("isn't responding" in n.get("text", "") for n in screen):
            tap(next(n for n in screen if n.get("text") == "Wait"))
            time.sleep(5)
            continue
        for node in screen:
            if package and node.get("package") != package:
                continue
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


def open_app():
    # Right after a restart Android can refuse the first attempt.
    for _ in range(6):
        shell(f"am start -W -n {APP}/.MainActivity", check=False)
        if APP in shell("dumpsys activity activities | grep -m1 topResumedActivity", check=False):
            break
        time.sleep(5)
    else:
        raise SystemExit("FAIL: Hey P did not open")
    no_crash()


def no_crash():
    log = adb("logcat", "-d", "-b", "crash", check=False)
    if f"Process: {APP}" in log:
        print(log[-4000:])
        raise SystemExit("FAIL: Hey P crashed")


def say(text):
    tap(find("Or type"))
    time.sleep(1)
    shell(f"input text '{text.replace(' ', '%s')}'")
    shell("input keyevent ENTER")


def restart_by_command(expected_log):
    before = boot_id()
    print("Boot id before:", before)
    log = open(OUT / "restart.log", "w+")
    follower = subprocess.Popen(["adb", "logcat", "-T", "1", "-s", "HeyP"], stdout=log)
    time.sleep(2)
    say("restart my phone")
    deadline = time.time() + 240
    while time.time() < deadline:
        now = boot_id()
        if len(now) == 36 and now != before:
            print("Boot id after: ", now)
            follower.kill()
            log.seek(0)
            lines = log.read()
            print(lines)
            if expected_log not in lines or "restart failed" in lines:
                raise SystemExit(f"FAIL: the restart did not use the expected method: {expected_log}")
            while shell("getprop sys.boot_completed", check=False) != "1":
                time.sleep(3)
            return
        time.sleep(2)
    print("Hey P log:", adb("logcat", "-d", "-s", "HeyP", "AndroidRuntime", check=False)[-5000:])
    print("On screen:", [n.get("text") for n in nodes() if n.get("text")])
    screenshot("failure")
    raise SystemExit("FAIL: the device did not restart")


def wait_until(check, seconds, failure):
    end = time.time() + seconds
    while time.time() < end:
        if check():
            return
        time.sleep(4)
    print(adb("logcat", "-d", "-s", "HeyP", "AndroidRuntime", "ActivityManager:W", "VoiceInteractionManager", check=False)[-6000:])
    raise SystemExit("FAIL: " + failure)


def listening():
    return "isForeground=true" in shell(f"dumpsys activity services {APP}/.voice.WakeWordService", check=False)


adb("install", "-r", APK)
adb("install", "-r", SHIZUKU)
print("Installed:", shell(f"dumpsys package {APP} | grep -m2 -E 'versionName|targetSdk'"))
print("Android", shell("getprop ro.build.version.release"), "API", shell("getprop ro.build.version.sdk"))

open_app()
find("Phone restart")
find("Tap to speak", 60)
screenshot("home")

say("restart my phone")
find("Shizuku isn't running\\.|because Shizuku isn")
print("PASS: with Shizuku stopped, Hey P reports the reason")
screenshot("shizuku-stopped")

# Restart without Shizuku: pair with this device's own Wireless debugging, as the user would.
for permission in ("RECORD_AUDIO", "POST_NOTIFICATIONS"):
    shell(f"pm grant {APP} android.permission.{permission}")
shell("settings put global development_settings_enabled 1")
print("Wi-Fi:", shell("cmd wifi status", check=False)[:300])
open_app()
shell("input swipe 540 700 540 1700 300")
tap(find("^\\|Settings$", 40))
tap(find("^Start setup"))
time.sleep(5)
print("On top after Start setup:", shell("dumpsys activity activities | grep -m3 -E 'topResumedActivity|ResumedActivity'", check=False))
print("Texts:", [n.get("text") for n in nodes() if n.get("text")][:25])
print("Starts:", adb("logcat", "-d", "-s", "ActivityTaskManager:I", check=False)[-1500:])
SETTINGS = "com.android.settings"
find("Wireless debugging", 40, SETTINGS)
shell("settings put global adb_wifi_enabled 1")
tap(find("(?i)^always allow", 40))
tap(find("^Allow\\|"))
time.sleep(2)
print("On top after allowing:", shell("dumpsys activity activities | grep -m3 -E 'topResumedActivity|ResumedActivity'", check=False))
tap(find("^Wireless debugging\\|", 40, SETTINGS))
tap(find("(?i)pair device with pairing code", 40, SETTINGS))
code = find(r"^\d{6}\|", 40, SETTINGS).get("text")
screenshot("pairing-code")
shell("cmd statusbar expand-notifications")
tap(find("(?i)^enter code"))
time.sleep(1)
shell(f"input text {code}")
screenshot("pairing-reply")
shell("input keyevent ENTER")
wait_until(lambda: "All set. P can now restart" in shell("dumpsys notification --noredact", check=False), 60, "pairing did not finish")
print("PASS: paired with Wireless debugging, without Shizuku")
shell("cmd statusbar collapse")
shell("settings put global adb_wifi_enabled 0")
open_app()
shell("input keyevent BACK")
open_app()
find("Ready without Shizuku", 40)
screenshot("ready")
restart_by_command("Restarting through this phone's Wireless debugging")
print("PASS: Hey P restarted the device through Wireless debugging, with Shizuku stopped")
wait_until(lambda: shell("settings get global adb_wifi_enabled", check=False) == "0", 90, "Wireless debugging was left on")
print("PASS: Wireless debugging was switched off again after the restart")

open_app()
find("Ready without Shizuku", 60)
time.sleep(10)
for attempt in range(3):
    # Right after a restart the emulator can drop a tap.
    tap(find("^\\|Settings$"))
    try:
        remove = find("^Remove pairing", 15)
        break
    except RuntimeError:
        print("Settings did not open, trying again")
else:
    raise SystemExit("FAIL: Settings did not open")
tap(remove)
find("Start setup")
shell("input keyevent BACK")

def top_app():
    return shell("dumpsys activity activities | grep -m1 topResumedActivity", check=False)


for spoken, expected in (("google converters computer academy", "chrome"), ("take me to nairobi", "maps")):
    say(spoken)
    wait_until(lambda: expected in top_app(), 40, f"'{spoken}' did not open {expected}: {top_app()}")
    print(f"PASS: '{spoken}' opened {expected}")
    open_app()
    find("Tap to speak|That didn't work", 60)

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
open_app()
find("Listening on this phone only", 20)
print("PASS: background listening keeps running on Android 16")



restart_by_command("Asking Shizuku to run")
print("PASS: Hey P restarted the device through Shizuku's direct method")
wait_until(lambda: "Turn P back on" in shell("dumpsys notification --noredact", check=False), 120, "no reminder after the restart")
print("PASS: without the assistant role, Hey P offers to resume listening")

# Default assistant and device owner. The emulator has no accounts, like the phone after setup.
shell(f"cmd role add-role-holder --user 0 android.app.role.ASSISTANT {APP}")
before = boot_id()
adb("reboot")
wait_until(lambda: len(boot_id()) == 36 and boot_id() != before, 240, "the emulator did not come back")
wait_until(lambda: shell("getprop sys.boot_completed", check=False) == "1", 180, "the emulator did not finish starting")
wait_until(listening, 120, "as assistant only, Hey P did not listen by itself after a restart")
wait_until(lambda: "Listening for the wake phrase" in adb("logcat", "-d", "-s", "HeyP"), 60, "the microphone did not open")
print("PASS: as default assistant only, Hey P listens by itself after a restart, without being opened")
print(shell("dpm set-device-owner ke.co.converters.heycca/.device.OwnerReceiver"))
open_app()
find("Ready without Shizuku", 40)
find("Listening on this phone only", 40)
screenshot("ready")

restart_by_command("Restarting as device owner")
print("PASS: as device owner, Hey P restarted the device with Shizuku stopped")
wait_until(listening, 120, "Hey P did not listen by itself after the restart")
print(adb("logcat", "-d", "-s", "HeyP"))
wait_until(lambda: "Listening for the wake phrase" in adb("logcat", "-d", "-s", "HeyP"), 60, "the microphone did not open after the restart")
print("PASS: as assistant and device owner, Hey P listens by itself after a restart, without being opened")

shell(f"am kill {APP}", check=False)
shell("input keyevent SLEEP")
time.sleep(20)
if not listening():
    raise SystemExit("FAIL: listening stopped with the screen off")
print("PASS: still listening with the screen off and the phone locked")
no_crash()
print("PASS: no crashes")
