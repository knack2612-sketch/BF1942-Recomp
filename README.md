# BF1942 Recomp — Android port

This repository tracks the work to adapt [OpenField42](https://github.com/c0d3m4nc3r/OpenField42), an open-source reimplementation of the Battlefield 1942 engine, for Android.

## Current status

- Repository initialized.
- Android build and runtime adaptation are in progress.
- No APK is available yet.

## Game data

The original Battlefield 1942 game data is proprietary. Do not commit the original game archives, `.rfa` files, textures, sounds, maps, or executables to this repository. A local copy of the legally obtained `Mods/bf1942` directory will be required for runtime testing.

## Planned milestones

1. Build the engine for Android with SDL3 and the Android NDK.
2. Launch an APK and verify OpenGL ES rendering.
3. Load a map from the user's local game data.
4. Add touch controls and then continue toward gameplay support.

## Upstream

https://github.com/c0d3m4nc3r/OpenField42
