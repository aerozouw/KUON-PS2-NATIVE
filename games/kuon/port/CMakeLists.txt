# Kuon, native. Build with engine/tools/port.py, which generates the
# dispatch table and drives this file. (From engine/templates/game.)

cmake_minimum_required(VERSION 3.20)
project(kuon_port LANGUAGES CXX)
if(WIN32)
    enable_language(RC)                     # the icon and version (Windows' resources)
endif()

set(PS2_GENERATED_DIR "" CACHE PATH "dispatch.cpp, from engine/tools/port.py")

# The C and C++ runtime linked in (/MT): the executable runs on a Windows
# without the Visual C++ redistributable - every library here built so too.
set(CMAKE_MSVC_RUNTIME_LIBRARY "MultiThreaded$<$<CONFIG:Debug>:Debug>")
# Source files' names (__FILE__) from the repository's root, not the folder it
# was built in: a release names no one's folders.
if(MSVC)
    get_filename_component(repo_root ${CMAKE_CURRENT_LIST_DIR}/../../.. ABSOLUTE)
    file(TO_NATIVE_PATH "${repo_root}/" repo_root_native)
    if(CMAKE_CXX_COMPILER_ID STREQUAL "Clang")
        # clang-cl (engine/tools/port.py's default when LLVM is installed):
        # the same paths taken off - its own flag, both ways a path is written -
        # and no multiply-add fused into one rounding (MSVC fuses none): the
        # game's floats, and the software GS's, as MSVC's build has them.
        add_compile_options("/clang:-ffile-prefix-map=${repo_root}/=" "/clang:-ffile-prefix-map=${repo_root_native}="
                            "/clang:-ffp-contract=off")
    else()
        add_compile_options("/d1trimfile:${repo_root_native}")
    endif()
elseif(CMAKE_CXX_COMPILER_ID MATCHES "Clang|GNU")
    # clang (Android's NDK, Linux: engine/tools/android.py, linux.py) or GCC:
    # the same paths taken off and no multiply-add fused.
    get_filename_component(repo_root ${CMAKE_CURRENT_LIST_DIR}/../../.. ABSOLUTE)
    add_compile_options("-ffile-prefix-map=${repo_root}/=" -ffp-contract=off)
endif()

# Kuon: the engine's pinned libraries, cloned beforehand (tag only) into deps/.
foreach(dep vulkan_headers volk sdl3 glslang spirv_cross)
    string(TOUPPER ${dep} dep_upper)
    get_filename_component(dep_dir ${CMAKE_CURRENT_LIST_DIR}/../../../deps/${dep} ABSOLUTE)
    if(EXISTS ${dep_dir}/CMakeLists.txt)
        set(FETCHCONTENT_SOURCE_DIR_${dep_upper} ${dep_dir} CACHE PATH "" FORCE)
    endif()
endforeach()

# Kuon: a glslang built once leaves out the Direct3D 11 renderer (engine/gpu/CMakeLists.txt),
# whose largest shader kept fxc busy for over 7 minutes. Vulkan is what we use.
get_filename_component(kuon_glslang ${CMAKE_CURRENT_LIST_DIR}/../../../deps/bin/glslang.exe ABSOLUTE)
if(EXISTS ${kuon_glslang})
    set(PS2_HOST_GLSLANG ${kuon_glslang} CACHE FILEPATH "" FORCE)
endif()

add_subdirectory(${CMAKE_CURRENT_LIST_DIR}/../../../engine/host ${CMAKE_BINARY_DIR}/ps2host)

if(WIN32 AND PS2_HOST_GLSLANG)
    target_sources(ps2gpu PRIVATE ${CMAKE_CURRENT_LIST_DIR}/d3d11_stub.cpp)
endif()

ps2_add_port(kuon
    GAME ${CMAKE_CURRENT_LIST_DIR}/..
    GENERATED ${PS2_GENERATED_DIR}
    TRANSLATED ${CMAKE_CURRENT_LIST_DIR}/../src/lifted
    SOURCES ${CMAKE_CURRENT_LIST_DIR}/overrides.cpp)
