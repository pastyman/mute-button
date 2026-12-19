# Mute Button privacy policy

**App:** Mute Button (`com.mutebutton.overlay`)  
**Effective:** 19 December 2026  
**Source:** [github.com/pastyman/mute-button](https://github.com/pastyman/mute-button)

This policy describes how the Android app Mute Button handles information, based on the app’s source code.

## Summary

Mute Button is an on-device mute control. It toggles the microphone and speaker/media together, using a floating overlay bubble and an optional Quick Settings tile.

- The app **does not show ads**.
- The app **does not include analytics**, crash-reporting, or advertising SDKs.
- The app **has no backend**. It does not request the `INTERNET` permission.
- The developer **does not collect, receive, or sell personal data**.
- The app **does not record audio**. Microphone permission is requested so mute/unmute can work on devices that require it.
- Mute state, mode settings, saved volumes, and bubble position stay in **local SharedPreferences** on the device.

## What the app stores on the device

Mute Button writes only local settings needed to restore its own state:

| Stored locally | Purpose |
| --- | --- |
| Mute on/off | Restore mute after the overlay service or process restarts |
| Bubble on/off and Quick Settings tile on/off | Remember which mute modes the user enabled |
| Previous music, system, and voice-call volumes | Restore speaker/media volume when unmuting |
| Overlay bubble X/Y | Remember where the user dragged the bubble |
| Whether notification or microphone permission was already requested | Decide whether to open system settings after a denial |

These values live in Android `SharedPreferences` private to the app (`mute_button_prefs` and `perm_chain`). The app does not upload them.

## Android backup

The app sets `android:allowBackup="true"` and includes SharedPreferences in Android backup / data-extraction rules. If the user has device backup enabled, **Android (or the device OEM) may copy those local settings** as part of the platform backup or device-transfer process. That copy is handled by the operating system, not by a Mute Button server. The developer does not operate a backup service and does not receive that data.

## Permissions and why they are used

| Permission | Why Mute Button asks for it |
| --- | --- |
| `SYSTEM_ALERT_WINDOW` (display over other apps) | Draw the draggable mute bubble over other apps |
| `MODIFY_AUDIO_SETTINGS` | Mute and unmute the microphone and audio streams |
| `RECORD_AUDIO` | Required on some devices so microphone mute works. The app does not start a recording session, capture microphone audio, or save audio files |
| `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_SPECIAL_USE` | Keep the overlay service running while the bubble is on |
| `POST_NOTIFICATIONS` | Show the ongoing overlay-service notification (Android 13+) |
| `RECEIVE_BOOT_COMPLETED` | Restart the bubble after reboot only if the user left the bubble enabled and overlay permission is still granted |

The Quick Settings tile is bound with `BIND_QUICK_SETTINGS_TILE`. That is a system service permission, not a user-facing data permission.

The app also declares package-visibility `<queries>` so it can open system Settings and some OEM permission screens during onboarding. Those queries do not grant extra access to other apps’ data.

## Microphone and audio

Mute Button uses public Android audio APIs (`AudioManager` microphone mute and stream mute/volume). It does **not** use `AudioRecord`, `MediaRecorder`, or speech recognition. Granting microphone permission does not cause the app to listen to or transmit sound.

## Ads, analytics, accounts, and third parties

- **Ads:** none. There is no advertising SDK and no ad identifier use.
- **Analytics / crash SDKs:** none.
- **Accounts / sign-in:** none.
- **Payments:** none.
- **Networking:** the app does not declare `INTERNET` and does not send app data to a developer server.
- **Libraries:** the UI uses AndroidX and Google Material Components. Those libraries are used for the app interface. They are not configured here to collect user data.

## Children

Mute Button is a device utility. It does not create accounts and does not knowingly collect personal information from anyone, including children.

## Your choices

You can:

- Turn the overlay bubble or Quick Settings tile off in the app
- Revoke overlay, microphone, or notification permission in Android Settings
- Uninstall the app, which removes its local settings from the device (subject to any OS backup you control)

## Changes

If the app’s data practices change, this policy will be updated in the public repository.

## Contact

Questions about this policy can be filed on the public GitHub repository: [github.com/pastyman/mute-button/issues](https://github.com/pastyman/mute-button/issues).
