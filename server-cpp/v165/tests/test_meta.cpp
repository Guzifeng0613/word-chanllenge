// 模块 C 差分自测：9 条元数据/聚合路由，与 JVM 参考（真实 Java 引擎 + 逐行复现的聚合逻辑）
// 按 meta_scenarios.json 同场景逐字段 diff（response 语义比对；mutations 有序逐笔比对）。
// 用法: test_meta <scenarios.json> <meta_ref.json> <wordbooks.json> <confuse-groups.json>
#include "v165/common.h"
#include "v165/state.h"
#include "v165/word_bank165.h"
#include "v165/routes.h"
#include <cstdio>
#include <fstream>
#include <sstream>
#include <iostream>
#include <cmath>

using namespace wd165;
namespace wd165 { void anchor_routes_meta(); }
static int failures = 0, checks = 0;
#define CHECK(cond) do{ ++checks; if(!(cond)){ ++failures; std::printf("FAIL %s:%d %s\n",__FILE__,__LINE__,#cond);} }while(0)

static std::string readfile(const char* p) {
    std::ifstream f(p); std::stringstream ss; ss << f.rdbuf(); return ss.str();
}

static bool nearDouble(double a, double b) { return std::fabs(a - b) <= 1e-9; }

// 语义比对：object 键集合一致；array 长度 + 逐元素；number 容差 1e-9；其余类型精确。
static void diffJson(const json& expected, const json& actual, const std::string& path) {
    if (expected.is_null()) { CHECK(actual.is_null()); return; }
    if (expected.is_object()) {
        CHECK(actual.is_object());
        if (!actual.is_object()) return;
        for (auto it = expected.begin(); it != expected.end(); ++it) {
            std::string p = path + "/" + it.key();
            CHECK(actual.contains(it.key()));
            if (actual.contains(it.key())) diffJson(it.value(), actual[it.key()], p);
        }
        for (auto it = actual.begin(); it != actual.end(); ++it) {
            CHECK(expected.contains(it.key()));
        }
        return;
    }
    if (expected.is_array()) {
        CHECK(actual.is_array());
        if (!actual.is_array()) return;
        CHECK(expected.size() == actual.size());
        for (size_t i = 0; i < expected.size() && i < actual.size(); ++i)
            diffJson(expected[i], actual[i], path + "[" + std::to_string(i) + "]");
        return;
    }
    if (expected.is_number()) {
        CHECK(actual.is_number());
        if (actual.is_number()) CHECK(nearDouble(expected.get<double>(), actual.get<double>()));
        return;
    }
    if (expected.is_boolean()) {
        CHECK(actual.is_boolean());
        if (actual.is_boolean()) CHECK(expected.get<bool>() == actual.get<bool>());
        return;
    }
    CHECK(expected.is_string() == actual.is_string());
    if (expected.is_string()) CHECK(expected.get<std::string>() == actual.get<std::string>());
}

static json mergeDefault(const json& def, const json& c) {
    json s = def;
    for (const char* k : {"meta", "agg", "settings", "progress", "theta", "token", "now_ms"}) {
        if (c.contains(k)) s[k] = c[k];
    }
    return s;
}

int main(int argc, char** argv) {
    const char* scenariosPath = argc > 1 ? argv[1] : "tests/jvm/meta_scenarios.json";
    const char* refPath   = argc > 2 ? argv[2] : "tests/jvm/meta_ref.json";
    const char* wbPath    = argc > 3 ? argv[3] : "../../android/app/src/main/assets/data/wordbooks.json";
    const char* cgPath    = argc > 4 ? argv[4] : "../../android/app/src/main/assets/data/confuse-groups.json";

    anchor_routes_meta();   // 强制提取本模块目标文件，完成路由静态注册
    WordBank165 bank;
    bank.parse(readfile(wbPath), readfile(cgPath));

    json scenarios = json::parse(readfile(scenariosPath));
    json ref = json::parse(readfile(refPath));
    const json& def = scenarios["default"];

    int matched = 0;
    for (const auto& c : scenarios["cases"]) {
        std::string name = c["name"].get<std::string>();
        std::string route = c["route"].get<std::string>();
        json body = c.contains("body") ? c["body"] : json::object();
        json stateJson = mergeDefault(def, c);
        State st = State::fromJson(stateJson);

        // 找对应参考用例
        const json* r = nullptr;
        for (const auto& x : ref) if (x["name"] == name) { r = &x; break; }
        CHECK(r != nullptr);
        if (!r) continue;

        if ((*r)["response"].contains("error")) {
            // 错误场景：C++ 应抛同消息
            std::string expected = (*r)["response"]["error"].get<std::string>();
            std::string msg;
            try {
                dispatch(st, route, "POST", body, &bank);
            } catch (const std::exception& e) {
                msg = e.what();
            }
            CHECK(msg == expected);
            continue;
        }

        Result res;
        bool threw = false;
        try {
            res = dispatch(st, route, "POST", body, &bank);
        } catch (const std::exception& e) {
            threw = true;
            std::printf("  [%s] 意外异常: %s\n", name.c_str(), e.what());
        }
        CHECK(!threw);
        if (threw) continue;

        diffJson((*r)["response"], res.response, name + "/response");
        diffJson((*r)["mutations"], res.mutations, name + "/mutations");
        ++matched;
    }

    std::printf("test_meta: %d checks, %d failures, %d cases matched\n", checks, failures, matched);
    return failures ? 1 : 0;
}
