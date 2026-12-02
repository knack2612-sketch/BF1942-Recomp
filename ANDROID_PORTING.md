# Android porting status

This repository adapts the open-source OpenField42 engine for Android. It is not a complete Battlefield 1942 port yet.

## Current Android startup design

- The Android app installs the engine's bundled `assets` into its private files directory.
- Before SDL resumes and starts native `main()`, the Android Activity checks for `game_data/bf1942/Archives/standardMesh.rfa`.
- If the game data is missing, Android opens a file chooser for the user's original game archive.
- The archive is copied to private temporary storage, safely extracted, and searched for the directory containing `Archives/standardMesh.rfa`.
- The extracted game directory is promoted to the engine's expected `game_data/bf1942` directory. The temporary ZIP is removed.
- Only after the marker file is verified does the Activity resume SDL and start the native engine.
- If import fails or the picker is cancelled, SDL remains stopped and the user can retry.

This removes the old blocking JNI call from native `main()`, which could race with Android Activity pause/recreation while the file picker was open.

## Engine and build

- Upstream engine: https://github.com/c0d3m4nc3r/OpenField42
- Language: C++20; SDL3; CMake; OpenGL ES 3.0 via GLAD2
- Android ABI currently built: `arm64-v8a`
- The GitHub Actions workflow builds a debug APK and uploads it as an artifact when all build/package steps succeed.
- A successful CI build verifies compilation and packaging only. It does not verify runtime behavior on a physical phone.

## Important limitations

OpenField42 is an early reimplementation/renderer, not the original Battlefield 1942 game. The current Android work does not yet provide a complete match experience. Player combat, weapons, bots, vehicles, multiplayer/networking, and a polished touch interface are not implemented. The touch input adaptation is only a preliminary free-camera mapping and still needs device testing.

A real-device test is required to confirm:
1. archive selection and extraction on Android;
2. correct game data discovery and map loading;
3. OpenGL ES rendering on the target phone;
4. touch controls and lifecycle behavior;
5. memory/storage requirements for the selected archive.

## User game data

Do not commit Battlefield 1942 executables, archives, `.rfa` files, maps, textures, sounds, or other proprietary game data to this public repository. The app expects a legally obtained original game archive selected locally by the user.

The archive must contain the `bf1942` game data tree with the exact engine paths and filenames: `Archives/standardMesh.rfa`, `Archives/StandardMesh_001.rfa`, `Archives/treeMesh.rfa`, `Archives/texture.rfa`, `Archives/texture_001.rfa`, and `Archives/bf1942/levels/Market_Garden.rfa`. The importer searches recursively for a complete tree and places the containing directory at `game_data/bf1942`.

## Android rendering and input adaptations

The preparation script:
- builds OpenField42 as `libmain.so` on Android;
- uses generated GLES 3.0 GLAD files;
- selects an OpenGL ES context;
- applies Android-specific GLES compatibility changes;
- maps left-side touch dragging to WASD free-camera movement and right-side dragging to camera look.

These changes are not evidence of a fully playable game. Do not treat an APK artifact as a verified release until it has passed real-device testing.
