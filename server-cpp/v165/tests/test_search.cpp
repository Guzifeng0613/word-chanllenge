// search 三方差分测试：C++ searchWords（KMP） vs JVM 参考（SearchKmp.query，真实 Java 引擎）
//   vs 独立暴力实现（std::string::find 自行分级 + 同排序）。
// 场景: tests/jvm/search_scenarios.json；JVM 参考产物: tests/jvm/ref-output/search_ref.json。
// 另对全 8920 词条逐词做暴力核对 + 重复执行确定性检查。
#include "v165/common.h"
#include "v165/word_bank165.h"
#include "v165/search.h"

#include <cstdio>
#include <fstream>
#include <sstream>
#include <iostream>
#include <filesystem>
#include <algorithm>
#include <map>
#include <vector>

using namespace wd165;
namespace fs = std::filesystem;

static int failures = 0, checks = 0;
#define CHECK(cond) do{ ++checks; if(!(cond)){ ++failures; std::printf("FAIL %s:%d %s\n",__FILE__,__LINE__,#cond);} }while(0)
#define CHECK_EQ(a,b) do{ ++checks; if(!((a)==(b))){ ++failures; std::printf("FAIL %s:%d %s != %s\n",__FILE__,__LINE__,#a,#b);} }while(0)

static std::string readfile(const std::string& p) {
    std::ifstream f(p); std::stringstream ss; ss << f.rdbuf(); return ss.str();
}

// 逐字段严格比对：对象键集合一致；数组顺序敏感；字符串/布尔/空精确；数值容差 1e-9。
static bool jsonEqual(const json& a, const json& b, const std::string& path,
                      std::string& firstDiff) {
    if (a.is_object() && b.is_object()) {
        if (a.size() != b.size()) {
            if (firstDiff.empty()) firstDiff = path + " (object size " +
                std::to_string(a.size()) + " vs " + std::to_string(b.size()) + ")";
            return false;
        }
        for (auto it = a.begin(); it != a.end(); ++it) {
            auto jt = b.find(it.key());
            if (jt == b.end()) {
                if (firstDiff.empty()) firstDiff = path + "." + it.key() + " missing in ref";
                return false;
            }
            if (!jsonEqual(it.value(), jt.value(), path + "." + it.key(), firstDiff)) return false;
        }
        return true;
    }
    if (a.is_array() && b.is_array()) {
        if (a.size() != b.size()) {
            if (firstDiff.empty()) firstDiff = path + " (array size " +
                std::to_string(a.size()) + " vs " + std::to_string(b.size()) + ")";
            return false;
        }
        for (size_t i = 0; i < a.size(); ++i) {
            if (!jsonEqual(a[i], b[i], path + "[" + std::to_string(i) + "]", firstDiff)) return false;
        }
        return true;
    }
    if (a.is_number() && b.is_number()) {
        return std::abs(a.get<double>() - b.get<double>()) <= 1e-9;
    }
    if (a.is_boolean() && b.is_boolean()) return a.get<bool>() == b.get<bool>();
    if (a.is_string() && b.is_string()) return a.get<std::string>() == b.get<std::string>();
    if (a.is_null() && b.is_null()) return true;
    if (firstDiff.empty()) firstDiff = path + " type/value mismatch";
    return false;
}

// ── 独立暴力参考：分级/排序/截断与契约一致，但匹配用 std::string::find（不复用 KMP）──
static std::string bfTrim(const std::string& s) {
    size_t a = 0, b = s.size();
    while (a < b && static_cast<unsigned char>(s[a]) <= ' ') ++a;
    while (b > a && static_cast<unsigned char>(s[b - 1]) <= ' ') --b;
    return s.substr(a, b - a);
}
static std::string bfFold(const std::string& s) {
    std::string r = s;
    for (char& c : r) if (c >= 'A' && c <= 'Z') c = static_cast<char>(c + 32);
    return r;
}

static json bruteSearch(const WordBank165& bank, const std::string& query,
                        const std::string& book, int limit) {
    std::string q = bfTrim(query);
    json out = json::object();
    out["query"] = q;
    if (q.empty()) {
        out["total"] = 0;
        out["results"] = json::array();
        return out;
    }
    std::string fq = bfFold(q);
    struct Hit { const WordEntry* e; int level; };
    std::vector<Hit> hits;
    for (const auto& e : bank.words) {
        std::string fw = bfFold(e.w);
        int lv = -1;
        if (fw == fq) lv = 0;
        else if (fw.size() >= fq.size() && fw.compare(0, fq.size(), fq) == 0) lv = 1;
        else if (fw.find(fq) != std::string::npos) lv = 2;
        if (lv >= 0) hits.push_back({&e, lv});
    }
    int total = static_cast<int>(hits.size());
    std::stable_sort(hits.begin(), hits.end(), [&book](const Hit& a, const Hit& b) {
        if (a.level != b.level) return a.level < b.level;
        if (a.e->f != b.e->f) return a.e->f < b.e->f;
        bool aIn = a.e->inBook(book), bIn = b.e->inBook(book);
        if (aIn != bIn) return aIn;
        return a.e->w < b.e->w;
    });
    int cap = limit < 0 ? 0 : limit;
    int n = std::min(static_cast<int>(hits.size()), cap);
    json arr = json::array();
    for (int i = 0; i < n; ++i) {
        const WordEntry& e = *hits[i].e;
        json o;
        o["w"] = e.w;
        o["p"] = e.p;
        o["m"] = e.effM(book);
        o["books"] = e.b;
        o["match"] = hits[i].level == 0 ? "exact" : hits[i].level == 1 ? "prefix" : "substring";
        arr.push_back(o);
    }
    out["total"] = total;
    out["results"] = arr;
    return out;
}

static void compareOne(const WordBank165& bank, const std::string& name,
                       const std::string& query, const std::string& book, int limit,
                       const json* refResp) {
    json c = searchWords(bank, query, book, limit);
    json b = bruteSearch(bank, query, book, limit);

    std::string diff;
    bool okB = jsonEqual(b, c, name, diff);
    CHECK(okB);
    if (!okB) {
        std::printf("  [%s] vs brute diff: %s\n    C++  : %s\n    BRUTE: %s\n",
                    name.c_str(), diff.c_str(), c.dump().c_str(), b.dump().c_str());
    }

    if (refResp) {
        diff.clear();
        bool okR = jsonEqual(*refResp, c, name, diff);
        CHECK(okR);
        if (!okR) {
            std::printf("  [%s] vs JVM ref diff: %s\n    C++ : %s\n    REF : %s\n",
                        name.c_str(), diff.c_str(), c.dump().c_str(), refResp->dump().c_str());
        }
    }

    // 确定性：重复执行两次，序列化结果必须一致。
    json c2 = searchWords(bank, query, book, limit);
    CHECK_EQ(c.dump(), c2.dump());
}

int main(int argc, char** argv) {
    std::string scPath = argc > 1 ? argv[1] : "tests/jvm/search_scenarios.json";
    std::string refPath = argc > 2 ? argv[2] : "tests/jvm/ref-output/search_ref.json";
    std::string wbPath = argc > 3 ? argv[3] : "../../android/app/src/main/assets/data/wordbooks.json";
    std::string cgPath = argc > 4 ? argv[4] : "../../android/app/src/main/assets/data/confuse-groups.json";

    WordBank165 bank;
    bank.parse(readfile(wbPath), readfile(cgPath));

    // ── KMP 单元自检 ──
    CHECK_EQ(kmpFind("abcabc", "abc"), 0);
    CHECK_EQ(kmpFind("abxabc", "abc"), 3);
    CHECK_EQ(kmpFind("aaaa", "aa"), 0);
    CHECK_EQ(kmpFind("ababa", "aba"), 0);
    CHECK_EQ(kmpFind("abc", ""), 0);
    CHECK_EQ(kmpFind("abc", "xyz"), -1);
    CHECK_EQ(kmpFind("", ""), 0);
    CHECK_EQ(kmpFind("", "a"), -1);
    CHECK_EQ(kmpFind("hello world", "world"), 6);
    CHECK_EQ(kmpFind("ababab", "abab"), 0);

    // ── 场景对拍：C++ vs JVM 参考 vs 暴力 ──
    json scenarios = json::parse(readfile(scPath));
    json ref = json::parse(readfile(refPath));
    std::map<std::string, const json*> refByName;
    for (const auto& e : ref["results"]) {
        refByName[e["name"].get<std::string>()] = &e;
    }

    for (const auto& c : scenarios["cases"]) {
        std::string name = c["name"].get<std::string>();
        std::string query = c.value("query", "");
        std::string book = c.contains("book") ? c["book"].get<std::string>() : "";
        int limit = c.value("limit", 50);
        const json* refResp = nullptr;
        auto it = refByName.find(name);
        if (it != refByName.end() && it->second->contains("response")) {
            refResp = &it->second->at("response");
        } else {
            std::printf("  [%s] 缺少 JVM 参考产物\n", name.c_str());
        }
        compareOne(bank, name, query, book, limit, refResp);
    }

    // ── 全 8920 词暴力核对：逐词精确查询 + 词首两字符前缀；C++ vs 暴力，且两次执行一致 ──
    for (const auto& e : bank.words) {
        compareOne(bank, "sweep_exact:" + e.w, e.w, "", 50, nullptr);
        if (e.w.size() >= 2) {
            std::string pre = e.w.substr(0, 2);
            compareOne(bank, "sweep_prefix:" + pre, pre, "", 50, nullptr);
        }
    }

    // ── 固定子串电池：全库扫描，覆盖不同词书与 limit 截断 ──
    const std::vector<std::string> subs = {"tion", "ing", "a", "e", "pro", "com", "man", "er", "in"};
    const std::vector<std::string> books = {"", "cs", "cet4", "gaokao"};
    for (const std::string& s : subs) {
        for (const std::string& bk : books) {
            compareOne(bank, "battery:" + s + "/" + bk, s, bk, 50, nullptr);
            compareOne(bank, "battery_limit3:" + s + "/" + bk, s, bk, 3, nullptr);
        }
    }

    std::printf("test_search: %d checks, %d failures, bank=%zu words\n",
                checks, failures, bank.words.size());
    return failures ? 1 : 0;
}
