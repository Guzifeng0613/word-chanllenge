#include "v165/state.h"

namespace wd165 {

State State::fromJson(const json& o) {
    State s;
    s.now_ms = jget_long(o, "now_ms", 0);
    s.rng_state = jget_long(o, "rng_state", 0);
    s.theta = jget_double(o, "theta", 1.5);
    auto m = o.find("meta");
    if (m != o.end() && m->is_object()) s.meta = *m;
    auto p = o.find("progress");
    if (p != o.end() && p->is_array()) {
        for (const auto& e : *p) {
            std::string w = jget_str(e, "word", "");
            s.progress.emplace_back(w, rec_from_json(e));   // 保持数组序
        }
    }
    auto st = o.find("settings");
    if (st != o.end() && st->is_object()) {
        s.settings.en2en_on = jget_bool(*st, "en2en_on", false);
        s.settings.review_quota = jget_int(*st, "review_quota", 50);
        s.settings.review_done_day = jget_int(*st, "review_done_day", -1);
        s.settings.review_done = jget_int(*st, "review_done", 0);
        s.settings.daily_q = jget_int(*st, "daily_q", 40);
        s.settings.daily_n = jget_int(*st, "daily_n", 15);
    }
    auto ag = o.find("agg");
    if (ag != o.end() && ag->is_object()) {
        s.agg.new_today = jget_int(*ag, "new_today", 0);
        s.agg.mastered_count = jget_int(*ag, "mastered_count", 0);
        s.agg.daily_questions = jget_int(*ag, "daily_questions", 0);
        s.agg.daily_correct = jget_int(*ag, "daily_correct", 0);
        s.agg.daily_run = jget_int(*ag, "daily_run", 0);
        s.agg.best_run_correct = jget_int(*ag, "best_run_correct", 0);
    }
    s.token = jget_str(o, "token", "");
    return s;
}

}  // namespace wd165