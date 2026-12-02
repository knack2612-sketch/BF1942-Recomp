# BF1942 Recomp — Android port

This repository tracks an experimental Android adaptation of [OpenField42](https://github.com/c0d3m4nc3r/OpenField42), an open-source reimplementation of parts of the Battlefield 1942 engine.

## Current status

- Android native build and debug APK packaging are automated with GitHub Actions.
- First-launch archive import is being moved ahead of SDL startup so Android can finish importing game data before the native engine starts.
- Build success is not proof that the app runs on a physical phone.
- This is not yet a complete or verified playable Battlefield 1942 release.

## Game data

The original Battlefield 1942 game data is proprietary. Do not commit original game archives, `.rfa` files, textures, sounds, maps, or executables to this repository.

The Android app expects a legally obtained original game archive containing `Archives/standardMesh.rfa`. On first launch, the app asks the user to select the archive, extracts the directory containing that marker into its private `game_data/bf1942` directory, then starts SDL.

## Known limitations

OpenField42 is an early engine reimplementation/map renderer. Full combat gameplay, weapons, bots, vehicles, multiplayer/networking, and a finished touch interface are not implemented. Real-device testing is still required for archive import, map loading, rendering, performance, and touch input.

## Upstream

https://github.com/c0d3m4nc3r/OpenField42
