// /quiz/draw 与 /quiz/answer 的 Java↔C++ 逐字段差分测试。
// 场景: tests/jvm/scenarios/*.json；JVM 参考产物: tests/jvm/ref-output/<同名>.json。
// 每个调用：State 由场景重建（多调用场景按 mutations 回放进度/meta/settings/theta），
// RNG 由场景 seed 经 fromCtorSeed 初始化（与 Java new Random(seed) 内部种子一致）。
#include "v165/common.h"
#include "v165/word_bank165.h"
#include "v165/state.h"
#include "v165/routes.h"

#include <cstdio>
#include <fstream>
#include <sstream>
#include <iostream>
#include <filesystem>
#include <algorithm>
#include <map>

using namespace wd165;
namespace fs = std::filesystem;

static int failures = 0, checks = 0;
#define CHECK(cond) do{ ++checks; if(!(cond)){ ++failures; std::printf("FAIL %s:%d %s\n",__FILE__,__LINE__,#cond);} }while(0)
#define CHECK_EQ(a,b) do{ ++checks; if(!((a)==(b))){ ++failures; std::printf("FAIL %s:%d %s != %s\n",__FILE__,__LINE__,#a,#b);} }while(0)

static std::string readfile(const std::string& p) {
    std::ifstream f(p); std::stringstream ss; ss << f.rdbuf(); return ss.str();
}

static bool numberNear(const json& a, const json& b, double tol) {
    double x = a.is_number_integer() ? a.get<double>() : a.get<double>();
    double y = b.is_number_integer() ? b.get<double>() : b.get<double>();
    return std::abs(x - y) <= tol;
}

// 逐字段比较：对象键集合一致；数组顺序敏感；数值 1e-9 容差；其余精确。
static bool jsonEqual(const json& a, const json& b, const std::string& path,
                      double tol, std::string& firstDiff) {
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
            if (!jsonEqual(it.value(), jt.value(), path + "." + it.key(), tol, firstDiff)) return false;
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
            if (!jsonEqual(a[i], b[i], path + "[" + std::to_string(i) + "]", tol, firstDiff))
                return false;
        }
        return true;
    }
    if (a.is_number() && b.is_number()) return numberNear(a, b, tol);
    if (a.is_boolean() && b.is_boolean()) return a.get<bool>() == b.get<bool>();
    if (a.is_string() && b.is_string()) return a.get<std::string>() == b.get<std::string>();
    if (a.is_null() && b.is_null()) return true;
    if (firstDiff.empty()) firstDiff = path + " type/value mismatch";
    return false;
}

static void applyMutations(State& st, const json& muts) {
    for (auto& m : muts) {
        std::string op = m["op"].get<std::string>();
        if (op == "set_theta") {
            st.theta = m["theta"].get<double>();
        } else if (op == "upsert_rec") {
            std::string w = m["word"].get<std::string>();
            WordRec r = rec_from_json(m["rec"]);
            bool found = false;
            for (auto& kv : st.progress) {
                if (kv.first == w) { kv.second = r; found = true; break; }
            }
            if (!found) st.progress.emplace_back(w, r);
        } else if (op == "save_meta") {
            st.meta = m["meta"];
            // 响应返回后 new_ach 瞬态已从 live meta 移除（对齐 Java meta.remove("new_ach")）；
            // save_meta 快照虽含 new_ach，但重建下一次调用状态时应去掉该瞬态。
            st.meta.erase("new_ach");
        } else if (op == "prefs_set") {
            st.settings.review_done_day = m["review_done_day"].get<int>();
            st.settings.review_done = m["review_done"].get<int>();
        }
        // insert_answer / insert_run / reset_all：无 State 字段需要回放
    }
}

static void runScenario(const fs::path& scenarioPath, const WordBank165& bank) {
    json sc = json::parse(readfile(scenarioPath.string()));
    std::string base = scenarioPath.stem().string();
    fs::path refPath = scenarioPath.parent_path().parent_path() / "ref-output" / (base + ".json");
    json ref = json::parse(readfile(refPath.string()));
    const json& refResults = ref["results"];

    int64_t seed = sc["seed"].get<int64_t>();
    bool persistRng = sc.contains("persist_rng") && sc["persist_rng"].get<bool>();
    json stateJson = sc["state"];
    const json& calls = sc["calls"];

    // 统计聚合：题型分布 / 伤害均值 / 对错与 fast 计数
    std::map<std::string, long long> cQ, rQ;
    long long cAns = 0, rAns = 0, cFast = 0, rFast = 0, cCorrect = 0, rCorrect = 0;
    double cDmg = 0, rDmg = 0;

    for (size_t ci = 0; ci < calls.size(); ++ci) {
        State st = State::fromJson(stateJson);
        if (persistRng && ci > 0) {
            st.rng_state = jget_long(stateJson, "rng_state", 0);
        } else {
            st.rng_state = JavaRandom::fromCtorSeed(seed).internalSeed();
        }
        const json& call = calls[ci];
        std::string route = call["route"].get<std::string>();
        json body = call.contains("body") ? call["body"] : json::object();

        json cResp, cMut;
        int64_t cSeed = 0;
        std::string cErr;
        try {
            Result res = dispatch(st, route, "POST", body, &bank);
            cResp = res.response; cMut = res.mutations; cSeed = res.rng_state;
        } catch (const std::exception& e) {
            cErr = e.what();
        }

        const json& renv = refResults[ci];
        if (renv.contains("error")) {
            CHECK(!cErr.empty());
            CHECK_EQ(cErr, renv["error"].get<std::string>());
            continue;
        }
        CHECK(cErr.empty());
        if (!cErr.empty()) std::printf("  [%s#%zu] unexpected error: %s\n", base.c_str(), ci, cErr.c_str());

        std::string diff;
        bool okResp = jsonEqual(cResp, renv["response"], "response", 1e-9, diff);
        CHECK(okResp);
        if (!okResp) std::printf("  [%s#%zu] response diff: %s\n", base.c_str(), ci, diff.c_str());

        diff.clear();
        bool okMut = jsonEqual(cMut, renv["mutations"], "mutations", 1e-9, diff);
        CHECK(okMut);
        if (!okMut) {
            std::printf("  [%s#%zu] mutations diff: %s\n", base.c_str(), ci, diff.c_str());
            std::printf("    C++ : %s\n", cMut.dump().c_str());
            std::printf("    REF : %s\n", renv["mutations"].dump().c_str());
        }

        CHECK_EQ(cSeed, renv["rng_state"].get<int64_t>());

        // 统计聚合（deterministic 下计数应逐一对齐；伤害均值容差 1e-6）
        if (cResp.contains("qtype") && renv["response"].contains("qtype")) {
            cQ[cResp["qtype"].get<std::string>()]++;
            rQ[renv["response"]["qtype"].get<std::string>()]++;
        }
        if (cResp.contains("damage") && renv["response"].contains("damage")) {
            cDmg += cResp["damage"].get<double>();
            rDmg += renv["response"]["damage"].get<double>();
            cAns++; rAns++;
            cFast += cResp.value("fast", false) ? 1 : 0;
            rFast += renv["response"].value("fast", false) ? 1 : 0;
            cCorrect += cResp.value("correct", false) ? 1 : 0;
            rCorrect += renv["response"].value("correct", false) ? 1 : 0;
        }

        applyMutations(st, cMut);
        // 后续调用在回放后的状态上继续（与 JVM 内存持久化一致）
        stateJson = json::object();
        stateJson["now_ms"] = st.now_ms;
        stateJson["rng_state"] = cSeed;
        stateJson["theta"] = st.theta;
        stateJson["meta"] = st.meta;
        stateJson["settings"] = json::object();
        stateJson["settings"]["en2en_on"] = st.settings.en2en_on;
        stateJson["settings"]["review_quota"] = st.settings.review_quota;
        stateJson["settings"]["review_done_day"] = st.settings.review_done_day;
        stateJson["settings"]["review_done"] = st.settings.review_done;
        stateJson["settings"]["daily_q"] = st.settings.daily_q;
        stateJson["settings"]["daily_n"] = st.settings.daily_n;
        stateJson["agg"] = sc["state"]["agg"];
        json prog = json::array();
        for (auto& kv : st.progress) {
            json e = rec_to_json(kv.second);
            e["word"] = kv.first;
            prog.push_back(e);
        }
        stateJson["progress"] = prog;
    }

    // 统计对齐：题型分布计数、fast/correct 计数必须逐一相等；伤害均值容差 1e-6
    if (cQ != rQ) {
        ++failures; ++checks;
        std::printf("  [%s] qtype histogram mismatch: C++", base.c_str());
        for (auto& [k, v] : cQ) std::printf(" %s=%lld", k.c_str(), v);
        std::printf(" | REF");
        for (auto& [k, v] : rQ) std::printf(" %s=%lld", k.c_str(), v);
        std::printf("\n");
    } else { ++checks; }
    CHECK_EQ(cFast, rFast);
    CHECK_EQ(cCorrect, rCorrect);
    if (cAns > 0) {
        double cm = cDmg / cAns, rm = rDmg / rAns;
        CHECK(std::abs(cm - rm) <= 1e-6);
        if (std::abs(cm - rm) > 1e-6)
            std::printf("  [%s] damage mean mismatch: %.6f vs %.6f\n", base.c_str(), cm, rm);
    }
}

int main(int argc, char** argv) {
    std::string wbPath = argc > 2 ? argv[2] : "../../android/app/src/main/assets/data/wordbooks.json";
    std::string cgPath = argc > 3 ? argv[3] : "../../android/app/src/main/assets/data/confuse-groups.json";
    fs::path scDir = argc > 1 ? fs::path(argv[1]) : fs::path("tests/jvm/scenarios");

    WordBank165 bank;
    bank.parse(readfile(wbPath), readfile(cgPath));

    if (fs::exists(scDir)) {
        std::vector<fs::path> files;
        for (auto& e : fs::directory_iterator(scDir))
            if (e.path().extension() == ".json") files.push_back(e.path());
        std::sort(files.begin(), files.end());
        for (auto& f : files) runScenario(f, bank);
    } else {
        std::printf("scenario dir missing: %s\n", scDir.c_str());
        ++failures;
    }

    std::printf("test_quiz: %d checks, %d failures\n", checks, failures);
    return failures ? 1 : 0;
}
