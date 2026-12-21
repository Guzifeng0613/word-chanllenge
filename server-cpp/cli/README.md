# CLI 背单词核心层（`namespace cli`）

仅保留背单词能力：词库 / 组卷 / 答题 / SRS 复习 / 错词 / 搜索 / 统计。
**不包含** XP、商店、卡牌、祭坛、伤害、连击等任何游戏玩法。

核心层复用 `server-cpp/v165` 冻结静态库（`wdcore_static`），不修改任何 v165 源文件，与 `android/` 存档完全隔离。

## 目录

| 文件 | 说明 |
| --- | --- |
| `include/cli/core.h` | 冻结对外 API（`Question` / `AnswerResult` / `Stats` / `Core`） |
| `src/core.cpp` | 核心实现 |
| `tests/test_cli_core.cpp` | 五类测试：SRS 差分、持久化 round-trip、四题型判定、搜索一致、due/review/wrong |

## 冻结 API 摘要

- `bool load(wordbooks, groups, profilePath)`：加载词库 JSON 与私有档案；档案不存在则初始化新档。
- `void save()`：原子落盘（临时文件 + rename）。
- `Question draw()`：SRS 到期（学习期 + 已毕业）优先，不足补新词；按当前 book；题型由 `srs::typeForWord(rec)` 决定。
- `AnswerResult submit(q, userAnswer)`：判定 + `srs::schedule(rec, correct, fast=false, now)` + `srs::updateTheta`，写回进度并累计当日统计。spell 大小写不敏感、去首尾空白；其余题型比对选项文本。
- `std::vector<std::string> reviewDue()`：当前到期待复习词（限当前 book）。
- `std::vector<wd165::srs::WrongRow> wrong()`：错词本。
- `std::string searchJson(q, limit)`：直接复用 `wd165::searchWords`，返回 JSON 字符串。
- `Stats stats()` / `setBook(book)` / `book()`。

题型：`judge | en2cn | cn2en | spell`；`judge/en2cn/cn2en` 选项含正确项，`spell` 选项为空、`answer=目标词`。

## Profile JSON schema（`profilePath`）

```json
{
  "theta": 1.5,
  "book": "cet4",
  "rng_seed": 49039240043848,
  "today_day": 20808,
  "stats": {
    "new_today": 0,
    "correct_today": 0,
    "questions_today": 0
  },
  "progress": [
    {
      "word": "state",
      "rec": {
        "state": "LEARNING",
        "step": 1,
        "graduated": false,
        "stage": 0,
        "lapses": 0,
        "streak": 0,
        "wrong_count": 0,
        "due": 1797832157181,
        "quick_pass": false,
        "wrong_by": {
          "normal": {"judge": 0, "en2cn": 0, "cn2en": 0, "spell": 0},
          "hard":   {"judge": 0, "en2cn": 0, "cn2en": 0, "spell": 0},
          "hell":   {"judge": 0, "en2cn": 0, "cn2en": 0, "spell": 0}
        }
      }
    }
  ]
}
```

- `theta`：能力值（1.0–3.0，三位小数）。
- `book`：当前词书 id（空串＝全词库）。
- `rng_seed`：内部 RNG 种子（`JavaRandom` 内部 48-bit 种子）。
- `today_day`：当日序号（`now_ms / 86400000`）；跨日自动清零当日统计。
- `stats`：当日新词 / 答对数 / 答题总数。
- `progress`：有序进度表，`rec` 字段即 v165 `rec_to_json` 契约。

## 与 v165 冻结核心的复用对应

| CLI 用途 | 复用的 v165 符号 |
| --- | --- |
| 词库加载 / 词条查询 | `WordBank165::parse` / `entry` / `wordsByBook` / `wordStringsByBook` |
| 干扰项构造 | `makeDistractors`（释义干扰）/ `distractorWords`（单词干扰） |
| 题型判定 | `srs::typeForWord` |
| 调度 / 能力值 | `srs::schedule` / `srs::updateTheta` |
| 到期队列 | `srs::dueLearning` / `srs::dueGraduated` |
| 错词本 | `srs::wrongBook`（`WrongRow`） |
| 搜索 | `searchWords`（KMP 子串匹配 + 分级排序） |
| 进度记录 / 序列化 | `WordRec` / `Progress` / `rec_to_json` / `rec_from_json` |
| 随机源 | `JavaRandom` |

## 构建 / 测试

```bash
cd server-cpp
cmake -S . -B build-cli
cmake --build build-cli -j4
./build-cli/test_cli_core
```

词库资产默认位于 `../android/app/src/main/assets/data/`（相对 `server-cpp`）；`load` 由调用方传入绝对/相对路径。
