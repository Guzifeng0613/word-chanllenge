# cli — CLI 前端（TUI + 像素渲染层）

C++17，Linux，无外部依赖（仅 termios / poll / ANSI 转义 / wcwidth）。不依赖背单词 core，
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
