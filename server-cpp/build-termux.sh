#!/usr/bin/env sh
# 在 Android Termux 内从源码原生构建 wordcli（aarch64, Bionic libc）。
# 用法（Termux 终端，置于 server-cpp/ 目录）：
#   sh build-termux.sh
# 产物：build-termux/wordcli、build-termux/test_cli_core
set -e
cd "$(dirname "$0")"

# Termux 构建依赖：clang 工具链 + cmake + make。
if ! command -v clang++ >/dev/null 2>&1 || ! command -v cmake >/dev/null 2>&1; then
  echo "[build-termux] 缺少构建依赖，执行: pkg install clang cmake make"
  pkg install -y clang cmake make
fi

BUILD=build-termux
cmake -S . -B "$BUILD" -DCMAKE_BUILD_TYPE=Release
cmake --build "$BUILD" -j4 --target wordcli test_cli_core

echo "[build-termux] 完成：$BUILD/wordcli, $BUILD/test_cli_core"
