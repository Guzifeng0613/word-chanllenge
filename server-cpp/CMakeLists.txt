cmake_minimum_required(VERSION 3.16)
project(word_dungeon_server CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
if(NOT CMAKE_BUILD_TYPE)
  set(CMAKE_BUILD_TYPE Release)
endif()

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
target_link_libraries(word_dungeon_server PRIVATE wd_core sqlite3 pthread)

enable_testing()
foreach(m wordbank srs quiz)
  add_executable(test_${m} tests/test_${m}.cpp)
  target_link_libraries(test_${m} PRIVATE wd_core pthread)
  add_test(NAME ${m} COMMAND test_${m} WORKING_DIRECTORY ${CMAKE_CURRENT_SOURCE_DIR})
endforeach()

# ---------------- CLI 前端（TUI + 像素渲染层，不依赖 wd_core） ----------------
add_library(tui STATIC cli/tui/tui.cpp)
target_include_directories(tui PUBLIC cli)
target_compile_options(tui PRIVATE -Wall -Wextra -Wno-unused-parameter)

add_library(pixel STATIC cli/pixel/pixel.cpp)
target_include_directories(pixel PUBLIC cli)
target_compile_options(pixel PRIVATE -Wall -Wextra -Wno-unused-parameter)

add_executable(cli_fe_demo cli/demo/main.cpp)
target_link_libraries(cli_fe_demo PRIVATE tui pixel pthread)
