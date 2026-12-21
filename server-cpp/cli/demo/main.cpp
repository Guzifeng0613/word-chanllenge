// cli_fe_demo：CLI 前端独立演示（不依赖 core）。
// 交互模式：命令式 REPL + 像素小怪 idle / 答对 / 答错动画；
// headless 模式：--dump-frames <dir> 导出关键帧 ANSI + PPM 截帧凭证。
#include "pixel/pixel.h"
#include "tui/tui.h"

#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <sstream>
#include <string>
#include <vector>

namespace fs = std::filesystem;
using cli::Color;
using cli::Event;
using cli::Repl;
using cli::Tui;
using cli::LineEditor;

namespace {

constexpr int kAnimFrames = 12;

enum class Mode { Idle, Correct, Wrong };

pixel::Canvas frameFor(Mode mode, int t) {
  switch (mode) {
    case Mode::Correct: return pixel::animCorrectFrame(t);
    case Mode::Wrong: return pixel::animWrongFrame(t);
    case Mode::Idle:
    default: return pixel::idleFrame(t);
  }
}

void drawCanvas(Tui& tui, int x, int y, const pixel::Canvas& cv) {
  std::string ansi = cv.toAnsi();
  std::size_t start = 0;
  int row = 0;
  while (start < ansi.size()) {
    std::size_t nl = ansi.find('\n', start);
    std::string line = ansi.substr(start, nl - start);
    tui.put(x, y + row, line);
    ++row;
    if (nl == std::string::npos) break;
    start = nl + 1;
  }
}

std::string pad2(int t) {
  std::ostringstream os;
  os << (t < 10 ? "0" : "") << t;
  return os.str();
}

void saveCanvas(const fs::path& dir, const std::string& tag, int t,
                const pixel::Canvas& cv, std::ofstream& manifest) {
  fs::path base = dir / (tag + "_t" + pad2(t));
  std::ofstream a(base.string() + ".ansi");
  a << cv.toAnsi();
  std::ofstream p(base.string() + ".ppm");
  p << cv.toPpm();
  manifest << base.filename().string() << ".ansi / .ppm  " << cv.width() << "x"
           << cv.height() << "\n";
}

void dumpFrames(const std::string& dir, int n) {
  fs::path root(dir);
  fs::create_directories(root);
  std::ofstream manifest(root / "manifest.txt");
  manifest << "cli_fe_demo 截帧凭证（canvas 16x16 像素，半块字符 ANSI + P3 PPM）\n";

  for (int t = 0; t < 12; t += 2) saveCanvas(root, "idle", t, pixel::idleFrame(t), manifest);
  for (int t = 0; t < n; ++t)
    saveCanvas(root, "correct", t, pixel::animCorrectFrame(t), manifest);
  for (int t = 0; t < n; ++t)
    saveCanvas(root, "wrong", t, pixel::animWrongFrame(t), manifest);

  // 内置精灵图集：绘制到 16x16 画布居中
  struct SpriteEntry {
    std::string tag;
    pixel::Sprite sp;
  };
  std::vector<SpriteEntry> sheets = {
      {"monster0", pixel::sprites::monster(0)},
      {"monster1", pixel::sprites::monster(1)},
      {"monster2", pixel::sprites::monster(2)},
      {"check", pixel::sprites::check()},
      {"cross", pixel::sprites::cross()},
      {"spark", pixel::sprites::spark()},
      {"heart", pixel::sprites::heart()},
  };
  for (const auto& e : sheets) {
    pixel::Canvas cv(16, 16);
    int x = (16 - e.sp.w) / 2;
    int y = (16 - e.sp.h) / 2;
    pixel::drawSprite(cv, x, y, e.sp);
    saveCanvas(root, e.tag, 0, cv, manifest);
  }
  std::cout << "frames dumped to " << dir << "\n";
}

void runInteractive() {
  Repl repl;
  LineEditor editor;
  editor.setPrompt("› ");

  repl.system("欢迎使用单词地下城 CLI 前端演示（core 由后续模块接入，本演示不含背单词业务）。");
  repl.system("命令：/correct 答对动画 · /wrong 答错动画 · /idle 待机动画 · /status 状态栏 · /help · /quit");

  Mode mode = Mode::Idle;
  int frame = 0;

  repl.registerCommand("correct",
                       [&](const std::vector<std::string>&) {
                         mode = Mode::Correct;
                         frame = 0;
                         repl.system("[ok] 答对：经验 +1，小怪跳起，星火花扩散。");
                       },
                       "演示答对动画");
  repl.registerCommand("wrong",
                       [&](const std::vector<std::string>&) {
                         mode = Mode::Wrong;
                         frame = 0;
                         repl.system("[x] 答错：记入错词本，再记一次。");
                       },
                       "演示答错动画");
  repl.registerCommand("idle", [&](const std::vector<std::string>&) { mode = Mode::Idle; frame = 0; },
                       "回到待机动画");
  repl.registerCommand("status",
                       [&](const std::vector<std::string>&) {
                         repl.system("状态栏占位：book 12 | theta 3.2 | due 5");
                       },
                       "显示状态栏占位信息");

  Tui tui;
  if (!tui.init()) {
    std::cerr << "tui init failed\n";
    return;
  }

  const Color kUser{120, 200, 255};
  const Color kSystem{140, 230, 160};
  const Color kStatus{220, 200, 120};

  const bool plain = !tui.isTty();  // 非 tty：纯文本行模式，不发帧/光标转义
  std::size_t printed = 0;
  auto printNewLines = [&]() {
    const auto& ls = repl.lines();
    for (std::size_t i = printed; i < ls.size(); ++i) {
      std::cout << (ls[i].who == "user" ? "› " : "• ") << ls[i].text << "\n";
    }
    printed = ls.size();
    std::cout.flush();
  };
  printNewLines();

  while (!repl.quitRequested()) {
    Event ev = tui.pollEvent(plain ? 200 : 50);  // ~20fps tick
    if (ev.type == Event::Eof) break;
    if (ev.type == Event::Resize) continue;

    if (ev.type == Event::Tick) {
      ++frame;
      if ((mode == Mode::Correct || mode == Mode::Wrong) && frame >= kAnimFrames) {
        mode = Mode::Idle;
        frame = 0;
      }
    }

    if (ev.type == Event::Key || ev.type == Event::Text) {
      std::string line = editor.value();
      if (editor.handle(ev)) repl.submit(line);
    }

    if (plain) {
      printNewLines();
      continue;
    }

    tui.beginFrame();

    // 顶部状态栏（book / theta / due 占位）
    std::ostringstream status;
    status << " book 12 | theta 3.2 | due 5 ";
    tui.put(0, 0, cli::ansiFg(kStatus) + status.str() + "\x1b[39m");

    // 中部 transcript 滚动区
    int spriteRows = 8;
    int transcriptRows = tui.rows() - 1 - spriteRows - 1;
    if (transcriptRows < 1) transcriptRows = 1;
    const auto& lines = repl.lines();
    std::size_t start = lines.size() > static_cast<std::size_t>(transcriptRows)
                            ? lines.size() - transcriptRows
                            : 0;
    for (std::size_t i = start; i < lines.size(); ++i) {
      int y = 1 + static_cast<int>(i - start);
      const auto& ln = lines[i];
      const Color& c = ln.who == "user" ? kUser : kSystem;
      std::ostringstream row;
      row << (ln.who == "user" ? "› " : "• ") << ln.text;
      tui.put(0, y, cli::ansiFg(c) + row.str() + "\x1b[39m");
    }

    // 像素动画区
    pixel::Canvas cv = frameFor(mode, frame);
    drawCanvas(tui, 2, tui.rows() - 1 - spriteRows, cv);

    // 底部输入框
    int ey = tui.rows() - 1;
    tui.put(0, ey, editor.render());
    tui.endFrame();

    // 定位光标到输入框
    std::cout << "\x1b[" << (ey + 1) << ";" << (editor.cursorCol() + 1) << "H" << std::flush;
  }

  tui.shutdown();
}

}  // namespace

int main(int argc, char** argv) {
  std::string dumpDir;
  int frames = kAnimFrames;
  for (int i = 1; i < argc; ++i) {
    std::string a = argv[i];
    if (a == "--dump-frames" && i + 1 < argc) {
      dumpDir = argv[++i];
    } else if (a == "--frames" && i + 1 < argc) {
      frames = std::atoi(argv[++i]);
    }
  }

  if (!dumpDir.empty()) {
    dumpFrames(dumpDir, frames);
    return 0;
  }
  runInteractive();
  return 0;
}
