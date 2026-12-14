// State / Result / Ctx（JNI 无状态计算核心契约）。冻结。见 CONTRACT.md §3/§4/§7。
#pragma once
#include "common.h"
#include "word_rec.h"
#include "word_bank165.h"
#include <string>

namespace wd165 {

struct Settings {
    bool en2en_on = false;
    int review_quota = 50;
    int review_done_day = -1;
    int review_done = 0;
    int daily_q = 40;
    int daily_n = 15;
};
struct Agg {
    int new_today = 0, mastered_count = 0, daily_questions = 0, daily_correct = 0,
        daily_run = 0, best_run_correct = 0;
};

struct State {
    int64_t now_ms = 0;
    int64_t rng_state = 0;
    double theta = 1.5;
    json meta = json::object();
    Progress progress;                 // 有序（Java HashMap 迭代序）
    Settings settings;
    Agg agg;
    std::string token;

    int64_t nowSec() const { return now_ms / 1000; }
    int64_t today0Sec() const { return nowSec() / 86400 * 86400; }
    int todayDay() const { return (int)(now_ms / 86400000LL); }
    int reviewQuota() const { return std::max(0, settings.review_quota); }
    int reviewDone() const {
        if (settings.review_done_day != todayDay()) return 0;
        return std::max(0, settings.review_done);
    }
    static State fromJson(const json& o);
};

struct Result {
    json response = json::object();
    json mutations = json::array();
    int64_t rng_state = 0;
    json toJson() const {
        json o; o["response"] = response; o["mutations"] = mutations; o["rng_state"] = rng_state;
        return o;
    }
};

// 路由上下文：词库（init 加载）+ 本次 dispatch 的 RNG（由 state.rng_state 种子，结束回传）
struct Ctx {
    const WordBank165* bank;
    JavaRandom rnd;
    Ctx(const WordBank165* b, int64_t internalSeed) : bank(b), rnd(internalSeed) {}
};

// mutation 构造助手
inline json mut_upsert(const std::string& word, const WordRec& r, int64_t now_sec) {
    json m; m["op"]="upsert_rec"; m["word"]=word; m["rec"]=rec_to_json(r); m["now_sec"]=now_sec; return m;
}
inline json mut_answer(const std::string& word, const std::string& qtype, bool correct, int damage, int64_t ts) {
    json m; m["op"]="insert_answer"; m["word"]=word; m["qtype"]=qtype; m["correct"]=correct; m["damage"]=damage; m["ts"]=ts; return m;
}
inline json mut_theta(double t) { json m; m["op"]="set_theta"; m["theta"]=t; return m; }
inline json mut_meta(const json& meta) { json m; m["op"]="save_meta"; m["meta"]=meta; return m; }
inline json mut_run(const std::string& mode,bool win,int layer,int questions,int correct,int wrong,int max_combo,int kills,int souls,int64_t ts) {
    json m; m["op"]="insert_run"; m["mode"]=mode; m["win"]=win; m["layer"]=layer; m["questions"]=questions;
    m["correct"]=correct; m["wrong"]=wrong; m["max_combo"]=max_combo; m["kills"]=kills; m["souls"]=souls; m["ts"]=ts; return m;
}
inline json mut_reset() { json m; m["op"]="reset_all"; return m; }
inline json mut_prefs(int day, int done) { json m; m["op"]="prefs_set"; m["review_done_day"]=day; m["review_done"]=done; return m; }

}  // namespace wd165