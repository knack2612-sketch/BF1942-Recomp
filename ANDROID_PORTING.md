# Android porting notes

This document records the first source-level review of the upstream OpenField42 engine. It is a technical checklist, not a claim that Android support is already implemented.

## Upstream baseline

- Upstream: https://github.com/c0d3m4nc3r/OpenField42
- Language: C++20
- Build: CMake 3.27+
- Window/input: SDL3
- Rendering: OpenGL through GLAD
- Required runtime data: `game_data/bf1942` and the engine's assets directory

## Confirmed desktop assumptions to remove

### Window and graphics context

`src/platform/window.cpp` currently requests an OpenGL 3.3 core context (`SDL_GL_CONTEXT_PROFILE_CORE`, major 3, minor 3), creates an `SDL_WINDOW_OPENGL` window, and loads desktop GL through GLAD. Android devices generally expose OpenGL ES, so this path must be replaced with an Android-compatible GLES context and GLES function loader. The renderer and shader sources must then be checked for desktop-only calls and GLSL syntax.

### Shader uniforms

`src/render/shader.cpp` uses `glProgramUniform*` functions. These are not available in the baseline OpenGL ES 3.0 API. The portable approach is to bind the program with `glUseProgram` and update uniforms with `glUniform*` calls, or to provide a correctly gated extension path.

### Input

`src/platform/input.cpp` currently handles keyboard and mouse events and changes relative mouse mode through `SDL_SetWindowRelativeMouseMode`. Android needs touch input for camera movement/look and on-screen controls; relative mouse capture must be optional and guarded for devices without a mouse.

### Application lifecycle

`src/main.cpp` uses a conventional `main()` loop and checks resource directories relative to the process working directory. Android packaging must use SDL3's Android application integration, handle pause/resume and surface recreation, and resolve game data from app-accessible storage rather than assuming a desktop working directory.

## First automated check

The workflow `.github/workflows/android-probe.yml` fetches upstream OpenField42, generates a GLAD2 OpenGL ES 3.0 loader, and attempts CMake configuration/build with the Android NDK for `arm64-v8a` (Android API 24). The generated loader files and build logs are uploaded as artifacts. The generator is explicitly requested to produce the GLES 3.0 API (`gles2=3.0`); the expected GLAD2 outputs are `include/glad/gles2.h` and `src/gles2.c`. The upstream engine still includes desktop `glad/gl.h`, so this generated loader is not yet wired into its CMake target or window initialization. The workflow applies the portable uniform and SOIL2 dependency patches; it does not apply the experimental vendor diagnostics patch, because that patch is not yet a complete GLES loader replacement. This is a diagnostic step, not yet a distributable APK build.

SDL3's official Android guide describes copying its `android-project` template, wiring Gradle to the top-level CMake project, and changing the app target to a shared library named `main`. The current upstream target is still `add_executable(of42 ...)`, so a Gradle/APK wrapper alone is not sufficient; the engine CMake target and Android lifecycle/resource paths must also be adapted. See https://wiki.libsdl.org/SDL3/README-android.

## Planned milestones

1. Establish an Android Gradle/SDL3 packaging project and a reproducible NDK/CMake toolchain build.
2. Make the engine create an Android GLES context and compile shaders for GLES.
3. Resolve application storage and load game data without bundling proprietary assets.
4. Add touch controls and verify a real map renders on a device.

## Asset handling

Do not commit Battlefield 1942 executables, archives, `.rfa` files, maps, textures, sounds, or other proprietary game data to this public repository. Runtime testing must use a separate local copy of the user's legally obtained game data.
