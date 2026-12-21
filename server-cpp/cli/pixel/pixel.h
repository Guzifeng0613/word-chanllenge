// 终端像素渲染层：半块字符（▀ 上像素前景 / 下像素背景）真彩画布 + 内置像素精灵 + 纯函数动画帧。
// 无外部依赖；帧函数为纯函数，便于 headless 截帧凭证。
#pragma once

#include <optional>
#include <string>
#include <vector>

namespace pixel {

struct RGB {
  unsigned char r = 0, g = 0, b = 0;
};

// 像素画布：宽 w 列、高 h 像素行（内部按 2 像素一行 cell 补齐偶数）。
class Canvas {
public:
  Canvas(int w, int h);
  int width() const { return w_; }
  int height() const { return h_; }

  void setPixel(int x, int y, RGB c);
  std::optional<RGB> pixel(int x, int y) const;
  void clear();

  // 终端 ANSI 真彩：上半像素 ▀（前景）、下半像素（背景）；仅下半像素时用 ▄。
  std::string toAnsi() const;
  // P3 明文 PPM；透明像素输出深灰 (48,48,48)。
  std::string toPpm() const;

private:
  struct Cell {
    std::optional<RGB> top;
    std::optional<RGB> bot;
  };
  int w_, h_;
  std::vector<Cell> cells_;
};

// 像素精灵：rows 位图，'.' 透明；'1'..'9' 对应 palette[0..8]。
struct Sprite {
  int w = 0, h = 0;
  std::vector<std::string> rows;
  std::vector<RGB> palette;
  std::optional<RGB> color(char ch) const;
};

namespace sprites {
Sprite monster(int id);  // 0 绿史莱姆 / 1 紫角怪 / 2 蓝机器人
Sprite check();
Sprite cross();
Sprite spark();
Sprite heart();
}  // namespace sprites

// 在画布 (x,y) 左上角绘制精灵；override 非空时覆盖精灵调色板。
void drawSprite(Canvas& cv, int x, int y, const Sprite& sp,
                const std::vector<RGB>& override = {});

// 纯函数动画帧：t 为帧序号；固定 16×16 像素画布。
Canvas idleFrame(int t);          // 待机动：呼吸 / 眨眼
Canvas animCorrectFrame(int t);   // 答对：绿色闪光 + 跳跃 + 星火花扩散 + 对勾
Canvas animWrongFrame(int t);     // 答错：红色抖动 + 叉号

}  // namespace pixel
