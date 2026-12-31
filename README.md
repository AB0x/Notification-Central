# Notification Central

One Android app to see every notification source on the phone and set its sound and vibration.

**[Download the latest APK](https://github.com/AB0x/Notification-Central/releases/latest/download/NotificationCentral.apk)**

## What it does

| Tab | Shows |
|---|---|
| Recent | Each notification as it arrives, with the app and the contact, group or category behind it |
| Chats | Contacts and groups from every chat app |
| Apps | Every app that has notifications, system apps included, with all of its categories |
| Phone | The phone's own ringtone, default sounds and volumes |

Tap any row to set its level (Off, Silent, Ring, Pop-up), sound, vibration, Do Not Disturb, dot and lock screen.

## Setup

1. **Notification access.** If the switch is greyed out, try it once, then App info > ⋮ > Allow restricted settings.
2. **Full control.** Android lets an app edit other apps' notification settings only after it is linked to a nearby device in Android's own list. Pick any device, such as earbuds or a Wi-Fi router. The app never connects to it.

## Good to know

- Changes are written into Android's own notification settings, so they keep working when this app is closed.
- They also stay if the app is uninstalled. Use "Put back original" first to undo them.
- A contact or group is listed after its first message following installation. Android gives no app the full list in advance.
- A separate sound for a single contact or group needs Android 16 or later, and a chat app that labels its chats for Android. Everything else needs Android 13.
- An app that plays its own sound, outside Android's notification system, cannot be changed from here.
- No internet permission. Message text is never stored.

## Building

Every push to `main` is tested on Android 16 and 17 emulators (`.github/`). `demochat` is a small fake chat app used only by the tests.

Releases are signed with a private key that is not in this repo. Set `NC_KEYSTORE` (path) and `NC_KEYSTORE_PASSWORD` to use it; without them the build is signed for testing only.
