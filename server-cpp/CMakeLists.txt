cmake_minimum_required(VERSION 3.16)
project(word_dungeon_server CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
if(NOT CMAKE_BUILD_TYPE)
  set(CMAKE_BUILD_TYPE Release)
endif()

# POSIX 专用线程依赖；Windows 后端不链接 pthread。
if(NOT WIN32)
  find_package(Threads REQUIRED)
endif()

# MinGW 静态链接：避免产出依赖 libgcc/libstdc++ 动态 DLL。
if(WIN32 AND MINGW)
  add_link_options(-static -static-libgcc -static-libstdc++)
endif()

# 把 wdcore_static 整库编入目标（静态库未被引用的符号也需保留）。
function(cli_whole_archive target)
  if(MSVC)
    target_link_options(${target} PRIVATE
      "/WHOLEARCHIVE:$<TARGET_FILE:wdcore_static>")
  elseif(MINGW)
    target_link_options(${target} PRIVATE "-Wl,--whole-archive")
    target_link_libraries(${target} PRIVATE wdcore_static)
    target_link_options(${target} PRIVATE "-Wl,--no-whole-archive")
  else()
    target_link_libraries(${target} PRIVATE
      "-Wl,--whole-archive" wdcore_static "-Wl,--no-whole-archive")
  endif()
endfunction()

# ───────────────────────── 旧版 HTTP 服务（POSIX only）─────────────────────────
# 依赖 sqlite3 / pthread，不参与 Windows 移植；Windows 交叉构建跳过本组目标。
if(NOT WIN32)
  # 核心逻辑库（与 Python server/core.py 对齐）
  add_library(wd_core STATIC
    src/pyutil.cpp
    src/config.cpp
    src/rec.cpp
    src/wordbank.cpp
    src/srs.cpp
    src/quiz.cpp
  )
  target_include_directories(wd_core PUBLIC include third_party)

  # HTTP 服务（与 Python server/main.py 对齐）
  add_executable(word_dungeon_server
    src/main.cpp
    src/db.cpp
    src/handlers.cpp
  )
  target_link_libraries(word_dungeon_server PRIVATE wd_core sqlite3 Threads::Threads)

  enable_testing()
  foreach(m wordbank srs quiz)
    add_executable(test_${m} tests/test_${m}.cpp)
    target_link_libraries(test_${m} PRIVATE wd_core Threads::Threads)
    add_test(NAME ${m} COMMAND test_${m} WORKING_DIRECTORY ${CMAKE_CURRENT_SOURCE_DIR})
  endforeach()
endif()

# ───────────────────────── CLI 背单词核心层（复用 v165 冻结核心）─────────────────────────
# v165 冻结静态库 wdcore_static（词库 / SRS / 搜索 / 进度记录）；源文件原样复用，不做修改。
# 非 Android 构建排除 jni_bridge（与 v165/CMakeLists.txt 同一过滤口径）。
set(WD165_SRC
  v165/src/routes_dispatch.cpp
  v165/src/routes_game.cpp
  v165/src/routes_meta.cpp
  v165/src/routes_quiz.cpp
  v165/src/search.cpp
  v165/src/state.cpp
  v165/src/word_bank165.cpp)
add_library(wdcore_static STATIC ${WD165_SRC})
target_include_directories(wdcore_static PUBLIC
  ${CMAKE_CURRENT_SOURCE_DIR}/v165/include
  ${CMAKE_CURRENT_SOURCE_DIR}/third_party)
target_compile_options(wdcore_static PRIVATE -Wall -Wextra -Wno-unused-parameter)

add_library(cli_core STATIC cli/src/core.cpp)
target_include_directories(cli_core PUBLIC
  ${CMAKE_CURRENT_SOURCE_DIR}/cli/include
  ${CMAKE_CURRENT_SOURCE_DIR}/v165/include
  ${CMAKE_CURRENT_SOURCE_DIR}/third_party)
target_compile_options(cli_core PRIVATE -Wall -Wextra -Wno-unused-parameter)

add_executable(test_cli_core cli/tests/test_cli_core.cpp)
target_link_libraries(test_cli_core PRIVATE cli_core)
cli_whole_archive(test_cli_core)
if(NOT WIN32)
  target_link_libraries(test_cli_core PRIVATE Threads::Threads)
endif()
add_test(NAME cli_core COMMAND test_cli_core
  WORKING_DIRECTORY ${CMAKE_CURRENT_SOURCE_DIR})

# ---------------- CLI 前端（TUI + 像素渲染层，不依赖 wd_core） ----------------
add_library(tui STATIC cli/tui/tui.cpp)
target_include_directories(tui PUBLIC cli)
target_compile_options(tui PRIVATE -Wall -Wextra -Wno-unused-parameter)

add_library(pixel STATIC cli/pixel/pixel.cpp)
target_include_directories(pixel PUBLIC cli)
target_compile_options(pixel PRIVATE -Wall -Wextra -Wno-unused-parameter)

add_executable(cli_fe_demo cli/demo/main.cpp)
target_link_libraries(cli_fe_demo PRIVATE tui pixel)
if(NOT WIN32)
  target_link_libraries(cli_fe_demo PRIVATE Threads::Threads)
endif()

# ---------------- CLI 主程序 wordcli（core + tui + pixel 集成） ----------------
# Windows 下 CMake 自动产出 wordcli.exe。
add_executable(wordcli cli/main.cpp)
target_link_libraries(wordcli PRIVATE cli_core tui pixel)
cli_whole_archive(wordcli)
if(NOT WIN32)
  target_link_libraries(wordcli PRIVATE Threads::Threads)
endif()
target_compile_options(wordcli PRIVATE -Wall -Wextra -Wno-unused-parameter)
