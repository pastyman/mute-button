# Mute Button

On-screen mute control that sits beside the Android system navigation buttons (triangle / circle / square) and toggles **microphone + media/speaker output** together.

## Downloads

Latest release: **[v1.0.1](https://github.com/pastyman/mute-button/releases/tag/v1.0.1)** (fixes instant crash on fresh install without overlay permission)

| APK | Link |
|-----|------|
| Release (recommended) | [mute-button-v1.0.1-release.apk](https://github.com/pastyman/mute-button/releases/download/v1.0.1/mute-button-v1.0.1-release.apk) |
| Debug | [mute-button-v1.0.1-debug.apk](https://github.com/pastyman/mute-button/releases/download/v1.0.1/mute-button-v1.0.1-debug.apk) |

Release APK is signed with a dedicated release keystore generated for this project (sideload/testing). Debug APK uses the standard Android debug keystore. See the [release notes](https://github.com/pastyman/mute-button/releases/tag/v1.0.1) for signing details.

```bash
adb install -r mute-button-v1.0.1-release.apk
```

## Requirements

- Android 8.0+ (API 26), target API 34
- Kotlin
- Permissions: `SYSTEM_ALERT_WINDOW`, `MODIFY_AUDIO_SETTINGS`, `RECORD_AUDIO` (OEM mic mute), foreground service + notifications

## How mute works

1. **Microphone** — `AudioManager.isMicrophoneMute` / `setMicrophoneMute`. Public third-party API; some OEMs require `RECORD_AUDIO`, and active calls or apps holding the mic can override it.
2. **Speaker / media** — mutes `STREAM_MUSIC`, plus `STREAM_SYSTEM` and `STREAM_VOICE_CALL` for a clearer “speaker off” effect, via `AudioManager.adjustStreamVolume(..., ADJUST_MUTE/UNMUTE)` with volume-0 fallback and restore from SharedPreferences.
3. **One toggle** — both mute or unmute together; the overlay icon switches between unmuted (teal) and muted (red).
4. **Persistence** — mute flag and prior stream volumes are stored in SharedPreferences and re-applied when the overlay service restarts.

## How nav-bar visibility sync works

True injection into the system navigation bar needs OEM/system privileges. This app uses `TYPE_APPLICATION_OVERLAY` positioned in the navigation inset region:

- **API 30+ (primary):** `WindowManager.currentWindowMetrics.windowInsets` → `WindowInsets.Type.navigationBars()` `isVisible` + inset sizes.
- **API 26–29 (best effort):** compare real vs usable display metrics to estimate nav-bar size.
- **Poll (~250ms):** re-read metrics so immersive / gesture auto-hide updates reach the overlay even when the foreground app owns the inset callbacks.
- When the nav bar is effectively hidden (not visible or zero-size insets), the mute control is `GONE`. When visible, it docks to the bottom trailing edge (3-button) or left/right gesture edge.

## Setup UX

1. Launch the app.
2. Grant **Display over other apps** (opens system settings).
3. Optionally grant **Microphone** (needed on some devices for mic mute).
4. Tap **Show mute button**. A low-priority foreground notification keeps the overlay service alive.

## Build

```bash
# local.properties must contain: sdk.dir=/path/to/Android/Sdk
./gradlew :app:assembleDebug
./gradlew :app:test
```

## Known OS limitations

| Area | Limitation |
|------|------------|
| Nav bar injection | Cannot add a real system nav button without system/OEM privileges; overlay is approximate. |
| Immersive sync | Some OEMs delay or omit global inset updates for overlays; polling is best-effort. |
| Mic mute | May be ignored during calls, by OEMs, or when another app owns `AudioRecord`. |
| Stream mute | Apps can raise volume again; alarms/rings may use other streams; Bluetooth routing varies. |
| Gesture nav | Thin edge insets may make the control sit in a narrow strip; still usable but tighter on tablets in landscape. |
| Battery | Foreground service + 250ms sync has a small ongoing cost while the overlay is enabled. |

## Project layout

- `MainActivity` — permission onboarding + start/stop
- `MuteOverlayService` — overlay window + nav sync
- `MuteController` — mic + stream mute
- `NavBarGeometry` — dock math (unit tested)
- `MutePreferences` — persisted mute / volumes / overlay-enabled
