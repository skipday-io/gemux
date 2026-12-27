# Termux / ARM64 Android host CMake toolchain wrapper.
# Used automatically by lorie/build.gradle only when building on Termux
# (or when -PgemuxTermuxToolchain=true is passed). Desktop/CI builds bypass
# this file entirely and use the standard NDK android.toolchain.cmake.

set(_termux_prefix "${TERMUX_PREFIX}")
if(NOT _termux_prefix AND DEFINED ENV{PREFIX})
    set(_termux_prefix "$ENV{PREFIX}")
endif()
if(NOT _termux_prefix)
    set(_termux_prefix "/data/data/com.termux/files/usr")
endif()

set(_ndk_root "${ANDROID_NDK}")
if(NOT _ndk_root)
    set(_ndk_root "${CMAKE_ANDROID_NDK}")
endif()
if(NOT _ndk_root AND DEFINED ENV{ANDROID_NDK_HOME})
    set(_ndk_root "$ENV{ANDROID_NDK_HOME}")
endif()
if(NOT _ndk_root AND DEFINED ENV{ANDROID_NDK_ROOT})
    set(_ndk_root "$ENV{ANDROID_NDK_ROOT}")
endif()
if(NOT _ndk_root AND DEFINED ENV{ANDROID_HOME})
    file(GLOB _ndk_candidates LIST_DIRECTORIES true "$ENV{ANDROID_HOME}/ndk/*")
    list(SORT _ndk_candidates ORDER DESCENDING)
    foreach(_cand IN LISTS _ndk_candidates)
        if(EXISTS "${_cand}/build/cmake/android.toolchain.cmake")
            set(_ndk_root "${_cand}")
            break()
        endif()
    endforeach()
endif()
if(NOT _ndk_root OR NOT EXISTS "${_ndk_root}/build/cmake/android.toolchain.cmake")
    message(FATAL_ERROR "termux-toolchain.cmake: cannot locate ANDROID_NDK ('${_ndk_root}')")
endif()

# Persist these variables into CMake try_compile() subprojects (e.g., ABI detection).
set(ANDROID_NDK "${_ndk_root}" CACHE PATH "" FORCE)
set(CMAKE_ANDROID_NDK "${_ndk_root}" CACHE PATH "" FORCE)
set(TERMUX_PREFIX "${_termux_prefix}" CACHE PATH "" FORCE)
list(APPEND CMAKE_TRY_COMPILE_PLATFORM_VARIABLES ANDROID_NDK CMAKE_ANDROID_NDK TERMUX_PREFIX)

# Include the standard NDK toolchain first so Android ABI, STL, and flags match desktop.
include("${_ndk_root}/build/cmake/android.toolchain.cmake")

set(_orig_c_flags "${CMAKE_C_FLAGS}")
set(_orig_cxx_flags "${CMAKE_CXX_FLAGS}")
set(_orig_asm_flags "${CMAKE_ASM_FLAGS}")
set(_orig_exe_linker_flags "${CMAKE_EXE_LINKER_FLAGS}")
set(_orig_shared_linker_flags "${CMAKE_SHARED_LINKER_FLAGS}")

# On Android/Termux hosts, android.toolchain.cmake leaves ANDROID_HOST_TAG empty.
# Locate the installed NDK prebuilt directory containing sysroot (e.g. linux-x86_64).
set(_ndk_prebuilt "")
file(GLOB _ndk_prebuilt_candidates LIST_DIRECTORIES true "${_ndk_root}/toolchains/llvm/prebuilt/*")
foreach(_cand IN LISTS _ndk_prebuilt_candidates)
    if(IS_DIRECTORY "${_cand}/sysroot")
        set(_ndk_prebuilt "${_cand}")
        break()
    endif()
endforeach()
if(NOT _ndk_prebuilt)
    message(FATAL_ERROR "termux-toolchain.cmake: no NDK prebuilt sysroot found under '${_ndk_root}/toolchains/llvm/prebuilt/'")
endif()

# Resolve the NDK Clang resource dir dynamically (contains builtins + libunwind.a).
set(_ndk_clang_resdir "")
file(GLOB _ndk_clang_ver_candidates LIST_DIRECTORIES true "${_ndk_prebuilt}/lib/clang/*")
foreach(_cand IN LISTS _ndk_clang_ver_candidates)
    if(IS_DIRECTORY "${_cand}/lib/linux")
        set(_ndk_clang_resdir "${_cand}")
        break()
    endif()
endforeach()
if(NOT _ndk_clang_resdir)
    message(FATAL_ERROR "termux-toolchain.cmake: no NDK clang resource-dir found under '${_ndk_prebuilt}/lib/clang/'")
endif()

unset(CMAKE_C_COMPILER)
unset(CMAKE_CXX_COMPILER)
unset(CMAKE_ASM_COMPILER)
unset(CMAKE_SYSROOT)
unset(CMAKE_C_FLAGS)
unset(CMAKE_CXX_FLAGS)
unset(CMAKE_ASM_FLAGS)
unset(CMAKE_EXE_LINKER_FLAGS)
unset(CMAKE_SHARED_LINKER_FLAGS)

set(CMAKE_C_COMPILER "${_termux_prefix}/bin/clang" CACHE FILEPATH "" FORCE)
set(CMAKE_CXX_COMPILER "${_termux_prefix}/bin/clang++" CACHE FILEPATH "" FORCE)
set(CMAKE_ASM_COMPILER "${_termux_prefix}/bin/clang" CACHE FILEPATH "" FORCE)

foreach(_tool_pair
    "CMAKE_AR:llvm-ar"
    "CMAKE_RANLIB:llvm-ranlib"
    "CMAKE_STRIP:llvm-strip"
    "CMAKE_NM:llvm-nm"
    "CMAKE_OBJCOPY:llvm-objcopy"
    "CMAKE_READELF:llvm-readelf"
    "CMAKE_LINKER:ld.lld")
    string(REPLACE ":" ";" _parts "${_tool_pair}")
    list(GET _parts 0 _var_name)
    list(GET _parts 1 _bin_name)
    if(EXISTS "${_termux_prefix}/bin/${_bin_name}")
        set(${_var_name} "${_termux_prefix}/bin/${_bin_name}" CACHE FILEPATH "" FORCE)
    endif()
endforeach()

set(_min_sdk "${CMAKE_SYSTEM_VERSION}")
if(ANDROID_PLATFORM MATCHES "android-([0-9]+)")
    set(_min_sdk "${CMAKE_MATCH_1}")
endif()
if(NOT _min_sdk)
    set(_min_sdk "24")
endif()

if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(_target_triple "aarch64-linux-android")
    set(_sysroot_triple "aarch64-linux-android")
elseif(ANDROID_ABI STREQUAL "armeabi-v7a")
    set(_target_triple "armv7a-linux-androideabi")
    set(_sysroot_triple "arm-linux-androideabi")
elseif(ANDROID_ABI STREQUAL "x86_64")
    set(_target_triple "x86_64-linux-android")
    set(_sysroot_triple "x86_64-linux-android")
elseif(ANDROID_ABI STREQUAL "x86")
    set(_target_triple "i686-linux-android")
    set(_sysroot_triple "i686-linux-android")
else()
    message(FATAL_ERROR "termux-toolchain.cmake: unrecognized ANDROID_ABI '${ANDROID_ABI}'")
endif()

set(CMAKE_C_COMPILER_TARGET "${_target_triple}${_min_sdk}")
set(CMAKE_CXX_COMPILER_TARGET "${_target_triple}${_min_sdk}")
set(CMAKE_ASM_COMPILER_TARGET "${_target_triple}${_min_sdk}")

set(CMAKE_SYSROOT "${_ndk_prebuilt}/sysroot" CACHE PATH "" FORCE)

# Termux's clang++ driver emits -lc++_shared even when -static-libstdc++ is passed under -Bstatic.
# Replace -static-libstdc++ with -nostdlib++ and explicit NDK static libc++ archives so C++ links cleanly
# while still allowing -nostdlib++ targets (like libXlorie.so) to remain free of unused libc++ symbols.
set(_ndk_abi_lib_dir "${_ndk_prebuilt}/sysroot/usr/lib/${_sysroot_triple}")
set(_static_cxx_replacement "-nostdlib++ \"${_ndk_abi_lib_dir}/libc++_static.a\" \"${_ndk_abi_lib_dir}/libc++abi.a\"")
string(REPLACE "-static-libstdc++" "${_static_cxx_replacement}" _orig_exe_linker_flags "${_orig_exe_linker_flags}")
string(REPLACE "-static-libstdc++" "${_static_cxx_replacement}" _orig_shared_linker_flags "${_orig_shared_linker_flags}")

set(_res_flag "-resource-dir=${_ndk_clang_resdir}")
if(NOT _orig_c_flags MATCHES "-resource-dir=")
    set(_orig_c_flags "${_orig_c_flags} ${_res_flag}")
endif()
if(NOT _orig_cxx_flags MATCHES "-resource-dir=")
    set(_orig_cxx_flags "${_orig_cxx_flags} ${_res_flag}")
endif()
if(NOT _orig_asm_flags MATCHES "-resource-dir=")
    set(_orig_asm_flags "${_orig_asm_flags} ${_res_flag}")
endif()
if(NOT _orig_exe_linker_flags MATCHES "-resource-dir=")
    set(_orig_exe_linker_flags "${_orig_exe_linker_flags} ${_res_flag}")
endif()
if(NOT _orig_shared_linker_flags MATCHES "-resource-dir=")
    set(_orig_shared_linker_flags "${_orig_shared_linker_flags} ${_res_flag}")
endif()

set(CMAKE_C_FLAGS "${_orig_c_flags}" CACHE STRING "" FORCE)
set(CMAKE_CXX_FLAGS "${_orig_cxx_flags}" CACHE STRING "" FORCE)
set(CMAKE_ASM_FLAGS "${_orig_asm_flags}" CACHE STRING "" FORCE)
set(CMAKE_EXE_LINKER_FLAGS "${_orig_exe_linker_flags}" CACHE STRING "" FORCE)
set(CMAKE_SHARED_LINKER_FLAGS "${_orig_shared_linker_flags}" CACHE STRING "" FORCE)
