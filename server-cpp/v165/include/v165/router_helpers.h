// 路由级共享助手（XP/成就/打卡），冻结。对应 BackendRouter 的 addXp/unlock/checkAch/markStreak。
// meta 为 json 对象（含 level/xp/streak/last_day/ach 等）。A/B/C 共用，避免漂移。
#pragma once
#include "common.h"
#include "game_config.h"

namespace wd165 {
namespace rh {

constexpr int DAILY_QUESTIONS = 40;
constexpr int DAILY_NEW_WORDS = 15;
constexpr int XP_CORRECT = 2;
constexpr int XP_NEW_WORD = 5;
constexpr int XP_BASE = 120;

// XP 累加与升级（xpNeeded = 120 * level）
inline void addXp(json& meta, int n) {
    int xp = jget_int(meta, "xp", 0) + n;
    int level = jget_int(meta, "level", 1);
    while (xp >= XP_BASE * level) { xp -= XP_BASE * level; level++; }
    meta["xp"] = xp; meta["level"] = level;
}

// 成就解锁（幂等）；新解锁追加到瞬态 new_ach。返回是否新解锁。
inline bool unlock(json& meta, const std::string& id) {
    json ach = meta.contains("ach") && meta["ach"].is_array() ? meta["ach"] : json::array();
    for (const auto& x : ach) if (x.is_string() && x.get<std::string>() == id) return false;
    ach.push_back(id);
    meta["ach"] = ach;
    json n = meta.contains("new_ach") && meta["new_ach"].is_array() ? meta["new_ach"] : json::array();
    n.push_back(id);
    meta["new_ach"] = n;
    return true;
}

// 成就检查（answer 路径）：combo10 / master30 / master60。mastered 来自 state.agg.mastered_count。
inline void checkAch(json& meta, int combo, int mastered) {
    if (combo >= 10) unlock(meta, "combo10");
    if (mastered >= 30) unlock(meta, "master30");
    if (mastered >= 60) unlock(meta, "master60");
}

// 打卡（完成任意一局）；今天已打过则不重复。返回是否有变更（需 saveMeta）。
inline bool markStreak(json& meta, int64_t today0Sec) {
    int64_t last = jget_long(meta, "last_day", 0);
    if (last == today0Sec) return false;
    int64_t yest = today0Sec - 86400;
    int streak = last == yest ? jget_int(meta, "streak", 0) + 1 : 1;
    meta["streak"] = streak; meta["last_day"] = today0Sec;
    if (streak >= 3) unlock(meta, "streak3");
    if (streak >= 7) unlock(meta, "streak7");
    return true;
}

// 取瞬态 new_ach（answer 返回后从 meta 移除）
inline json takeNewAch(json& meta) {
    json n = meta.contains("new_ach") && meta["new_ach"].is_array() ? meta["new_ach"] : json::array();
    meta.erase("new_ach");
    return n;
}

}  // namespace rh
}  // namespace wd165