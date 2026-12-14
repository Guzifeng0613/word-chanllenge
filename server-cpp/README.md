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

## 验证状态（2026-12-14）
- 模块单测：wordbank / srs（162 断言）/ quiz（99 断言）全部通过；srs 另做 768 组、quiz 多组
  随机输入与 Python 参考逐字段对拍一致。
- 端到端差分（`tests/run_diff.sh`）：与真实 FastAPI 参考服务并行运行，**304 项检查全部通过**，
  覆盖 13 端点、认证、23 步确定性答题序列、确定性组卷、到期/错词本/同步/统计、
  422/401/400/404/405 错误格式、CORS 预检，以及 SQLite 行级与 Schema 对比。

## 已知细微差异（不影响客户端正常流量）
- 非法 JSON 请求体的 422 `ctx.error` 文案与字符偏移为近似值（Python json 解析器专属）。
- `the/goodby/dvd` 等无同词性干扰项的词：Python 在 judge“否”分支会抛 IndexError（不可达），
  C++ 防御性回退为 shown=mean/correct=yes；`next_memory` 未知状态 C++ 按 NEW 兜底。
- 响应 `Server` 头为 cpp-httplib（Python 为 uvicorn）；随机序列不与 Python 逐次一致（分布一致）。
- FastAPI 自带的 /docs、/openapi.json 未实现（客户端不使用）。