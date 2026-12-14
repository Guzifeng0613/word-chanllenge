// SRS / 自适应 / 伤害结算 / 错词本模块。语义逐行对齐 server/core.py 同名函数。
// 约定：rec 内部 due 毫秒、graduated bool；入参先 norm_rec；舍入一律 py_round/py_round_int。
#include <algorithm>
#include <string>
#include <utility>
#include <vector>

#include "common.h"
#include "wordbank.h"
#include "srs.h"

namespace wd::srs {

// core.learn_step：毕业前题型阶梯。
json learn_step(const json& rec, bool correct, bool fast, long long now_ms) {
  (void)fast;  // Python 实现中 fast 不参与毕业前阶梯判定
  json r = norm_rec(rec);
  int s = r["step"].get<int>();
  if (!correct) {
    r["wrong_count"] = r["wrong_count"].get<int>() + 1;
    r["state"] = "LEARNING";
    r["step"] = std::max(0, s - 1);
    r["due"] = now_ms + STEP_DELAY_MIN[r["step"].get<int>()] * 60000LL;
    return r;
  }
  if (s < 3) {
    r["step"] = s + 1;
    r["state"] = "LEARNING";
    r["due"] = now_ms + STEP_DELAY_MIN[s] * 60000LL;
  } else {
    // 拼写（最终关卡）答对 → 毕业，进入长期间隔重复
    r["graduated"] = true;
    r["state"] = "FAMILIAR";
    r["stage"] = 0;
    r["streak"] = 0;
    r["due"] = now_ms + SRS_LADDER[0] * 60000LL;
  }
  return r;
}

// core.grad_step：毕业后 SM-2。
json grad_step(const json& rec, bool correct, bool fast, long long now_ms) {
  json r = norm_rec(rec);
  int top = static_cast<int>(SRS_LADDER.size()) - 1;
  if (!correct) {
    r["wrong_count"] = r["wrong_count"].get<int>() + 1;
    r["lapses"] = r["lapses"].get<int>() + 1;
    r["stage"] = 0;
    r["streak"] = 0;
    r["graduated"] = false;
    r["state"] = "LEARNING";
    int wc = r["wrong_count"].get<int>();  // 用 +1 后的值判定
    r["step"] = wc >= 2 ? 1 : 2;
    r["due"] = now_ms + STEP_DELAY_MIN[r["step"].get<int>()] * 60000LL;
    return r;
  }
  if (fast) {
    r["stage"] = std::min(r["stage"].get<int>() + 1, top);
    r["streak"] = 0;
  } else {
    r["streak"] = r["streak"].get<int>() + 1;
    if (r["streak"].get<int>() >= 2) {
      r["stage"] = std::min(r["stage"].get<int>() + 1, top);
      r["streak"] = 0;
    }
  }
  int st = r["stage"].get<int>();
  r["state"] = st == top ? "MASTERED" : "FAMILIAR";
  r["due"] = now_ms + SRS_LADDER[st] * 60000LL;
  return r;
}

// core.schedule：毕业前走阶梯，毕业后走 SM-2。
json schedule(const json& rec, bool correct, bool fast, long long now_ms) {
  json r = norm_rec(rec);
  if (r["graduated"].get<bool>()) return grad_step(r, correct, fast, now_ms);
  return learn_step(r, correct, fast, now_ms);
}

// core.update_theta：答对 +fastGain/+gain，答错 -penalty；clamp 后保留 3 位小数。
double update_theta(double theta, bool correct, bool fast) {
  const json& a = config()["adaptive"];
  if (correct) {
    theta += fast ? a["fastGain"].get<double>() : a["gain"].get<double>();
  } else {
    theta -= a["penalty"].get<double>();
  }
  double lo = a["thetaMin"].get<double>();
  double hi = a["thetaMax"].get<double>();
  return py_round(std::max(lo, std::min(hi, theta)), 3);
}

// core.speed_mult：拼写按剩余时间比例分档；其余题型按 fastT 窗口分快慢档。
double speed_mult(const std::string& qtype, double time_limit, double remain) {
  if (qtype == "spell") {
    double pct = time_limit ? remain / time_limit * 100.0 : 0.0;
    for (const auto& th : config()["spell"]["speed"]) {
      if (pct >= th[0].get<double>()) return th[1].get<double>();
    }
    return 1.0;
  }
  const json& sp = config()["speed"];
  if (remain >= time_limit - sp["fastT"].get<double>()) return sp["fastM"].get<double>();
  return sp["normalM"].get<double>();
}

// core.is_fast：拼写剩余≥60%；其余在 fastT 窗口内。
bool is_fast(const std::string& qtype, double time_limit, double remain) {
  if (qtype == "spell") {
    double pct = time_limit ? remain / time_limit * 100.0 : 0.0;
    return pct >= 60.0;
  }
  return remain >= time_limit - config()["speed"]["fastT"].get<double>();
}

// core.combo_mult：1 + min(combo,10) * step。
double combo_mult(int combo) {
  const json& c = config()["combo"];
  return 1.0 + std::min(combo, 10) * c["step"].get<double>();
}

// core.revenge_mult：wc<=0 → 0；否则 base+(wc-1)*perMiss，封顶 cap。
double revenge_mult(int wrong_count) {
  if (wrong_count <= 0) return 0;
  const json& rv = config()["revenge"];
  double r = rv["base"].get<double>() + (wrong_count - 1) * rv["perMiss"].get<double>();
  return std::min(r, rv["cap"].get<double>());
}

// core.calc_damage：返回 (总伤害, 分项明细)。word 参数仅保留签名，不参与计算。
std::pair<int, json> calc_damage(const std::string& word, const std::string& state,
                                 int combo, const std::string& qtype,
                                 double time_limit, double remain,
                                 int wrong_count, bool crit, double card_mult) {
  (void)word;
  int base = config()["player"]["baseDamage"].get<int>();
  double sm = speed_mult(qtype, time_limit, remain);
  double cm = combo_mult(combo);
  const json& prof = config()["proficiency"];
  double pm = prof.contains(state) ? prof[state].get<double>() : 1.0;
  double rm = revenge_mult(wrong_count);
  double dmg = base * sm * cm * pm * card_mult;
  if (rm) dmg *= rm;
  if (crit) dmg *= 2;

  json detail = json::object();
  detail["base"] = base;
  detail["speed"] = py_round(sm, 2);
  detail["combo"] = py_round(cm, 2);
  detail["proficiency"] = pm;
  if (rm) detail["revenge"] = py_round(rm, 2);
  else detail["revenge"] = json(0);
  detail["crit"] = crit;
  detail["total"] = static_cast<long long>(py_round_int(dmg));
  return {static_cast<int>(py_round_int(dmg)), detail};
}

// core.next_memory：答错回 LEARNING/1440；答对沿状态链升一级（封顶）。
std::pair<std::string, int> next_memory(const std::string& state, bool correct) {
  if (!correct) return {"LEARNING", interval_learning()};
  static const std::vector<std::string> order = {"NEW", "LEARNING", "FAMILIAR", "MASTERED"};
  std::size_t i = 0;
  for (; i < order.size(); ++i) {
    if (order[i] == state) break;
  }
  if (i == order.size()) i = 0;  // 防御性兜底（Python order.index 对未知状态会抛错）
  std::string ns = order[std::min(i + 1, order.size() - 1)];
  if (ns == "FAMILIAR") return {ns, interval_familiar()[0]};
  // NEW/LEARNING 取 1440；MASTERED 在 INTERVALS 中无条目 → 兜底 1440
  return {ns, interval_learning()};
}

// core.wrong_book：wc>0 或 state==LEARNING 入选；按 (-grade,-wrong_count) 稳定排序。
json wrong_book(const Progress& progress) {
  json rows = json::array();
  if (progress.is_object()) {
    for (auto it = progress.begin(); it != progress.end(); ++it) {
      const std::string& word = it.key();
      const json& p = it.value();
      int wc = p.is_object() ? p.value("wrong_count", 0) : 0;
      std::string st = p.is_object() ? p.value("state", "") : "";
      if (wc > 0 || st == "LEARNING") {
        const json* e = bank::find(word);
        json row = json::object();
        row["word"] = word;
        row["pos"] = (e && e->contains("p")) ? (*e)["p"].get<std::string>() : "";
        row["mean"] = (e && e->contains("m")) ? (*e)["m"].get<std::string>() : "";
        row["wrong_count"] = wc;
        row["grade"] = wc ? grade_of(wc) : 1;
        rows.push_back(row);
      }
    }
  }
  std::stable_sort(rows.begin(), rows.end(), [](const json& a, const json& b) {
    int ga = a["grade"].get<int>();
    int gb = b["grade"].get<int>();
    if (ga != gb) return ga > gb;
    return a["wrong_count"].get<int>() > b["wrong_count"].get<int>();
  });
  return rows;
}

// core.review_order：错词本前 n 个的 word 列表。
std::vector<std::string> review_order(const Progress& progress, int n) {
  json rows = wrong_book(progress);
  std::vector<std::string> out;
  for (std::size_t i = 0; i < rows.size() && static_cast<int>(i) < n; ++i) {
    out.push_back(rows[i]["word"].get<std::string>());
  }
  return out;
}

// core.mark_quick_wrong：档位×题型计数 +1；取消一次过标记。
json mark_quick_wrong(const json& rec, const std::string& level, const std::string& qtype) {
  json r = norm_rec(rec);
  json wb = norm_wrong_by(r.contains("wrong_by") ? r["wrong_by"] : json());
  auto lit = wb.find(level);
  if (lit != wb.end() && lit->is_object()) {
    auto tit = lit->find(qtype);
    if (tit != lit->end()) (*tit) = tit->get<int>() + 1;
  }
  r["wrong_by"] = wb;
  r["quick_pass"] = false;
  return r;
}

// core.mark_quick_pass：全零错误才置 quick_pass=true；无论是否置位都写回补齐后的 wrong_by。
json mark_quick_pass(const json& rec) {
  json r = norm_rec(rec);
  json wb = norm_wrong_by(r.contains("wrong_by") ? r["wrong_by"] : json());
  if (!has_any_error(wb)) r["quick_pass"] = true;
  r["wrong_by"] = wb;
  return r;
}

}  // namespace wd::srs
