#pragma once
// SRS / 自适应 / 伤害结算 / 错词本模块 —— 接口契约（实现见 src/srs.cpp，由 cpp/srs 分支完成）
// 权威语义：server/core.py 中同名函数，逐行对齐；本头文件只是 C++ 签名映射。
// 约定：
//  - rec 为 json 对象或 null；内部 due 毫秒、graduated bool；入参先 norm_rec。
//  - 所有舍入用 wd::py_round / py_round_int（Python 银行家舍入），禁止 std::round。
//  - 返回的 json 键插入顺序尽量与 core.py 构造顺序一致（用 wd::json = ordered_json）。
#include <string>
#include <utility>
#include <vector>

#include "common.h"

namespace wd::srs {

// core.learn_step(rec, correct, fast, now)：毕业前题型阶梯。
// 答错：wrong_count+1、state=LEARNING、step=max(0,s-1)、due=now+STEP_DELAY_MIN[新step]*60000。
// 答对且 s<3：step=s+1、state=LEARNING、due=now+STEP_DELAY_MIN[s]*60000。
// 答对且 s==3：graduated=true、state=FAMILIAR、stage=0、streak=0、due=now+SRS_LADDER[0]*60000。
json learn_step(const json& rec, bool correct, bool fast, long long now_ms);

// core.grad_step(rec, correct, fast, now)：毕业后 SM-2。
// 答错：wrong_count+1、lapses+1、stage=0、streak=0、graduated=false、state=LEARNING、
//       step=(wrong_count>=2 ? 1 : 2)、due=now+STEP_DELAY_MIN[step]*60000。
// 答对：fast→stage=min(stage+1,top)、streak=0；否则 streak+1，streak>=2 时 stage+1(封顶)、streak=0。
//       state=(stage==top ? MASTERED : FAMILIAR)、due=now+SRS_LADDER[stage]*60000。top=5。
json grad_step(const json& rec, bool correct, bool fast, long long now_ms);

// core.schedule：graduated→grad_step，否则 learn_step。
json schedule(const json& rec, bool correct, bool fast, long long now_ms);

// core.update_theta：对→+fastGain(0.10)/+gain(0.05)；错→-penalty(0.10)；
// clamp[thetaMin,thetaMax] 后 py_round(x,3)。
double update_theta(double theta, bool correct, bool fast);

// core.speed_mult：spell 按 pct=remain/time_limit*100（time_limit==0 时 pct=0）
// 依次对照 spell.speed 阈值 [[60,2.0],[40,1.6],[25,1.25],[0,1.0]]，pct>=阈值即返回；兜底 1.0。
// 其余题型：remain >= time_limit-fastT(3) → fastM(1.5)，否则 normalM(1.2)。
double speed_mult(const std::string& qtype, double time_limit, double remain);

// core.is_fast：spell → pct>=60；其余 → remain >= time_limit-fastT。
bool is_fast(const std::string& qtype, double time_limit, double remain);

// core.combo_mult：1 + min(combo,10)*combo.step(0.05)。
double combo_mult(int combo);

// core.revenge_mult：wrong_count<=0→0；否则 min(base1.5+(wc-1)*0.25, cap2.0)。
double revenge_mult(int wrong_count);

// core.calc_damage：dmg = baseDamage(10) * speed * combo * proficiency[state](缺省1.0) * card_mult；
// revenge>0 再乘；crit 再乘 2。返回 (py_round_int(dmg), detail)。
// detail 键序：base(int), speed(py_round 2), combo(py_round 2), proficiency(原值),
//             revenge(非0时 py_round 2，否则 int 0), crit(bool), total(py_round_int(dmg))。
// word 参数与 Python 一样仅保留签名，不参与计算。
std::pair<int, json> calc_damage(const std::string& word, const std::string& state,
                                 int combo, const std::string& qtype,
                                 double time_limit, double remain,
                                 int wrong_count, bool crit, double card_mult);

// core.next_memory(state, correct)：错→(LEARNING,1440)。
// 对→沿 NEW→LEARNING→FAMILIAR→MASTERED 升一级(封顶)；FAMILIAR→interval_familiar()[0]=2880；
// 其余取 INTERVALS.get(new_state, 1440)（MASTERED 无条目→1440）。
std::pair<std::string, int> next_memory(const std::string& state, bool correct);

// core.wrong_book(progress)：wc>0 或 state==LEARNING 的词入列；
// 行键序：word,pos,mean,wrong_count,grade（pos/mean 查 WMAP，缺词则 ""；grade=wc?grade_of(wc):1）。
// 排序：(-grade, -wrong_count) 稳定排序（并列保持 Progress 插入顺序）。
json wrong_book(const Progress& progress);

// core.review_order：wrong_book 前 n 个的 word 列表。
std::vector<std::string> review_order(const Progress& progress, int n = 3);

// core.mark_quick_wrong(rec, level, qtype)：norm_rec 后取 norm_wrong_by(rec.wrong_by)，
// 若 level/qtype 合法则计数+1；写回 rec["wrong_by"]、rec["quick_pass"]=false。
json mark_quick_wrong(const json& rec, const std::string& level, const std::string& qtype);

// core.mark_quick_pass(rec)：norm_rec + norm_wrong_by；若全零错误则 quick_pass=true；
// 无论是否置位都写回 rec["wrong_by"]（补齐后的完整结构）。
json mark_quick_pass(const json& rec);

}  // namespace wd::srs