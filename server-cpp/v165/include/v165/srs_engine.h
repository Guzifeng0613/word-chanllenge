// SrsEngine 移植（对应 core/SrsEngine.java）。冻结。
#pragma once
#include "common.h"
#include "game_config.h"
#include "word_rec.h"
#include "word_bank165.h"
#include <string>
#include <vector>

namespace wd165 {
namespace srs {

inline int gradeOf(int wrongCount) {
    if (wrongCount >= 3) return 3;
    if (wrongCount == 2) return 2;
    return 1;
}

inline double updateTheta(double theta, bool correct, bool fast) {
    if (correct) theta += fast ? gc::THETA_FAST_GAIN : gc::THETA_GAIN;
    else theta -= gc::THETA_PENALTY;
    if (theta < gc::THETA_MIN) theta = gc::THETA_MIN;
    if (theta > gc::THETA_MAX) theta = gc::THETA_MAX;
    return java_round(theta * 1000.0) / 1000.0;
}

struct TierPick { int tier; std::string bucket; };
inline TierPick adaptiveTier(double theta, JavaRandom& rnd) {
    int base = (int)std::max(1.0, std::min(3.0, (double)java_round(theta)));
    double r = rnd.nextDouble();
    if (r < gc::ADAPT_MATCH) return {base, "match"};
    if (r < gc::ADAPT_MATCH + gc::ADAPT_STRETCH) return {std::min(3, base + 1), "stretch"};
    return {std::max(1, base - 1), "consolidate"};
}

inline std::string typeForWord(const WordRec* rec) {
    WordRec def;
    if (!rec) rec = &def;
    if (rec->graduated) return gc::GRAD_REVIEW_TYPE()[rec->stage];
    return gc::TYPE_LADDER()[rec->step];
}

inline void learnStep(WordRec& rec, bool correct, int64_t now) {
    int s = rec.step;
    if (!correct) {
        rec.wrongCount++;
        rec.state = "LEARNING";
        rec.step = std::max(0, s - 1);
        rec.due = now + (int64_t)gc::STEP_DELAY_MIN()[rec.step] * 60000LL;
        return;
    }
    if (s < 3) {
        rec.step = s + 1;
        rec.state = "LEARNING";
        rec.due = now + (int64_t)gc::STEP_DELAY_MIN()[s] * 60000LL;
    } else {
        rec.graduated = true;
        rec.state = "FAMILIAR";
        rec.stage = 0;
        rec.streak = 0;
        rec.due = now + (int64_t)gc::SRS_LADDER()[0] * 60000LL;
    }
}

inline void gradStep(WordRec& rec, bool correct, bool fast, int64_t now) {
    int top = (int)gc::SRS_LADDER().size() - 1;
    if (!correct) {
        rec.wrongCount++;
        rec.lapses++;
        rec.stage = 0;
        rec.streak = 0;
        rec.graduated = false;
        rec.state = "LEARNING";
        rec.step = rec.wrongCount >= 2 ? 1 : 2;
        rec.due = now + (int64_t)gc::STEP_DELAY_MIN()[rec.step] * 60000LL;
        return;
    }
    if (fast) {
        rec.stage = std::min(rec.stage + 1, top);
        rec.streak = 0;
    } else {
        rec.streak++;
        if (rec.streak >= 2) {
            rec.stage = std::min(rec.stage + 1, top);
            rec.streak = 0;
        }
    }
    int st = rec.stage;
    rec.state = st == top ? "MASTERED" : "FAMILIAR";
    rec.due = now + (int64_t)gc::SRS_LADDER()[st] * 60000LL;
}

inline void schedule(WordRec& rec, bool correct, bool fast, int64_t now) {
    if (rec.graduated) gradStep(rec, correct, fast, now);
    else learnStep(rec, correct, now);
}

inline std::vector<std::string> dueLearning(const Progress& p, int64_t now) {
    std::vector<std::string> out;
    for (const auto& kv : p) {
        const WordRec& r = kv.second;
        if (!r.graduated && r.due > 0 && r.due <= now) out.push_back(kv.first);
    }
    return out;
}
inline std::vector<std::string> dueGraduated(const Progress& p, int64_t now) {
    std::vector<std::string> out;
    for (const auto& kv : p) {
        const WordRec& r = kv.second;
        if (r.graduated && r.due > 0 && r.due <= now) out.push_back(kv.first);
    }
    return out;
}

struct WrongRow { std::string word, pos, mean; int wrongCount, grade; };
inline std::vector<WrongRow> wrongBook(const Progress& p, const WordBank165& bank) {
    std::vector<WrongRow> rows;
    for (const auto& kv : p) {
        const WordRec& r = kv.second;
        if (r.wrongCount > 0 || r.state == "LEARNING") {
            const WordEntry* en = bank.entry(kv.first);
            std::string pos = en ? en->p : "";
            std::string mean = en ? en->m : "";
            rows.push_back({kv.first, pos, mean, r.wrongCount,
                            r.wrongCount > 0 ? gradeOf(r.wrongCount) : 1});
        }
    }
    std::stable_sort(rows.begin(), rows.end(), [](const WrongRow& a, const WrongRow& b) {
        if (a.grade != b.grade) return a.grade > b.grade;
        return a.wrongCount > b.wrongCount;
    });
    return rows;
}

inline std::string advanceState(const std::string& state) {
    static const std::vector<std::string> order{"NEW", "LEARNING", "FAMILIAR", "MASTERED"};
    int i = 0;
    for (int k = 0; k < (int)order.size(); ++k) if (order[k] == state) { i = k; break; }
    return order[std::min(i + 1, (int)order.size() - 1)];
}

}  // namespace srs
}  // namespace wd165