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

edit("src/platform/input.h", [
    ('    bool _mouse_captured = false;',
     '    bool _mouse_captured = false;\n#ifdef __ANDROID__\n    SDL_FingerID _left_touch_id = -1;\n    SDL_FingerID _right_touch_id = -1;\n    glm::vec2 _left_touch_origin{0.0f};\n#endif'),
])

edit("src/platform/input.cpp", [
    ('        case SDL_EVENT_MOUSE_MOTION:\n            _mouse_pos = glm::vec2(event.motion.x, event.motion.y);\n            _mouse_delta += glm::vec2(event.motion.xrel, event.motion.yrel);\n            break;\n        default:',
     r'''        case SDL_EVENT_MOUSE_MOTION:
            _mouse_pos = glm::vec2(event.motion.x, event.motion.y);
            _mouse_delta += glm::vec2(event.motion.xrel, event.motion.yrel);
            break;
#ifdef __ANDROID__
        case SDL_EVENT_FINGER_DOWN:
            if (event.finger.x < 0.48f && _left_touch_id < 0)
            {
                _left_touch_id = event.finger.fingerID;
                _left_touch_origin = glm::vec2(event.finger.x, event.finger.y);
            }
            else if (_right_touch_id < 0)
            {
                _right_touch_id = event.finger.fingerID;
            }
            break;
        case SDL_EVENT_FINGER_MOTION:
            if (event.finger.fingerID == _left_touch_id)
            {
                const float dx = event.finger.x - _left_touch_origin.x;
                const float dy = event.finger.y - _left_touch_origin.y;
                constexpr float deadzone = 0.035f;
                _keys[Key::W] = dy < -deadzone;
                _keys[Key::S] = dy > deadzone;
                _keys[Key::A] = dx < -deadzone;
                _keys[Key::D] = dx > deadzone;
            }
            else if (event.finger.fingerID == _right_touch_id)
            {
                int width = 1, height = 1;
                g_Window->getSize(&width, &height);
                _mouse_pos = glm::vec2(event.finger.x * width, event.finger.y * height);
                _mouse_delta += glm::vec2(event.finger.dx * width, event.finger.dy * height);
            }
            break;
        case SDL_EVENT_FINGER_UP:
            if (event.finger.fingerID == _left_touch_id)
            {
                _left_touch_id = -1;
                _keys[Key::W] = false;
                _keys[Key::A] = false;
                _keys[Key::S] = false;
                _keys[Key::D] = false;
            }
            if (event.finger.fingerID == _right_touch_id)
                _right_touch_id = -1;
            break;
#endif
        default:'''),
    ('    _mouse_captured = false;',
     '    _mouse_captured = false;\n#ifdef __ANDROID__\n    _left_touch_id = -1;\n    _right_touch_id = -1;\n#endif'),
])

edit("src/game/game.cpp", [
    ('    g_Renderer->setCamera(&_camera);\n\n    LOG_INFO("Game::init: Game initialized!");',
     r'''    g_Renderer->setCamera(&_camera);

#ifdef __ANDROID__
    std::string default_level;
    for (const auto& level : getLevelsList())
    {
        if (default_level.empty())
            default_level = level;
        if (level == "Wake" || level == "wake")
        {
            default_level = level;
            break;
        }
    }
    if (!default_level.empty() && !loadLevel(default_level))
        LOG_WARNING("Game::init: Could not auto-load Android preview level '%s'", default_level.c_str());
#endif

    LOG_INFO("Game::init: Game initialized!");'''),
])

edit("src/main.cpp", [
    ('#include <SDL3/SDL_timer.h>', '#include <SDL3/SDL_timer.h>\n#ifdef __ANDROID__\n#include <SDL3/SDL.h>\n#include <jni.h>\n#include <atomic>\n#include <mutex>\n#endif'),
    ('int main(int argc, char* argv[])\n{',
     r'''#ifdef __ANDROID__
struct AndroidFolderPickState
{
    std::mutex mutex;
    std::string uri;
    std::atomic<bool> done{false};
};

void SDLCALL androidFolderPicked(void* userdata, const char* const* filelist, int)
{
    auto* state = static_cast<AndroidFolderPickState*>(userdata);
    if (filelist && filelist[0])
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        state->uri = filelist[0];
    }
    state->done.store(true);
}

bool importGameDataAndroid()
{
    if (SDL_Init(SDL_INIT_VIDEO) != 0)
    {
        LOG_ERROR("SDL video initialization failed for Android folder picker: %s", SDL_GetError());
        return false;
    }

    SDL_ShowSimpleMessageBox(SDL_MESSAGEBOX_INFORMATION,
        "Battlefield 1942 files",
        "Choose the extracted Battlefield 1942 folder that contains Mods/bf1942. The app will copy the game data into its private storage.",
        nullptr);

    AndroidFolderPickState state;
    SDL_ShowOpenFolderDialog(androidFolderPicked, &state, nullptr, nullptr, false);
    while (!state.done.load())
    {
        SDL_PumpEvents();
        SDL_Delay(50);
    }

    std::string selected_uri;
    {
        std::lock_guard<std::mutex> lock(state.mutex);
        selected_uri = state.uri;
    }
    if (selected_uri.empty())
        return false;

    JNIEnv* env = reinterpret_cast<JNIEnv*>(SDL_GetAndroidJNIEnv());
    jobject activity = reinterpret_cast<jobject>(SDL_GetAndroidActivity());
    if (!env || !activity)
    {
        LOG_ERROR("Could not access Android activity for game data import");
        return false;
    }

    jclass activity_class = env->GetObjectClass(activity);
    jmethodID import_method = env->GetMethodID(activity_class, "importGameDataFromUri", "(Ljava/lang/String;)Z");
    if (!import_method)
    {
        LOG_ERROR("Android game data import method was not found");
        env->DeleteLocalRef(activity_class);
        env->DeleteLocalRef(activity);
        return false;
    }

    jstring uri_string = env->NewStringUTF(selected_uri.c_str());
    jboolean imported = env->CallBooleanMethod(activity, import_method, uri_string);
    if (env->ExceptionCheck())
    {
        env->ExceptionDescribe();
        env->ExceptionClear();
        imported = JNI_FALSE;
    }

    env->DeleteLocalRef(uri_string);
    env->DeleteLocalRef(activity_class);
    env->DeleteLocalRef(activity);
    return imported == JNI_TRUE;
}
#endif

int main(int argc, char* argv[])
{'''),
    ('    if (!checkRequiredDirs({GAME_DATA_DIR, ASSETS_DIR}))\n    {\n        LOG_ERROR("Program initialization failed! Critical resources are missing!");\n        std::cout << "Press ENTER to exit...\\n";\n        std::cin.get();\n        return 1;\n    }',
     r'''#ifdef __ANDROID__
    const char* internal_storage = SDL_GetAndroidInternalStoragePath();
    if (internal_storage && *internal_storage)
        fs::current_path(internal_storage);

    if (!fs::exists(ASSETS_DIR))
    {
        SDL_ShowSimpleMessageBox(SDL_MESSAGEBOX_ERROR, "BF1942 Recomp",
            "The bundled engine assets could not be installed. Please reinstall the app.", nullptr);
        return 1;
    }

    if (!fs::exists(GAME_DATA_DIR) && !importGameDataAndroid())
    {
        SDL_ShowSimpleMessageBox(SDL_MESSAGEBOX_ERROR, "BF1942 Recomp",
            "Game data was not imported. Select the extracted Battlefield 1942 folder containing Mods/bf1942 and try again.", nullptr);
        return 1;
    }
#endif

    if (!checkRequiredDirs({GAME_DATA_DIR, ASSETS_DIR}))
    {
        LOG_ERROR("Program initialization failed! Critical resources are missing!");
#ifndef __ANDROID__
        std::cout << "Press ENTER to exit...\\n";
        std::cin.get();
#else
        SDL_ShowSimpleMessageBox(SDL_MESSAGEBOX_ERROR, "BF1942 Recomp",
            "Required game files are still missing. The game cannot start.", nullptr);
#endif
        return 1;
    }'''),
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
