// 组卷模块：draw_question / draw_quick / mark_run_wrong / endless_*。
// 语义逐行对齐 server/core.py 同名函数；随机一律走 wd 公共层原语。
#include <algorithm>
#include <cmath>
#include <optional>
#include <unordered_set>

#include "quiz.h"
#include "wordbank.h"

namespace wd::quiz {

namespace {

json default_run_state() {
  json rs = json::object();
  rs["wrong"] = json::object();
  rs["seen"] = json::object();
  return rs;
}

// core.draw_question 内联 run_cap：已答错且 seen>=1 → 本局不再抽。
bool run_cap(const json& rs, const std::string& w) {
  const json& wrong = rs.contains("wrong") ? rs["wrong"] : json::object();
  const json& seen = rs.contains("seen") ? rs["seen"] : json::object();
  bool wronged = wrong.value(w, false);
  long long s = seen.value(w, 0LL);
  return !(wronged && s >= 1);
}

const json* rec_of(const Progress& p, const std::string& w) {
  if (p.is_object() && p.contains(w)) return &p[w];
  return nullptr;
}

// core._can_spell：len>8→false；毕业→type_for_word=="spell"；未毕业→step>=3。
bool can_spell(const json* rec, const std::string& word) {
  if (static_cast<int>(word.size()) > 8) return false;
  json r = norm_rec(rec ? *rec : nullptr);
  if (r["graduated"].get<bool>()) return type_for_word(r) == "spell";
  return r["step"].get<int>() >= 3;
}

// core._quick_weight：词频 × 错误加权 × 答对抑制 + 轮播；结果 max(0,w)。
double quick_weight(const std::string& word, const json* rec, const json& lcfg,
                     const std::string& level) {
  const json& q = config()["quick"];
  double fs = freq_score(word);
  double base = q["floor"].get<double>() +
                lcfg["baseFreq"].get<double>() *
                    std::pow(std::max(fs, 0.0), lcfg["freqPow"].get<double>());
  json wb = norm_wrong_by(rec && rec->is_object() ? rec->value("wrong_by", nullptr)
                                                   : nullptr);
  double eb = error_boost(wb);
  double w = base * (1.0 + eb);
  bool quick_pass = rec && rec->is_object() && rec->value("quick_pass", false);
  if (!has_any_error(wb) && quick_pass) {
    double supp = 1.0;
    const json& ps = q["passSuppress"];
    if (ps.contains(level)) supp = ps[level].get<double>();
    w = base * supp + q["carousel"].get<double>();
  }
  return std::max(0.0, w);
}

// 判断题"否"分支：Python 在干扰项为空时 random.choice([]) 会抛错；
// 数据中仅 3 个词无同词性干扰（the/goodby/dvd），此处兜底回退正确释义，避免崩溃。
std::string judge_fallback_mean(const std::string& word) {
  const json* e = bank::find(word);
  return e ? (*e)["m"].get<std::string>() : std::string();
}

}  // namespace

json empty_run_state() { return default_run_state(); }

json mark_run_wrong(json run_state, const std::string& word) {
  if (run_state.is_null()) run_state = default_run_state();
  if (!run_state.contains("wrong")) run_state["wrong"] = json::object();
  if (!run_state.contains("seen")) run_state["seen"] = json::object();
  if (!run_state["wrong"].value(word, false)) {
    run_state["wrong"][word] = true;
    run_state["seen"][word] = run_state["seen"].value(word, 0LL);
  }
  return run_state;
}

json endless_scale(int depth) {
  const json& e = config()["endless"];
  json out = json::object();
  out["hp"] = 1.0 + e["hpStep"].get<double>() * (depth - 1);
  out["atk"] = 1.0 + e["atkStep"].get<double>() * (depth - 1);
  return out;
}

int endless_tier_floor(int depth) {
  const json& e = config()["endless"];
  return std::min(3, 1 + (depth - 1) / e["tierEvery"].get<int>());
}

int endless_time_cut(int depth) {
  const json& e = config()["endless"];
  if (depth < e["timeStart"].get<int>()) return 0;
  return std::min(e["timeMax"].get<int>(),
                  1 + (depth - e["timeStart"].get<int>()) / e["timeEvery"].get<int>());
}

bool is_champion_depth(int depth) {
  return depth % config()["endless"]["championEvery"].get<int>() == 0;
}

json draw_question(int layer, const Progress& progress,
                   const std::string& force, const std::string& book,
                   int difficulty, const double* theta, int new_today,
                   long long now_ms, json run_state, const std::string& mode) {
  Progress prog = progress.is_object() ? progress : json::object();
  long long now = now_ms >= 0 ? now_ms : wd::now_ms();
  json rs = run_state.is_null() ? default_run_state() : run_state;

  // 词书范围（保持词库原顺序）
  std::vector<std::string> book_words;
  if (book.empty()) {
    for (const auto& o : bank::words()) book_words.push_back(o["w"].get<std::string>());
  } else {
    for (const auto& o : bank::by_book(book)) book_words.push_back(o["w"].get<std::string>());
  }
  std::unordered_set<std::string> book_set(book_words.begin(), book_words.end());

  // 难度档：force→None；theta→adaptive_tier；difficulty→该档；否则无书 min(layer,3)、有书 None。
  std::optional<int> tier;
  if (!force.empty()) {
    tier.reset();
  } else if (theta != nullptr) {
    tier = adaptive_tier(*theta).first;
  } else if (difficulty) {
    tier = difficulty;
  } else {
    tier = book.empty() ? std::optional<int>(std::min(layer, 3)) : std::nullopt;
  }
  // endless 模式：难度随深度抬升（下限）
  if (mode == "endless") {
    int floor = endless_tier_floor(layer);
    tier = tier ? std::optional<int>(std::max(*tier, floor)) : std::optional<int>(floor);
  }

  // 到期队列（限定词书、遵守单局重现上限）
  std::vector<std::string> dl, dg;
  for (const auto& w : due_learning(prog, now))
    if (book_set.count(w) && run_cap(rs, w)) dl.push_back(w);
  for (const auto& w : due_graduated(prog, now))
    if (book_set.count(w) && run_cap(rs, w)) dg.push_back(w);
  std::vector<std::string> due = dl;
  due.insert(due.end(), dg.begin(), dg.end());

  std::string word;
  bool from_review = false;
  int cap = config()["daily"]["newCap"].get<int>();
  bool can_new = new_today < cap;
  bool try_new = can_new && (due.empty() || rand01() < 0.30);

  auto build_unseen = [&]() -> std::vector<std::string> {
    std::vector<std::string> v;
    for (const auto& w : book_words) {
      if (prog.contains(w)) continue;
      if (tier) {
        const json* e = bank::find(w);
        if (!e || (*e)["t"].get<int>() != *tier) continue;
      }
      v.push_back(w);
    }
    if (v.empty()) {
      for (const auto& w : book_words)
        if (!prog.contains(w)) v.push_back(w);
    }
    return v;
  };

  if (try_new) {
    auto unseen = build_unseen();
    if (!unseen.empty()) word = choice(unseen);
  }
  if (word.empty()) {
    if (!due.empty()) {
      word = dl.empty() ? choice(dg) : choice(dl);
      from_review = true;
    } else {
      // 无到期：优先 step 最大的未毕业学习词（稳定排序，key=-step）
      std::vector<std::string> learning;
      for (auto it = prog.begin(); it != prog.end(); ++it) {
        const json& r = it.value();
        if (r.value("graduated", false)) continue;
        if (!book_set.count(it.key())) continue;
        if (!run_cap(rs, it.key())) continue;
        learning.push_back(it.key());
      }
      std::stable_sort(learning.begin(), learning.end(),
                       [&](const std::string& a, const std::string& b) {
                         return prog[a].value("step", 0) > prog[b].value("step", 0);
                       });
      if (!learning.empty()) {
        word = learning.front();
      } else if (can_new) {
        auto unseen = build_unseen();
        if (!unseen.empty()) word = choice(unseen);
      }
      if (word.empty()) {
        // 兜底：任意未达单局上限的词（遵守手动难度档）；池空则退回全词书（不检查 run_cap）
        std::vector<std::string> pool;
        for (const auto& w : book_words) {
          if (tier) {
            const json* e = bank::find(w);
            if (!e || (*e)["t"].get<int>() != *tier) continue;
          }
          if (!run_cap(rs, w)) continue;
          pool.push_back(w);
        }
        word = pool.empty() ? choice(book_words) : choice(pool);
      }
    }
  }

  // 抽中已答错词：本次重现，seen+1（构造 q 之前）
  if (rs["wrong"].value(word, false)) {
    rs["seen"][word] = rs["seen"].value(word, 0LL) + 1;
  }

  const json* rec = rec_of(prog, word);
  std::string qtype = force.empty() ? type_for_word(rec ? *rec : nullptr) : force;
  if (qtype == "spell" && static_cast<int>(word.size()) > 8) qtype = "cn2en";

  const json* entry = bank::find(word);
  std::string pos = entry->contains("p") ? (*entry)["p"].get<std::string>() : "";
  std::string mean = (*entry)["m"].get<std::string>();
  int step = rec ? rec->value("step", 0) : 0;
  bool graduated = rec ? rec->value("graduated", false) : false;

  json q = json::object();
  q["qtype"] = qtype;
  q["word"] = word;
  q["pos"] = pos;
  q["mean"] = mean;
  q["review"] = from_review;
  q["step"] = step;
  q["graduated"] = graduated;
  q["run_state"] = rs;

  const json& cfg = config();
  if (qtype == "en2cn") {
    std::vector<std::string> opts = bank::distractor_means(word, 3);
    opts.push_back(mean);
    shuffle(opts);
    q["options"] = opts;
    q["correct"] = mean;
    q["timeLimit"] = cfg["speed"]["normalT"].get<int>();
  } else if (qtype == "cn2en") {
    std::vector<std::string> opts = bank::distractor_words(word, 3);
    opts.push_back(word);
    shuffle(opts);
    q["options"] = opts;
    q["correct"] = word;
    q["timeLimit"] = cfg["speed"]["normalT"].get<int>();
  } else if (qtype == "spell") {
    int limit = cfg["spell"]["base"].get<int>() +
                static_cast<int>(word.size()) * cfg["spell"]["perChar"].get<int>();
    q["correct"] = word;
    q["hint"] = mean;
    q["timeLimit"] = limit;
  } else {  // judge
    bool is_first = !rec || (!rec->value("graduated", false) &&
                             rec->value("step", 0) == 0);
    std::string shown, correct;
    if (is_first) {
      shown = mean;
      correct = "yes";
    } else if (rand01() < 0.5) {
      shown = mean;
      correct = "yes";
    } else {
      std::vector<std::string> dm = bank::distractor_means(word, 1);
      shown = dm.empty() ? judge_fallback_mean(word) : choice(dm);
      correct = "no";
    }
    q["judgeShown"] = shown;
    q["correct"] = correct;
    q["timeLimit"] = cfg["speed"]["normalT"].get<int>();
  }
  return q;
}

json draw_quick(const std::string& level, const Progress& progress,
                const std::string& book, json run_state, long long now_ms) {
  Progress prog = progress.is_object() ? progress : json::object();
  (void)now_ms;  // quick 模式不按到期抽题
  json rs = run_state.is_null() ? default_run_state() : run_state;
  const json& lcfg = quick_level(level);

  std::vector<json> pool;
  if (book.empty()) {
    for (const auto& o : bank::words()) pool.push_back(o);
  } else {
    for (const auto& o : bank::by_book(book)) pool.push_back(o);
  }

  struct Cand {
    std::string w;
    double wt;
  };

  // 已具备拼写条件的词（地狱优先从中抽，形成"拼写为主"）
  std::vector<Cand> spell_cands;
  for (const json& o : pool) {
    std::string w = o["w"].get<std::string>();
    if (!run_cap(rs, w)) continue;
    const json* r = rec_of(prog, w);
    if (!can_spell(r, w)) continue;
    double wt = quick_weight(w, r, lcfg, level);
    if (wt > 0) spell_cands.push_back({w, wt});
  }

  std::string word;
  std::string qtype;
  bool use_spell = !spell_cands.empty() && rand01() < lcfg["spellBias"].get<double>();
  if (use_spell) {
    std::vector<std::string> ws;
    std::vector<double> wt;
    for (const auto& c : spell_cands) {
      ws.push_back(c.w);
      wt.push_back(c.wt);
    }
    word = weighted_pick(ws, wt);
    qtype = "spell";
  } else {
    std::vector<Cand> cands;
    for (const json& o : pool) {
      std::string w = o["w"].get<std::string>();
      if (!run_cap(rs, w)) continue;
      const json* r = rec_of(prog, w);
      double wt = quick_weight(w, r, lcfg, level);
      if (wt > 0) cands.push_back({w, wt});
    }
    if (cands.empty()) {
      for (const json& o : pool) {
        std::string w = o["w"].get<std::string>();
        if (run_cap(rs, w)) cands.push_back({w, 1.0});
      }
    }
    std::vector<std::string> ws;
    std::vector<double> wt;
    for (const auto& c : cands) {
      ws.push_back(c.w);
      wt.push_back(c.wt);
    }
    word = weighted_pick(ws, wt);
    const json* r = rec_of(prog, word);
    qtype = type_for_word(r ? *r : nullptr);
    if (qtype == "spell" && !can_spell(r, word)) qtype = "cn2en";
    if (qtype == "spell" && static_cast<int>(word.size()) > 8) qtype = "cn2en";
  }

  if (rs["wrong"].value(word, false)) {
    rs["seen"][word] = rs["seen"].value(word, 0LL) + 1;
  }

  const json* rec = rec_of(prog, word);
  const json* entry = bank::find(word);
  std::string pos = entry->contains("p") ? (*entry)["p"].get<std::string>() : "";
  std::string mean = (*entry)["m"].get<std::string>();
  int step = rec ? rec->value("step", 0) : 0;
  bool graduated = rec ? rec->value("graduated", false) : false;

  json q = json::object();
  q["qtype"] = qtype;
  q["word"] = word;
  q["pos"] = pos;
  q["mean"] = mean;
  q["review"] = false;
  q["step"] = step;
  q["graduated"] = graduated;
  q["quickLevel"] = level;
  q["run_state"] = rs;

  const json& cfg = config();
  if (qtype == "en2cn" || qtype == "cn2en") {
    std::vector<std::string> opts;
    std::string correct;
    if (qtype == "en2cn") {
      opts = bank::distractor_means(word, 3);
      opts.push_back(mean);
      correct = mean;
    } else {
      opts = bank::distractor_words(word, 3);
      opts.push_back(word);
      correct = word;
    }
    shuffle(opts);
    q["options"] = opts;
    q["correct"] = correct;
    q["timeLimit"] = cfg["quick"]["choiceT"].get<int>();
  } else if (qtype == "spell") {
    int limit = cfg["spell"]["base"].get<int>() +
                static_cast<int>(word.size()) * cfg["spell"]["perChar"].get<int>() +
                lcfg["spellTimeAdd"].get<int>();
    q["correct"] = word;
    q["hint"] = mean;
    q["timeLimit"] = limit;
  } else {  // judge
    bool is_first = !rec || (!rec->value("graduated", false) &&
                             rec->value("step", 0) == 0);
    std::string shown, correct;
    if (is_first) {
      shown = mean;
      correct = "yes";
    } else if (rand01() < 0.5) {
      shown = mean;
      correct = "yes";
    } else {
      std::vector<std::string> dm = bank::distractor_means(word, 1);
      shown = dm.empty() ? judge_fallback_mean(word) : choice(dm);
      correct = "no";
    }
    q["judgeShown"] = shown;
    q["correct"] = correct;
    q["timeLimit"] = cfg["quick"]["choiceT"].get<int>();
  }
  return q;
}

}  // namespace wd::quiz
