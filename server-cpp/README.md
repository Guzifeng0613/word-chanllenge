# server-cpp — 单词地下城 C++ 后端

对 `server/`（Python FastAPI + SQLite）的 C++17 重写，**API 与数据完全兼容**：
同一套 REST 端点、同一份 `server/data/*.json` 词库、同一个 `word_dungeon.db`（Schema 与迁移一致）。

## 权威语义
`server/core.py` 与 `server/main.py` 是唯一行为规范。C++ 侧逐函数对齐，包括：
- 舍入：Python `round()` 为银行家舍入 → 一律用 `wd::py_round / py_round_int`，禁止 `std::round`。
- JSON：`wd::json = nlohmann::ordered_json`，键插入顺序与 Python dict 一致。
- 随机：`wd::rand01 / rand_index / choice / shuffle / weighted_pick`（thread_local mt19937_64）。
  随机序列不要求与 Python 逐次一致，但分布与结构必须一致。
- 时间：rec/接口内部 due 毫秒；DB 存秒；`graduated` 接口 bool / DB 整数。

## 目录
```
include/            接口契约（common/wordbank 已实现；srs/quiz 头文件为契约）
src/pyutil.cpp      随机、py_round、strip/lower、时间
src/config.cpp      CONFIG 与阶梯常量（逐项转录 core.py）
src/rec.cpp         norm_rec/type_for_word/grade/到期队列/adaptive_tier/quick 记录原语
src/wordbank.cpp    词库加载、查询、干扰项
src/srs.cpp         调度(SM-2/题型阶梯)、theta、伤害、错词本、quick 标记   [cpp/srs 分支]
src/quiz.cpp        draw_question / draw_quick / endless / run_state      [cpp/quiz 分支]
src/db.cpp          SQLite 连接与 Schema 迁移
src/handlers.cpp    13 个 REST 端点 + 认证 + CORS + 错误格式
src/main.cpp        入口（--host/--port/--data/--db）
tests/              模块单测 + diff_test.py（与 Python 参考服务端到端差分）
third_party/        nlohmann/json v3.11.3、cpp-httplib v0.15.3（单头文件）
```

## 构建与测试
```bash
# 单模块（并行开发期）
./build_test.sh wordbank|srs|quiz

# 全量
cmake -S . -B build && cmake --build build -j
ctest --test-dir build --output-on-failure

# 运行（默认 0.0.0.0:8000，数据目录自动探测 ../server/data）
./build/word_dungeon_server --port 8000 --db word_dungeon.db
```

## 并行开发（git worktree）
各模块在独立 worktree/分支开发，仅改自己的 `src/<m>.cpp` 与 `tests/test_<m>.cpp`：
```bash
git worktree add ../word-chanllenge-cpp-srs -b cpp/srs c-master
```
完成后合并回 `c-master` 做全量构建与差分验证。