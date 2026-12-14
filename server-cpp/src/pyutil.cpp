// 公共工具实现：随机 / Python 兼容舍入 / 字符串 / 时间。
#include "common.h"

#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <random>

namespace wd {

namespace {
std::mt19937_64& rng() {
  thread_local std::mt19937_64 gen(std::random_device{}());
  return gen;
}
bool is_ws_ascii(char c) {
  return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\v' || c == '\f';
}
}  // namespace

double rand01() {
  // 53 位精度，[0,1)，与 Python random.random() 同分布
  return static_cast<double>(rng()() >> 11) * (1.0 / 9007199254740992.0);
}

std::size_t rand_index(std::size_t n) {
  std::uniform_int_distribution<std::size_t> d(0, n - 1);
  return d(rng());
}

std::string weighted_pick(const std::vector<std::string>& items,
                          const std::vector<double>& weights) {
  double total = 0;
  for (double w : weights) total += w;
  double r = rand01() * total;
  for (std::size_t i = 0; i < items.size(); ++i) {
    r -= weights[i];
    if (r <= 0) return items[i];
  }
  return items.back();
}

double py_round(double x, int ndigits) {
  if (!std::isfinite(x)) return x;
  // glibc printf 对精确二进制值做正确舍入（默认半偶），与 Python round 一致。
  char buf[512];
  std::snprintf(buf, sizeof buf, "%.*f", ndigits, x);
  return std::strtod(buf, nullptr);
}

long long py_round_int(double x) { return static_cast<long long>(py_round(x, 0)); }

std::string strip(const std::string& s) {
  std::size_t b = 0, e = s.size(), len;
  auto ws_at = [&](std::size_t i, std::size_t& l) -> bool {
    auto c = static_cast<unsigned char>(s[i]);
    if (is_ws_ascii(s[i])) { l = 1; return true; }
    if (c == 0xC2 && i + 1 < s.size() && static_cast<unsigned char>(s[i + 1]) == 0xA0) { l = 2; return true; }
    if (c == 0xE3 && i + 2 < s.size() && static_cast<unsigned char>(s[i + 1]) == 0x80 &&
        static_cast<unsigned char>(s[i + 2]) == 0x80) { l = 3; return true; }
    return false;
  };
  while (b < e && ws_at(b, len)) b += len;
  while (e > b) {
    if (is_ws_ascii(s[e - 1])) { --e; continue; }
    if (e - b >= 2 && static_cast<unsigned char>(s[e - 2]) == 0xC2 &&
        static_cast<unsigned char>(s[e - 1]) == 0xA0) { e -= 2; continue; }
    if (e - b >= 3 && static_cast<unsigned char>(s[e - 3]) == 0xE3 &&
        static_cast<unsigned char>(s[e - 2]) == 0x80 &&
        static_cast<unsigned char>(s[e - 1]) == 0x80) { e -= 3; continue; }
    break;
  }
  return s.substr(b, e - b);
}

std::string lower(const std::string& s) {
  std::string out = s;
  for (char& c : out)
    if (c >= 'A' && c <= 'Z') c = static_cast<char>(c + 32);
  return out;
}

long long now_s() {
  return std::chrono::duration_cast<std::chrono::seconds>(
             std::chrono::system_clock::now().time_since_epoch())
      .count();
}

long long now_ms() {
  return std::chrono::duration_cast<std::chrono::milliseconds>(
             std::chrono::system_clock::now().time_since_epoch())
      .count();
}

}  // namespace wd