# Mute Button

On-screen mute control that sits beside the Android system navigation buttons (triangle / circle / square) and toggles **microphone + media/speaker output** together.

Privacy policy: [PRIVACY.md](https://github.com/pastyman/mute-button/blob/main/PRIVACY.md)

Signed Play App Bundle: [mute-button-v1.0.11-release.aab](https://github.com/pastyman/mute-button/releases/download/v1.0.11/mute-button-v1.0.11-release.aab)

Play Store listing assets: [store-assets/](store-assets/)

Foreground service demo: [mute-button-fgs-overlay-demo.mp4](https://github.com/pastyman/mute-button/releases/download/v1.0.11/mute-button-fgs-overlay-demo.mp4)

## Downloads

Latest release: **[v1.0.11](https://github.com/pastyman/mute-button/releases/tag/v1.0.11)** (package `com.amira.mutebutton`)

| File | Link |
|------|------|
| Signed Play AAB | [mute-button-v1.0.11-release.aab](https://github.com/pastyman/mute-button/releases/download/v1.0.11/mute-button-v1.0.11-release.aab) |
| Release APK (sideload) | [mute-button-v1.0.11-release.apk](https://github.com/pastyman/mute-button/releases/download/v1.0.11/mute-button-v1.0.11-release.apk) |
| Debug APK | [mute-button-v1.0.11-debug.apk](https://github.com/pastyman/mute-button/releases/download/v1.0.11/mute-button-v1.0.11-debug.apk) |
| Foreground service demo | [mute-button-fgs-overlay-demo.mp4](https://github.com/pastyman/mute-button/releases/download/v1.0.11/mute-button-fgs-overlay-demo.mp4) |

Release APK and Play App Bundle are signed with the Play upload keystore. Debug APK uses the Android debug keystore. See the [release notes](https://github.com/pastyman/mute-button/releases/tag/v1.0.11).

```bash
adb install -r mute-button-v1.0.11-release.apk
```

## Requirements

- Android 8.0+ (API 26), target API 36
- Kotlin
- Permissions: `SYSTEM_ALERT_WINDOW`, `MODIFY_AUDIO_SETTINGS`, `RECORD_AUDIO` (OEM mic mute), foreground service + notifications

## How mute works

1. **Microphone** — `AudioManager.isMicrophoneMute` / `setMicrophoneMute`. Public third-party API; some OEMs require `RECORD_AUDIO`, and active calls or apps holding the mic can override it.
2. **Speaker / media** — mutes `STREAM_MUSIC`, plus `STREAM_SYSTEM` and `STREAM_VOICE_CALL` for a clearer “speaker off” effect, via `AudioManager.adjustStreamVolume(..., ADJUST_MUTE/UNMUTE)` with volume-0 fallback and restore from SharedPreferences.
3. **One toggle** — tap mutes or unmutes together. Unmuted is a teal disc with a speaker icon; muted is a red disc with a slashed speaker. Toggle plays a short scale dip + icon crossfade + fill color transition (~180ms), then settles.
4. **Drag** — Messenger-style: drag moves the bubble (touch-slop separates tap vs drag). Last X/Y is saved in SharedPreferences; first launch defaults just outside the nav inset. Position is clamped on-screen and out of the nav inset interior.
5. **Persistence** — mute flag, prior stream volumes, and bubble position are stored in SharedPreferences and re-applied when the overlay service restarts (visual mute state restores without animation).

## Overlay placement

True injection into the system navigation bar needs OEM/system privileges. This app uses an always-available `TYPE_APPLICATION_OVERLAY` docked just **outside** the nav inset (so taps are not stolen by SystemUI):

- While the service runs, the mute control stays **visible** (nav show/hide sync is not required for the quick-mute use case).
- Docking uses nav insets when present; if insets are zero (immersive), it falls back to a bottom-trailing corner with a typical nav-height offset.
- **Poll (~250ms):** only to keep dock position correct across rotation / inset changes — not to hide the control.

## Mute modes (settings)

Open the app for a small settings screen (also via the FGS notification):

1. **Permissions are mandatory, one after another, only when settings launches** (not from background/service alone): **Notifications → Record audio → Overlay**. Each step is coached and validated before advancing. Overlay uses OEM deep-links + coach (list last). Denied → **Try again**. When overlay is granted, the draggable bubble toggle is turned **ON** (persisted + service started). App settings stay blocked until all are granted.
2. **Draggable overlay bubble** — on/off after overlay is granted. Starts/stops `MuteOverlayService`. Teal = unmuted, red = muted; drag to move (position saved). Microphone permission is also requested (required for mic mute on many devices).
3. **Quick Settings tile** — on/off. When on, the **Sound** tile works (blue/on = unmuted, off = muted). When off, the tile is unavailable; unpin it in QS edit if you want it removed from the shade.

Prefs persist across restarts. Boot only restarts the bubble if that mode is enabled. Device-notes copy is not shown in the UI (see Known OS limitations below).

### How to pin the Sound tile

1. Swipe down twice to fully expand Quick Settings (or once then tap the pencil / edit).
2. Tap **Edit** (pencil) on the QS panel.
3. Find **Sound** under available tiles.
4. Drag it into the active tiles next to Wi‑Fi / Bluetooth.
5. Tap **Done**.

## Overlay placement

## Build

```bash
# local.properties must contain: sdk.dir=/path/to/Android/Sdk
./gradlew :app:assembleDebug
./gradlew :app:test
# Play upload bundle (requires a local gitignored keystore.properties):
./gradlew :app:bundleRelease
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
