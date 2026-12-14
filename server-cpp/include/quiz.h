#pragma once
// 组卷模块 —— 接口契约（实现见 src/quiz.cpp，由 cpp/quiz 分支完成）
// 权威语义：server/core.py 的 draw_question / draw_quick / mark_run_wrong / endless_*，逐行对齐。
// 约定：
//  - "可选 str" 用空串表示 None；difficulty 用 0 表示 None；theta 用 nullptr 表示 None。
//  - run_state 按值传入（null→默认 {"wrong":{},"seen":{}}），函数内修改后随结果返回，
//    与 Python 原地修改 dict 的效果等价。
//  - Progress 的 rec：due 毫秒、graduated bool；遍历顺序=插入顺序。
//  - 返回 json 的键插入顺序与 core.py 构造顺序一致（q 基础键序：
//    qtype,word,pos,mean,review,step,graduated,[quickLevel],run_state，再按题型 update）。
#include <string>
#include <vector>

#include "common.h"

namespace wd::quiz {

json empty_run_state();  // {"wrong":{},"seen":{}}（键序 wrong,seen）

// core.mark_run_wrong(run_state, word)：null→默认；首次答错置 wrong[word]=true、
// seen[word]=已有值或 0（不递增）。返回更新后的 run_state。
json mark_run_wrong(json run_state, const std::string& word);

// core.endless_scale(depth)：{"hp":1+0.15*(depth-1), "atk":1+0.10*(depth-1)}
json endless_scale(int depth);
// core.endless_tier_floor：min(3, 1+(depth-1)/3)（整除）
int endless_tier_floor(int depth);
// core.endless_time_cut：depth<4→0；否则 min(3, 1+(depth-4)/3)（整除）
int endless_time_cut(int depth);
// core.is_champion_depth：depth%5==0
bool is_champion_depth(int depth);

// core.draw_question(layer, progress, force, book, difficulty, theta, new_today,
//                    now=None, run_state=None, mode="campaign")
// 优先级：到期未毕业 → 到期已毕业 → 新词；30% 概率优先试新词（can_new 时）。
// 选词难度档：force→None；theta→adaptive_tier；difficulty→该档；
// 否则 book 为空时 min(layer,3)、有 book 时 None。endless 模式再抬到 endless_tier_floor(layer) 下限。
// 单局上限 run_cap：wrong[word] 且 seen[word]>=1 → 本局不再抽。
// 无到期时：优先 step 最大的未毕业学习词（稳定排序取首个）；再新词；最后兜底任意未达上限词。
// 题型：force 覆盖，否则 type_for_word；spell 且 len(word)>8 → cn2en。
// en2cn：options=distractor_means(word)+[mean] 后 shuffle，correct=mean，timeLimit=normalT(6)。
// cn2en：options=distractor_words(word)+[word] 后 shuffle，correct=word，timeLimit=6。
// spell：correct=word，hint=mean，timeLimit=4+len(word)*2。
// judge：首见(rec 空或未毕业且 step==0)→固定 shown=mean,correct="yes"；
//        否则 50% yes，50% shown=随机 1 个干扰释义,correct="no"；timeLimit=6。
// 抽中已答错词时 seen[word]+=1（在确定 word 之后、构造 q 之前）。
json draw_question(int layer, const Progress& progress,
                   const std::string& force = "", const std::string& book = "",
                   int difficulty = 0, const double* theta = nullptr,
                   int new_today = 0, long long now_ms = -1,
                   json run_state = nullptr, const std::string& mode = "campaign");

// core.draw_quick(level, progress, book, run_state, now=None)
// 池=词库按 book 过滤（保持原顺序）；权重 _quick_weight：
//   base = floor(0.05) + lcfg.baseFreq * pow(max(freq_score,0), lcfg.freqPow)
//   w = base * (1+error_boost(norm_wrong_by(rec.wrong_by)))
//   若无任何错误且 rec.quick_pass → w = base*passSuppress[level](缺省1.0) + carousel(0.03)
//   结果 max(0,w)。
// _can_spell：len(word)>8→false；毕业→type_for_word=="spell"；未毕业→step>=3。
// spellBias 概率且存在权重>0 的可拼写词 → weighted_pick 抽拼写；
// 否则全池加权抽（权重全 0 时退化为等权 1.0），题型=type_for_word，
// spell 但不满足 _can_spell 或 len>8 → cn2en。
// 选择题 timeLimit=quick.choiceT(8)；spell timeLimit=4+len*2+lcfg.spellTimeAdd。
// judge 逻辑同 draw_question。q 含 "quickLevel":level、"review":false。
json draw_quick(const std::string& level, const Progress& progress,
                const std::string& book = "", json run_state = nullptr,
                long long now_ms = -1);

}  // namespace wd::quiz