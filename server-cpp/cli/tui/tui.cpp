#include "tui.h"

#include <algorithm>
#include <cctype>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <cwchar>
#include <sstream>

#ifdef _WIN32
  #include <windows.h>
#else
  #include <signal.h>
  #include <sys/ioctl.h>
  #include <termios.h>
  #include <unistd.h>
  #include <poll.h>
  #include <wchar.h>
#endif

namespace cli {

namespace {

#ifndef _WIN32
volatile sig_atomic_t g_winch = 0;
void onWinch(int) { g_winch = 1; }
#endif

int utf8Len(unsigned char c) {
  if (c < 0x80) return 1;
  if ((c & 0xE0) == 0xC0) return 2;
  if ((c & 0xF0) == 0xE0) return 3;
  if ((c & 0xF8) == 0xF0) return 4;
  return 1;
}

std::size_t prevBoundary(const std::string& s, std::size_t pos) {
  if (pos == 0) return 0;
  --pos;
  while (pos > 0 && (static_cast<unsigned char>(s[pos]) & 0xC0) == 0x80) --pos;
  return pos;
}

std::size_t nextBoundary(const std::string& s, std::size_t pos) {
  if (pos >= s.size()) return s.size();
  int l = utf8Len(static_cast<unsigned char>(s[pos]));
  return std::min(s.size(), pos + static_cast<std::size_t>(l));
}

#ifdef _WIN32
// 解码 UTF-8 子串为首码点（非法序列回退为单字节）。
std::uint32_t decodeCp(const std::string& s, std::size_t start, std::size_t end) {
  unsigned char c = static_cast<unsigned char>(s[start]);
  if (c < 0x80) return c;
  int l = utf8Len(c);
  if (start + static_cast<std::size_t>(l) > end) return c;
  std::uint32_t cp = 0;
  if (l == 2) cp = c & 0x1F;
  else if (l == 3) cp = c & 0x0F;
  else cp = c & 0x07;
  for (int k = 1; k < l; ++k) cp = (cp << 6) | (static_cast<unsigned char>(s[start + k]) & 0x3F);
  return cp;
}

// Windows 显示宽度区间表：与 Linux wcwidth（east_asian_width W/F）口径对齐；
// CJK / 全角 / 假名谚文 / emoji 平面 = 2；✔ ✘ › ▀ ▄ 等 BMP 符号 = 1。
int codepointWidth(std::uint32_t cp) {
  auto in = [](std::uint32_t c, std::uint32_t a, std::uint32_t b) { return c >= a && c <= b; };
  if (in(cp, 0x1100, 0x115F)) return 2;   // Hangul Jamo choseong
  if (cp == 0x2329 || cp == 0x232A) return 2;
  if (in(cp, 0x2E80, 0x303E)) return 2;   // CJK 部首补充 / CJK 标点
  if (in(cp, 0x3040, 0x33FF)) return 2;  // 假名 / 谚文音节 / CJK 兼容
  if (in(cp, 0x3400, 0x4DBF)) return 2;  // CJK 扩展 A
  if (in(cp, 0x4E00, 0x9FFF)) return 2;   // CJK 统一表意
  if (in(cp, 0xA000, 0xA4CF)) return 2;   // Yi 音节
  if (in(cp, 0xAC00, 0xD7A3)) return 2;   // Hangul 音节
  if (in(cp, 0xF900, 0xFAFF)) return 2;   // CJK 兼容表意
  if (in(cp, 0xFE30, 0xFE4F)) return 2;   // CJK 兼容形式
  if (in(cp, 0xFF00, 0xFF60)) return 2;   // 全角 ASCII / 半角片假名起始
  if (in(cp, 0xFFE0, 0xFFE6)) return 2;   // 全角符号
  if (in(cp, 0x1F300, 0x1FAFF)) return 2; // emoji / 扩展象形平面
  if (in(cp, 0x20000, 0x2FFFD)) return 2; // CJK 扩展 B–F
  if (in(cp, 0x30000, 0x3FFFD)) return 2; // CJK 扩展 G
  return 1;
}

int glyphWidth(const std::string& s, std::size_t start, std::size_t end) {
  return codepointWidth(decodeCp(s, start, end));
}
#else
int glyphWidth(const std::string& s, std::size_t start, std::size_t end) {
  wchar_t wc = 0;
  std::mbstate_t ps = std::mbstate_t();
  std::mbrtowc(&wc, s.c_str() + start, end - start, &ps);
  int w = wcwidth(wc);
  return w > 0 ? w : 1;
}
#endif

#ifdef _WIN32
Tui* g_activeTui = nullptr;
BOOL WINAPI ctrlHandler(DWORD type) {
  if (g_activeTui) g_activeTui->shutdown();  // CTRL_C / CTRL_CLOSE 时恢复控制台
  (void)type;
  return TRUE;
}
#endif

}  // namespace

std::string ansiFg(const Color& c) {
  char buf[32];
  std::snprintf(buf, sizeof(buf), "\x1b[38;2;%d;%d;%dm", c.r, c.g, c.b);
  return std::string(buf);
}

std::string ansiBg(const Color& c) {
  char buf[32];
  std::snprintf(buf, sizeof(buf), "\x1b[48;2;%d;%d;%dm", c.r, c.g, c.b);
  return std::string(buf);
}

// ---------------- Tui ----------------

Tui::Tui() = default;

Tui::~Tui() { shutdown(); }

bool Tui::init() {
#ifdef _WIN32
  hIn_ = GetStdHandle(STD_INPUT_HANDLE);
  hOut_ = GetStdHandle(STD_OUTPUT_HANDLE);
  DWORD inMode = 0, outMode = 0;
  bool inOk = hIn_ != INVALID_HANDLE_VALUE && GetConsoleMode(hIn_, &inMode);
  bool outOk = hOut_ != INVALID_HANDLE_VALUE && GetConsoleMode(hOut_, &outMode);
  tty_ = inOk && outOk;
  refreshSize();

  if (!tty_) {
    inited_ = true;
    return true;  // headless：管道/重定向，不改动控制台模式与代码页
  }

  origInMode_ = inMode;
  origOutMode_ = outMode;
  origInCP_ = GetConsoleCP();
  origOutCP_ = GetConsoleOutputCP();

  // 控制台初始化任一环节失败（代码页 / VT 启用 / 输入模式设置）时，安全回退
  // headless：恢复已改动的模式与代码页，标记非 tty，返回 false 由上层降级，
  // 不得在无效句柄上继续调用控制台 API 导致早期崩溃。
  auto degrade = [&]() -> bool {
    if (hOut_ != INVALID_HANDLE_VALUE) SetConsoleMode(hOut_, origOutMode_);
    if (hIn_ != INVALID_HANDLE_VALUE) SetConsoleMode(hIn_, origInMode_);
    if (origOutCP_ != 0) SetConsoleOutputCP(origOutCP_);
    if (origInCP_ != 0) SetConsoleCP(origInCP_);
    tty_ = false;
    inited_ = true;
    return false;
  };

  SetConsoleOutputCP(CP_UTF8);
  SetConsoleCP(CP_UTF8);

  DWORD newOut = outMode | ENABLE_VIRTUAL_TERMINAL_PROCESSING | ENABLE_PROCESSED_OUTPUT;
  if (!SetConsoleMode(hOut_, newOut)) return degrade();

  DWORD newIn = inMode;
  newIn &= ~(ENABLE_ECHO_INPUT | ENABLE_LINE_INPUT | ENABLE_PROCESSED_INPUT);
  newIn |= ENABLE_WINDOW_INPUT | ENABLE_EXTENDED_FLAGS;
  if (!SetConsoleMode(hIn_, newIn)) return degrade();

  g_activeTui = this;
  SetConsoleCtrlHandler(ctrlHandler, TRUE);
  ctrlHandlerSet_ = true;

  writeOut("\x1b[2J\x1b[H");  // 清屏并回原点
#else
  tty_ = isatty(STDIN_FILENO) != 0 && isatty(STDOUT_FILENO) != 0;
  refreshSize();

  struct sigaction sa;
  std::memset(&sa, 0, sizeof(sa));
  sa.sa_handler = onWinch;
  sigaction(SIGWINCH, &sa, nullptr);

  if (!tty_) {
    inited_ = true;
    return true;  // headless：不改动 termios
  }

  termios raw;
  if (tcgetattr(STDIN_FILENO, &orig_) != 0) return false;
  raw = orig_;
  raw.c_lflag &= ~(ECHO | ICANON);  // 关闭回显与规范模式；保留 ISIG 以支持 Ctrl-C
  raw.c_iflag &= ~(IXON | ICRNL | BRKINT);
  raw.c_oflag &= ~OPOST;
  raw.c_cc[VMIN] = 0;  // 非阻塞：无数据立即返回
  raw.c_cc[VTIME] = 0;
  if (tcsetattr(STDIN_FILENO, TCSANOW, &raw) != 0) return false;

  writeOut("\x1b[2J\x1b[H");  // 清屏并回原点
#endif

  inited_ = true;
  return true;
}

void Tui::shutdown() {
  if (!inited_) return;
#ifdef _WIN32
  if (tty_) {
    if (ctrlHandlerSet_) {
      SetConsoleCtrlHandler(ctrlHandler, FALSE);
      ctrlHandlerSet_ = false;
    }
    g_activeTui = nullptr;
    SetConsoleMode(hIn_, origInMode_);
    SetConsoleMode(hOut_, origOutMode_);
    SetConsoleCP(origInCP_);
    SetConsoleOutputCP(origOutCP_);
    writeOut("\x1b[?25h");  // 恢复光标显示
  }
#else
  if (tty_) {
    tcsetattr(STDIN_FILENO, TCSANOW, &orig_);
    writeOut("\x1b[?25h");  // 恢复光标显示
  }
#endif
  inited_ = false;
}

void Tui::refreshSize() {
#ifdef _WIN32
  if (!tty_) return;
  CONSOLE_SCREEN_BUFFER_INFO info;
  if (GetConsoleScreenBufferInfo(hOut_, &info)) {
    int c = info.srWindow.Right - info.srWindow.Left + 1;
    int r = info.srWindow.Bottom - info.srWindow.Top + 1;
    if (c > 0 && r > 0) {
      cols_ = c;
      rows_ = r;
    }
  }
#else
  struct winsize ws;
  if (ioctl(STDIN_FILENO, TIOCGWINSZ, &ws) == 0 && ws.ws_col > 0 && ws.ws_row > 0) {
    cols_ = ws.ws_col;
    rows_ = ws.ws_row;
  }
#endif
}

void Tui::ensureBuffer() {
  if (static_cast<int>(buf_.size()) != cols_ * rows_) {
    buf_.assign(cols_ * rows_, Cell{});
    prev_.assign(cols_ * rows_, Cell{});
  }
}

void Tui::clear() {
  ensureBuffer();
  for (auto& c : buf_) {
    c = Cell{};
  }
}

void Tui::beginFrame() { clear(); }

Event Tui::parseEscape(const std::string& seq) {
  Event e;
  e.type = Event::Key;
  // CSI：\x1b[<参数><终态字母>
  if (seq.size() >= 3 && seq[1] == '[') {
    char final = seq.back();
    std::string params = seq.substr(2, seq.size() - 3);
    switch (final) {
      case 'A': e.key = Event::Up; break;
      case 'B': e.key = Event::Down; break;
      case 'C': e.key = Event::Right; break;
      case 'D': e.key = Event::Left; break;
      case 'H': e.key = Event::Home; break;
      case 'F': e.key = Event::End; break;
      case '~':
        if (params == "3") e.key = Event::Delete;
        else e.key = Event::Escape;
        break;
      default: e.key = Event::Escape; break;
    }
  } else {
    e.key = Event::Escape;
  }
  return e;
}

#ifdef _WIN32
void Tui::processKey(const KEY_EVENT_RECORD& k) {
  bool ctrl = (k.dwControlKeyState & (LEFT_CTRL_PRESSED | RIGHT_CTRL_PRESSED)) != 0;
  WORD vk = k.wVirtualKeyCode;
  wchar_t ch = k.uChar.UnicodeChar;

  if (ctrl) {
    switch (vk) {
      case 'U': pending_.push_back('\x15'); return;
      case 'W': pending_.push_back('\x17'); return;
      case 'C': pending_.push_back('\x03'); return;
      case 'D': pending_.push_back('\x04'); return;
      default: break;
    }
  }

  switch (vk) {
    case VK_RETURN: pending_.push_back('\r'); return;
    case VK_BACK: pending_.push_back('\x7f'); return;
    case VK_TAB: pending_.push_back('\t'); return;
    case VK_ESCAPE: pending_.push_back('\x1b'); return;
    case VK_DELETE: pending_.append("\x1b[3~"); return;
    case VK_HOME: pending_.append("\x1b[H"); return;
    case VK_END: pending_.append("\x1b[F"); return;
    case VK_LEFT: pending_.append("\x1b[D"); return;
    case VK_RIGHT: pending_.append("\x1b[C"); return;
    case VK_UP: pending_.append("\x1b[A"); return;
    case VK_DOWN: pending_.append("\x1b[B"); return;
    default: break;
  }

  if (ch != 0) {
    if (ch == 0x03 || ch == 0x04) { pending_.push_back(static_cast<char>(ch)); return; }
    char utf8[4];
    int len = WideCharToMultiByte(CP_UTF8, 0, &ch, 1, utf8, sizeof(utf8), nullptr, nullptr);
    if (len > 0) pending_.append(utf8, static_cast<std::size_t>(len));
  }
}
#endif

Event Tui::readEvent() {
#ifdef _WIN32
  if (!tty_) {
    char buf[512];
    DWORD rd = 0;
    BOOL ok = ReadFile(hIn_, buf, sizeof(buf), &rd, nullptr);
    if (!ok || rd == 0) {
      if (pending_.empty()) return Event{Event::Eof, Event::None, "", 0, 0};
      return drainPending();
    }
    pending_.append(buf, static_cast<std::size_t>(rd));
    return drainPending();
  }

  // ReadConsoleInputW 仅在有效控制台句柄下调用；句柄无效时按 Eof / 残留处理。
  if (hIn_ == INVALID_HANDLE_VALUE) {
    if (pending_.empty()) return Event{Event::Eof, Event::None, "", 0, 0};
    return drainPending();
  }
  INPUT_RECORD recs[64];
  DWORD n = 0;
  if (!PeekConsoleInputW(hIn_, recs, 64, &n) || n == 0) return drainPending();
  ReadConsoleInputW(hIn_, recs, n, &n);
  for (DWORD i = 0; i < n; ++i) {
    if (recs[i].EventType != KEY_EVENT) continue;
    const KEY_EVENT_RECORD& k = recs[i].Event.KeyEvent;
    if (!k.bKeyDown) continue;
    processKey(k);
  }
  return drainPending();
#else
  char buf[512];
  ssize_t n = read(STDIN_FILENO, buf, sizeof(buf));
  if (n > 0) pending_.append(buf, static_cast<std::size_t>(n));
  if (n < 0) return Event{Event::Tick, Event::None, "", 0, 0};
  if (n == 0 && pending_.empty()) return Event{Event::Eof, Event::None, "", 0, 0};
  return drainPending();
#endif
}

Event Tui::drainPending() {
  while (!pending_.empty()) {
    unsigned char c = static_cast<unsigned char>(pending_[0]);

    if (c == '\x1b') {
      // CSI 序列：等齐到终态字节；不完整则保留残留，下一帧再解析。
      if (pending_.size() >= 3 && pending_[1] == '[') {
        std::size_t j = 2;
        while (j < pending_.size() && !(pending_[j] >= '@' && pending_[j] <= '~')) ++j;
        if (j == pending_.size()) return Event{Event::Tick, Event::None, "", 0, 0};
        std::string seq = pending_.substr(0, j + 1);
        pending_.erase(0, j + 1);
        return parseEscape(seq);
      }
#ifdef _WIN32
      pending_.erase(0, 1);
      return Event{Event::Key, Event::Escape, "", 0, 0};
#else
      // 孤立 ESC：非阻塞探一次后续字节，避免吞掉紧随的 CSI 首字节。
      pollfd p{STDIN_FILENO, POLLIN, 0};
      poll(&p, 1, 5);
      if (p.revents & POLLIN) {
        char extra[16];
        ssize_t m = read(STDIN_FILENO, extra, sizeof(extra));
        if (m > 0) {
          pending_.append(extra, static_cast<std::size_t>(m));
          continue;
        }
      }
      pending_.erase(0, 1);
      return Event{Event::Key, Event::Escape, "", 0, 0};
#endif
    }

    switch (c) {
      case '\r':
      case '\n': pending_.erase(0, 1); return Event{Event::Key, Event::Enter, "", 0, 0};
      case '\x7f': pending_.erase(0, 1); return Event{Event::Key, Event::Backspace, "", 0, 0};
      case '\t': pending_.erase(0, 1); return Event{Event::Key, Event::Tab, "", 0, 0};
      case '\x15': pending_.erase(0, 1); return Event{Event::Key, Event::CtrlU, "", 0, 0};
      case '\x17': pending_.erase(0, 1); return Event{Event::Key, Event::CtrlW, "", 0, 0};
      case '\x03':
#ifdef _WIN32
        pending_.erase(0, 1); return Event{Event::Eof, Event::None, "", 0, 0};
#else
        pending_.erase(0, 1); return Event{Event::Key, Event::Escape, "", 0, 0};
#endif
#ifdef _WIN32
      case '\x04': pending_.erase(0, 1); return Event{Event::Eof, Event::None, "", 0, 0};
#endif
      default: break;
    }

    int l = utf8Len(c);
    if (l > 1 && pending_.size() < static_cast<std::size_t>(l)) {
      return Event{Event::Tick, Event::None, "", 0, 0};  // 多字节残包，等齐
    }
    Event e;
    e.type = Event::Text;
    e.key = Event::None;
    e.text = pending_.substr(0, static_cast<std::size_t>(l));
    pending_.erase(0, static_cast<std::size_t>(l));
    return e;
  }
  return Event{Event::Tick, Event::None, "", 0, 0};
}

Event Tui::pollEvent(int timeout_ms) {
#ifdef _WIN32
  // 无 SIGWINCH：每次轮询控制台窗口尺寸，变化发 Resize。
  if (tty_) {
    int oc = cols_, or_ = rows_;
    refreshSize();
    if (cols_ != oc || rows_ != or_) {
      Event e;
      e.type = Event::Resize;
      e.cols = cols_;
      e.rows = rows_;
      return e;
    }
  }
  if (!pending_.empty()) return readEvent();
  if (hIn_ == INVALID_HANDLE_VALUE) return Event{Event::Tick, Event::None, "", 0, 0};
  if (WaitForSingleObject(hIn_, static_cast<DWORD>(timeout_ms)) != WAIT_OBJECT_0) {
    return Event{Event::Tick, Event::None, "", 0, 0};
  }
  return readEvent();
#else
  if (g_winch) {
    g_winch = 0;
    refreshSize();
    Event e;
    e.type = Event::Resize;
    e.cols = cols_;
    e.rows = rows_;
    return e;
  }
  if (!pending_.empty()) return readEvent();  // 先消化上一轮残留字节
  pollfd p{STDIN_FILENO, POLLIN, 0};
  int r = poll(&p, 1, timeout_ms);
  if (r <= 0) return Event{Event::Tick, Event::None, "", 0, 0};
  return readEvent();
#endif
}

void Tui::put(int x, int y, const std::string& ansiText) {
  ensureBuffer();
  if (y < 0 || y >= rows_ || x < 0) return;

  Color fg, bg;
  bool fgSet = false, bgSet = false;
  std::size_t i = 0;
  const std::size_t n = ansiText.size();

  auto writeCell = [&](std::size_t start, std::size_t end) {
    if (x >= cols_) return;
    std::string ch = ansiText.substr(start, end - start);
    int w = glyphWidth(ansiText, start, end);
    Cell& c = buf_[y * cols_ + x];
    c.glyph = ch;
    c.cont = false;
    if (fgSet) { c.fg = fg; c.fgSet = true; }
    if (bgSet) { c.bg = bg; c.bgSet = true; }
    if (w == 2 && x + 1 < cols_) {
      Cell& d = buf_[y * cols_ + x + 1];
      d.glyph.clear();
      d.cont = true;
      d.fgSet = fgSet; d.bgSet = bgSet;
      d.fg = fg; d.bg = bg;
    }
    x += w;
  };

  while (i < n) {
    if (ansiText[i] == '\x1b' && i + 1 < n && ansiText[i + 1] == '[') {
      // CSI 序列：读到终态字节（@~ 范围内的字母/~）
      std::size_t j = i + 2;
      while (j < n && !(ansiText[j] >= '@' && ansiText[j] <= '~')) ++j;
      if (j < n) ++j;
      std::string seq = ansiText.substr(i, j - i);
      // 仅解析 SGR（m 终态）
      if (seq.back() == 'm') {
        std::vector<int> params;
        std::size_t p = 2;
        while (p < seq.size() - 1) {
          std::size_t q = p;
          while (q < seq.size() - 1 && seq[q] != ';') ++q;
          std::string num = seq.substr(p, q - p);
          params.push_back(num.empty() ? 0 : std::atoi(num.c_str()));
          p = q + 1;
        }
        if (params.empty()) params.push_back(0);
        if (params[0] == 0) {
          fgSet = bgSet = false;
        } else if (params[0] == 39) {
          fgSet = false;
        } else if (params[0] == 49) {
          bgSet = false;
        } else if (params[0] == 38 && params.size() >= 5 && params[1] == 2) {
          fg = Color{static_cast<unsigned char>(params[2]),
                     static_cast<unsigned char>(params[3]),
                     static_cast<unsigned char>(params[4])};
          fgSet = true;
        } else if (params[0] == 48 && params.size() >= 5 && params[1] == 2) {
          bg = Color{static_cast<unsigned char>(params[2]),
                     static_cast<unsigned char>(params[3]),
                     static_cast<unsigned char>(params[4])};
          bgSet = true;
        }
      }
      i = j;
      continue;
    }
    unsigned char c = static_cast<unsigned char>(ansiText[i]);
    int l = utf8Len(c);
    if (i + static_cast<std::size_t>(l) > n) l = 1;
    writeCell(i, i + static_cast<std::size_t>(l));
    i += static_cast<std::size_t>(l);
  }
}

void Tui::writeOut(const std::string& s) {
#ifdef _WIN32
  if (tty_ && hOut_ != INVALID_HANDLE_VALUE) {
    DWORD wr = 0;
    WriteConsoleA(hOut_, s.data(), static_cast<DWORD>(s.size()), &wr, nullptr);
  } else {
    std::fwrite(s.data(), 1, s.size(), stdout);
    std::fflush(stdout);
  }
#else
  std::fputs(s.c_str(), stdout);
  std::fflush(stdout);
#endif
}

void Tui::endFrame() {
  if (!tty_) return;  // headless 不向终端写帧
  ensureBuffer();

  std::ostringstream out;
  out << "\x1b[?25l\x1b[H";  // 隐藏光标、回原点

  for (int y = 0; y < rows_; ++y) {
    bool rowChanged = false;
    for (int x = 0; x < cols_; ++x) {
      const Cell& a = buf_[y * cols_ + x];
      const Cell& b = prev_[y * cols_ + x];
      if (a.glyph != b.glyph || a.fgSet != b.fgSet || a.bgSet != b.bgSet ||
          a.cont != b.cont || (a.fgSet && a.fg != b.fg) || (a.bgSet && a.bg != b.bg)) {
        rowChanged = true;
        break;
      }
    }
    if (!rowChanged) continue;

    out << "\x1b[" << (y + 1) << ";1H";
    Color curFg, curBg;
    bool haveFg = false, haveBg = false;
    for (int x = 0; x < cols_; ++x) {
      const Cell& c = buf_[y * cols_ + x];
      if (c.cont) continue;
      if (c.fgSet && (!haveFg || !(c.fg == curFg))) {
        out << ansiFg(c.fg);
        curFg = c.fg; haveFg = true;
      } else if (!c.fgSet && haveFg) {
        out << "\x1b[39m"; haveFg = false;
      }
      if (c.bgSet && (!haveBg || !(c.bg == curBg))) {
        out << ansiBg(c.bg);
        curBg = c.bg; haveBg = true;
      } else if (!c.bgSet && haveBg) {
        out << "\x1b[49m"; haveBg = false;
      }
      out << (c.glyph.empty() ? " " : c.glyph);
    }
  }

  out << "\x1b[?25h";
  writeOut(out.str());
  prev_ = buf_;
}

// ---------------- Repl ----------------

namespace {
std::vector<std::string> splitArgs(const std::string& line) {
  std::vector<std::string> args;
  std::istringstream ss(line);
  std::string a;
  while (ss >> a) args.push_back(a);
  return args;
}
}  // namespace

Repl::Repl() {
  registerCommand("help", [this](const std::vector<std::string>&) {
    std::ostringstream os;
    os << "可用命令：";
    for (const auto& kv : cmds_) {
      os << "\n  /" << kv.first << " —— " << kv.second.help;
    }
    system(os.str());
  }, "显示命令帮助");

  registerCommand("quit", [this](const std::vector<std::string>&) {
    quit_ = true;
  }, "退出 CLI");
}

void Repl::registerCommand(const std::string& name, Handler h, const std::string& help) {
  cmds_[name] = Cmd{std::move(h), help};
}

void Repl::system(const std::string& text) {
  std::size_t start = 0;
  while (true) {
    std::size_t nl = text.find('\n', start);
    lines_.push_back(TranscriptLine{"system", text.substr(start, nl - start)});
    if (nl == std::string::npos) break;
    start = nl + 1;
  }
}

void Repl::submit(const std::string& line) {
  std::string trimmed = line;
  trimmed.erase(0, trimmed.find_first_not_of(" \t"));
  trimmed.erase(trimmed.find_last_not_of(" \t") + 1);
  if (trimmed.empty()) return;

  if (trimmed[0] == '/') {
    std::vector<std::string> args = splitArgs(trimmed);
    std::string name = args.front().substr(1);
    args.erase(args.begin());
    auto it = cmds_.find(name);
    if (it != cmds_.end()) {
      lines_.push_back(TranscriptLine{"user", trimmed});
      it->second.handler(args);
    } else {
      lines_.push_back(TranscriptLine{"user", trimmed});
      system("未知命令：/" + name + "（输入 /help 查看帮助）");
    }
    return;
  }

  lines_.push_back(TranscriptLine{"user", trimmed});
}

// ---------------- LineEditor ----------------

std::size_t LineEditor::charLeft() const { return prevBoundary(buffer_, cursor_); }
std::size_t LineEditor::charRight() const { return nextBoundary(buffer_, cursor_); }

void LineEditor::eraseCharBackward() {
  if (cursor_ == 0) return;
  std::size_t p = charLeft();
  buffer_.erase(p, cursor_ - p);
  cursor_ = p;
}

void LineEditor::eraseWordBackward() {
  // 先跳过空白，再删一段非空白（Ctrl-W 惯例）
  while (cursor_ > 0 && buffer_[cursor_ - 1] == ' ') cursor_--;
  while (cursor_ > 0 && buffer_[cursor_ - 1] != ' ') cursor_--;
  buffer_.erase(cursor_);
}

int LineEditor::displayWidth() const {
  int w = 0;
  std::size_t i = 0;
  while (i < cursor_) {
    std::size_t j = nextBoundary(buffer_, i);
    w += glyphWidth(buffer_, i, j);
    i = j;
  }
  return w;
}

bool LineEditor::handle(const Event& ev) {
  if (ev.type == Event::Text) {
    buffer_.insert(cursor_, ev.text);
    cursor_ += ev.text.size();
    return false;
  }
  if (ev.type != Event::Key) return false;

  switch (ev.key) {
    case Event::Left: cursor_ = charLeft(); return false;
    case Event::Right: cursor_ = charRight(); return false;
    case Event::Home: cursor_ = 0; return false;
    case Event::End: cursor_ = buffer_.size(); return false;
    case Event::Backspace: eraseCharBackward(); return false;
    case Event::Delete: {
      std::size_t nxt = charRight();
      if (nxt < buffer_.size()) buffer_.erase(cursor_, nxt - cursor_);
      return false;
    }
    case Event::CtrlU: buffer_.erase(0, cursor_); cursor_ = 0; return false;
    case Event::CtrlW: eraseWordBackward(); return false;
    case Event::Up: historyPrev(); return false;
    case Event::Down: historyNext(); return false;
    case Event::Enter: commit(); return true;
    default: break;
  }
  return false;
}

std::string LineEditor::render() const { return prompt_ + buffer_; }

int LineEditor::cursorCol() const {
  int pw = 0;
  std::size_t i = 0;
  while (i < prompt_.size()) {
    std::size_t j = nextBoundary(prompt_, i);
    pw += glyphWidth(prompt_, i, j);
    i = j;
  }
  return pw + displayWidth();
}

void LineEditor::commit() {
  if (!buffer_.empty()) history_.push_back(buffer_);
  buffer_.clear();
  cursor_ = 0;
  histIdx_ = -1;
  draft_.clear();
}

void LineEditor::historyPrev() {
  if (history_.empty()) return;
  if (histIdx_ == -1) {
    draft_ = buffer_;
    histIdx_ = static_cast<int>(history_.size()) - 1;
  } else if (histIdx_ > 0) {
    --histIdx_;
  }
  buffer_ = history_[static_cast<std::size_t>(histIdx_)];
  cursor_ = buffer_.size();
}

void LineEditor::historyNext() {
  if (histIdx_ == -1) return;
  ++histIdx_;
  if (histIdx_ >= static_cast<int>(history_.size())) {
    histIdx_ = -1;
    buffer_ = draft_;
  } else {
    buffer_ = history_[static_cast<std::size_t>(histIdx_)];
  }
  cursor_ = buffer_.size();
}

}  // namespace cli
