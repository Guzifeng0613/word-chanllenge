# CLI 背单词（core + TUI + 像素渲染 + wordcli 主程序）

## 一、核心层（`namespace cli`）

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
## 二、前端（TUI + 像素渲染层）

C++17，Linux/Windows/Android(Termux)，无外部依赖（仅 termios / poll / ANSI 转义）。
显示宽度与 UTF-8 解码为内置实现（区间表 + 自写解码），不依赖 locale / mbrtowc / wcwidth，
POSIX / Windows / Bionic 同一套口径。不依赖背单词 core，
core 由独立模块接入；本目录只提供终端交互壳、命令式 REPL 与像素动画渲染。

## 目录

```
cli/
├── tui/tui.h        TUI 层：Tui / Event / Repl / LineEditor
├── tui/tui.cpp
├── pixel/pixel.h    像素层：Canvas / Sprite / sprites / 动画帧纯函数
├── pixel/pixel.cpp
└── demo/main.cpp    cli_fe_demo：mock transcript + 命令 + idle/答对/答错动画 + 截帧导出
```

## 构建

```bash
cd server-cpp
cmake -S . -B build-fe
cmake --build build-fe -j4
```

产物：静态库 `libtui.a`、`libpixel.a`，可执行文件 `cli_fe_demo`。

## 演示用法

```bash
# 交互（需真实终端）：/help /correct /wrong /idle /status /quit
./build-fe/cli_fe_demo

# headless 截帧凭证（不依赖 tty）：导出 ANSI 文本 + P3 PPM
./build-fe/cli_fe_demo --dump-frames /tmp/fe-frames
./build-fe/cli_fe_demo --dump-frames /tmp/fe-frames --frames 6
```

导出内容：`idle_t##`、`correct_t##`、`wrong_t##` 动画帧，以及
`monster0/1/2`、`check`、`cross`、`spark`、`heart` 精灵图集；`manifest.txt` 列出清单与画布尺寸（16×16 像素）。

## TUI 概要（`cli::`）

- `Tui::init()/shutdown()`：raw 模式（关 ECHO/ICANON，VMIN=0 VTIME=0 非阻塞），退出恢复原 termios；
  非 tty 自动降级，不改 termios。
- `pollEvent(timeout_ms)` → `Event{Key|Text|Resize|Tick|Eof}`；SIGWINCH 产出 `Resize`。
- `beginFrame()/endFrame()/clear()/put(x,y,ansiText)`：离屏缓冲 + 差分刷新；真彩 SGR `38;2;r;g;b` / `48;2;…`。
- `Repl::registerCommand(name, handler, help)`；内置 `/help`、`/quit`；`submit()` 追加 user/system transcript。
- `LineEditor`：左右 / Home / End / Backspace / Delete / Ctrl-U / Ctrl-W / 历史上下；prompt 默认 `› `。

## 像素层概要（`pixel::`）

- `Canvas(w, h)`：半块字符画布，`setPixel(x,y,RGB)`，`toAnsi()`（▀ 上前景 / 下背景，仅下像素用 ▄），`toPpm()`。
- `drawSprite(cv, x, y, sprite, override)`；`sprites::monster(id)/check()/cross()/spark()/heart()`。
- `idleFrame(t)` / `animCorrectFrame(t)` / `animWrongFrame(t)`：纯函数帧，固定 16×16，便于截帧。

## 三、主程序 wordcli（集成 core + tui + pixel）

```bash
cd server-cpp
cmake -S . -B build-cli
cmake --build build-cli -j4
./build-cli/wordcli --data ../android/app/src/main/assets/data --profile ~/.wordcli-profile.json
```

- 交互 REPL（Claude Code 式）：底部输入框 + 会话 transcript + 顶部状态栏；命令
  `/learn`（进入答题会话：出题→输入答案→像素答对/答错动画→下一题）、`/review`（到期复习）、
  `/search <q>`、`/stats`、`/wrong`、`/book <id>`、`/help`、`/quit`。
- 答题会话中直接输入答案文本（选择题输入选项序号或文本，拼写题输入单词）；`/exit` 退出会话回 REPL。
- 像素小怪 idle 呼吸/答对绿闪跳跃/答错红 shake，终端半块真彩渲染。
- 进度存 `--profile` JSON（与 android 存档隔离）；退出自动 save。
- headless/管道：非 tty 自动降级为纯文本 REPL（不发帧转义），便于脚本验收。
