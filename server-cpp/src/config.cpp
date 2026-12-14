// 配置与阶梯常量：数值逐项转录自 server/core.py（CONFIG / SRS_LADDER / TYPE_LADDER /
// STEP_DELAY_MIN / GRAD_REVIEW_TYPE / INTERVALS），不得改动。
#include <unordered_map>

#include "common.h"

namespace wd {

const json& config() {
  static const json cfg = json::parse(R"JSON({
    "player": {"maxHp": 100, "baseDamage": 10},
    "speed": {"fastT": 3, "normalT": 6, "fastM": 1.5, "normalM": 1.2},
    "spell": {"base": 4, "perChar": 2,
              "speed": [[60, 2.0], [40, 1.6], [25, 1.25], [0, 1.0]]},
    "combo": {"step": 0.05, "cap": 1.0},
    "pool": {"en2cn": 0.55, "cn2en": 0.15, "spell": 0.10, "judge": 0.20},
    "proficiency": {"NEW": 1.0, "LEARNING": 1.05, "FAMILIAR": 1.2, "MASTERED": 1.4},
    "revenge": {"base": 1.5, "perMiss": 0.25, "cap": 2.0},
    "review": {"count": 3, "springHeal": 2, "springHealTotal": 30},
    "wrongbook": {"hardRate": 0.75, "normalRate": 0.6},
    "adaptive": {"thetaInit": 1.5, "thetaMin": 1.0, "thetaMax": 3.0,
                 "fastGain": 0.10, "gain": 0.05, "penalty": 0.10,
                 "match": 0.70, "stretch": 0.15, "consolidate": 0.15,
                 "targetRate": 0.85},
    "daily": {"newCap": 20},
    "endless": {
      "hpStep": 0.15, "atkStep": 0.10,
      "tierEvery": 3,
      "timeStart": 4, "timeEvery": 3, "timeMax": 3,
      "championEvery": 5, "championHp": 1.25, "championAtk": 3},
    "quick": {
      "levels": [
        {"id": "normal", "name": "普通", "freqPow": 1.0, "spellBias": 0.0,
         "spellTimeAdd": 0, "baseFreq": 1.0},
        {"id": "hard", "name": "困难", "freqPow": 0.5, "spellBias": 0.35,
         "spellTimeAdd": 1, "baseFreq": 0.6},
        {"id": "hell", "name": "地狱", "freqPow": 0.2, "spellBias": 0.75,
         "spellTimeAdd": 3, "baseFreq": 0.3}],
      "levelFactor": {"normal": 1.0, "hard": 1.5, "hell": 2.0},
      "qtypeFactor": {"judge": 1.0, "en2cn": 1.0, "cn2en": 1.3, "spell": 1.6},
      "errorCoeff": 1.0,
      "passSuppress": {"hard": 0.08, "hell": 0.05},
      "carousel": 0.03, "freqRef": 10000, "noFreqScore": 0.05,
      "floor": 0.05, "enemyHp": {"normal": 30, "hard": 45, "hell": 60},
      "choiceT": 8}
  })JSON");
  return cfg;
}

const json& quick_level(const std::string& id) {
  static const std::unordered_map<std::string, json> levels = [] {
    std::unordered_map<std::string, json> m;
    for (const auto& l : config()["quick"]["levels"]) m[l["id"].get<std::string>()] = l;
    return m;
  }();
  return levels.at(id);
}

const std::vector<int> SRS_LADDER = {10, 1440, 4320, 10080, 23040, 43200};
const std::vector<std::string> TYPE_LADDER = {"judge", "en2cn", "cn2en", "spell"};
const std::vector<int> STEP_DELAY_MIN = {2, 3, 5};
const std::vector<std::string> GRAD_REVIEW_TYPE = {"cn2en", "spell", "en2cn",
                                                   "cn2en", "en2cn", "spell"};

int interval_learning() { return 1440; }
const std::vector<int>& interval_familiar() {
  static const std::vector<int> v = {2880, 5760, 10080, 21600};
  return v;
}

}  // namespace wd