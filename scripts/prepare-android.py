#!/usr/bin/env python3
"""Apply checked Android/OpenGL ES adaptations to a clean OpenField42 checkout."""
from pathlib import Path
import sys

root = Path(sys.argv[1] if len(sys.argv) > 1 else "upstream")

def edit(rel, replacements):
    path = root / rel
    data = path.read_text(encoding="utf-8")
    original = data
    for old, new in replacements:
        if old in data:
            data = data.replace(old, new, 1)
        elif new not in data:
            raise SystemExit(f"Expected source block not found in {rel}: {old[:100]!r}")
    if data != original:
        path.write_text(data, encoding="utf-8")
        print(f"Patched {rel}")
    else:
        print(f"Already patched {rel}")

edit("src/render/shader.cpp", [
    ('#include "glad/gl.h"', '#ifdef __ANDROID__\n#include "glad/gles2.h"\n#else\n#include "glad/gl.h"\n#endif'),
])



edit("CMakeLists.txt", [
    ('add_executable(of42 ${SOURCES})',
     'if(ANDROID)\n    add_library(of42 SHARED ${SOURCES})\n    set_target_properties(of42 PROPERTIES OUTPUT_NAME "main")\nelse()\n    add_executable(of42 ${SOURCES})\nendif()'),
    ('target_link_libraries(of42 PUBLIC SDL3::SDL3-static glad glm librfa soil2 imgui)',
     'target_link_libraries(of42 PUBLIC SDL3::SDL3-static glad glm librfa soil2 imgui)\nif(ANDROID)\n    target_link_libraries(of42 PUBLIC GLESv3 EGL)\nendif()'),
    ('target_precompile_headers(of42 PRIVATE',
     'if(ANDROID)\n    set(GLAD_PCH_HEADER "vendor/glad/include/glad/gles2.h")\nelse()\n    set(GLAD_PCH_HEADER "vendor/glad/include/glad/gl.h")\nendif()\n\ntarget_precompile_headers(of42 PRIVATE'),
    ('"vendor/glad/include/glad/gl.h"', '"${GLAD_PCH_HEADER}"'),
])

# The upstream GLAD desktop header is part of the PCH list. The earlier
# insertion of GLAD_PCH_HEADER can otherwise match its own fallback first;
# force the Android-only checkout's PCH to use the generated GLES header.
cmake_path = root / "CMakeLists.txt"
cmake_data = cmake_path.read_text(encoding="utf-8")
cmake_data = cmake_data.replace(
    '"vendor/glad/include/glad/gl.h"',
    '"vendor/glad/include/glad/gles2.h"',
)
cmake_path.write_text(cmake_data, encoding="utf-8")

edit("vendor/CMakeLists.txt", [
    ('add_library(glad "${GLAD_DIR}/src/gl.c")',
     'if(ANDROID)\n    add_library(glad "${GLAD_DIR}/src/gles2.c")\nelse()\n    add_library(glad "${GLAD_DIR}/src/gl.c")\nendif()'),
    ('target_include_directories(imgui PUBLIC',
     'if(ANDROID)\n    target_compile_definitions(imgui PRIVATE IMGUI_IMPL_OPENGL_ES3)\nendif()\ntarget_include_directories(imgui PUBLIC'),
])

edit("vendor/SOIL2/CMakeLists.txt", [
    ('find_package(OpenGL REQUIRED)',
     'if(NOT ANDROID)\n    find_package(OpenGL REQUIRED)\nendif()'),
    ('target_link_libraries(soil2 PRIVATE OpenGL::GL)',
     'if(ANDROID)\n    target_compile_definitions(soil2 PRIVATE SOIL_GLES2)\n    target_link_libraries(soil2 PRIVATE GLESv2 EGL)\nelse()\n    target_link_libraries(soil2 PRIVATE OpenGL::GL)\nendif()'),
])

edit("src/utils/string_utils.cpp", [
    ('#include <charconv>', '#include <charconv>\n#include <cstdlib>'),
    ('    float fromString<float>(std::string_view str)\n    {\n        float val = 0.0f;\n        if (!str.empty()) {\n            std::from_chars(str.data(), str.data() + str.size(), val);\n        }\n        return val;\n    }',
     '    float fromString<float>(std::string_view str)\n    {\n        float val = 0.0f;\n        if (!str.empty()) {\n#ifdef __ANDROID__\n            val = std::strtof(std::string(str).c_str(), nullptr);\n#else\n            std::from_chars(str.data(), str.data() + str.size(), val);\n#endif\n        }\n        return val;\n    }'),
])

edit("src/main.cpp", [
    ('#include <SDL3/SDL_timer.h>', '#include <SDL3/SDL_timer.h>\n#ifdef __ANDROID__\n#include <SDL3/SDL_messagebox.h>\n#endif'),
    ('        std::cout << "Press ENTER to exit...\\n";\n        std::cin.get();',
     '#ifdef __ANDROID__\n        SDL_ShowSimpleMessageBox(SDL_MESSAGEBOX_ERROR, "BF1942 Recomp", "Original game files are missing. This test build requires the original game_data/bf1942 and assets folders.", nullptr);\n#else\n        std::cout << "Press ENTER to exit...\\n";\n        std::cin.get();\n#endif'),
])

edit("src/render/renderer.cpp", [
    ('glPolygonMode(GL_FRONT_AND_BACK, _context.wireframe_enabled ? GL_LINE : GL_FILL);',
     '#ifndef __ANDROID__\n    glPolygonMode(GL_FRONT_AND_BACK, _context.wireframe_enabled ? GL_LINE : GL_FILL);\n#endif'),
])

edit("src/platform/window.cpp", [
    ('#include "glad/gl.h"',
     '#ifdef __ANDROID__\n#include "glad/gles2.h"\n#else\n#include "glad/gl.h"\n#endif'),
    ('    SDL_GL_SetAttribute(SDL_GL_CONTEXT_PROFILE_MASK, SDL_GL_CONTEXT_PROFILE_CORE);\n    SDL_GL_SetAttribute(SDL_GL_CONTEXT_MAJOR_VERSION, 3);\n    SDL_GL_SetAttribute(SDL_GL_CONTEXT_MINOR_VERSION, 3);',
     '#ifdef __ANDROID__\n    SDL_GL_SetAttribute(SDL_GL_CONTEXT_PROFILE_MASK, SDL_GL_CONTEXT_PROFILE_ES);\n    SDL_GL_SetAttribute(SDL_GL_CONTEXT_MAJOR_VERSION, 3);\n    SDL_GL_SetAttribute(SDL_GL_CONTEXT_MINOR_VERSION, 0);\n#else\n    SDL_GL_SetAttribute(SDL_GL_CONTEXT_PROFILE_MASK, SDL_GL_CONTEXT_PROFILE_CORE);\n    SDL_GL_SetAttribute(SDL_GL_CONTEXT_MAJOR_VERSION, 3);\n    SDL_GL_SetAttribute(SDL_GL_CONTEXT_MINOR_VERSION, 3);\n#endif'),
    ('    if (!gladLoadGL((GLADloadfunc)SDL_GL_GetProcAddress))',
     '#ifdef __ANDROID__\n    if (!gladLoadGLES2((GLADloadfunc)SDL_GL_GetProcAddress))\n#else\n    if (!gladLoadGL((GLADloadfunc)SDL_GL_GetProcAddress))\n#endif'),
])

# Other translation units include the desktop GLAD header directly. Select the GLES header on Android.
for path in (root / "src").rglob("*"):
    if path.suffix not in {".cpp", ".h", ".hpp"} or path.name == "window.cpp":
        continue
    data = path.read_text(encoding="utf-8")
    old = '#include "glad/gl.h"'
    if old in data:
        data = data.replace(old, '#ifdef __ANDROID__\n#include "glad/gles2.h"\n#else\n#include "glad/gl.h"\n#endif')
        path.write_text(data, encoding="utf-8")
        print(f"Patched GLAD include: {path.relative_to(root)}")

# Add the Android-only compatibility wrappers after GLAD has been included in the PCH.
cmake_data = cmake_path.read_text(encoding="utf-8")
needle = 'target_precompile_headers(of42 PRIVATE\n'
if needle not in cmake_data:
    raise SystemExit("Could not locate PCH block for Android GLES compatibility header")
if 'platform/android_gl_compat.h' not in cmake_data:
    cmake_data = cmake_data.replace(
        needle,
        'target_precompile_headers(of42 PRIVATE\n    $<$<BOOL:${ANDROID}>:${CMAKE_CURRENT_SOURCE_DIR}/src/platform/android_gl_compat.h>\n',
        1,
    )
    cmake_path.write_text(cmake_data, encoding="utf-8")

print("Android source adaptation completed.")
