// V16.5 元数据/聚合路由（模块 C）：/auth/guest /bank/meta /review/due /wrongbook
// /wrongbook/review /stats/daily /stats/book /progress/finish /progress/reset。
// 语义逐行对照 android/.../server/BackendRouter.java；聚合值已由 Java 侧算好放在 st.agg。
// 冻结共享层：common/game_config/word_rec/word_bank165/srs_engine/state/routes/router_helpers。
#include "v165/routes.h"
#include "v165/srs_engine.h"
#include "v165/game_config.h"
#include "v165/router_helpers.h"

namespace wd165 {

namespace {

// save_meta 落库口径：仅 ProgressStore.saveMeta 读取的字段（剔除瞬态 new_ach）。
json cleanMeta(const json& meta) {
    json m = json::object();
    m["level"] = jget_int(meta, "level", 1);
    m["xp"] = jget_int(meta, "xp", 0);
    m["streak"] = jget_int(meta, "streak", 0);
    m["last_day"] = jget_long(meta, "last_day", 0);
    m["endless_best"] = jget_int(meta, "endless_best", 0);
    m["ach"] = (meta.contains("ach") && meta["ach"].is_array()) ? meta["ach"] : json::array();
    m["souls"] = jget_int(meta, "souls", 0);
    m["essence"] = jget_int(meta, "essence", 0);
    auto alt = meta.find("altar");
    m["altar"] = (alt != meta.end() && alt->is_object()) ? *alt : json::object();
    return m;
}

json achOf(const json& meta) {
    return (meta.contains("ach") && meta["ach"].is_array()) ? meta["ach"] : json::array();
}

}  // namespace

// ── /auth/guest：ensureLocalUser 已在 Java 侧完成，st.token 即其结果；无 mutation。 ──
Result route_guest(const State& st, const json& /*body*/, Ctx& /*ctx*/) {
    Result res;
    res.response["token"] = st.token;
    res.response["user_id"] = 1;   // ProgressStore.LOCAL_USER_ID = 1L
    res.response["name"] = "词灵使";
    return res;
}

// ── /bank/meta：词库元信息（books/difficulties/counts 透传；total/source 防御兜底）。 ──
Result route_bank_meta(const State& /*st*/, const json& /*body*/, Ctx& ctx) {
    Result res;
    const json& meta = ctx.bank->meta;
    res.response["books"] = meta.contains("books") ? meta["books"] : json::array();
    res.response["difficulties"] = meta.contains("difficulties") ? meta["difficulties"] : json::array();
    res.response["counts"] = meta.contains("counts") ? meta["counts"] : json::object();
    res.response["total"] = meta.contains("total") && meta["total"].is_number()
                                ? meta["total"].get<int>()
                                : 8920;
    res.response["source"] = meta.contains("source") && meta["source"].is_string()
                                  ? meta["source"].get<std::string>()
                                  : "ECDICT";
    return res;
}

// ── /review/due：到期队列 + 新词/复习配额。book 参数 Java 侧亦未使用。 ──
Result route_review_due(const State& st, const json& /*body*/, Ctx& /*ctx*/) {
    Result res;
    auto dl = srs::dueLearning(st.progress, st.now_ms);
    auto dg = srs::dueGraduated(st.progress, st.now_ms);
    int quota = st.reviewQuota();
    int done = st.reviewDone();
    res.response["due_learning"] = dl;
    res.response["due_graduated"] = dg;
    res.response["learning_count"] = (int)dl.size();
    res.response["review_count"] = (int)dg.size();
    res.response["new_today"] = st.agg.new_today;
    res.response["theta"] = st.theta;
    res.response["new_cap"] = 20;
    res.response["target_rate"] = 0.85;
    res.response["review_quota"] = quota;
    res.response["review_done"] = done;
    res.response["review_remaining"] = quota == 0 ? -1 : std::max(0, quota - done);
    return res;
}

// ── /wrongbook：错词分级清单（grade desc / wrongCount desc，stable）+ wrong_by 标签。 ──
Result route_wrongbook(const State& st, const json& /*body*/, Ctx& ctx) {
    Result res;
    auto rows = srs::wrongBook(st.progress, *ctx.bank);
    json words = json::array();
    int hard = 0, easy = 0, nw = 0;
    for (const auto& r : rows) {
        json o;
        o["word"] = r.word;
        o["pos"] = r.pos;
        o["mean"] = r.mean;
        o["wrong_count"] = r.wrongCount;
        o["grade"] = r.grade;
        json tags = json::array();
        const WordRec* rec = progress_get(st.progress, r.word);
        if (rec != nullptr) {
            for (const auto& lv : WB_LEVELS()) {
                for (const auto& qt : WB_QTYPES()) {
                    int n = rec->wrongByGet(lv, qt);
                    if (n > 0) tags.push_back(lv + "/" + qt + ":" + std::to_string(n));
                }
            }
        }
        o["wrong_by"] = tags;
        words.push_back(o);
        if (r.grade == 3) hard++;
        else if (r.grade == 2) easy++;
        else nw++;
    }
    json summary;
    summary["total"] = (int)rows.size();
    summary["hard"] = hard;
    summary["easy"] = easy;
    summary["new"] = nw;
    res.response["summary"] = summary;
    res.response["words"] = words;
    return res;
}

// ── /wrongbook/review：记住 → 状态推进/立即到期/清错；未记住 → 回 LEARNING +1 天。 ──
Result route_wrongbook_review(const State& st, const json& body, Ctx& /*ctx*/) {
    Result res;
    std::string word = jget_str(body, "word", "");
    bool remembered = jget_bool(body, "remembered", false);

    WordRec rec;
    if (const WordRec* old = progress_get(st.progress, word)) rec = *old;

    if (remembered) {
        rec.state = srs::advanceState(rec.state);
        rec.step = std::max(rec.step, 2);
        rec.due = st.now_ms;
        rec.wrongCount = 0;
        rec.wrongBy.clear();
        rec.quickPass = true;
    } else {
        rec.wrongCount++;
        rec.state = "LEARNING";
        rec.due = st.now_ms + 1440 * 60000LL;
    }

    res.mutations.push_back(mut_upsert(word, rec, st.nowSec()));

    res.response["word"] = word;
    res.response["state"] = rec.state;
    res.response["wrong_count"] = rec.wrongCount;
    res.response["grade"] = rec.wrongCount > 0 ? srs::gradeOf(rec.wrongCount) : 0;
    return res;
}

// ── /stats/daily：今日答题/新词/打卡 + 等级/称号/火花/圣辉/到期计数 + 成就/精华/祭坛。 ──
Result route_stats_daily(const State& st, const json& /*body*/, Ctx& /*ctx*/) {
    Result res;
    int questions = st.agg.daily_questions;
    int correct = st.agg.daily_correct;
    double accuracy = questions > 0
        ? (double)java_round((double)correct / questions * 1000.0) / 10.0
        : 0;

    // readDailyGoal：非法值回退默认 40 / 15。
    int qGoal = st.settings.daily_q;
    int nGoal = st.settings.daily_n;
    if (qGoal < 5 || qGoal > 200) qGoal = 40;
    if (nGoal < 1 || nGoal > 100) nGoal = 15;

    json daily;
    daily["questions"] = questions;
    daily["correct"] = correct;
    daily["accuracy"] = accuracy;
    daily["new_words"] = st.agg.new_today;
    daily["run"] = st.agg.daily_run;
    daily["questions_goal"] = qGoal;
    daily["new_words_goal"] = nGoal;
    daily["run_goal"] = 1;

    int level = jget_int(st.meta, "level", 1);
    int streak = jget_int(st.meta, "streak", 0);
    auto altIt = st.meta.find("altar");
    json altar = (altIt != st.meta.end() && altIt->is_object()) ? *altIt : json::object();
    bool saint = altar.is_object() && jget_int(altar, "saint", 0) == 1;

    auto dl = srs::dueLearning(st.progress, st.now_ms);
    auto dg = srs::dueGraduated(st.progress, st.now_ms);

    res.response["level"] = level;
    res.response["xp"] = jget_int(st.meta, "xp", 0);
    res.response["xp_needed"] = rh::XP_BASE * level;
    res.response["streak"] = streak;
    res.response["title_stage"] = gc::titleStage(level);
    res.response["spark_stage"] = gc::sparkStage(streak);
    res.response["saint"] = saint;
    res.response["theta"] = st.theta;
    res.response["endless_best"] = jget_int(st.meta, "endless_best", 0);
    res.response["ach"] = achOf(st.meta);
    res.response["daily"] = daily;
    res.response["souls"] = jget_int(st.meta, "souls", 0);
    res.response["due_learning"] = (int)dl.size();
    res.response["due_graduated"] = (int)dg.size();
    res.response["new_today"] = st.agg.new_today;
    res.response["new_cap"] = rh::DAILY_NEW_WORDS;
    res.response["target_rate"] = 0.85;
    res.response["mastered_total"] = st.agg.mastered_count;
    res.response["best_correct"] = st.agg.best_run_correct;
    res.response["essence"] = jget_int(st.meta, "essence", 0);
    res.response["altar"] = altar;
    return res;
}

// ── /stats/book：单书 total / mastered / seen / pct。 ──
Result route_stats_book(const State& st, const json& body, Ctx& ctx) {
    Result res;
    auto it = body.find("book");
    std::string book;
    if (it == body.end() || it->is_null()) throw std::runtime_error("缺少 book 参数");
    book = it->get<std::string>();

    int total = 0, mastered = 0, seen = 0;
    for (const auto& e : ctx.bank->words) {
        if (!e.inBook(book)) continue;
        total++;
        const WordRec* r = progress_get(st.progress, e.w);
        if (r != nullptr) {
            seen++;
            if (r->state == "MASTERED") mastered++;
        }
    }
    double pct = total > 0
        ? (double)java_round((double)mastered / total * 1000.0) / 10.0
        : 0;
    res.response["book"] = book;
    res.response["total"] = total;
    res.response["mastered"] = mastered;
    res.response["seen"] = seen;
    res.response["pct"] = pct;
    return res;
}

// ── /progress/finish：结算一局。mutation 顺序对照 Java：
// insertAnswer(__run__) → markStreak(改 meta) → 成就/精华/圣辉 → saveMeta → insertRun。 ──
Result route_progress_finish(const State& st, const json& body, Ctx& /*ctx*/) {
    Result res;
    std::string mode = jget_str(body, "mode", "campaign");
    int layer = jget_int(body, "layer", 1);
    bool win = jget_bool(body, "win", false);
    int maxCombo = jget_int(body, "max_combo", 0);
    int cards = jget_int(body, "cards", 0);
    int correct = jget_int(body, "correct", 0);
    int questions = jget_int(body, "questions", 0);
    int wrong = jget_int(body, "wrong", 0);
    int kills = jget_int(body, "kills", 0);
    int runSouls = jget_int(body, "souls", 0);

    json meta = st.meta;

    // 词典卡成就（cards5 / cards10）
    if (cards >= 5) rh::unlock(meta, "cards5");
    if (cards >= 10) rh::unlock(meta, "cards10");

    // 累计掌握成就（master30 / master60，幂等补解锁）
    int mastered = st.agg.mastered_count;
    if (mastered >= 30) rh::unlock(meta, "master30");
    if (mastered >= 60) rh::unlock(meta, "master60");

    // 词魂余额：击杀时已在 answer 路径入账 DB，此处只读回，不重复发放。
    int souls = jget_int(meta, "souls", 0);

    // 无尽：刷新最深纪录，按纪录解锁 endless5 / endless10。
    if (mode == "endless") {
        int best = jget_int(meta, "endless_best", 0);
        if (layer > best) {
            meta["endless_best"] = layer;
            best = layer;
        }
        if (best >= 5) rh::unlock(meta, "endless5");
        if (best >= 10) rh::unlock(meta, "endless10");
    }

    // ① insertAnswer("__run__","run",true,0,nowSec) —— 先于 markStreak。
    res.mutations.push_back(mut_answer("__run__", "run", true, 0, st.nowSec()));

    // ② 打卡（改 meta；streak3/streak7 在此追加进 ach）。Java 内部 saveMeta 在 C++ 侧合并到最后一次 save_meta。
    rh::markStreak(meta, st.today0Sec());

    // 远征成就：首胜 + 各层 Boss。
    if (mode == "campaign") {
        rh::unlock(meta, "first_win");
        if (layer >= 1) rh::unlock(meta, "boss1");
        if (layer >= 2) rh::unlock(meta, "boss2");
        if (layer >= 3) rh::unlock(meta, "boss3");
    }
    if (maxCombo >= 10) rh::unlock(meta, "combo10");
    if (correct >= 50) rh::unlock(meta, "correct50");

    // 精华凝炼：快刷 min(15, questions/10)；无尽 round(souls*0.25)；远征 胜0.30/负0.25。
    int essenceGain;
    if (mode == "quick") {
        essenceGain = std::min(15, questions / 10);
    } else if (mode == "endless") {
        essenceGain = java_round_int(runSouls * 0.25);
    } else {
        essenceGain = java_round_int(win ? runSouls * 0.30 : runSouls * 0.25);
    }
    int essence = jget_int(meta, "essence", 0) + essenceGain;
    meta["essence"] = essence;

    // 圣辉彩蛋：称号 4 阶 + 火花 4 阶首次双满触发。
    bool saintTriggered = false;
    auto altIt = meta.find("altar");
    json altar = (altIt != meta.end() && altIt->is_object()) ? *altIt : json::object();
    if (jget_int(altar, "saint", 0) == 0
        && gc::titleStage(jget_int(meta, "level", 1)) >= 3
        && gc::sparkStage(jget_int(meta, "streak", 0)) >= 3) {
        altar["saint"] = 1;
        meta["altar"] = altar;
        rh::unlock(meta, "saint_awakened");
        saintTriggered = true;
    }

    // ③ saveMeta（精华/圣辉计算完成后）。
    res.mutations.push_back(mut_meta(cleanMeta(meta)));

    // ④ insertRun（最后）。
    res.mutations.push_back(mut_run(mode, win, layer, questions, correct, wrong,
                                    maxCombo, kills, runSouls, st.nowSec()));

    res.response["ok"] = true;
    res.response["endless_best"] = jget_int(meta, "endless_best", 0);
    res.response["level"] = jget_int(meta, "level", 1);
    res.response["xp"] = jget_int(meta, "xp", 0);
    res.response["streak"] = jget_int(meta, "streak", 0);
    res.response["souls"] = souls;
    res.response["essence"] = essence;
    res.response["essence_gained"] = essenceGain;
    res.response["saint_triggered"] = saintTriggered;
    res.response["ach"] = achOf(meta);
    return res;
}

// ── /progress/reset：清空全部学习进度（reset_all）。 ──
Result route_progress_reset(const State& /*st*/, const json& /*body*/, Ctx& /*ctx*/) {
    Result res;
    res.mutations.push_back(mut_reset());
    res.response["ok"] = true;
    return res;
}

WD165_ROUTE("/auth/guest", route_guest);
WD165_ROUTE("/bank/meta", route_bank_meta);
WD165_ROUTE("/review/due", route_review_due);
WD165_ROUTE("/wrongbook", route_wrongbook);
WD165_ROUTE("/wrongbook/review", route_wrongbook_review);
WD165_ROUTE("/stats/daily", route_stats_daily);
WD165_ROUTE("/stats/book", route_stats_book);
WD165_ROUTE("/progress/finish", route_progress_finish);
WD165_ROUTE("/progress/reset", route_progress_reset);

// 锚点符号：静态库链接时迫使本目标文件被提取，WD165_ROUTE 静态注册初始化方可执行。
void anchor_routes_meta() {}

}  // namespace wd165
