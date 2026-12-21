#include "pixel.h"

#include <cmath>
#include <cstdio>
#include <sstream>

namespace pixel {

namespace {
const double PI = std::acos(-1.0);
std::string fg(const RGB& c) {
  char buf[32];
  std::snprintf(buf, sizeof(buf), "\x1b[38;2;%d;%d;%dm", c.r, c.g, c.b);
  return std::string(buf);
}
std::string bg(const RGB& c) {
  char buf[32];
  std::snprintf(buf, sizeof(buf), "\x1b[48;2;%d;%d;%dm", c.r, c.g, c.b);
  return std::string(buf);
}
void fill(Canvas& cv, RGB c) {
  for (int y = 0; y < cv.height(); ++y)
    for (int x = 0; x < cv.width(); ++x) cv.setPixel(x, y, c);
}
}  // namespace

// ---------------- Canvas ----------------

Canvas::Canvas(int w, int h) : w_(w) {
  h_ = (h % 2 == 0) ? h : h + 1;
  cells_.assign(static_cast<std::size_t>(w_) * (h_ / 2), Cell{});
}

void Canvas::clear() {
  for (auto& c : cells_) {
    c.top.reset();
    c.bot.reset();
  }
}

void Canvas::setPixel(int x, int y, RGB c) {
  if (x < 0 || x >= w_ || y < 0 || y >= h_) return;
  Cell& cell = cells_[static_cast<std::size_t>(y / 2) * w_ + x];
  if (y % 2 == 0) cell.top = c;
  else cell.bot = c;
}

std::optional<RGB> Canvas::pixel(int x, int y) const {
  if (x < 0 || x >= w_ || y < 0 || y >= h_) return std::nullopt;
  const Cell& cell = cells_[static_cast<std::size_t>(y / 2) * w_ + x];
  return (y % 2 == 0) ? cell.top : cell.bot;
}

std::string Canvas::toAnsi() const {
  std::ostringstream os;
  int rows = h_ / 2;
  for (int r = 0; r < rows; ++r) {
    for (int x = 0; x < w_; ++x) {
      const Cell& c = cells_[static_cast<std::size_t>(r) * w_ + x];
      if (!c.top && !c.bot) {
        os << ' ';
        continue;
      }
      if (c.top && c.bot) {
        os << fg(*c.top) << bg(*c.bot) << "▀";
      } else if (c.top) {
        os << fg(*c.top) << "\x1b[49m▀";
      } else {
        os << fg(*c.bot) << "\x1b[49m▄";
      }
    }
    os << "\x1b[39;49m\n";
  }
  return os.str();
}

std::string Canvas::toPpm() const {
  std::ostringstream os;
  os << "P3\n" << w_ << " " << h_ << "\n255\n";
  for (int y = 0; y < h_; ++y) {
    for (int x = 0; x < w_; ++x) {
      auto p = pixel(x, y);
      if (p) {
        os << static_cast<int>(p->r) << ' ' << static_cast<int>(p->g) << ' '
           << static_cast<int>(p->b) << "  ";
      } else {
        os << "48 48 48  ";
      }
    }
    os << '\n';
  }
  return os.str();
}

// ---------------- Sprite ----------------

std::optional<RGB> Sprite::color(char ch) const {
  if (ch == '.' || ch == ' ') return std::nullopt;
  if (ch >= '1' && ch <= '9') {
    int idx = ch - '1';
    if (idx < static_cast<int>(palette.size())) return palette[idx];
  }
  return std::nullopt;
}

void drawSprite(Canvas& cv, int x, int y, const Sprite& sp,
                const std::vector<RGB>& override) {
  for (int sy = 0; sy < sp.h; ++sy) {
    if (sy >= static_cast<int>(sp.rows.size())) continue;
    const std::string& row = sp.rows[sy];
    for (int sx = 0; sx < sp.w; ++sx) {
      if (sx >= static_cast<int>(row.size())) break;
      char ch = row[sx];
      std::optional<RGB> col;
      if (ch >= '1' && ch <= '9') {
        int idx = ch - '1';
        if (idx < static_cast<int>(override.size())) col = override[idx];
      }
      if (!col) col = sp.color(ch);
      if (col) cv.setPixel(x + sx, y + sy, *col);
    }
  }
}

namespace sprites {

Sprite monster(int id) {
  Sprite sp;
  if (id == 1) {
    sp.rows = {
        "1.....1",
        "11...11",
        ".12221.",
        "1222221",
        "1232321",
        "1222221",
        ".12221.",
    };
    sp.palette = {RGB{74, 32, 110}, RGB{150, 96, 200}, RGB{20, 12, 30}};
  } else if (id == 2) {
    sp.rows = {
        ".11111.",
        "1222221",
        "1232321",
        "1222221",
        "1111111",
        ".1...1.",
        ".......",
    };
    sp.palette = {RGB{24, 60, 110}, RGB{90, 160, 220}, RGB{15, 25, 40}};
  } else {
    sp.rows = {
        "..111..",
        ".12221.",
        "1222221",
        "1232321",
        "1222221",
        ".12221.",
        "..111..",
    };
    sp.palette = {RGB{24, 90, 40}, RGB{90, 200, 110}, RGB{15, 40, 20}};
  }
  sp.w = static_cast<int>(sp.rows[0].size());
  sp.h = static_cast<int>(sp.rows.size());
  return sp;
}

Sprite check() {
  Sprite sp;
  sp.rows = {
      "1....",
      "11...",
      ".11..",
      "..11.",
      "...11",
  };
  sp.palette = {RGB{60, 220, 120}};
  sp.w = 5;
  sp.h = 5;
  return sp;
}

Sprite cross() {
  Sprite sp;
  sp.rows = {
      "1...1",
      ".1.1.",
      "..1..",
      ".1.1.",
      "1...1",
  };
  sp.palette = {RGB{230, 70, 70}};
  sp.w = 5;
  sp.h = 5;
  return sp;
}

Sprite spark() {
  Sprite sp;
  sp.rows = {
      "...1...",
      "...1...",
      "1.1.1.1",
      "..111..",
      "1.1.1.1",
      "...1...",
      "...1...",
  };
  sp.palette = {RGB{255, 220, 90}};
  sp.w = 7;
  sp.h = 7;
  return sp;
}

Sprite heart() {
  Sprite sp;
  sp.rows = {
      ".11.11.",
      "1222221",
      "1222221",
      ".12221.",
      "..121..",
      "...1...",
  };
  sp.palette = {RGB{180, 30, 60}, RGB{235, 90, 120}};
  sp.w = 7;
  sp.h = 6;
  return sp;
}

}  // namespace sprites

// ---------------- 动画帧（纯函数） ----------------

Canvas idleFrame(int t) {
  Canvas cv(16, 16);
  Sprite m = sprites::monster(0);
  int breath = (t % 6 < 3) ? 0 : 1;
  int x = 4, y = 5 + breath;
  drawSprite(cv, x, y, m);
  if (t % 12 == 5 || t % 12 == 6) {
    // 眨眼：把眼睛像素涂成身体色
    cv.setPixel(x + 2, y + 3, m.palette[1]);
    cv.setPixel(x + 4, y + 3, m.palette[1]);
  }
  return cv;
}

Canvas animCorrectFrame(int t) {
  Canvas cv(16, 16);
  if (t < 6) {
    int g = 180 - t * 22;
    fill(cv, RGB{30, static_cast<unsigned char>(g > 60 ? g : 60), 70});
  }
  double prog = t < 6 ? static_cast<double>(t) / 6.0 : 1.0;
  int dy = static_cast<int>(std::round(-3.0 * std::sin(PI * prog)));
  Sprite m = sprites::monster(0);
  drawSprite(cv, 4, 5 + dy, m);
  if (t >= 3) drawSprite(cv, 5, 5 + dy, sprites::check());
  if (t >= 2) drawSprite(cv, 1, 1, sprites::spark());
  if (t >= 4) {
    drawSprite(cv, 11, 1, sprites::spark());
    drawSprite(cv, 1, 10, sprites::spark());
  }
  if (t >= 6) drawSprite(cv, 11, 10, sprites::spark());
  return cv;
}

Canvas animWrongFrame(int t) {
  Canvas cv(16, 16);
  if (t < 6) {
    int r = 200 - t * 22;
    fill(cv, RGB{static_cast<unsigned char>(r > 70 ? r : 70), 30, 40});
  }
  int dx = t < 6 ? (t % 2 ? 1 : -1) : 0;
  Sprite m = sprites::monster(1);
  drawSprite(cv, 4 + dx, 5, m);
  if (t >= 2) drawSprite(cv, 5 + dx, 5, sprites::cross());
  return cv;
}

}  // namespace pixel
