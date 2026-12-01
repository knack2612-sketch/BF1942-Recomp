# Android porting notes

This document records the source-level adaptation of OpenField42 for Android. It is a technical checklist, not a claim that an APK is already working.

## Upstream baseline

- Upstream: https://github.com/c0d3m4nc3r/OpenField42
- Language: C++20
- Build: CMake 3.27+
- Window/input: SDL3
- Rendering: OpenGL / OpenGL ES through GLAD
- Required runtime data: `game_data/bf1942` and the engine's assets directory

## Android changes prepared in this repository

The diagnostic workflow generates GLAD2's GLES 3.0 loader directly into the cloned upstream tree at `vendor/glad`, then applies the Android integration script. GLAD2's generated GLES files are `include/glad/gles2.h` and `src/gles2.c`.

The workflow intentionally does not enable GLAD's separate internal loader: SDL provides `SDL_GL_GetProcAddress`, which is passed directly to `gladLoadGLES2`. This avoids pulling in GLAD's separate EGL loader/header dependency.

The Android integration script currently:
- switches the engine target from an executable to a shared library named `main` when `ANDROID` is true;
- compiles the generated GLES loader instead of desktop GLAD;
- selects an OpenGL ES 3.0 SDL context and loads GLES entry points;
- selects the GLES header in the engine precompiled header;
- sets Dear ImGui's OpenGL ES 3 backend define.

The shader adaptation replaces `glProgramUniform*` with the GLES-compatible bind-and-`glUniform*` pattern. The SOIL2 adaptation selects its GLES dependency path.

## Important remaining work

This is still a native CMake compatibility probe, not an APK release pipeline. SDL3's Android Gradle project/template has not yet been added, Android lifecycle and asset-storage handling are not finished, and touch controls are not implemented. Further desktop-only OpenGL calls, shader GLSL syntax, ImGui backend assumptions, and third-party dependency issues may still stop compilation.

The first useful success criterion is a reproducible Android native build. After that we must add SDL3's Android packaging template, resolve game data from app-accessible storage, build an APK, and test it on a device before claiming that it launches or renders a map.

SDL3's official Android guide describes the required Android project/template and shared-library integration: https://wiki.libsdl.org/SDL3/README-android.

## Asset handling

Do not commit Battlefield 1942 executables, archives, `.rfa` files, maps, textures, sounds, or other proprietary game data to this public repository. Runtime testing must use a separate local copy of the user's legally obtained `Mods/bf1942` directory.

## Verified build milestone (2026-12-02)

- The OpenField42 native engine successfully compiles for Android `arm64-v8a` with the Android NDK and OpenGL ES compatibility layer.
- A debug APK was successfully packaged using the SDL Android Gradle project. The APK is published as the `bf1942-recomp-android-debug` GitHub Actions artifact.
- This APK is a technical startup build, not a playable release. It does not contain proprietary Battlefield 1942 data.
- The current upstream engine is still an early renderer/map-loading implementation; gameplay and Android touch controls are not yet implemented.
- The OpenField42 engine `assets` directory is bundled and copied into the app private storage on launch. If original game data is missing, the app opens Android’s folder picker. Select the extracted Battlefield 1942 folder containing `Mods/bf1942` (or select the `bf1942` folder itself); the app copies it to `game_data/bf1942` in private storage. The import needs roughly 1 GB of free space and can take several minutes.
- Never commit proprietary Battlefield 1942 archives or extracted assets to this public repository.


## First-launch game data import

1. Extract the two original archive parts on the Android device with an archive manager.
2. Launch the debug APK.
3. When Android's folder picker appears, select the extracted game folder that contains `Mods/bf1942`. Selecting the `bf1942` folder itself is also supported.
4. Keep the app open while it copies the game data into its private storage.

The APK does not contain Battlefield 1942 proprietary assets. The folder import is intended to keep those assets out of the public GitHub repository and out of the APK itself.

## Android preview controls

- The Android input layer maps a drag on the left half of the screen to the WASD free-camera movement keys.
- A drag on the right half of the screen changes camera direction.
- The upstream engine currently starts with its default `Market_Garden` map. This is a map-viewer milestone, not a complete Battlefield 1942 match: player movement, weapons, bots, vehicles, networking, and full touch UI are not implemented.
- The touch mapping has passed Android compilation and APK packaging, but still needs a real-device runtime test.
