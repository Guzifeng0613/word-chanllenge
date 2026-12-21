// CLI 终端 TUI 层：termios raw 模式 + ANSI 真彩 + 离屏帧缓冲 + 行编辑器 + 命令式 REPL。
// 仅依赖 termios / poll / ANSI 转义序列，无外部库；headless（非 tty）环境可降级运行。
#pragma once

#include <functional>
#include <map>
#include <string>
#include <termios.h>
#include <vector>

namespace cli {

// 8-bit RGB 真彩值
struct Color {
  unsigned char r = 0, g = 0, b = 0;
  bool operator==(const Color& o) const { return r == o.r && g == o.g && b == o.b; }
  bool operator!=(const Color& o) const { return !(*this == o); }
};

// 构造 ANSI 真彩转义：前景 / 背景
std::string ansiFg(const Color& c);
std::string ansiBg(const Color& c);

// 事件：Key 命名键/控制键；Text 可打印 UTF-8 文本；Resize 终端尺寸变化；Tick 超时唤醒。
struct Event {
  enum Type { Key, Text, Resize, Tick, Eof };
  enum KeyCode : int {
    None = 0,
    Enter,
    Backspace,
    Delete,
    Home,
    End,
    Left,
    Right,
    Up,
    Down,
    Escape,
    CtrlU,
    CtrlW,
    Tab
  };
  Type type = Tick;
  KeyCode key = None;
  std::string text;        // Text 事件携带的 UTF-8 字节
  int cols = 0, rows = 0;  // Resize 事件
};

class Tui {
public:
  Tui();
  ~Tui();
  Tui(const Tui&) = delete;
  Tui& operator=(const Tui&) = delete;

  // 进入 raw 模式（关闭回显/规范模式，VMIN=0 VTIME=0 非阻塞）；非 tty 时降级，不改动 termios。
  bool init();
  // 恢复原 termios、显示光标；幂等。
  void shutdown();

  // poll(stdin, timeout_ms) 非阻塞取事件；SIGWINCH 优先产出 Resize。
  Event pollEvent(int timeout_ms);

  int cols() const { return cols_; }
  int rows() const { return rows_; }
  bool isTty() const { return tty_; }

  // 离屏帧缓冲：beginFrame 清空缓冲；put 写入内嵌 ANSI 真彩转义的文本；endFrame 差分刷新终端。
  void beginFrame();
  void endFrame();
  void clear();
  void put(int x, int y, const std::string& ansiText);

  // 从 TIOCGWINSZ 刷新行列数。
  void refreshSize();

private:
  struct Cell {
    std::string glyph;  // UTF-8 字形（宽字符占用相邻两个 cell）
    Color fg, bg;
    bool fgSet = false, bgSet = false;
    bool cont = false;  // 宽字符的第二个 cell（续位）
  };
  bool tty_ = false;
  bool inited_ = false;
  termios orig_{};
  int cols_ = 80, rows_ = 24;
  std::vector<Cell> buf_;
  std::vector<Cell> prev_;
  std::string pending_;  // 内核读入但尚未解析完的残留字节

  Event readEvent();
  Event parseEscape(const std::string& seq);
  void ensureBuffer();
};

// 会话 transcript 一行
struct TranscriptLine {
  std::string who;  // "user" / "system"
  std::string text;
};

// 命令式 REPL：命令注册表 + transcript 追加；内置 /help、/quit。
class Repl {
public:
  using Handler = std::function<void(const std::vector<std::string>& args)>;

  Repl();
  void registerCommand(const std::string& name, Handler h, const std::string& help);

  // 提交一行：以 '/' 开头查命令表，未命中回退为未知命令提示；否则作为用户输入追加。
  void submit(const std::string& line);
  void system(const std::string& text);
  const std::vector<TranscriptLine>& lines() const { return lines_; }
  bool quitRequested() const { return quit_; }

private:
  struct Cmd {
    Handler handler;
    std::string help;
  };
  std::map<std::string, Cmd> cmds_;
  std::vector<TranscriptLine> lines_;
  bool quit_ = false;
};

// 底部输入框行编辑器：左右 / Home / End / Backspace / Delete / Ctrl-U / Ctrl-W / 历史上下。
class LineEditor {
public:
  void setPrompt(std::string p) { prompt_ = std::move(p); }
  const std::string& value() const { return buffer_; }

  // 处理事件；回车提交时返回 true（调用方取 value() 交给 Repl::submit）。
  bool handle(const Event& ev);

  // 渲染整行（含 prompt）；光标列由 cursorCol() 给出（按显示宽度计）。
  std::string render() const;
  int cursorCol() const;

  // 提交后入历史并清空。
  void commit();
  void historyPrev();
  void historyNext();

private:
  std::string prompt_ = "› ";
  std::string buffer_;
  std::size_t cursor_ = 0;  // 字节偏移
  std::vector<std::string> history_;
  int histIdx_ = -1;
  std::string draft_;

  std::size_t charLeft() const;
  std::size_t charRight() const;
  void eraseCharBackward();
  void eraseWordBackward();
  int displayWidth() const;
};

}  // namespace cli
