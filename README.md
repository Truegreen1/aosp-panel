# AOSP QS v0.6 (One UI 9)

Refactored LSPosed module replicating the Pixel / AOSP Material 3 Quick Settings panel on One UI 9.

## What's new in v0.6
- **Modular architecture**: Split the single 280-line `Main.java` into focused classes (`Main`, `PanelView`, `TileView`, `BrightnessBar`, `MediaCard`, `Icons`, `Theme`).
- **No more full panel teardown**: Tiles update **in place** instead of calling `removeAllViews()` on every state refresh — stops flicker, lost ripples, and interrupted slider drags.
- **Pixel / Material 3 motion & styling**:
  - Smooth pill-to-squircle corner radius morph (`38dp` inactive → `22dp` active) and ARGB color crossfade on tile toggle.
  - Springy press-scale touch feedback + `RippleDrawable` on every tile, chip, and button.
  - Panel fade/slide-in transition and rounded bottom drag handle.
  - Displays `secondaryLabel` (Wi-Fi SSID, Bluetooth device, etc.) under primary tile titles.
  - Cached icon snapshots per tile instead of re-allocating Bitmaps on every draw.
- **Upgraded Brightness Bar**:
  - Thick `48dp` Pixel pill slider with a Canvas-drawn sun icon that dynamically switches tint as the accent bar passes behind it.
  - Dedicated **Auto-brightness** toggle pill (`SCREEN_BRIGHTNESS_MODE`).
  - `ContentObserver` syncs external/adaptive brightness changes when you aren't dragging.
  - Prevents parent `ScrollView` from stealing horizontal drag gestures.
- **New Live Media Player Card**:
  - Reads active sessions directly from `MediaSessionManager` (available inside `com.android.systemui`).
  - Album art background with dark readability gradient, active app label, title/artist, Prev / Play-Pause pill / Next transport controls, live scrubbing progress bar, and tap-to-open-app.
  - Automatically hides when no media session is active.
- **Scrollable & better organized**:
  - Wraps brightness, media, and the full 2-column tile grid (no longer capped at 12 tiles) in a smooth `ScrollView`.
  - Classic Pixel tile priority order (`wifi`, `bt`, `cell`, `flashlight`, `dnd`, `rotation`, `airplane`, `battery`, `hotspot`, `darkmode`, etc.).
  - Header now has clock + date, Canvas-drawn **Settings** & **Power menu** icon buttons, and the **Stock / AOSP** toggle chip.
- **Stability & performance**:
  - Proper detach cleanup for `ContentObserver` and `MediaController.Callback`.
  - Cached `setTransitionAlpha` and visibility checks so `onPreDraw` doesn't spam logs or allocate `Rect` every frame.

## Build
Run using your existing Android SDK / `android-23` environment:
```bash
chmod +x build.sh
./build.sh
```
Output: `build/aospqs-v0.6.apk`

`build.sh` now compiles all `src/**/*.java` files automatically and stays 100% compatible with `android-23/android.jar` and the bundled Xposed stubs (no external dependencies).
