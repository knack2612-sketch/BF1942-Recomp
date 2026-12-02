# BF1942 Recomp — Android port

This repository tracks an experimental Android adaptation of [OpenField42](https://github.com/c0d3m4nc3r/OpenField42), an open-source reimplementation of parts of the Battlefield 1942 engine.

## Current status

- Android native build and debug APK packaging are automated with GitHub Actions.
- First-launch archive import is gated ahead of SDL startup; the native engine starts only after the selected archive is extracted and the required game files are verified.
- Build success is not proof that the app runs on a physical phone.
- This is not yet a complete or verified playable Battlefield 1942 release.

## Game data

The original Battlefield 1942 game data is proprietary. Do not commit original game archives, `.rfa` files, textures, sounds, maps, or executables to this repository.

The Android app expects a legally obtained original game archive containing the engine's required RFA files and `Archives/bf1942/levels/Market_Garden.rfa`. On first launch, the app asks the user to select the archive, validates the complete game-data tree, extracts it into its private `game_data/bf1942` directory, then starts SDL.

## Known limitations

OpenField42 is an early engine reimplementation/map renderer. Full combat gameplay, weapons, bots, vehicles, multiplayer/networking, and a finished touch interface are not implemented. Real-device testing is still required for archive import, map loading, rendering, performance, and touch input.

## Upstream

https://github.com/c0d3m4nc3r/OpenField42
