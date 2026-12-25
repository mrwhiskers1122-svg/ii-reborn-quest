# ii Reborn Quest

Meta Quest 2 / 3 / Pro host app for runtime mods. It pairs with the headset's own Wireless Debugging and drives the Quest VR runtime through the ADB shell. No PC is needed after install.

## What it does

- Pairs with the headset's Wireless Debugging using the 6-digit pairing code (libadb-android), then keeps an ADB shell connection.
- Sends Quest runtime properties through the shell:
  - `debug.oculus.headlock` and `headlock.translation.x/y/z` for fly, glide, dash, third person and other view mods
  - `debug.oculus.ipd`, `vertOffsetMeters`, `horizOffsetMeters` for world scale (Long Arms, Tiny/Giant Monke, Taller/Shorter, Side Shift)
  - `debug.oculus.refreshRate`, `textureWidth`, `textureHeight`, `foveation.level`, `twPoseLateLatch`, `allowGPU5` for render settings
- Reads controller input with `getevent -lt` through the same shell.
- These are headset-wide runtime properties, so the mods apply in every VR app, including Gilla and Gorilla Tag.
- Always clears `debug.oculus.headlock` and the world scale when a mod is released, when the overlay closes, when the shell drops, and when the app opens while connected. A headlock left on locks the headset view and the Quest menu until a reboot; this build removes that stuck state.

## Tabs

- Movement: Fly, Velocity Fly, Hover Fly, Glide, Joystick Fly, Stick Strafe, Auto Forward, Slow Fall, Air Brake, Bunny Hop, Swim Mode, Zig Zag Run; Speed, Acceleration, Smoothing; Dash, Blink TP, Rocket Launch, Moon Jump.
- Player: Long Arms + Arm reach, Tiny Monke, Giant Monke, Taller, Shorter + Height amount, Side Shift.
- Camera: Third Person, Over Shoulder, Top Down, Low Angle + Camera distance.
- Settings: Refresh Rate, Render Width, Render Height, Foveation, Late Latch Pose, Allow GPU Level 5, Launch Gorilla Tag, Force Stop Gorilla Tag, Reset Position, Reset Everything, Reconnect Shell.

## Usage

1. Install the APK (`adb install -r iiRebornQuest-1.3.0-quest.3.apk`) or open it from the Quest Files app.
2. In the app: turn on Developer Mode and Wireless Debugging, pair with the code, connect, allow "display over other apps", then press "Start menu overlay".
3. In the panel, arm hold mods (they fire while you hold the shown key, for example Fly [RT]) or switch on instant mods (Player, Settings).
4. Closing the overlay or pressing Reset Everything restores the headset properties. If the Quest menu seems stuck, open the app while connected: it clears the view lock.

## How the mods work

The mods do not patch game code. They drive the Quest VR runtime from the ADB shell, the same mechanism the Delta ADB menu uses (found by decompiling DeltaVC7.apk: an ADB client that sends `setprop debug.oculus.*` and reads controller events with `getevent`). Release the key and the view returns to your real position. Anti-cheat may still detect or block them.

## Build

- JDK 17, Android SDK 35, Gradle 8.9
- `gradle assembleDebug` then use `app/build/outputs/apk/debug/app-debug.apk`

## Credits and license

- Portions derived from ii Reborn (iimenu/project), Copyright (C) 2025-2026 Goldentrophy Software and contributors, GPL-3.0-or-later.
- ADB pairing uses libadb-android by Muntashir Al-Islam (Apache-2.0 / GPL-3.0-or-later).
- This project is licensed under GPL-3.0-or-later; see LICENSE.

## Status

- Builds with Gradle 8.9 (debug APK, v2 signed). Not verified on a physical headset yet.
