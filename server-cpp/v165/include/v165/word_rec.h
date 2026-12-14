// WordRec 移植（对应 core/WordRec.java）。内部时间毫秒。冻结。
#pragma once
#include "common.h"
#include <map>
#include <string>
#include <utility>
#include <vector>

namespace wd165 {

struct WordRec {
    std::string state = "NEW";
    int step = 0;
    bool graduated = false;
    int stage = 0;
    int lapses = 0;
    int streak = 0;
    int wrongCount = 0;
    int64_t due = 0;          // 毫秒
    bool quickPass = false;
    // wrongBy[level][qtype] = n；level: normal/hard/hell；qtype: judge/en2cn/cn2en/spell
    std::map<std::string, std::map<std::string, int>> wrongBy;

    int wrongByGet(const std::string& level, const std::string& qt) const {
        auto it = wrongBy.find(level);
        if (it == wrongBy.end()) return 0;
        auto jt = it->second.find(qt);
        return jt == it->second.end() ? 0 : jt->second;
    }
    void wrongBySet(const std::string& level, const std::string& qt, int n) {
        wrongBy[level][qt] = n;
    }
};

// 有序进度表（保持 Java HashMap 迭代序，见 CONTRACT §6）
using Progress = std::vector<std::pair<std::string, WordRec>>;
inline const WordRec* progress_get(const Progress& p, const std::string& word) {
    for (const auto& kv : p) if (kv.first == word) return &kv.second;
    return nullptr;
}

inline const std::vector<std::string>& WB_LEVELS() { static std::vector<std::string> v{"normal","hard","hell"}; return v; }
inline const std::vector<std::string>& WB_QTYPES() { static std::vector<std::string> v{"judge","en2cn","cn2en","spell"}; return v; }

// 序列化为 contract progress 元素 / upsert_rec.rec
inline json rec_to_json(const WordRec& r) {
    json o;
    o["state"] = r.state; o["step"] = r.step; o["graduated"] = r.graduated;
    o["stage"] = r.stage; o["lapses"] = r.lapses; o["streak"] = r.streak;
    o["wrong_count"] = r.wrongCount; o["due"] = r.due; o["quick_pass"] = r.quickPass;
    json wb = json::object();
    for (auto& lv : WB_LEVELS()) {
        json row = json::object();
        for (auto& qt : WB_QTYPES()) row[qt] = r.wrongByGet(lv, qt);
        wb[lv] = row;
    }
    o["wrong_by"] = wb;
    return o;
}

inline WordRec rec_from_json(const json& o) {
    WordRec r;
    r.state = jget_str(o, "state", "NEW");
    r.step = jget_int(o, "step", 0);
    r.graduated = jget_bool(o, "graduated", false);
    r.stage = jget_int(o, "stage", 0);
    r.lapses = jget_int(o, "lapses", 0);
    r.streak = jget_int(o, "streak", 0);
    r.wrongCount = jget_int(o, "wrong_count", 0);
    r.due = jget_long(o, "due", 0);
    r.quickPass = jget_bool(o, "quick_pass", false);
    auto it = o.find("wrong_by");
    if (it != o.end() && it->is_object()) {
        for (auto& lv : WB_LEVELS()) {
            auto lit = it->find(lv);
            if (lit != it->end() && lit->is_object()) {
                // 镜像 Java loadProgress：该档存在则建全 4 题型行（含 0）
                for (auto& qt : WB_QTYPES())
                    r.wrongBy[lv][qt] = jget_int(*lit, qt.c_str(), 0);
            }
        }
    }
    return r;
}

}  // namespace wd165