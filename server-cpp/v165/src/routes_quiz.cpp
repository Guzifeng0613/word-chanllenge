// V16.5 quiz 路由（模块A）：/quiz/draw、/quiz/answer。
// 移植 core/QuizEngine.java、QuickEngine.java、Quiz.java、RunState.java、DamageCalc.java
// 与 BackendRouter.draw()/answer() 全部语义。共享基础层冻结，不在此修改。
#include "v165/routes.h"
#include "v165/router_helpers.h"
#include "v165/srs_engine.h"

#include <cmath>
#include <optional>
#include <unordered_set>
#include <array>
#include <climits>

namespace wd165 {

// ─────────────────────────── RunState（对应 core/RunState.java）───────────────────────────

struct RunState {
    std::map<std::string, bool> wrong;
    std::map<std::string, int> seen;
    std::map<std::string, bool> exposed;
    std::map<std::string, int> wrongTimes;
    std::map<std::string, int> drawn;
    std::map<std::string, bool> correctOnce;
    std::vector<std::string> advQueue;
    int replayGap = 0;
    int formGap = 0;
    int en2enGap = 0;
    int senseGap = 0;
    std::map<std::string, bool> senseSeen;
    std::map<std::string, bool> formSeen;
    int drawnTotal = 0;
    std::map<std::string, std::array<int, 4>> quickSch;

    bool isWrong(const std::string& w) const {
        auto it = wrong.find(w); return it != wrong.end() && it->second;
    }
    bool cap(const std::string& w) const {
        if (!isWrong(w)) return true;
        auto it = seen.find(w);
        return it == seen.end() || it->second < 1;
    }
    void markWrong(const std::string& w) {
        if (!wrong.count(w)) wrong[w] = true;
        wrongTimes[w] = wrongTimes.count(w) ? wrongTimes.at(w) + 1 : 1;
    }
    int runMisses(const std::string& w) const {
        auto it = wrongTimes.find(w); return it == wrongTimes.end() ? 0 : it->second;
    }
    bool isCold(const std::string& w) const {
        auto c = correctOnce.find(w);
        if (c == correctOnce.end() || !c->second) return false;
        return !isWrong(w);
    }
};

static RunState runStateFromJson(const json& o) {
    RunState r;
    if (!o.is_object()) return r;
    if (auto it = o.find("wrong"); it != o.end() && it->is_object())
        for (auto& [k, v] : it->items()) r.wrong[k] = v.get<bool>();
    if (auto it = o.find("seen"); it != o.end() && it->is_object())
        for (auto& [k, v] : it->items()) r.seen[k] = v.get<int>();
    if (auto it = o.find("exposed"); it != o.end() && it->is_object())
        for (auto& [k, v] : it->items()) r.exposed[k] = v.get<bool>();
    if (auto it = o.find("wrong_times"); it != o.end() && it->is_object())
        for (auto& [k, v] : it->items()) r.wrongTimes[k] = v.get<int>();
    if (auto it = o.find("drawn"); it != o.end() && it->is_object())
        for (auto& [k, v] : it->items()) r.drawn[k] = v.get<int>();
    if (auto it = o.find("correct_once"); it != o.end() && it->is_object())
        for (auto& [k, v] : it->items()) r.correctOnce[k] = v.get<bool>();
    if (auto it = o.find("adv_queue"); it != o.end() && it->is_array())
        for (auto& v : *it) r.advQueue.push_back(v.get<std::string>());
    r.replayGap = jget_int(o, "replay_gap", 0);
    r.formGap = jget_int(o, "form_gap", 0);
    r.en2enGap = jget_int(o, "en2en_gap", 0);
    r.senseGap = jget_int(o, "sense_gap", 0);
    if (auto it = o.find("sense_seen"); it != o.end() && it->is_object())
        for (auto& [k, v] : it->items()) r.senseSeen[k] = v.get<bool>();
    if (auto it = o.find("form_seen"); it != o.end() && it->is_object())
        for (auto& [k, v] : it->items()) r.formSeen[k] = v.get<bool>();
    r.drawnTotal = jget_int(o, "drawn_total", 0);
    if (auto it = o.find("quick_sch"); it != o.end() && it->is_object()) {
        for (auto& [k, v] : it->items()) {
            if (v.is_array() && v.size() >= 4) {
                r.quickSch[k] = {v[0].get<int>(), v[1].get<int>(), v[2].get<int>(), v[3].get<int>()};
            }
        }
    }
    return r;
}

static json runStateToJson(const RunState& r) {
    json o = json::object();
    json w = json::object();  for (auto& [k, v] : r.wrong) w[k] = v;
    json s = json::object();  for (auto& [k, v] : r.seen) s[k] = v;
    json ex = json::object(); for (auto& [k, v] : r.exposed) ex[k] = v;
    json wt = json::object(); for (auto& [k, v] : r.wrongTimes) wt[k] = v;
    json dr = json::object();  for (auto& [k, v] : r.drawn) dr[k] = v;
    json co = json::object();  for (auto& [k, v] : r.correctOnce) co[k] = v;
    o["wrong"] = w; o["seen"] = s; o["exposed"] = ex; o["wrong_times"] = wt;
    o["drawn"] = dr; o["correct_once"] = co;
    o["adv_queue"] = r.advQueue;
    o["replay_gap"] = r.replayGap;
    o["form_gap"] = r.formGap;
    o["en2en_gap"] = r.en2enGap;
    o["sense_gap"] = r.senseGap;
    json ss = json::object(); for (auto& [k, v] : r.senseSeen) ss[k] = v;
    json fs = json::object(); for (auto& [k, v] : r.formSeen) fs[k] = v;
    o["sense_seen"] = ss; o["form_seen"] = fs;
    o["drawn_total"] = r.drawnTotal;
    json qs = json::object();
    for (auto& [k, v] : r.quickSch) {
        json a = json::array();
        a.push_back(v[0]); a.push_back(v[1]); a.push_back(v[2]); a.push_back(v[3]);
        qs[k] = a;
    }
    o["quick_sch"] = qs;
    return o;
}

// ─────────────────────────── Quiz（对应 core/Quiz.java）───────────────────────────

struct Quiz {
    std::string qtype, word, pos, mean;
    int t = 0;
    std::vector<std::string> b;
    bool review = false;
    int step = 0;
    bool graduated = false;
    int stage = 0;
    int wrongCount = 0;
    bool revEngaged = false;
    bool wrongReplay = false;
    int timeLimit = 0;
    std::string correct;
    std::vector<std::string> options;
    bool hasOptions = false;
    std::string judgeShown;
    bool hasJudgeShown = false;
    std::string quickLevel;
    bool hasQuickLevel = false;
    std::string formKey, formLabel;
    std::string d2;
    std::string senseMean;
    std::string fa;
};

static json quizToJson(const Quiz& q) {
    json o = json::object();
    o["qtype"] = q.qtype;
    o["word"] = q.word;
    o["pos"] = q.pos;
    o["mean"] = q.mean;
    o["t"] = q.t;
    {
        json barr = json::array();
        for (auto& x : q.b) barr.push_back(x);
        o["b"] = barr;
    }
    o["review"] = q.review;
    o["step"] = q.step;
    o["graduated"] = q.graduated;
    o["stage"] = q.stage;
    o["wrongCount"] = q.wrongCount;
    o["revEngaged"] = q.revEngaged;
    o["wrongReplay"] = q.wrongReplay;
    o["timeLimit"] = q.timeLimit;
    o["correct"] = q.correct;
    if (q.hasOptions) {
        json arr = json::array();
        for (auto& x : q.options) arr.push_back(x);
        o["options"] = arr;
    }
    if (q.hasJudgeShown) o["judgeShown"] = q.judgeShown;
    if (q.hasQuickLevel) o["quickLevel"] = q.quickLevel;
    if (!q.formKey.empty()) o["formKey"] = q.formKey;
    if (!q.formLabel.empty()) o["formLabel"] = q.formLabel;
    if (!q.d2.empty()) o["d2"] = q.d2;
    if (!q.senseMean.empty()) o["senseMean"] = q.senseMean;
    if (!q.fa.empty()) o["fa"] = q.fa;
    return o;
}

// ─────────────────────────── DamageCalc（对应 core/DamageCalc.java）───────────────────────────

namespace dmg {

static double speedMult(const std::string& qtype, double timeLimit, double remain) {
    if (qtype == "spell") {
        double pct = timeLimit > 0 ? remain / timeLimit * 100.0 : 0.0;
        for (auto& s : gc::SPELL_SPEED()) if (pct >= s.first) return s.second;
        return 1.0;
    }
    double elapsed = std::max(0.0, timeLimit - remain);
    if (elapsed <= gc::FAST_T) return gc::FAST_M;
    if (elapsed <= gc::NORMAL_T) return gc::NORMAL_M;
    return 1.0;
}

static bool isFast(const std::string& qtype, double timeLimit, double remain) {
    if (qtype == "spell") {
        double pct = timeLimit > 0 ? remain / timeLimit * 100.0 : 0.0;
        return pct >= 60;
    }
    return remain >= timeLimit - gc::FAST_T;
}

static double comboMult(int combo) {
    return std::min(1.0 + combo * gc::COMBO_STEP, 1.0 + gc::COMBO_CAP);
}

static double revengeMult(int misses) {
    if (misses <= 0) return 0.0;
    double r = gc::REVENGE_BASE + (misses - 1) * gc::REVENGE_PER_MISS;
    return std::min(r, gc::REVENGE_CAP);
}

struct Result { int total; json detail; };

static Result calc(const std::string& /*word*/, const std::string& state, int combo,
                   const std::string& qtype, double timeLimit, double remain, int runMisses,
                   bool crit, double critMult, double cardMult, int baseDamage) {
    double base = baseDamage > 0 ? baseDamage : gc::BASE_DAMAGE;
    double sm = speedMult(qtype, timeLimit, remain);
    double cm = comboMult(combo);
    double pm = gc::proficiencyOf(state);
    double rm = revengeMult(runMisses);
    double dmg = base * sm * cm * pm * cardMult;
    if (rm != 0) dmg *= rm;
    if (crit) dmg *= critMult;
    int total = (int)std::ceil(dmg);

    json detail = json::object();
    detail["base"] = (int)base;
    detail["speed"] = java_round(sm * 100.0) / 100.0;
    detail["combo"] = java_round(cm * 100.0) / 100.0;
    detail["proficiency"] = pm;
    detail["revenge"] = rm == 0 ? 0 : java_round(rm * 100.0) / 100.0;
    detail["crit"] = crit;
    detail["total"] = total;
    return {total, detail};
}

}  // namespace dmg

// ─────────────────────────── 公共构建（QuizEngine.buildQuiz）───────────────────────────

static int layerIdx(int layer) {
    return std::max(1, std::min(gc::LAYER_COUNT, layer)) - 1;
}

static std::string guardSpell(RunState& rs, const std::string& qtype, const std::string& word) {
    if (qtype != "spell") return qtype;
    auto it = rs.exposed.find(word);
    if (it != rs.exposed.end() && it->second) return qtype;
    return "cn2en";
}

static Quiz buildQuiz(const WordBank165& bank, JavaRandom& rnd,
                      const std::string& qtype, const std::string& word, const WordRec* rec,
                      RunState& rs, bool fromReview, int spellTimeAdd,
                      const std::string& book, bool confuseEnemy) {
    Quiz q;
    const WordEntry* e = bank.entry(word);
    q.qtype = qtype;
    q.word = word;
    q.pos = e ? e->p : "";
    q.mean = e ? e->effM(book) : "";
    q.fa = e ? e->fa : "";
    q.t = e ? e->t : 1;
    if (e) q.b = e->b;
    q.review = fromReview;
    q.step = rec ? rec->step : 0;
    q.graduated = rec && rec->graduated;
    q.stage = rec ? rec->stage : 0;
    q.wrongCount = rec ? rec->wrongCount : 0;
    q.revEngaged = rs.isWrong(word);

    if (qtype == "en2cn") {
        std::vector<std::string> opts = bank.makeDistractors(word, 3, book, confuseEnemy, rnd);
        opts.push_back(e->effM(book));
        rnd.shuffle(opts);
        q.options = opts; q.hasOptions = true;
        q.correct = e->effM(book);
        q.timeLimit = (int)gc::NORMAL_T;
    } else if (qtype == "cn2en") {
        std::vector<std::string> opts = bank.distractorWords(word, 3, book, confuseEnemy, rnd);
        opts.push_back(word);
        rnd.shuffle(opts);
        q.options = opts; q.hasOptions = true;
        q.correct = word;
        q.timeLimit = (int)gc::NORMAL_T;
    } else if (qtype == "spell") {
        int limit = gc::SPELL_BASE + (int)word.size() * gc::SPELL_PER_CHAR;
        if (spellTimeAdd >= 0) limit += spellTimeAdd;
        q.correct = word;
        q.timeLimit = limit;
    } else {  // judge
        bool isFirst = !rec || (!rec->graduated && rec->step == 0);
        double correctBias = isFirst ? 0.60 : 0.45;
        if (rnd.nextDouble() < correctBias) {
            q.judgeShown = e->effM(book);
            q.correct = "yes";
        } else {
            q.judgeShown = bank.judgeWrongMean(word, book, rnd);
            q.correct = "no";
        }
        q.hasJudgeShown = true;
        q.timeLimit = (int)gc::NORMAL_T;
    }
    return q;
}

// ─────────────────────────── QuizEngine（闯关/无尽）───────────────────────────

struct DrawArgs {
    int layer = 1;
    std::optional<std::string> force;
    std::optional<std::string> book;
    std::optional<int> difficulty;
    std::optional<double> theta;
    int newToday = 0;
    std::string mode = "campaign";
    bool confuse = false;
    bool en2en = false;
    int reviewQuota = 0;
    int reviewDone = 0;
};

static int coreWeight(const WordEntry* e) {
    if (!e) return 3;
    if (e->o == 1) return 100;
    switch (e->c) {
        case 5: return 60;
        case 4: return 45;
        case 3: return 30;
        case 2: return 18;
        case 1: return 10;
        default: return 3;
    }
}

static std::vector<std::string> collectUnseen(const std::vector<std::string>& bookWords,
                                               const Progress& progress,
                                               const WordBank165& bank,
                                               std::optional<int> tier) {
    std::vector<std::string> out;
    for (auto& w : bookWords) {
        if (progress_get(progress, w)) continue;
        const WordEntry* e = bank.entry(w);
        if (tier && (!e || e->t != *tier)) continue;
        out.push_back(w);
    }
    return out;
}

static std::string pickCoreWeighted(const WordBank165& bank, JavaRandom& rnd,
                                   const std::vector<std::string>& unseen) {
    std::vector<double> ws(unseen.size());
    double total = 0;
    for (size_t i = 0; i < unseen.size(); ++i) {
        ws[i] = coreWeight(bank.entry(unseen[i]));
        total += ws[i];
    }
    double r = rnd.nextDouble() * total;
    for (size_t i = 0; i < unseen.size(); ++i) {
        r -= ws[i];
        if (r <= 0) return unseen[i];
    }
    return unseen.back();
}

static int endlessTierFloor(int depth) {
    return std::min(3, 1 + (depth - 1) / gc::ENDLESS_TIER_EVERY);
}

static std::string pickFormKey(const WordBank165& bank, JavaRandom& rnd, RunState& rs,
                                const std::string& word) {
    const WordEntry* e = bank.entry(word);
    if (!e || e->x.is_null()) return "";
    if (rs.formGap < gc::FORM_REVIEW_GAP) return "";
    if (rnd.nextDouble() >= gc::FORM_QUESTION_PROB) return "";
    std::vector<std::string> candidates;
    for (auto& key : gc::formKeysForPos(e->p)) {
        std::string val = e->xForm(key);
        if (val.empty()) continue;
        std::string mark = word + "|" + key;
        auto it = rs.formSeen.find(mark);
        if (it != rs.formSeen.end() && it->second) continue;
        candidates.push_back(key);
    }
    if (candidates.empty()) return "";
    std::vector<std::string> irregular, regular;
    for (auto& key : candidates) {
        std::string val = e->xForm(key);
        if (gc::isIrregular(word, key, val)) irregular.push_back(key);
        else regular.push_back(key);
    }
    std::vector<std::string> pool;
    if (!irregular.empty() && rnd.nextDouble() < 0.85) pool = irregular;
    else if (!regular.empty()) pool = regular;
    else pool = irregular;
    return pool[rnd.nextInt((int)pool.size())];
}

static Quiz quizEngineDraw(const State& st, const DrawArgs& a, RunState& rs, Ctx& ctx) {
    const WordBank165& bank = *ctx.bank;
    JavaRandom& rnd = ctx.rnd;
    const Progress& progress = st.progress;
    int64_t now = st.now_ms;

    // 词书范围
    std::vector<std::string> bookWords;
    if (a.book) bookWords = bank.wordStringsByBook(*a.book);
    else for (auto& e : bank.words) bookWords.push_back(e.w);
    std::unordered_set<std::string> bookSet(bookWords.begin(), bookWords.end());

    // 难度档
    std::optional<int> tier;
    if (a.force) {
        tier.reset();
    } else if (a.theta) {
        tier = srs::adaptiveTier(*a.theta, rnd).tier;
    } else if (a.difficulty) {
        tier = *a.difficulty;
    } else {
        tier = a.book ? std::nullopt : std::optional<int>(std::min(a.layer, 3));
    }
    if (a.mode == "endless") {
        int floor = endlessTierFloor(a.layer);
        tier = tier ? std::max(*tier, floor) : std::optional<int>(floor);
    }
    if (a.mode == "campaign") {
        int floor = gc::CAMPAIGN_TIER()[layerIdx(a.layer)];
        tier = tier ? std::max(*tier, floor) : std::optional<int>(floor);
    }

    // 到期队列（V12.1 冷过滤队列与含冷却队列分开；V16.2 复习配额冻结）
    bool reviewCapped = a.reviewQuota > 0 && a.reviewDone >= a.reviewQuota;
    std::unordered_set<std::string> frozenDue;
    if (reviewCapped) {
        for (auto& [w, r] : progress) {
            if (r.due <= now && bookSet.count(w)) frozenDue.insert(w);
        }
    }
    std::vector<std::string> dl, dg, dlAll, dgAll;
    for (auto& w : srs::dueLearning(progress, now)) {
        if (!bookSet.count(w) || !rs.cap(w)) continue;
        if (frozenDue.count(w)) continue;
        dlAll.push_back(w);
        if (!rs.isCold(w)) dl.push_back(w);
    }
    for (auto& w : srs::dueGraduated(progress, now)) {
        if (!bookSet.count(w) || !rs.cap(w)) continue;
        if (frozenDue.count(w)) continue;
        dgAll.push_back(w);
        if (!rs.isCold(w)) dg.push_back(w);
    }
    std::vector<std::string> due = dl;
    due.insert(due.end(), dg.begin(), dg.end());

    // 本局错词待消化池（顽固优先）
    std::vector<std::string> replay;
    for (auto& [w, v] : rs.wrong) {
        if (!v) continue;
        if (!bookSet.count(w)) continue;
        if (!rs.cap(w)) continue;
        replay.push_back(w);
    }
    std::stable_sort(replay.begin(), replay.end(), [&](const std::string& x, const std::string& y) {
        const WordRec* rx = progress_get(progress, x);
        const WordRec* ry = progress_get(progress, y);
        int wx = rx ? rx->wrongCount : 0;
        int wy = ry ? ry->wrongCount : 0;
        bool sx = wx >= gc::WRONG_STUBBORN;
        bool sy = wy >= gc::WRONG_STUBBORN;
        if (sx != sy) return sx ? true : false;
        return wy > wx;
    });

    bool canNew = a.newToday < gc::NEW_CAP;
    bool tryNew = canNew && (due.empty() || rnd.nextDouble() < 0.35);

    std::string word;
    bool fromReview = false;
    bool wrongReplay = false;

    if (rs.replayGap >= gc::WRONG_REVIEW_GAP && !replay.empty()) {
        word = replay[0];
        fromReview = true;
        wrongReplay = true;
    }

    if (tryNew && !wrongReplay) {
        std::vector<std::string> unseen = collectUnseen(bookWords, progress, bank, tier);
        if (unseen.empty()) unseen = collectUnseen(bookWords, progress, bank, std::nullopt);
        if (!unseen.empty()) word = pickCoreWeighted(bank, rnd, unseen);
    }
    if (word.empty() && !due.empty()) {
        if (!dl.empty()) word = dl[rnd.nextInt((int)dl.size())];
        else word = dg[rnd.nextInt((int)dg.size())];
        fromReview = true;
    }
    if (word.empty()) {
        std::vector<std::string> learning;
        for (auto& [w, r] : progress) {
            if (!r.graduated && bookSet.count(w) && rs.cap(w) && !rs.isCold(w) && !frozenDue.count(w))
                learning.push_back(w);
        }
        std::stable_sort(learning.begin(), learning.end(), [&](const std::string& x, const std::string& y) {
            return progress_get(progress, y)->step > progress_get(progress, x)->step;
        });
        if (!learning.empty()) {
            int top = progress_get(progress, learning[0])->step;
            std::vector<std::string> topGroup;
            for (auto& w : learning) {
                if (progress_get(progress, w)->step == top) topGroup.push_back(w);
                else break;
            }
            word = topGroup[rnd.nextInt((int)topGroup.size())];
        }
    }
    if (word.empty() && canNew) {
        std::vector<std::string> unseen = collectUnseen(bookWords, progress, bank, tier);
        if (unseen.empty()) unseen = collectUnseen(bookWords, progress, bank, std::nullopt);
        if (!unseen.empty()) word = pickCoreWeighted(bank, rnd, unseen);
    }
    if (word.empty()) {
        std::vector<std::string> pool = dlAll;
        pool.insert(pool.end(), dgAll.begin(), dgAll.end());
        if (pool.empty()) {
            for (auto& [w, r] : progress) {
                if (bookSet.count(w) && rs.cap(w) && !frozenDue.count(w)) pool.push_back(w);
            }
        }
        if (pool.empty()) pool = bookWords;
        word = pool[rnd.nextInt((int)pool.size())];
    }

    // 重现计数与穿插计数
    if (rs.isWrong(word)) {
        rs.seen[word] = rs.seen.count(word) ? rs.seen.at(word) + 1 : 1;
    }
    rs.drawn[word] = rs.drawn.count(word) ? rs.drawn.at(word) + 1 : 1;
    rs.replayGap = wrongReplay ? 0 : rs.replayGap + 1;

    const WordRec* rec = progress_get(progress, word);
    std::string qtype = a.force ? *a.force : srs::typeForWord(rec);

    if (!a.force && a.mode == "campaign") {
        double bias = gc::CAMPAIGN_SPELL_BIAS()[layerIdx(a.layer)];
        if (bias > 0 && rnd.nextDouble() < bias) qtype = "spell";
    }
    if (qtype == "spell" && word.size() > 8) qtype = "cn2en";
    if (!a.force) qtype = guardSpell(rs, qtype, word);

    // V13.4 一词多形
    std::string formKey;
    if (!a.force && !wrongReplay && rec && rec->graduated) {
        formKey = pickFormKey(bank, rnd, rs, word);
    }
    if (!formKey.empty()) {
        rs.formGap = 0;
        rs.formSeen[word + "|" + formKey] = true;
    } else {
        rs.formGap++;
    }
    std::string baseQtype = qtype;
    if (!formKey.empty()) qtype = "form";

    // V13.5 英英模式
    bool toEn2en = false;
    if (formKey.empty() && a.en2en && !a.force && !wrongReplay && rec) {
        const WordEntry* e0 = bank.entry(word);
        if (e0 && !e0->effD2(a.book.value_or("")).empty()
            && rs.en2enGap >= gc::EN2EN_REVIEW_GAP
            && rnd.nextDouble() < gc::EN2EN_PROB) {
            toEn2en = true;
        }
    }
    if (toEn2en) rs.en2enGap = 0; else rs.en2enGap++;
    if (toEn2en) qtype = "en2en";

    // V13.10 熟词生义
    std::string senseText;
    if (formKey.empty() && !toEn2en && !a.force && !wrongReplay && rec && rec->graduated) {
        const WordEntry* eS = bank.entry(word);
        if (eS && !eS->s.is_null() && rs.senseGap >= gc::SENSE_GAP
            && rnd.nextDouble() < gc::SENSE_PROB) {
            std::vector<std::string> senseOpts;
            for (auto& [posK, arr] : eS->s.items()) {
                if (!arr.is_array()) continue;
                for (auto& mean : arr) {
                    std::string m = mean.is_string() ? mean.get<std::string>() : "";
                    if (m.empty()) continue;
                    std::string mark = word + "|" + m;
                    auto it = rs.senseSeen.find(mark);
                    if (it != rs.senseSeen.end() && it->second) continue;
                    senseOpts.push_back(m);
                }
            }
            if (!senseOpts.empty()) {
                senseText = senseOpts[rnd.nextInt((int)senseOpts.size())];
            }
        }
    }
    if (!senseText.empty()) {
        rs.senseGap = 0;
        rs.senseSeen[word + "|" + senseText] = true;
        qtype = "sense";
    } else {
        rs.senseGap++;
    }

    if (baseQtype != "spell") rs.exposed[word] = true;

    Quiz quiz = buildQuiz(bank, rnd, baseQtype, word, rec, rs, fromReview, -1,
                          a.book.value_or(""), a.confuse);
    quiz.wrongReplay = wrongReplay;

    if (!formKey.empty()) {
        const WordEntry* e = bank.entry(word);
        std::string correct = e ? e->xForm(formKey) : "";
        std::vector<std::string> opts = bank.formDistractors(formKey, correct, 3, rnd);
        opts.push_back(correct);
        rnd.shuffle(opts);
        quiz.qtype = "form";
        quiz.formKey = formKey;
        quiz.formLabel = gc::formLabel(formKey);
        quiz.options = opts; quiz.hasOptions = true;
        quiz.correct = correct;
        quiz.timeLimit = (int)gc::NORMAL_T;
    }
    if (toEn2en) {
        const WordEntry* e = bank.entry(word);
        std::vector<std::string> opts2 = bank.distractorWords(word, 3, a.book.value_or(""), a.confuse, rnd);
        opts2.push_back(word);
        rnd.shuffle(opts2);
        quiz.qtype = "en2en";
        quiz.d2 = e ? e->effD2(a.book.value_or("")) : "";
        quiz.options = opts2; quiz.hasOptions = true;
        quiz.correct = word;
        quiz.timeLimit = gc::EN2EN_TIME;
    }
    if (!senseText.empty()) {
        std::vector<std::string> opts3 = bank.distractorWords(word, 3, a.book.value_or(""), a.confuse, rnd);
        opts3.push_back(word);
        rnd.shuffle(opts3);
        quiz.qtype = "sense";
        quiz.senseMean = senseText;
        quiz.options = opts3; quiz.hasOptions = true;
        quiz.correct = word;
        quiz.timeLimit = (int)gc::NORMAL_T;
    }

    if (a.mode == "campaign") {
        int li = layerIdx(a.layer);
        if (quiz.qtype == "spell") quiz.timeLimit += gc::CAMPAIGN_SPELL_TIME_ADD()[li];
        else quiz.timeLimit = gc::CAMPAIGN_CHOICE_TIME()[li];
    }
    return quiz;
}

// ─────────────────────────── QuickEngine（快刷）───────────────────────────

static int levelIndex(const std::string& level) {
    if (level == "hard") return 1;
    if (level == "hell") return 2;
    return 0;
}

static double freqScore(const WordBank165& bank, const std::string& word) {
    const WordEntry* e = bank.entry(word);
    int f = e ? e->f : 999999;
    if (f >= 999999) return gc::QUICK_NO_FREQ_SCORE;
    double ref = gc::QUICK_FREQ_REF;
    return std::max(0.0, 1.0 - std::log10(std::max(1, f)) / std::log10(ref));
}

static void normWrongBy(WordRec& rec) {
    for (auto& level : gc::QUICK_LEVELS()) {
        if (!rec.wrongBy.count(level)) {
            std::map<std::string, int> row;
            for (auto& qt : WB_QTYPES()) row[qt] = 0;
            rec.wrongBy[level] = row;
        }
    }
}

static bool hasAnyError(WordRec& rec) {
    normWrongBy(rec);
    for (auto& [level, row] : rec.wrongBy)
        for (auto& [qt, v] : row) if (v > 0) return true;
    return false;
}

static double errorBoost(WordRec& rec) {
    normWrongBy(rec);
    double total = 0.0;
    for (int gi = 0; gi < 3; ++gi) {
        auto row = rec.wrongBy.find(gc::QUICK_LEVELS()[gi]);
        if (row == rec.wrongBy.end()) continue;
        int qi = 0;
        for (auto& qt : WB_QTYPES()) {
            int v = row->second.count(qt) ? row->second.at(qt) : 0;
            total += v * gc::QUICK_LEVEL_FACTOR()[gi] * gc::QUICK_QTYPE_FACTOR()[qi];
            qi++;
        }
    }
    return total * gc::QUICK_ERROR_COEFF;
}

static void markQuickWrong(WordRec& rec, const std::string& level, const std::string& qtype) {
    normWrongBy(rec);
    auto& row = rec.wrongBy[level];
    row[qtype] = row.count(qtype) ? row.at(qtype) + 1 : 1;
    rec.quickPass = false;
}

static void markQuickPass(WordRec& rec) {
    if (!hasAnyError(rec)) rec.quickPass = true;
}

static bool canSpell(const WordBank165& bank, const WordRec* rec, const std::string& word, int idx) {
    if (word.size() > 8) return false;
    WordRec def;
    if (!rec) rec = &def;
    if (rec->graduated) return srs::typeForWord(rec) == "spell";
    return rec->step >= (idx == 2 ? 2 : 3);
}

static double quickWeight(const WordBank165& bank, const std::string& word, const WordRec* rec, int idx) {
    double fs = freqScore(bank, word);
    double base = gc::QUICK_FLOOR()[idx]
        + gc::QUICK_BASE_FREQ()[idx] * std::pow(std::max(fs, 0.0), gc::QUICK_FREQ_POW()[idx]);
    if (!rec) return std::max(0.0, base);
    double eb = errorBoost(const_cast<WordRec&>(*rec));
    double w = base * (1.0 + eb);
    if (!hasAnyError(const_cast<WordRec&>(*rec)) && rec->quickPass) {
        double suppress = idx == 2 ? gc::QUICK_PASS_SUPPRESS_HELL
                        : idx == 1 ? gc::QUICK_PASS_SUPPRESS_HARD : 1.0;
        w = base * suppress + gc::QUICK_CAROUSEL;
    }
    return std::max(0.0, w);
}

static std::string weightedPick(JavaRandom& rnd, const std::vector<std::string>& items,
                                const std::vector<double>& weights) {
    double total = 0;
    for (double w : weights) total += w;
    double r = rnd.nextDouble() * total;
    for (size_t i = 0; i < items.size(); ++i) {
        r -= weights[i];
        if (r <= 0) return items[i];
    }
    return items.back();
}

static bool isScheduled(const RunState& rs, const std::string& w) {
    auto it = rs.quickSch.find(w);
    return it != rs.quickSch.end() && it->second[2] > 0;
}

static Quiz quickBuild(const WordBank165& bank, JavaRandom& rnd, int idx, const std::string& level,
                       const std::string& qt, const std::string& w, const WordRec* rec,
                       RunState& rs, const std::string& book) {
    if (rs.isWrong(w)) rs.seen[w] = rs.seen.count(w) ? rs.seen.at(w) + 1 : 1;
    rs.drawn[w] = rs.drawn.count(w) ? rs.drawn.at(w) + 1 : 1;
    if (qt != "spell") rs.exposed[w] = true;
    Quiz q = buildQuiz(bank, rnd, qt, w, rec, rs, false,
                       gc::QUICK_SPELL_TIME_ADD()[idx], book, false);
    q.quickLevel = level;
    q.hasQuickLevel = true;
    q.timeLimit = (qt == "spell") ? q.timeLimit : gc::QUICK_CHOICE_T;
    return q;
}

static std::string quickChoiceQType(JavaRandom& rnd) {
    return rnd.nextBoolean() ? "en2cn" : "cn2en";
}

static std::string maybeConvertJudge(JavaRandom& rnd, const std::string& qt) {
    if (qt == "judge" && rnd.nextDouble() < 0.9) return quickChoiceQType(rnd);
    return qt;
}

static std::string normQType(JavaRandom& rnd, int idx, const std::string& qt) {
    if (idx == 0 && qt == "spell") return quickChoiceQType(rnd);
    return qt;
}

static Quiz quickDraw(const State& st, const std::string& level, const std::string& book,
                      RunState& rs, Ctx& ctx) {
    const WordBank165& bank = *ctx.bank;
    JavaRandom& rnd = ctx.rnd;
    const Progress& progress = st.progress;
    int idx = levelIndex(level);

    std::vector<const WordEntry*> pool, highPool;
    for (auto& e : bank.words) {
        if (!book.empty() && !e.inBook(book)) continue;
        pool.push_back(&e);
        if (freqScore(bank, e.w) >= 0.5) highPool.push_back(&e);
    }
    const std::vector<const WordEntry*>* effectivePool =
        (!highPool.empty() && rnd.nextDouble() < 0.9) ? &highPool : &pool;

    // 路径 0：V15.7 新词调度重投
    if (idx == 0) {
        std::string due;
        int dueAt = INT_MAX;
        for (auto& [w, sc] : rs.quickSch) {
            if (sc[0] >= 4) continue;
            const WordRec* r0 = progress_get(progress, w);
            if (r0 && r0->graduated) continue;
            if (sc[2] > 0 && sc[2] <= rs.drawnTotal && sc[2] < dueAt) {
                due = w; dueAt = sc[2];
            }
        }
        if (!due.empty()) {
            auto& sc = rs.quickSch[due];
            sc[0]++;
            sc[2] = -1;
            const WordRec* rec = progress_get(progress, due);
            WordRec def;
            return quickBuild(bank, rnd, idx, level, quickChoiceQType(rnd), due,
                              rec ? rec : &def, rs, book);
        }
    }

    // 路径 1：局内进阶队列
    double r = rnd.nextDouble();
    if (!rs.advQueue.empty() && r < gc::QUICK_ADV_PICK()[idx]) {
        std::string pick;
        for (auto& w : rs.advQueue) {
            if (isScheduled(rs, w)) continue;
            const WordRec* cand = progress_get(progress, w);
            if (cand && bank.byWord.count(w) && rs.cap(w)) { pick = w; break; }
        }
        if (!pick.empty()) {
            rs.advQueue.erase(std::remove(rs.advQueue.begin(), rs.advQueue.end(), pick),
                              rs.advQueue.end());
            const WordRec* rec = progress_get(progress, pick);
            std::string qt = normQType(rnd, idx, guardSpell(rs, srs::typeForWord(rec), pick));
            return quickBuild(bank, rnd, idx, level, qt, pick, rec, rs, book);
        }
    }

    // 路径 2：新词
    if (rnd.nextDouble() < gc::QUICK_NEW_PICK()[idx]) {
        std::vector<std::string> unseen;
        std::vector<double> uw;
        for (auto* e : *effectivePool) {
            std::string w = e->w;
            if (progress_get(progress, w) || !rs.cap(w)) continue;
            if (rs.isCold(w)) continue;
            double wt = quickWeight(bank, w, nullptr, idx) * gc::QUICK_NEW_BOOST()[idx];
            if (wt > 0) { unseen.push_back(w); uw.push_back(wt); }
        }
        if (!unseen.empty()) {
            std::string w = weightedPick(rnd, unseen, uw);
            return quickBuild(bank, rnd, idx, level, quickChoiceQType(rnd), w, nullptr, rs, book);
        }
    }

    // 路径 3：全池加权
    std::vector<std::string> spellWords;
    std::vector<double> spellW;
    if (idx != 0) {
        for (auto* e : *effectivePool) {
            std::string w = e->w;
            const WordRec* rec = progress_get(progress, w);
            if (!rs.cap(w) || !canSpell(bank, rec, w, idx)) continue;
            double wt = quickWeight(bank, w, rec, idx);
            if (wt > 0) { spellWords.push_back(w); spellW.push_back(wt); }
        }
        if (!spellWords.empty()) {
            std::vector<std::string> cw; std::vector<double> cW;
            for (size_t i = 0; i < spellWords.size(); ++i) {
                if (!rs.isCold(spellWords[i])) { cw.push_back(spellWords[i]); cW.push_back(spellW[i]); }
            }
            if (!cw.empty()) { spellWords = cw; spellW = cW; }
        }
    }

    std::string word, qtype;
    if (!spellWords.empty() && rnd.nextDouble() < gc::QUICK_SPELL_BIAS()[idx]) {
        word = weightedPick(rnd, spellWords, spellW);
        qtype = guardSpell(rs, "spell", word);
    } else {
        std::vector<std::string> words;
        std::vector<double> ws;
        for (auto* e : *effectivePool) {
            std::string w = e->w;
            if (!rs.cap(w) || isScheduled(rs, w)) continue;
            const WordRec* rec = progress_get(progress, w);
            double wt = quickWeight(bank, w, rec, idx);
            if (wt > 0) { words.push_back(w); ws.push_back(wt); }
        }
        if (words.empty()) {
            for (auto* e : *effectivePool) {
                std::string w = e->w;
                if (rs.cap(w) && !isScheduled(rs, w)) { words.push_back(w); ws.push_back(1.0); }
            }
            if (words.empty()) {
                for (auto* e : *effectivePool) {
                    std::string w = e->w;
                    if (rs.cap(w)) { words.push_back(w); ws.push_back(1.0); }
                }
            }
        }
        std::vector<std::string> cw; std::vector<double> cW;
        for (size_t i = 0; i < words.size(); ++i) {
            if (!rs.isCold(words[i])) { cw.push_back(words[i]); cW.push_back(ws[i]); }
        }
        if (!cw.empty()) { words = cw; ws = cW; }
        word = weightedPick(rnd, words, ws);
        const WordRec* rec = progress_get(progress, word);
        qtype = normQType(rnd, idx, srs::typeForWord(rec));
        if (qtype == "spell" && word.size() > 8) qtype = "cn2en";
        qtype = maybeConvertJudge(rnd, qtype);
        qtype = normQType(rnd, idx, guardSpell(rs, qtype, word));
    }
    const WordRec* rec = progress_get(progress, word);
    return quickBuild(bank, rnd, idx, level, qtype, word, rec, rs, book);
}

static std::optional<std::string> optStr(const json& body, const char* k) {
    auto it = body.find(k);
    if (it == body.end() || it->is_null()) return std::nullopt;
    if (it->is_string()) return it->get<std::string>();
    return it->dump();
}

static void graduateQuick(WordRec& rec, int64_t nowMs) {
    rec.graduated = true;
    rec.state = "FAMILIAR";
    rec.stage = 0;
    rec.streak = 0;
    rec.due = nowMs + (int64_t)gc::SRS_LADDER()[0] * 60000LL;
}

// ─────────────────────────── /quiz/draw ───────────────────────────

Result route_quiz_draw(const State& st, const json& body, Ctx& ctx) {
    Result res;
    std::string mode = jget_str(body, "mode", "campaign");
    auto quickLevel = optStr(body, "quick_level");
    RunState rs = runStateFromJson(body.contains("run_state") ? body["run_state"] : json(nullptr));

    Quiz q;
    if (mode == "quick" && quickLevel) {
        std::string book = optStr(body, "book").value_or("");
        q = quickDraw(st, *quickLevel, book, rs, ctx);
    } else {
        DrawArgs a;
        a.layer = jget_int(body, "layer", 1);
        a.force = optStr(body, "force");
        a.book = optStr(body, "book");
        a.mode = mode;
        auto dit = body.find("difficulty");
        if (dit != body.end() && !dit->is_null()) a.difficulty = jget_int(body, "difficulty", 0);
        bool adaptive = jget_bool(body, "adaptive", true);
        a.theta = adaptive ? std::optional<double>(st.theta) : std::nullopt;
        a.newToday = st.agg.new_today;
        a.confuse = jget_bool(body, "enemy_confuse", false);
        a.en2en = st.settings.en2en_on;
        a.reviewQuota = st.reviewQuota();
        a.reviewDone = st.reviewDone();
        q = quizEngineDraw(st, a, rs, ctx);
    }
    res.response = quizToJson(q);
    res.response["run_state"] = runStateToJson(rs);
    return res;
}

// ─────────────────────────── /quiz/answer ───────────────────────────

Result route_quiz_answer(const State& st, const json& body, Ctx& ctx) {
    Result res;
    const WordBank165& bank = *ctx.bank;
    JavaRandom& rnd = ctx.rnd;

    std::string word = jget_str(body, "word", "");
    std::string qtype = jget_str(body, "qtype", "");
    std::string answer = jget_str(body, "answer", "");
    std::string book = jget_str(body, "book", "");
    double timeLimit = jget_double(body, "time_limit", 6);
    double remain = jget_double(body, "remain", 0);
    int combo = jget_int(body, "combo", 0);
    bool crit = jget_bool(body, "crit", false);
    double critMult = jget_double(body, "crit_mult", 2.0);
    double cardMult = jget_double(body, "card_mult", 1.0);
    double critChance = jget_double(body, "crit_chance", 0.0);
    double lifestealPct = jget_double(body, "lifesteal_pct", 0.0);
    bool kill = jget_bool(body, "kill", false);
    std::string killKind = jget_str(body, "kill_kind", "normal");
    bool champion = jget_bool(body, "champion", false);
    auto shownOpt = optStr(body, "shown");
    std::string mode = jget_str(body, "mode", "campaign");
    auto quickLevel = optStr(body, "quick_level");
    RunState rs = runStateFromJson(body.contains("run_state") ? body["run_state"] : json(nullptr));
    std::string formKey = jget_str(body, "form_key", "");

    const WordEntry* entry = bank.entry(word);
    if (!entry) throw std::runtime_error("词条不存在: " + word);

    bool isCorrect;
    if (qtype == "judge") {
        std::string truth = (shownOpt && entry->effM(book) == *shownOpt) ? "yes" : "no";
        isCorrect = truth == answer;
    } else if (qtype == "form") {
        std::string truth = entry->xForm(formKey);
        isCorrect = !truth.empty() && to_lower(trim(answer)) == to_lower(trim(truth));
    } else {
        std::string correctVal = (qtype == "en2cn") ? entry->effM(book) : entry->w;
        isCorrect = to_lower(trim(answer)) == to_lower(trim(correctVal));
    }

    bool fast = isCorrect && dmg::isFast(qtype, timeLimit, remain);
    int64_t nowMs = st.now_ms;
    int64_t nowSec = nowMs / 1000;

    if (!isCorrect) rs.markWrong(word);
    else rs.correctOnce[word] = true;

    const WordRec* oldRec = progress_get(st.progress, word);
    std::string state = oldRec ? oldRec->state : "NEW";
    int runMisses = rs.runMisses(word);

    json meta = st.meta;
    json altar = json::object();
    if (meta.contains("altar") && meta["altar"].is_object()) altar = meta["altar"];
    int edgeLv = jget_int(altar, "edge", 0);
    int greedLv = jget_int(altar, "greed", 0);
    int saintLv = jget_int(altar, "saint", 0);
    int baseDamage = gc::BASE_DAMAGE + edgeLv;

    int dmg = 0, healBack = 0;
    dmg::Result dr{0, json::object()};
    bool hasDr = false;
    if (isCorrect) {
        if (!crit && critChance > 0 && rnd.nextDouble() < critChance) crit = true;
        dr = dmg::calc(word, state, combo, qtype, timeLimit, remain, runMisses,
                       crit, critMult, cardMult, baseDamage);
        dmg = dr.total;
        hasDr = true;
        if (lifestealPct > 0) healBack = (int)java_round(dmg * lifestealPct);
    }

    int souls = jget_int(body, "souls", 0);
    int soulGain = 0;
    if (isCorrect && kill && mode != "quick") {
        int reward = (killKind == "boss") ? 60 : (killKind == "elite") ? 35 : 15;
        if (champion) reward = java_round_int((float)reward * 1.5f);
        double quality = (qtype == "spell") ? 1.2 : (fast ? 1.3 : 1.0);
        reward = java_round_int(reward * quality * (1.0 + 0.08 * greedLv + 0.15 * saintLv));
        soulGain = reward;
        souls += reward;
        meta["souls"] = jget_int(meta, "souls", 0) + reward;
    }

    WordRec newRec = oldRec ? *oldRec : WordRec();
    bool wasGraduated = oldRec && oldRec->graduated;
    bool wasDue = oldRec && oldRec->due <= nowMs;
    srs::schedule(newRec, isCorrect, fast, nowMs);

    if (mode == "quick" && quickLevel) {
        if (!isCorrect) markQuickWrong(newRec, *quickLevel, qtype);
        else markQuickPass(newRec);
        rs.drawnTotal++;
        if (*quickLevel == "normal" && !newRec.graduated) {
            auto it = rs.quickSch.find(word);
            if (it == rs.quickSch.end()) {
                rs.quickSch[word] = {1, 0, -1, 0};
                it = rs.quickSch.find(word);
            }
            auto& sc = it->second;
            if (sc[2] == -1) {
                if (isCorrect) {
                    sc[1]++;
                    bool clean = sc[3] == 0;
                    if ((clean && sc[1] >= 2) || sc[1] >= 3) {
                        graduateQuick(newRec, nowMs);
                        rs.quickSch.erase(word);
                    } else {
                        sc[2] = rs.drawnTotal + (sc[1] == 1 ? 10 : sc[1] == 2 ? 15 : 25);
                    }
                } else {
                    sc[1] = 0;
                    sc[3] = 1;
                    sc[2] = rs.drawnTotal + 5;
                }
                if (sc[0] >= 4 && rs.quickSch.count(word)) {
                    if (!newRec.graduated) graduateQuick(newRec, nowMs);
                    rs.quickSch.erase(word);
                }
            }
        }
        if (isCorrect && !newRec.graduated
            && std::find(rs.advQueue.begin(), rs.advQueue.end(), word) == rs.advQueue.end()
            && (int)rs.advQueue.size() < gc::QUICK_ADV_QUEUE_MAX) {
            rs.advQueue.push_back(word);
        }
    }

    double newTheta = srs::updateTheta(st.theta, isCorrect, fast);
    int intervalMin = (int)std::max(1.0, (double)(newRec.due - nowMs) / 60000.0);

    // mutations 顺序：set_theta → upsert_rec → insert_answer → prefs_set → save_meta
    res.mutations.push_back(mut_theta(newTheta));
    res.mutations.push_back(mut_upsert(word, newRec, nowSec));
    res.mutations.push_back(mut_answer(word, qtype, isCorrect, dmg, nowSec));
    if (wasDue && rs.wrong.find(word) == rs.wrong.end()) {
        int done = st.reviewDone();
        res.mutations.push_back(mut_prefs(st.todayDay(), done + 1));
    }

    bool isNewWord = oldRec == nullptr;
    int xpGain = isCorrect ? (rh::XP_CORRECT + (isNewWord ? rh::XP_NEW_WORD : 0)) : 0;
    if (isCorrect) rh::addXp(meta, xpGain);
    rh::checkAch(meta, combo, st.agg.mastered_count);
    res.mutations.push_back(mut_meta(meta));

    json out = json::object();
    out["correct"] = isCorrect;
    out["fast"] = fast;
    out["damage"] = dmg;
    out["detail"] = hasDr ? dr.detail : json::object();

    std::string correctAnswerVal;
    if (qtype == "form") {
        correctAnswerVal = entry->xForm(formKey);
    } else if (qtype == "spell") {
        correctAnswerVal = entry->w;
    } else if (qtype == "judge") {
        correctAnswerVal = (shownOpt && entry->effM(book) == *shownOpt) ? "yes" : "no";
    } else if (qtype == "cn2en" || qtype == "en2en" || qtype == "sense") {
        correctAnswerVal = entry->w;
    } else {
        correctAnswerVal = entry->effM(book);
    }
    out["correct_answer"] = correctAnswerVal;
    if (qtype == "judge") out["correct_mean"] = entry->effM(book);

    out["state"] = newRec.state;
    out["wrong_count"] = newRec.wrongCount;
    out["grade"] = newRec.wrongCount > 0 ? srs::gradeOf(newRec.wrongCount) : 0;
    out["digested"] = isCorrect && rs.isWrong(word);
    out["just_graduated"] = isCorrect && !wasGraduated && newRec.graduated;
    out["theta"] = newTheta;
    out["due_min"] = intervalMin;
    out["step"] = newRec.step;
    out["graduated"] = newRec.graduated;
    out["stage"] = newRec.stage;
    out["run_state"] = runStateToJson(rs);
    out["xp"] = jget_int(meta, "xp", 0);
    out["xp_gained"] = xpGain;
    out["level"] = jget_int(meta, "level", 1);
    out["crit"] = crit;
    out["heal_back"] = healBack;
    out["souls"] = souls;
    out["soul_gain"] = soulGain;
    out["is_new_word"] = isNewWord;
    out["new_ach"] = rh::takeNewAch(meta);
    res.response = out;
    return res;
}

WD165_ROUTE("/quiz/draw", route_quiz_draw);
WD165_ROUTE("/quiz/answer", route_quiz_answer);

}  // namespace wd165
