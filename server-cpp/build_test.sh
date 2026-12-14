#!/usr/bin/env bash
# 单模块快速构建+运行测试（并行开发期使用，不必等全量 CMake）。
# 用法：cd server-cpp && ./build_test.sh srs|quiz|wordbank
set -euo pipefail
cd "$(dirname "$0")"
m="${1:?usage: build_test.sh srs|quiz|wordbank}"
srcs=(src/pyutil.cpp src/config.cpp src/rec.cpp src/wordbank.cpp)
if [ "$m" != wordbank ]; then srcs+=("src/$m.cpp"); fi
mkdir -p .build
g++ -std=c++17 -O1 -g -Wall -Iinclude -Ithird_party \
  "tests/test_$m.cpp" "${srcs[@]}" -o ".build/test_$m" -pthread
"./.build/test_$m"