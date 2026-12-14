// 模块B 差分自测：6 条游戏路由 vs JVM GameRef dump（game_ref.json）。
// 逐字段比对 response（JSONArray 序敏感，浮点 1e-9），校验 mutation（shop/buy 不持久化），
// 并对 goalSeq / cardSeq / 大样本统计做 RNG 消费顺序与分布对齐。
#include "v165/state.h"
#include "v165/routes.h"
#include <cstdio>
#include <fstream>
#include <sstream>
#include <iostream>
#include <string>

using namespace wd165;

// 强制链接 routes_game.o（静态库中未被直接引用的静态注册对象会被链接器丢弃）
namespace wd165 {
Result route_enemy_spawn(const State&, const json&, Ctx&);
Result route_card_draw(const State&, const json&, Ctx&);
Result route_shop_buy(const State&, const json&, Ctx&);
Result route_shop_souls(const State&, const json&, Ctx&);
Result route_altar_upgrade(const State&, const json&, Ctx&);
Result route_reward_xp(const State&, const json&, Ctx&);
}
// 外部链接：避免 -O3 死代码消除带走路由地址重定位（静态库成员据此被链接进来）
volatile void* g_forceLink;
void anchorRoutes() {
    g_forceLink = (void*)&wd165::route_enemy_spawn;
    g_forceLink = (void*)&wd165::route_card_draw;
    g_forceLink = (void*)&wd165::route_shop_buy;
    g_forceLink = (void*)&wd165::route_shop_souls;
    g_forceLink = (void*)&wd165::route_altar_upgrade;
    g_forceLink = (void*)&wd165::route_reward_xp;
}

static int failures = 0, checks = 0;
#define CHECK(cond) do{ ++checks; if(!(cond)){ ++failures; std::printf("FAIL %s:%d %s\n",__FILE__,__LINE__,#cond);} }while(0)
#define CHECK_MSG(cond,msg) do{ ++checks; if(!(cond)){ ++failures; std::printf("FAIL %s:%d %s [%s]\n",__FILE__,__LINE__,#cond,msg);} }while(0)
#define CHECK_EQ_STR(a,b) do{ ++checks; if(!((a)==(b))){ ++failures; std::printf("FAIL %s:%d %s != %s\n",__FILE__,__LINE__,#a,#b);} }while(0)

static std::string readfile(const char* p){ std::ifstream f(p); std::stringstream ss; ss<<f.rdbuf(); return ss.str(); }

static void diffJson(const json& a, const json& b, const std::string& path) {
    if (a.is_null() && b.is_null()) { return; }
    if (a.is_number() && b.is_number()) {
        double da = a.get<double>(), db = b.get<double>();
        CHECK_MSG(std::abs(da - db) <= 1e-9, (path + ": " + std::to_string(da) + " vs " + std::to_string(db)).c_str());
        return;
    }
    if (a.type() != b.type()) {
        ++checks; ++failures;
        std::printf("FAIL type %s: %s vs %s\n", path.c_str(), a.dump().c_str(), b.dump().c_str());
        return;
    }
    if (a.is_object()) {
        for (auto it = a.begin(); it != a.end(); ++it) {
            std::string k = it.key();
            if (!b.contains(k)) { ++checks; ++failures; std::printf("FAIL missing key %s.%s\n", path.c_str(), k.c_str()); continue; }
            diffJson(it.value(), b.at(k), path + "." + k);
        }
        for (auto it = b.begin(); it != b.end(); ++it) {
            std::string k = it.key();
            if (!a.contains(k)) { ++checks; ++failures; std::printf("FAIL extra key %s.%s\n", path.c_str(), k.c_str()); }
        }
    } else if (a.is_array()) {
        if (a.size() != b.size()) {
            ++checks; ++failures;
            std::printf("FAIL array len %s: %d vs %d\n", path.c_str(), (int)a.size(), (int)b.size());
            return;
        }
        for (size_t i = 0; i < a.size(); ++i) diffJson(a[i], b[i], path + "[" + std::to_string(i) + "]");
    } else if (a.is_number()) {
        double da = a.get<double>(), db = b.get<double>();
        CHECK_MSG(std::abs(da - db) <= 1e-9, (path + ": " + std::to_string(da) + " vs " + std::to_string(db)).c_str());
    } else {
        CHECK_MSG(a == b, (path + ": " + a.dump() + " vs " + b.dump()).c_str());
    }
}

static State makeState(const json& meta, int64_t internalSeed) {
    State st;
    st.meta = meta;
    st.rng_state = internalSeed;
    st.now_ms = 1700000000000LL;
    return st;
}

int main(int argc, char** argv) {
    anchorRoutes();  // 保持路由对象被链接
    const char* refPath = argc > 1 ? argv[1] : "tests/jvm/game_ref.json";
    json ref = json::parse(readfile(refPath));

    int64_t seed = ref["seed"].get<int64_t>();
    int64_t internalSeed = JavaRandom::fromCtorSeed(seed).seed;

    auto runRecord = [&](const std::string& route, const json& rec) {
        State st = makeState(rec["meta"], internalSeed);
        Result res = dispatch(st, route, "POST", rec["body"], nullptr);
        diffJson(res.response, rec["resp"], route + "/" + rec["name"].get<std::string>());
        return res;
    };

    // ── enemy/spawn ──
    for (const auto& rec : ref["enemy"]) {
        Result res = runRecord("/enemy/spawn", rec);
        CHECK(res.mutations.empty());
    }

    // ── card/draw ──
    for (const auto& rec : ref["card"]) {
        Result res = runRecord("/card/draw", rec);
        CHECK(res.mutations.empty());
    }

    // ── shop ──
    for (const auto& rec : ref["shop"]) {
        std::string route = rec["name"].get<std::string>() == "souls" ? "/shop/souls" : "/shop/buy";
        Result res = runRecord(route, rec);
        CHECK(res.mutations.empty());  // 局内制：shop/buy 不持久化
    }

    // 未知商品：与 Java 一致抛 runtime_error("未知商品: "+item)
    {
        State st = makeState(json::object(), internalSeed);
        bool threw = false;
        try {
            dispatch(st, "/shop/buy", "POST", json::object({{"item", "hacker"}, {"souls", 100}}), nullptr);
        } catch (const std::runtime_error& e) {
            threw = std::string(e.what()) == "未知商品: hacker";
        }
        CHECK(threw);
    }

    // ── altar/upgrade ──
    for (const auto& rec : ref["altar"]) {
        State st = makeState(rec["meta"], internalSeed);
        Result res = dispatch(st, "/altar/upgrade", "POST", rec["body"], nullptr);
        diffJson(res.response, rec["resp"], "altar/" + rec["name"].get<std::string>());
        if (rec["resp"].value("ok", false)) {
            CHECK(res.mutations.size() == 1);
            CHECK(res.mutations[0].value("op", "") == "save_meta");
            diffJson(res.mutations[0]["meta"], rec["meta_after"], "altar.meta_after");
        } else {
            CHECK(res.mutations.empty());
        }
    }

    // ── reward/xp ──
    for (const auto& rec : ref["xp"]) {
        State st = makeState(rec["meta"], internalSeed);
        Result res = dispatch(st, "/reward/xp", "POST", rec["body"], nullptr);
        diffJson(res.response, rec["resp"], "xp/" + rec["name"].get<std::string>());
        CHECK(res.mutations.size() == 1);
        CHECK(res.mutations[0].value("op", "") == "save_meta");
        diffJson(res.mutations[0]["meta"], rec["meta_after"], "xp.meta_after");
    }

    // ── goalSeq：同一 RNG 连续 60 次 campaign 抽取，校验 nextInt(3) 消费顺序 ──
    {
        int64_t rng = internalSeed;
        json body = json::object({{"mode", "campaign"}, {"layer", 1}, {"enc", 0}});
        const auto& seq = ref["goalSeq"];
        CHECK((int)seq.size() == 60);
        for (size_t i = 0; i < seq.size(); ++i) {
            State st = makeState(json::object(), rng);
            Result res = dispatch(st, "/enemy/spawn", "POST", body, nullptr);
            CHECK_EQ_STR(res.response["goal"].get<std::string>(), seq[i].get<std::string>());
            rng = res.rng_state;
        }
    }

    // ── cardSeq：同 seed 连抽 12 张普通直购卡，校验 randomCardId nextInt 顺序 ──
    {
        int64_t rng = internalSeed;
        const auto& seq = ref["cardSeq"];
        CHECK((int)seq.size() == 12);
        for (size_t i = 0; i < seq.size(); ++i) {
            json body = json::object({{"item", "card"}, {"rarity", 0}, {"souls", 5000}});
            State st = makeState(json::object(), rng);
            Result res = dispatch(st, "/shop/buy", "POST", body, nullptr);
            std::string id = res.response.contains("card") ? res.response["card"]["id"].get<std::string>() : "";
            std::string refId = seq[i].is_null() ? "" : seq[i].get<std::string>();
            CHECK_MSG(id == refId, ("cardSeq[" + std::to_string(i) + "]: " + id + " vs " + refId).c_str());
            rng = res.rng_state;
        }
    }

    // ── 大样本统计对齐 ──
    {
        // 300 次 normal 抽卡稀有度计数（持久 RNG）
        int64_t rng = internalSeed;
        int counts[3] = {0, 0, 0};
        json body = json::object({{"kind", "normal"}, {"layer", 1}, {"mode", "campaign"}});
        for (int i = 0; i < 300; ++i) {
            State st = makeState(json::object(), rng);
            Result res = dispatch(st, "/card/draw", "POST", body, nullptr);
            for (const auto& s : res.response["slots"]) counts[s["rare"].get<int>()]++;
            rng = res.rng_state;
        }
        const auto& refC = ref["sample"]["cardRarity"];
        for (int r = 0; r < 3; ++r) CHECK(counts[r] == refC[r].get<int>());

        // 200 次 nextInt(3) 计数（直接对拍 JavaRandom，foundation 已逐位校验，这里校验分布桶）
        JavaRandom r = JavaRandom::fromCtorSeed(seed);
        int gc[3] = {0, 0, 0};
        for (int i = 0; i < 200; ++i) gc[r.nextInt(3)]++;
        const auto& refG = ref["sample"]["goalCounts"];
        for (int k = 0; k < 3; ++k) CHECK(gc[k] == refG[k].get<int>());
    }

    std::printf("test_game: %d checks, %d failures\n", checks, failures);
    return failures ? 1 : 0;
}
