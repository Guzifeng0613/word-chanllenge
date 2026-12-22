# wordcli —— Android / Termux (aarch64) 运行说明

wordcli 是 CLI 背单词程序（core 背单词 + TUI/REPL + 像素动画）。本目录产物为
**arm64-v8a（AArch64）Android/Termux 版**，基于 NDK 29 交叉编译，对接 Bionic libc。

## 一、目录内容

```
wordcli-termux-deliverable/
├── wordcli                       # AArch64 ELF 可执行文件（Bionic 动态链接）
├── data/
│   ├── wordbooks.json             # 词库（8920 词）
│   └── confuse-groups.json         # 易混词组
└── README-Termux.md               # 本说明
```

## 二、链接与运行时依赖说明

- 架构：`aarch64`（ARM64），PIE 可执行文件，动态加载器 `/system/bin/linker64`。
- 动态依赖仅 Android 系统 Bionic：`libc.so`、`libm.so`、`libdl.so`；
  C++ 运行时（libc++）与编译器运行时（compiler-rt）**静态链接**，不需要随包附带
  `libc++_shared.so` 或 libgcc。
- 不依赖 sqlite3、pthread 外部库（pthread 已在 Bionic libc 内），无需在 Termux 额外
  安装运行时库。
- 终端能力：termios / poll / SIGWINCH / ANSI 真彩转义；非 TTY（管道、重定向）自动
  降级为纯文本 headless 模式。
- 字符显示宽度与 UTF-8 解码为**内置实现**（区间表 + 自写解码），不依赖
  `setlocale` / `mbrtowc` / `wcwidth` 的 locale 行为；CJK、全角、emoji 平面按 2 列，
  `✔ ✘ › ▀ ▄` 等 BMP 符号按 1 列，POSIX / Windows / Android 同一套口径。

## 三、在 Termux 上运行（预编译二进制）

### 1. 安装 Termux

建议从 F-Droid 安装 Termux（Play Store 版本已停止更新）。首次启动后：

```sh
pkg update
```

本程序只使用系统 Bionic，通常**无需额外安装运行时库**。

### 2. 传入文件

把本目录的 `wordcli` 与 `data/` 一起放到 Termux 内同一目录，例如 `~/wordcli/`：

```
~/wordcli/
├── wordcli
└── data/
    ├── wordbooks.json
    └── confuse-groups.json
```

可通过 `termux-setup-storage` 读取共享存储、`scp`、或 Termux 剪贴板/编辑器中转。

### 3. 赋权并启动

```sh
cd ~/wordcli
chmod +x wordcli
./wordcli --data ./data --profile ./profile.json
```

- `--data <目录>`：词库目录（内含 `wordbooks.json`、`confuse-groups.json`）。
- `--profile <文件>`：进度存档 JSON 路径；缺省为 `$HOME/.wordcli-profile.json`。
  Termux 下 `HOME` 已设置，一般可省略 `--profile`。

### 4. 交互命令（TUI 模式）

| 命令 | 作用 |
| --- | --- |
| `/learn` | 开始答题会话 |
| `/review` | 到期复习会话 |
| `/exit` | 退出答题会话（不退出程序） |
| `/search <词>` | 搜索词库 |
| `/stats` | 学习统计 |
| `/wrong` | 错词本 |
| `/book <id>` | 切换词书 |
| `/help` | 显示命令帮助 |
| `/quit` | 退出程序 |

答题时输入选项序号或选项文本；拼写题输入单词。Ctrl-C 可中断，退出时恢复终端模式。

### 5. Headless（管道 / 脚本）用法

标准输入非 TTY 时自动进入纯文本 REPL，便于脚本验收：

```sh
printf '/stats\n/search apple\n/quit\n' | ./wordcli --data ./data --profile /tmp/p.json
```

### 6. 手机端自查清单

运行后可逐项确认：

1. `/stats`：输出 `词书=全部 总=8920 …`，无报错；
2. `/search apple`：返回 `apple`、`Appleton`、`pineapple` 三条；
3. `/learn`：出现题目与四个选项，输入 `1` 作答后给出 `✔ 正确` / `✘ 错误`；
4. `/quit`：正常退出并打印 `bye`，终端回显/规范模式恢复正常（无乱码残留）。

## 四、从源码构建（备选，Termux 原生）

在 Termux 内安装编译工具链并直接构建：

```sh
pkg install git clang cmake make
git clone <仓库地址>
cd 单词仓库/server-cpp
sh build-termux.sh
```

`build-termux.sh` 会在缺少 `clang++` / `cmake` 时提示并执行
`pkg install clang cmake make`，随后：

```sh
cmake -S . -B build-termux -DCMAKE_BUILD_TYPE=Release
cmake --build build-termux -j4 --target wordcli test_cli_core
```

产物：`build-termux/wordcli`、`build-termux/test_cli_core`。
运行核心断言：`./build-termux/test_cli_core`（应输出 `111 checks, 0 failures`）。

## 五、NDK 交叉编译说明（开发机）

工具链：`server-cpp/cmake/ndk-aarch64.cmake`（NDK 29.0.13113456，
`aarch64-linux-android21`，`ANDROID_STL=c++_static`，静态编译器运行时）。

```sh
cd server-cpp
cmake -S . -B build-termux-ndk \
  -DCMAKE_TOOLCHAIN_FILE=cmake/ndk-aarch64.cmake \
  -DCMAKE_BUILD_TYPE=Release
cmake --build build-termux-ndk -j4 --target wordcli test_cli_core
```

产物为动态链接 Bionic 的 AArch64 ELF（interpreter `/system/bin/linker64`）。

## 六、验证范围与局限

- 本次交付**未接入真机 Termux 环境**。开发机验证情况：
  - **AArch64（Android/NDK）**：NDK 29 交叉编译，`test_cli_core` 在 `qemu-aarch64`
    用户态下 **111 checks, 0 failures**；`wordcli` headless 管道冒烟
    （`/stats` `/learn` `1` `/search apple` `/quit`）退出码 0，输出与 Linux/Windows 一致。
    - 说明：随包 `wordcli` 为**动态链接 Bionic** 的产物，其加载器为设备侧
      `/system/bin/linker64`；NDK sysroot 不附带该 guest 动态链接器，qemu-user 无法
      直接加载动态 ELF。aarch64 冒烟使用同源码的**静态验证构建**（Bionic 静态库）在
      qemu 用户态运行，逻辑与随包动态二进制一致。
  - **Linux（glibc）**：独立构建目录重编 `test_cli_core` 111 checks, 0 failures；
    headless 管道与 PTY 冒烟通过（真彩前景/背景、半块字符、搜索结果、退出后恢复
    ECHO/ICANON、光标显示）。
  - **Windows（MinGW-w64）**：重编 `wordcli.exe` / `test_cli_core.exe`，
    `wine64` 下 `test_cli_core` 111 checks, 0 failures，headless 冒烟退出码 0。
- 真机首次运行若遇权限/路径问题，请确认 `wordcli` 已 `chmod +x`、`--data` 指向包含
  两个 JSON 的目录；如 Termux 架构非 arm64（如 32 位设备），本二进制不适用。
