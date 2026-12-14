// 单词记录原语：norm_rec / type_for_word / grade / 到期队列 / adaptive_tier /
// 快速刷题记录原语。语义逐行对齐 server/core.py 同名函数。
#include <cmath>
#include <cstdlib>
#include <stdexcept>

#include "common.h"
#include "wordbank.h"

namespace wd {

json norm_rec(const json& rec) {
  json r = rec.is_object() ? rec : json::object();
  if (!r.contains("state")) r["state"] = "NEW";
  if (!r.contains("step")) r["step"] = 0;
  if (!r.contains("graduated")) r["graduated"] = false;
  if (!r.contains("stage")) r["stage"] = 0;
  if (!r.contains("lapses")) r["lapses"] = 0;
  if (!r.contains("streak")) r["streak"] = 0;
  if (!r.contains("wrong_count")) r["wrong_count"] = 0;
  if (!r.contains("due")) r["due"] = 0;
  return r;
}

std::string type_for_word(const json& rec) {
  json r = norm_rec(rec);
  if (r["graduated"].get<bool>()) return GRAD_REVIEW_TYPE.at(r["stage"].get<int>());
  return TYPE_LADDER.at(r["step"].get<int>());
}

int grade_of(int wrong_count) {
  if (wrong_count >= 3) return 3;
  if (wrong_count == 2) return 2;
  return 1;
}

std::string grade_label(int wrong_count) {
  switch (grade_of(wrong_count)) {
    case 3: return "顽固";
    case 2: return "易错";
    default: return "生疏";
  }
}

std::vector<std::string> due_learning(const Progress& p, long long now_ms) {
  std::vector<std::string> out;
  if (!p.is_object()) return out;
  for (auto it = p.begin(); it != p.end(); ++it) {
    const json& r = it.value();
    bool grad = r.value("graduated", false);
    long long due = r.value("due", 0LL);
    if (!grad && due != 0 && due <= now_ms) out.push_back(it.key());
  }
  return out;
}

std::vector<std::string> due_graduated(const Progress& p, long long now_ms) {
  std::vector<std::string> out;
  if (!p.is_object()) return out;
  for (auto it = p.begin(); it != p.end(); ++it) {
    const json& r = it.value();
    bool grad = r.value("graduated", false);
    long long due = r.value("due", 0LL);
    if (grad && due != 0 && due <= now_ms) out.push_back(it.key());
  }
  return out;
}

std::pair<int, std::string> adaptive_tier(double theta) {
  const json& a = config()["adaptive"];
  double r = rand01();
  int base = std::max(1, std::min(3, static_cast<int>(py_round_int(theta))));
  double match = a["match"].get<double>();
  double stretch = a["stretch"].get<double>();
  if (r < match) return {base, "match"};
  if (r < match + stretch) return {std::min(3, base + 1), "stretch"};
  return {std::max(1, base - 1), "consolidate"};
}

json empty_wrong_by() {
  json out = json::object();
  for (const char* l : {"normal", "hard", "hell"}) {
    json t = json::object();
    for (const char* q : {"judge", "en2cn", "cn2en", "spell"}) t[q] = 0;
    out[l] = t;
  }
  return out;
}

namespace {
// Python int(x or 0) 的容错转换：非法 → 0（对应 try/except）。
int to_count(const json& v) {
  if (v.is_null()) return 0;
  if (v.is_boolean()) return v.get<bool>() ? 1 : 0;
  if (v.is_number_integer()) return static_cast<int>(v.get<long long>());
  if (v.is_number_unsigned()) return static_cast<int>(v.get<unsigned long long>());
  if (v.is_number_float()) return static_cast<int>(v.get<double>());
  if (v.is_string()) {
    const std::string s = v.get<std::string>();
    try {
      std::size_t pos = 0;
      int x = std::stoi(s, &pos);
      while (pos < s.size() && (s[pos] == ' ' || s[pos] == '\t' || s[pos] == '\n' ||
                                s[pos] == '\r' || s[pos] == '\v' || s[pos] == '\f'))
        ++pos;
      if (pos == s.size()) return x;
    } catch (...) {
    }
    return 0;
  }
  return 0;
}
}  // namespace

json norm_wrong_by(const json& wb) {
  json base = empty_wrong_by();
  if (wb.is_object()) {
    for (auto lit = base.begin(); lit != base.end(); ++lit) {
      auto src = wb.find(lit.key());
      if (src != wb.end() && src->is_object()) {
        for (auto tit = lit.value().begin(); tit != lit.value().end(); ++tit) {
          auto v = src->find(tit.key());
          tit.value() = to_count(v != src->end() ? *v : json());
        }
      }
    }
  }
  return base;
}

bool has_any_error(const json& wrong_by) {
  for (auto lit = wrong_by.begin(); lit != wrong_by.end(); ++lit)
    for (auto tit = lit.value().begin(); tit != lit.value().end(); ++tit)
      if (tit.value().get<int>() != 0) return true;
  return false;
}

double error_boost(const json& wrong_by) {
  const json& q = config()["quick"];
  double total = 0.0;
  for (auto g = q["levelFactor"].begin(); g != q["levelFactor"].end(); ++g) {
    double lf = g.value().get<double>();
    for (auto t = q["qtypeFactor"].begin(); t != q["qtypeFactor"].end(); ++t) {
      double tf = t.value().get<double>();
      int cnt = wrong_by.value(g.key(), json::object()).value(t.key(), 0);
      total += cnt * lf * tf;
    }
  }
  return total * q["errorCoeff"].get<double>();
}

double freq_score(const std::string& word) {
  const json* e = bank::find(word);
  long long f = 999999;
  if (e && e->contains("f") && !(*e)["f"].is_null()) f = (*e)["f"].get<long long>();
  const json& q = config()["quick"];
  if (f >= 999999) return q["noFreqScore"].get<double>();
  double ref = q["freqRef"].get<double>();
  double ff = static_cast<double>(std::max(1LL, f));
  return std::max(0.0, 1.0 - std::log10(ff) / std::log10(ref));
}

}  // namespace wd