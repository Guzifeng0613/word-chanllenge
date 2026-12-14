// V16.5 共享基础：json 别名 + JavaRandom（精确复刻 java.util.Random）+ 数值助手。冻结，勿改。
#pragma once
#include <cstdint>
#include <cmath>
#include <stdexcept>
#include <string>
#include <vector>
#include <algorithm>
#include "../../third_party/nlohmann/json.hpp"

namespace wd165 {
using json = nlohmann::ordered_json;

// java.lang.Math.round(double) = floor(x + 0.5)（半数向上，非银行家）。
inline int64_t java_round(double x) { return (int64_t)std::floor(x + 0.5); }
inline int java_round_int(double x) { return (int)std::floor(x + 0.5); }
// (int) 强转＝向零截断
inline int trunc_int(double x) { return (int)x; }

// 精确复刻 java.util.Random。seed 为内部 48-bit 种子（state.rng_state 直接传它）。
class JavaRandom {
public:
    static constexpr int64_t MULT = 0x5DEECE66DLL;
    static constexpr int64_t ADD = 0xBLL;
    static constexpr int64_t MASK = (1LL << 48) - 1;

    int64_t seed;
    bool haveNextNextGaussian = false;
    double nextNextGaussian = 0.0;

    explicit JavaRandom(int64_t internalSeed) : seed(internalSeed & MASK) {}
    // 由构造种子创建（测试用）：内部 = (ctor ^ MULT) & MASK
    static JavaRandom fromCtorSeed(int64_t ctorSeed) {
        return JavaRandom((ctorSeed ^ MULT) & MASK);
    }
    int64_t internalSeed() const { return seed; }

    int next(int bits) {
        seed = (seed * MULT + ADD) & MASK;
        return (int)(seed >> (48 - bits));   // 算术右移，seed 非负（48-bit）故等价无符号
    }
    int nextInt() { return next(32); }
    int nextInt(int bound) {
        if (bound <= 0) throw std::invalid_argument("bound must be positive");
        if ((bound & -bound) == bound) {     // 2 的幂
            return (int)((bound * (int64_t)next(31)) >> 31);
        }
        int bits, val;
        do {
            bits = next(31);
            val = bits % bound;
        } while (bits - val + (bound - 1) < 0);
        return val;
    }
    int64_t nextLong() { return ((int64_t)next(32) << 32) + (int64_t)next(32); }
    double nextDouble() {
        return (((int64_t)next(26) << 27) + (int64_t)next(27)) * 0x1.0p-53;
    }
    bool nextBoolean() { return next(1) != 0; }
    float nextFloat() { return next(24) / (float)(1 << 24); }
    double nextGaussian() {
        if (haveNextNextGaussian) { haveNextNextGaussian = false; return nextNextGaussian; }
        double v1, v2, s;
        do {
            v1 = 2 * nextDouble() - 1;
            v2 = 2 * nextDouble() - 1;
            s = v1 * v1 + v2 * v2;
        } while (s >= 1 || s == 0);
        double multiplier = std::sqrt(-2 * std::log(s) / s);
        nextNextGaussian = v2 * multiplier;
        haveNextNextGaussian = true;
        return v1 * multiplier;
    }
    // Collections.shuffle(list, this)：for i=n-1..1 swap(i, nextInt(i+1))
    template <class T> void shuffle(std::vector<T>& v) {
        for (int i = (int)v.size() - 1; i > 0; --i) {
            int j = nextInt(i + 1);
            std::swap(v[i], v[j]);
        }
    }
};

// JSON 助手
inline bool jget_bool(const json& o, const char* k, bool def) {
    auto it = o.find(k);
    if (it == o.end() || it->is_null()) return def;
    if (it->is_boolean()) return it->get<bool>();
    return def;
}
inline int jget_int(const json& o, const char* k, int def) {
    auto it = o.find(k);
    if (it == o.end() || it->is_null()) return def;
    if (it->is_number_integer()) return it->get<int>();
    if (it->is_number()) return (int)it->get<double>();
    if (it->is_boolean()) return it->get<bool>() ? 1 : 0;
    return def;
}
inline int64_t jget_long(const json& o, const char* k, int64_t def) {
    auto it = o.find(k);
    if (it == o.end() || it->is_null()) return def;
    if (it->is_number_integer()) return it->get<int64_t>();
    if (it->is_number()) return (int64_t)it->get<double>();
    return def;
}
inline double jget_double(const json& o, const char* k, double def) {
    auto it = o.find(k);
    if (it == o.end() || it->is_null()) return def;
    if (it->is_number()) return it->get<double>();
    if (it->is_boolean()) return it->get<bool>() ? 1.0 : 0.0;
    return def;
}
inline std::string jget_str(const json& o, const char* k, const std::string& def) {
    auto it = o.find(k);
    if (it == o.end() || it->is_null()) return def;
    if (it->is_string()) return it->get<std::string>();
    return def;
}
// optString(key, null)：键存在且非 null 才返回字符串，否则 null（用 optional 语义：返回是否命中）
inline bool jget_str_opt(const json& o, const char* k, std::string& out) {
    auto it = o.find(k);
    if (it == o.end() || it->is_null()) return false;
    if (it->is_string()) { out = it->get<std::string>(); return true; }
    out = it->dump(); return true;   // org.json optString 对非字符串返回其 toString
}
inline std::string to_lower(std::string s) {
    for (auto& c : s) if (c >= 'A' && c <= 'Z') c += 32;
    return s;
}
inline std::string trim(const std::string& s) {
    size_t a = 0, b = s.size();
    while (a < b && (unsigned char)s[a] <= ' ') ++a;
    while (b > a && (unsigned char)s[b - 1] <= ' ') --b;
    return s.substr(a, b - a);
}
}  // namespace wd165