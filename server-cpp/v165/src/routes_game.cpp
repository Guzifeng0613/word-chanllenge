// V16.5 模块B：游戏路由 /enemy/spawn /card/draw /shop/buy /shop/souls /altar/upgrade /reward/xp
// 引擎移植自 core/EnemyModel.java、core/CardCatalog.java；胶水语义对应 BackendRouter 同名方法。
// 契约：CONTRACT.md §5 RNG（ctx.rnd，消费顺序与 Java 逐行一致）、§3/§4 state/mutation、§8 舍入。
#include "v165/routes.h"
#include "v165/router_helpers.h"
#include "v165/game_config.h"
#include <stdexcept>
#include <vector>
#include <string>
#include <array>
#include <algorithm>

namespace wd165 {
namespace game {

// ─────────────────────────── EnemyModel ───────────────────────────

struct Tpl {
    std::string id, name;
    std::vector<int> hp, atk;
    std::string prefer;        // "" => JSON null
    bool confuse;
    int timeMod;
    std::string mech;           // "" => null
    int every;
    std::string mechDesc;       // "" => null
};

static const std::vector<Tpl>& normalTpls() {
    static const std::vector<Tpl> v = {
        {"wordfiend", "词魔", {32,44,70,76,90}, {7,9,11,13,15}, "", false, 0, "", 0, ""},
        {"confuser", "易混词妖", {36,48,74,80,94}, {8,10,12,14,16}, "en2cn", true, 0, "", 0, ""},
        {"speller", "拼写守卫", {40,52,78,84,98}, {9,11,13,15,17}, "spell", false, 0, "", 0, ""},
    };
    return v;
}
static const std::vector<Tpl>& eliteTpls() {
    static const std::vector<Tpl> v = {
        {"ghost", "健忘幽灵", {90,108,130,158,180}, {11,13,15,17,19}, "", false, -2, "", 0, ""},
        {"polysem", "多义词魔", {100,118,140,168,190}, {12,14,16,18,20}, "", true, 0, "", 0, ""},
    };
    return v;
}
static const std::vector<Tpl>& bossTpls() {
    static const std::vector<Tpl> v = {
        {"boss1", "词魇·混沌", {180}, {14}, "", false, 0, "fog", 4, "每答 4 题释放“词雾”，下一题限时减半"},
        {"boss2", "词魇·迷雾", {240}, {16}, "", false, 0, "blur", 3, "每答 3 题，下一题选项高速闪动后定格"},
        {"boss3", "词魇·深渊", {300}, {18}, "", false, 0, "rage", 0, "HP 低于 50% 狂暴：限时 −2 秒、攻击 +4"},
    };
    return v;
}
static const Tpl& overlordTpl() {
    static const Tpl t = {"overlord", "词魇·深渊领主", {320}, {18}, "spell", false, 2, "rage", 0, "HP 低于 50% 狂暴"};
    return t;
}

static json tplJson(const Tpl& t) {
    json o;
    o["id"] = t.id;
    o["name"] = t.name;
    o["confuse"] = t.confuse;
    o["prefer"] = t.prefer.empty() ? json(nullptr) : json(t.prefer);
    o["timeMod"] = t.timeMod;
    o["mech"] = t.mech.empty() ? json(nullptr) : json(t.mech);
    o["every"] = t.every;
    o["mechDesc"] = t.mechDesc.empty() ? json(nullptr) : json(t.mechDesc);
    return o;
}

static json envelope(const Tpl& t, const std::string& name, int hp, int atk,
                     bool isBoss, bool isElite, bool champion, bool quick) {
    json o;
    o["tpl"] = tplJson(t);
    o["name"] = name;
    o["maxHp"] = hp;
    o["hp"] = hp;
    o["atk"] = atk;
    o["boss"] = isBoss;
    o["elite"] = isElite;
    o["champion"] = champion;
    o["quick"] = quick;
    return o;
}

// GameConfig.ENDLESS_* 缩放
static std::pair<double,double> endlessScale(int depth) {
    return {1 + gc::ENDLESS_HP_STEP * (depth - 1),
            1 + gc::ENDLESS_ATK_STEP * (depth - 1)};
}
static bool isChampionDepth(int depth) {
    return depth % gc::ENDLESS_CHAMPION_EVERY == 0;
}

static int levelIndex(const std::string& level) {
    if (level == "hard") return 1;
    if (level == "hell") return 2;
    return 0;
}

// 生成敌人。mode: campaign / endless；kind: normal / elite / boss。
static json spawn(const std::string& mode, const std::string& kind, int layer, JavaRandom& rnd) {
    if (mode == "endless") {
        auto sc = endlessScale(layer);
        bool champion = isChampionDepth(layer);
        if (kind == "boss") {
            const Tpl& t = bossTpls().at((layer - 1) % bossTpls().size());
            double champMul = champion ? gc::ENDLESS_CHAMPION_HP : 1.0;
            int champAtk = champion ? gc::ENDLESS_CHAMPION_ATK : 0;
            int hp = java_round(t.hp[0] * sc.first * champMul);
            int atk = java_round(t.atk[0] * sc.second) + champAtk;
            return envelope(t, champion ? "冠军·" + t.name : t.name, hp, atk,
                            true, false, champion, false);
        }
        const std::vector<Tpl>& pool = (kind == "elite") ? eliteTpls() : normalTpls();
        const Tpl& t = pool.at(rnd.nextInt((int)pool.size()));
        double champMul = champion ? gc::ENDLESS_CHAMPION_HP : 1.0;
        int champAtk = champion ? gc::ENDLESS_CHAMPION_ATK : 0;
        int hp = java_round(t.hp[0] * sc.first * champMul);
        int atk = java_round(t.atk[0] * sc.second) + champAtk;
        return envelope(t, champion ? "冠军·" + t.name : t.name, hp, atk,
                        false, kind == "elite", champion, false);
    }
    // campaign：层下标 clamp 到合法范围（0..LAYER_COUNT-1）
    int lc = std::max(1, std::min(layer, gc::LAYER_COUNT));
    int li = lc - 1;
    if (kind == "boss") {
        const Tpl& t = (lc >= gc::LAYER_COUNT) ? overlordTpl()
            : bossTpls().at(std::min(li, (int)bossTpls().size() - 1));
        return envelope(t, t.name, t.hp[0], t.atk[0], true, false, false, false);
    }
    const std::vector<Tpl>& pool = (kind == "elite") ? eliteTpls() : normalTpls();
    const Tpl& t = pool.at(rnd.nextInt((int)pool.size()));
    return envelope(t, t.name, t.hp[li], t.atk[li], false, kind == "elite", false, false);
}

// 快刷敌人（固定 hp，atk 8）。
static json spawnQuick(const std::string& level) {
    int hp = gc::QUICK_ENEMY_HP().at(levelIndex(level));
    std::string name = (level == "normal") ? "普通词妖"
                     : (level == "hard") ? "困难词妖" : "地狱词妖";
    const Tpl& t = normalTpls().at(0);
    return envelope(t, name, hp, 8, false, false, false, true);
}

// ─────────────────────────── CardCatalog ───────────────────────────

struct Card {
    std::string id, name;
    int rare;
    std::string desc;
    json toJson() const {
        json o;
        o["id"] = id;
        o["name"] = name;
        o["rarity"] = rare;
        o["effect"] = desc;
        return o;
    }
};

static const std::vector<Card>& cards() {
    static const std::vector<Card> v = {
        // 普通 common(0)
        {"speednote", "速记", 0, "3 秒内答对的伤害额外 +30%"},
        {"combomaster", "连击大师", 0, "连击 ≥ 8 时，伤害 +50%"},
        {"steady", "稳扎稳打", 0, "获得时立即恢复 5 点生命"},
        {"shield", "错词护盾", 0, "每场战斗开始时获得 6 点护盾"},
        {"buildup", "厚积薄发", 0, "FAMILIAR / MASTERED 的词伤害额外 +20%"},
        {"soulmagnet", "词魂引力", 0, "战斗胜利获得的词魂 +40%"},
        {"braver", "越战越勇", 0, "每进入新一层，该层伤害 +10%"},
        {"firstblood", "先发制人", 0, "每场战斗第一次答对，伤害 +60%"},
        {"warmup", "热身", 0, "每场战斗前 3 题，限时 +2 秒"},
        // 稀有 rare(1)
        {"flash", "灵光乍现", 1, "每题 15% 概率暴击，造成双倍伤害"},
        {"spellboost", "默写强化", 1, "造成的伤害 +20%"},
        {"spellmaster", "精准默写", 1, "拼写题答对恢复 4 HP，且拼写题再 +20% 伤害"},
        {"unstop", "势如破竹", 1, "答错时连击不清零，而是降为一半（向下取整）"},
        {"timectrl", "时间掌控", 1, "题目限时 +3 秒；超时受击伤害减半"},
        {"retreat", "以退为进", 1, "每次答错后，下一题伤害 +60%（最多叠加 1 层）"},
        {"combolightning", "连击闪电", 1, "造成的伤害固定 +15%"},
        {"lifesteal", "汲词", 1, "答对时恢复本次伤害 10% 的 HP"},
        {"doubleedged", "双刃剑", 1, "造成的伤害 +30%，但受到的伤害 +20%"},
        // 史诗 epic(2)
        {"deadly", "致命一击", 2, "暴击伤害 ×3，并获得 10% 暴击率"},
        {"wordfire", "词火", 2, "每连续答对 4 题，造成敌人最大 HP 8% 真实伤害"},
        {"critstorm", "暴击风暴", 2, "暴击率 +25%；暴击时连击额外 +1"},
        {"spellchain", "拼写连锁", 2, "拼写答对后，下一题强制拼写且伤害 +50%"},
        {"glasscannon", "玻璃大炮", 2, "造成的伤害 ×1.8，但最大 HP -30"},
        {"timewarp", "时间扭曲", 2, "所有限时 +4 秒；3 秒内答对伤害 +50%"},
        {"immortal", "不朽", 2, "每场战斗可免死一次：致命伤害后以 1 HP 存活"},
    };
    return v;
}

static const Card* byId(const std::string& id) {
    for (const auto& c : cards()) if (c.id == id) return &c;
    return nullptr;
}

static json catalog() {
    json arr = json::array();
    for (const auto& c : cards()) arr.push_back(c.toJson());
    return arr;
}

// 价格常量（C.shop）
constexpr int PRICE_POTION = 30;
constexpr int PRICE_BLESS = 35;
constexpr int PRICE_SACRIFICE = 40;
constexpr int SACRIFICE_DAMAGE = 45;
constexpr int PRICE_CARD_COMMON = 50;
constexpr int PRICE_CARD_RARE = 85;
constexpr int PRICE_CARD_EPIC = 150;
constexpr int REROLL_COST = 25;

// 祭坛表
static const std::vector<std::string>& altarIds() {
    static const std::vector<std::string> v = {"edge", "vigor", "magnet", "seer", "revive", "greed"};
    return v;
}
static const std::vector<int>& altarMaxes() {
    static const std::vector<int> v = {4, 5, 5, 3, 2, 5};
    return v;
}
static const std::vector<std::vector<int>>& altarCosts() {
    static const std::vector<std::vector<int>> v = {
        {60, 102, 173, 295},
        {80, 136, 231, 393, 668},
        {50, 75, 112, 169, 253},
        {120, 240, 480},
        {250, 500},
        {100, 180, 324, 583, 1050},
    };
    return v;
}

static int altarMax(const std::string& id) {
    for (size_t i = 0; i < altarIds().size(); ++i)
        if (altarIds()[i] == id) return altarMaxes()[i];
    return 0;
}

// 从当前等级升到下一级所需精华；已满级返回 -1。
static int altarCost(const std::string& id, int currentLevel) {
    for (size_t i = 0; i < altarIds().size(); ++i) {
        if (altarIds()[i] == id) {
            if (currentLevel < 0 || currentLevel >= (int)altarCosts()[i].size()) return -1;
            return altarCosts()[i][currentLevel];
        }
    }
    return -1;
}

// 节点类型基础稀有度概率表 [common,rare,epic]。
static std::array<double,3> rarityTable(const std::string& kind, int layer, bool endless) {
    static const double base[4][3] = {
        {0.82, 0.16, 0.02},   // normal
        {0.55, 0.38, 0.07},   // elite
        {0.30, 0.55, 0.15},   // boss
        {0.12, 0.55, 0.33},   // champion
    };
    int k;
    if (kind == "champion") k = 3;
    else if (kind == "boss") k = 2;
    else if (kind == "elite") k = 1;
    else k = 0;
    double t0 = base[k][0], t1 = base[k][1], t2 = base[k][2];
    double d = std::max(0, layer - 1);
    double rareAdd = endless ? d * 0.012 : d * 0.05;
    double epicAdd = endless ? d * 0.006 : d * 0.02;
    rareAdd = std::min(rareAdd, 0.30);
    epicAdd = std::min(epicAdd, 0.20);
    double move = std::min(rareAdd + epicAdd, std::max(0.0, t0 - 0.02));
    double scale = (rareAdd + epicAdd) > 0 ? move / (rareAdd + epicAdd) : 0.0;
    rareAdd *= scale; epicAdd *= scale;
    return {t0 - rareAdd - epicAdd, t1 + rareAdd, t2 + epicAdd};
}

static int rollSlotRarity(const std::array<double,3>& t, double r, int force) {
    if (force == 2) return 2;
    if (force == 1) return r < t[2] / (t[1] + t[2]) ? 2 : 1;
    if (r < t[2]) return 2;
    if (r < t[2] + t[1]) return 1;
    return 0;
}

// 按稀有度抽一张：未持有且本槽未取过；不足时降档补池。
static const Card* drawCardOfRarity(int rare, std::vector<const Card*>& taken,
                                    const std::vector<std::string>& owned, JavaRandom& rnd) {
    std::vector<const Card*> pool;
    auto match = [&](const Card& c) {
        for (const auto& x : owned) if (x == c.id) return false;
        for (const auto* x : taken) if (x->id == c.id) return false;
        return true;
    };
    for (const auto& c : cards()) if (c.rare == rare && match(c)) pool.push_back(&c);
    if (pool.empty()) {
        for (const auto& c : cards()) if (c.rare >= rare && match(c)) pool.push_back(&c);
    }
    if (pool.empty()) {
        for (const auto& c : cards()) if (match(c)) pool.push_back(&c);
    }
    if (pool.empty()) return nullptr;
    return pool.at(rnd.nextInt((int)pool.size()));
}

// 三槽抽卡：返回 slots + 新的 pity/epicPity。
static json draw(const std::string& kind, int layer, bool endless,
                 int pity, int epicPity, const std::vector<std::string>& ownedCardIds,
                 int extraSlots, JavaRandom& rnd) {
    auto t = rarityTable(kind, layer, endless);
    int force = 0;
    if (epicPity >= 6) force = 2;
    else if (pity >= 3) force = 1;

    int n = 3 + std::max(0, extraSlots);
    std::vector<const Card*> taken;
    std::vector<const Card*> slots;
    std::vector<int> rars(n);
    for (int i = 0; i < n; ++i) {
        int r = rollSlotRarity(t, rnd.nextDouble(), i == 0 ? force : 0);
        rars[i] = r;
        const Card* c = drawCardOfRarity(r, taken, ownedCardIds, rnd);
        if (c != nullptr) taken.push_back(c);
        slots.push_back(c);
    }
    int maxR = 0;
    for (int r : rars) maxR = std::max(maxR, r);
    if (maxR == 0) { pity++; epicPity++; }
    else if (maxR == 1) { pity = 0; epicPity++; }
    else { pity = 0; epicPity = 0; }

    json arr = json::array();
    for (int i = 0; i < n; ++i) {
        json s;
        s["rare"] = rars[i];
        if (slots[i] != nullptr) s["card"] = slots[i]->toJson();
        arr.push_back(s);
    }
    json out;
    out["slots"] = arr;
    out["pity"] = pity;
    out["epicPity"] = epicPity;
    return out;
}

// 商店直购：按稀有度从目录随机取一张卡 id（目录序）。
static std::string randomCardId(int rarity, JavaRandom& rnd) {
    std::vector<std::string> ids;
    for (const auto& c : cards()) if (c.rare == rarity) ids.push_back(c.id);
    if (ids.empty()) return "";
    return ids.at(rnd.nextInt((int)ids.size()));
}

}  // namespace game

// ─────────────────────────── 路由实现 ───────────────────────────

Result route_enemy_spawn(const State& st, const json& body, Ctx& ctx) {
    (void)st;
    Result res;
    std::string mode = jget_str(body, "mode", "campaign");
    int layer = jget_int(body, "layer", 1);
    bool hasQuick = false;
    std::string quickLevel;
    auto qit = body.find("quick_level");
    if (qit != body.end() && !qit->is_null()) {
        hasQuick = true;
        quickLevel = qit->is_string() ? qit->get<std::string>() : qit->dump();
    }

    json o;
    if (mode == "quick" && hasQuick) {
        o = game::spawnQuick(quickLevel);
    } else if (mode == "campaign") {
        int enc = jget_int(body, "enc", 0);
        int lc = std::max(1, std::min(layer, gc::LAYER_COUNT));
        int li = lc - 1;
        int minions = gc::CAMPAIGN_MINIONS()[li];
        std::string climber = gc::CAMPAIGN_CLIMBER()[li];
        int total = minions + (climber == "none" ? 0 : 1);
        int encIdx = std::max(0, std::min(enc, total - 1));
        std::string kind = encIdx < minions ? "normal" : climber;
        o = game::spawn("campaign", kind, lc, ctx.rnd);
        o["enc_index"] = encIdx;
        o["layer_enc_total"] = total;
        o["is_layer_final"] = encIdx == total - 1;
        o["layer_name"] = gc::CAMPAIGN_LAYER_NAME()[li];
    } else {
        std::string kind = jget_str(body, "kind", "normal");
        o = game::spawn("endless", kind, layer, ctx.rnd);
    }

    // 本场微目标：streak4 / hit5 / flawless 随机抽一
    static const char* goals[] = {"streak4", "hit5", "flawless"};
    o["goal"] = goals[ctx.rnd.nextInt(3)];
    res.response = o;
    return res;
}

Result route_card_draw(const State& st, const json& body, Ctx& ctx) {
    Result res;
    std::string kind = jget_str(body, "kind", "normal");
    int layer = jget_int(body, "layer", 1);
    bool endless = "endless" == jget_str(body, "mode", "");
    int pity = jget_int(body, "pity", 0);
    int epicPity = jget_int(body, "epic_pity", 0);

    std::vector<std::string> ownedIds;
    auto oit = body.find("cards");
    if (oit != body.end() && oit->is_array()) {
        for (const auto& v : *oit) ownedIds.push_back(v.is_string() ? v.get<std::string>() : v.dump());
    }

    // 祭坛 seer 等级 → 翻牌额外槽位
    int seerNow = 0;
    auto ait = st.meta.find("altar");
    if (ait != st.meta.end() && ait->is_object()) seerNow = jget_int(*ait, "seer", 0);

    json out = game::draw(kind, layer, endless, pity, epicPity, ownedIds, seerNow, ctx.rnd);
    out["catalog"] = game::catalog();
    res.response = out;
    return res;
}

Result route_shop_souls(const State& st, const json& body, Ctx& ctx) {
    (void)body; (void)ctx;
    Result res;
    res.response["souls"] = jget_int(st.meta, "souls", 0);
    return res;
}

Result route_shop_buy(const State& st, const json& body, Ctx& ctx) {
    (void)st;
    Result res;
    std::string item = jget_str(body, "item", "");
    int rarity = jget_int(body, "rarity", 0);
    int price;
    if (item == "potion") price = game::PRICE_POTION;
    else if (item == "bless") price = game::PRICE_BLESS;
    else if (item == "sacrifice") price = game::PRICE_SACRIFICE;
    else if (item == "card") {
        price = rarity == 2 ? game::PRICE_CARD_EPIC
              : rarity == 1 ? game::PRICE_CARD_RARE : game::PRICE_CARD_COMMON;
    }
    else if (item == "reroll") price = game::REROLL_COST;
    else throw std::runtime_error("未知商品: " + item);

    // 前端随层数上浮的价格优先
    if (body.contains("price")) price = jget_int(body, "price", price);

    // 局内制：余额由前端请求携带，后端只校验扣减，不持久化（无 save_meta mutation）
    int souls = jget_int(body, "souls", 0);
    if (souls < price) {
        res.response = json::object({
            {"ok", false},
            {"reason", "souls_not_enough"},
            {"souls", souls},
        });
        return res;
    }
    souls -= price;
    json o = json::object({
        {"ok", true},
        {"item", item},
        {"price", price},
        {"souls", souls},
    });
    if (item == "sacrifice") o["damage"] = game::SACRIFICE_DAMAGE;
    if (item == "card") {
        std::string cid = game::randomCardId(rarity, ctx.rnd);
        const game::Card* c = game::byId(cid);
        if (c != nullptr) o["card"] = c->toJson();
    }
    res.response = o;
    return res;
}

Result route_altar_upgrade(const State& st, const json& body, Ctx& ctx) {
    (void)ctx;
    Result res;
    std::string id = jget_str(body, "id", "");
    json meta = st.meta;

    json altar = json::object();
    auto ait = meta.find("altar");
    if (ait != meta.end() && ait->is_object()) altar = *ait;

    int cur = jget_int(altar, id.c_str(), 0);
    int maxL = game::altarMax(id);
    int cost = game::altarCost(id, cur);

    if (maxL <= 0 || cost < 0) {
        res.response = json::object({
            {"ok", false},
            {"reason", "maxed"},
        });
        return res;
    }
    int essence = jget_int(meta, "essence", 0);
    if (essence < cost) {
        res.response = json::object({
            {"ok", false},
            {"reason", "essence_not_enough"},
            {"essence", essence},
        });
        return res;
    }
    essence -= cost;
    altar[id] = cur + 1;
    meta["essence"] = essence;
    meta["altar"] = altar;
    res.mutations.push_back(mut_meta(meta));
    res.response = json::object({
        {"ok", true},
        {"id", id},
        {"level", cur + 1},
        {"essence", essence},
        {"altar", altar},
    });
    return res;
}

Result route_reward_xp(const State& st, const json& body, Ctx& ctx) {
    (void)ctx;
    Result res;
    int amount = jget_int(body, "amount", 0);
    json meta = st.meta;
    if (amount > 0) rh::addXp(meta, amount);
    res.mutations.push_back(mut_meta(meta));
    res.response = json::object({
        {"xp", jget_int(meta, "xp", 0)},
        {"level", jget_int(meta, "level", 1)},
    });
    return res;
}

WD165_ROUTE("/enemy/spawn", route_enemy_spawn);
WD165_ROUTE("/card/draw", route_card_draw);
WD165_ROUTE("/shop/buy", route_shop_buy);
WD165_ROUTE("/shop/souls", route_shop_souls);
WD165_ROUTE("/altar/upgrade", route_altar_upgrade);
WD165_ROUTE("/reward/xp", route_reward_xp);

}  // namespace wd165
