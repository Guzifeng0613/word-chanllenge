# NDK aarch64 交叉编译工具链（Linux 主机 -> Android arm64-v8a / Termux，Bionic libc）。
# 用法（在 server-cpp/ 目录下）：
#   cmake -S . -B build-termux-ndk \
#     -DCMAKE_TOOLCHAIN_FILE=cmake/ndk-aarch64.cmake \
#     -DCMAKE_BUILD_TYPE=Release
#   cmake --build build-termux-ndk -j4 --target wordcli test_cli_core
#
# 链接口径：libc++ 静态（c++_static）+ 静态 compiler-rt（NDK 默认等价 -static-libgcc）；
# 默认动态链接 Bionic libc/libm/libdl（由 Android/Termux 自带 Bionic 提供）。
# 静态变体（交付口径）：配置时追加 -DCMAKE_EXE_LINKER_FLAGS=-static，把 Bionic
# 静态库一并编入，产物无 interpreter、无 NEEDED，可在 qemu-aarch64 用户态直接加载。

set(ANDROID_NDK /home/user/toolchain/android-sdk/ndk/29.0.13113456
    CACHE PATH "Android NDK root")
set(ANDROID_ABI arm64-v8a CACHE STRING "" FORCE)
set(ANDROID_PLATFORM android-21 CACHE STRING "" FORCE)
set(ANDROID_STL c++_static CACHE STRING "" FORCE)

set(CMAKE_SYSTEM_NAME Android)
set(CMAKE_SYSTEM_VERSION 21)
set(CMAKE_SYSTEM_PROCESSOR aarch64)
set(CMAKE_ANDROID_NDK ${ANDROID_NDK})

set(NDK_TOOLCHAIN ${ANDROID_NDK}/toolchains/llvm/prebuilt/linux-x86_64)
set(NDK_SYSROOT ${NDK_TOOLCHAIN}/sysroot)

set(CMAKE_C_COMPILER   ${NDK_TOOLCHAIN}/bin/aarch64-linux-android21-clang)
set(CMAKE_CXX_COMPILER ${NDK_TOOLCHAIN}/bin/aarch64-linux-android21-clang++)

set(CMAKE_FIND_ROOT_PATH ${NDK_SYSROOT})
set(CMAKE_FIND_ROOT_PATH_MODE_PROGRAM NEVER)
set(CMAKE_FIND_ROOT_PATH_MODE_LIBRARY ONLY)
set(CMAKE_FIND_ROOT_PATH_MODE_INCLUDE ONLY)
set(CMAKE_FIND_ROOT_PATH_MODE_PACKAGE ONLY)

# Bionic 动态 libc/libm/libdl；仅静态 C++ 运行时与编译器运行时。
add_link_options(-static-libgcc)
