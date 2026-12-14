#pragma once
// 单词地下城 C++ 后端 — 公共层（已实现，勿改语义）
// 权威语义参照 Python 参考实现：server/core.py 与 server/main.py。
// 保真规则：
//  1) 一律使用 wd::json（nlohmann::ordered_json），保持键插入顺序与 Python dict 一致；
//  2) 所有"四舍五入"必须用 wd::py_round / py_round_int（Python 银行家舍入），禁止 std::round；
//  3) 随机一律用本头文件的 rand01 / rand_index / choice / shuffle / weighted_pick；
//  4) 单词记录 rec 内部 due 一律毫秒、graduated 一律 bool（DB 层才换算成秒/整数）。
#include <nlohmann/json.hpp>

#include <algorithm>
#include <cstddef>
#include <cstdint>
#include <string>
#include <utility>
#include <vector>

namespace wd {

using json = nlohmann::ordered_json;
// Progress: {word: rec}，保持插入顺序（与 Python dict 一致）；rec.due 毫秒，graduated bool。
using Progress = json;

// ---------------- 随机（thread_local；语义对齐 Python random） ----------------
double rand01();                        // random.random(): [0,1)
std::size_t rand_index(std::size_t n);  // 均匀整数 [0,n)，n>0
template <class T>
const T& choice(const std::vector<T>& v) { return v[rand_index(v.size())]; }
template <class T>
void shuffle(std::vector<T>& v) {  // Fisher-Yates，等价 random.shuffle 的均匀性
  for (std::size_t i = v.size(); i > 1; --i) std::swap(v[i - 1], v[rand_index(i)]);
}
// core.weighted_pick：r = rand01()*sum(weights)；逐项 r-=w，r<=0 即返回；兜底最后一项。
std::string weighted_pick(const std::vector<std::string>& items,
                          const std::vector<double>& weights);

// ---------------- Python 兼容工具 ----------------
double py_round(double x, int ndigits = 0);  // Python round()：对精确二进制值做半偶舍入
long long py_round_int(double x);            // round(x) 的整数结果
std::string strip(const std::string& s);     // 去两端空白（ASCII 空白 + NBSP + 全角空格）
std::string lower(const std::string& s);     // ASCII 小写（词库为中英内容，足够等价）
long long now_s();                           // int(time.time())
long long now_ms();                          // int(time.time()*1000)

// ---------------- 配置与阶梯（数值与 core.py 完全一致） ----------------
const json& config();                      // core.CONFIG
const json& quick_level(const std::string& id);  // QUICK_LEVELS[id]，id: normal/hard/hell
extern const std::vector<int> SRS_LADDER;            // {10,1440,4320,10080,23040,43200}
extern const std::vector<std::string> TYPE_LADDER;   // {judge,en2cn,cn2en,spell}
extern const std::vector<int> STEP_DELAY_MIN;        // {2,3,5}
extern const std::vector<std::string> GRAD_REVIEW_TYPE;  // {cn2en,spell,en2cn,cn2en,en2cn,spell}
int interval_learning();                    // INTERVALS["LEARNING"] = 1440
const std::vector<int>& interval_familiar();  // INTERVALS["FAMILIAR"] = {2880,5760,10080,21600}

// ---------------- 单词记录原语（core.norm_rec / type_for_word / grade_of …） ----------------
json norm_rec(const json& rec);  // null/非对象→{}；补齐 state/step/graduated/stage/lapses/streak/wrong_count/due
std::string type_for_word(const json& rec);  // 毕业前 TYPE_LADDER[step]，毕业后 GRAD_REVIEW_TYPE[stage]
int grade_of(int wrong_count);               // >=3→3；==2→2；其余→1
std::string grade_label(int wrong_count);    // 3顽固 / 2易错 / 1生疏
// 到期队列：遍历顺序 = Progress 插入顺序；条件 due!=0 且 due<=now_ms。
std::vector<std::string> due_learning(const Progress& p, long long now_ms);
std::vector<std::string> due_graduated(const Progress& p, long long now_ms);
// core.adaptive_tier：base=clamp(py_round(theta),1,3)；r<match→(base,"match")；
// r<match+stretch→(min(3,base+1),"stretch")；否则(max(1,base-1),"consolidate")。
std::pair<int, std::string> adaptive_tier(double theta);

// ---------------- 快速刷题记录原语（core.empty_wrong_by … freq_score） ----------------
json empty_wrong_by();                    // {normal/hard/hell: {judge/en2cn/cn2en/spell: 0}}
json norm_wrong_by(const json& wb);       // 补齐档位×题型计数；非法值归 0
bool has_any_error(const json& wrong_by); // 任一计数非 0
double error_boost(const json& wrong_by); // Σ wrong_by[g][t]*levelFactor[g]*qtypeFactor[t]*errorCoeff
double freq_score(const std::string& word);  // 词频排名→[0,1]；无词频→noFreqScore

}  // namespace wd