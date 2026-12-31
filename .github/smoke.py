"""Checks the optimised release build: set it up from zero and change a chat's sound by tapping."""
import re, subprocess, sys, time

APP, DEMO = "com.ab0x.notificationcentral", "com.ab0x.demochat"

def sh(*a):
    return subprocess.run(["adb", "shell", *a], capture_output=True, text=True).stdout

def find(text, wait=40):
    end = time.time() + wait
    x = ""
    while time.time() < end:
        sh("uiautomator", "dump", "/sdcard/ui.xml")
        x = sh("cat", "/sdcard/ui.xml")
        m = re.search(r'text="%s"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % re.escape(text), x)
        if m:
            a, b, c, d = map(int, m.groups())
            return (a + c) // 2, (b + d) // 2
        time.sleep(1)
    print("NOT FOUND:", text, "\n", re.findall(r'text="([^"]+)"', x))
    subprocess.run("mkdir -p shots; adb exec-out screencap -p > shots/release-failed.png", shell=True)
    sys.exit(1)

def tap(text):
    x, y = find(text)
    sh("input", "tap", str(x), str(y))
    time.sleep(1.5)

subprocess.run(["adb", "uninstall", APP])
subprocess.run(["adb", "install", "app/build/outputs/apk/release/app-release.apk"], check=True)
sh("cmd", "notification", "allow_listener", f"{APP}/{APP}.NcListener")
sh("am", "start", "-n", f"{APP}/.MainActivity")
tap("Choose a device"); tap("AndroidWifi")
find("Clear this list")
sh("am", "broadcast", "-n", f"{DEMO}/.Post", "--es", "id", "nour", "--es", "name", "Nour_Sample")
tap("Nour Sample"); tap("Sound"); tap("Altair"); tap("Use this sound")
find("Changed by you"); find("Altair")
print("RELEASE OK", re.findall(r"versionName=\S+", sh("dumpsys", "package", APP))[:1])
