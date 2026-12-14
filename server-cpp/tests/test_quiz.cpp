// 组卷模块单测：确定性场景对齐 server/core.py 参考输出；结构/统计/纯函数断言。
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <set>
#include <string>
#include <vector>

#include "common.h"
#include "quiz.h"
#include "wordbank.h"

#define CHECK(cond)                                                       \
  do {                                                                    \
    if (!(cond)) {                                                        \
      std::fprintf(stderr, "FAIL %s:%d: %s\n", __FILE__, __LINE__, #cond); \
      std::exit(1);                                                       \
    }                                                                     \
  } while (0)

namespace wd {
namespace {

const long long kNow = 1700000000000LL;

json learning(const std::string& state, int step, bool graduated, long long due) {
  json r = json::object();
  r["state"] = state;
  r["step"] = step;
  r["graduated"] = graduated;
  r["due"] = due;
  return r;
}

std::set<std::string> opt_set(const json& q) {
  std::set<std::string> s;
  for (const auto& o : q["options"]) s.insert(o.get<std::string>());
  return s;
}

bool near(double a, double b, double eps = 1e-9) { return std::fabs(a - b) <= eps; }

}  // namespace
}  // namespace wd

int main() {
  using namespace wd;
  CHECK(bank::load(bank::default_data_dir()));

  // ---------------- endless 纯函数（与 core.py 逐值核对） ----------------
  {
    json s1 = quiz::endless_scale(1);
    CHECK(near(s1["hp"].get<double>(), 1.0));
    CHECK(near(s1["atk"].get<double>(), 1.0));
    json s2 = quiz::endless_scale(2);
    CHECK(near(s2["hp"].get<double>(), 1.15));
    CHECK(near(s2["atk"].get<double>(), 1.1));
    json s4 = quiz::endless_scale(4);
    CHECK(near(s4["hp"].get<double>(), 1.45));
    CHECK(near(s4["atk"].get<double>(), 1.3));
    json s15 = quiz::endless_scale(15);
    CHECK(near(s15["hp"].get<double>(), 3.1, 1e-9));
    CHECK(near(s15["atk"].get<double>(), 2.4, 1e-9));

    CHECK(quiz::endless_tier_floor(1) == 1);
    CHECK(quiz::endless_tier_floor(3) == 1);
    CHECK(quiz::endless_tier_floor(4) == 2);
    CHECK(quiz::endless_tier_floor(6) == 2);
    CHECK(quiz::endless_tier_floor(7) == 3);
    CHECK(quiz::endless_tier_floor(12) == 3);

    CHECK(quiz::endless_time_cut(1) == 0);
    CHECK(quiz::endless_time_cut(3) == 0);
    CHECK(quiz::endless_time_cut(4) == 1);
    CHECK(quiz::endless_time_cut(7) == 2);
    CHECK(quiz::endless_time_cut(12) == 3);

    CHECK(!quiz::is_champion_depth(1));
    CHECK(quiz::is_champion_depth(5));
    CHECK(!quiz::is_champion_depth(7));
    CHECK(quiz::is_champion_depth(10));
    CHECK(quiz::is_champion_depth(15));
  }

  // ---------------- run_state：空状态 / 首次答错 / 幂等 ----------------
  {
    json rs0 = quiz::empty_run_state();
    CHECK(rs0.contains("wrong") && rs0["wrong"].is_object() && rs0["wrong"].empty());
    CHECK(rs0.contains("seen") && rs0["seen"].is_object() && rs0["seen"].empty());

    json rs = quiz::mark_run_wrong(nullptr, "adapt");
    CHECK(rs["wrong"]["adapt"].get<bool>() == true);
    CHECK(rs["seen"]["adapt"].get<long long>() == 0);

    // 重复调用：不递增 seen，不改变标记
    rs = quiz::mark_run_wrong(rs, "adapt");
    CHECK(rs["wrong"]["adapt"].get<bool>() == true);
    CHECK(rs["seen"]["adapt"].get<long long>() == 0);

    // 第二个词：保留第一个词的 seen 原值
    rs = quiz::mark_run_wrong(rs, "abandon");
    CHECK(rs["seen"]["adapt"].get<long long>() == 0);
    CHECK(rs["wrong"]["abandon"].get<bool>() == true);
    CHECK(rs["seen"]["abandon"].get<long long>() == 0);
  }

  // ---------------- draw_question 确定性场景（对齐 Python 参考） ----------------
  // A: 到期未毕业词 + force=en2cn + new_today=20（can_new=false）
  {
    Progress prog;
    prog["adapt"] = learning("LEARNING", 1, false, kNow - 1000);
    json q = quiz::draw_question(1, prog, "en2cn", "", 0, nullptr, 20, kNow);
    CHECK(q["qtype"] == "en2cn");
    CHECK(q["word"] == "adapt");
    CHECK(q["review"].get<bool>() == true);
    CHECK(q["step"].get<int>() == 1);
    CHECK(q["graduated"].get<bool>() == false);
    CHECK(q["timeLimit"].get<int>() == 6);
    const json* e = bank::find("adapt");
    CHECK(q["mean"] == (*e)["m"]);
    CHECK(q["pos"] == (*e)["p"]);
    CHECK(q["correct"] == (*e)["m"]);
    CHECK(q["options"].size() == 4);
    CHECK(opt_set(q).count((*e)["m"].get<std::string>()) == 1);
    CHECK(q["run_state"]["wrong"].empty() && q["run_state"]["seen"].empty());
  }

  // B: 到期已毕业（stage1 → 拼写复习）
  {
    Progress prog;
    prog["adapt"] = learning("FAMILIAR", 3, true, kNow - 1000);
    prog["adapt"]["stage"] = 1;
    json q = quiz::draw_question(1, prog, "", "", 0, nullptr, 20, kNow);
    CHECK(q["qtype"] == "spell");
    CHECK(q["word"] == "adapt");
    CHECK(q["review"].get<bool>() == true);
    CHECK(q["step"].get<int>() == 3);
    CHECK(q["graduated"].get<bool>() == true);
    CHECK(q["correct"] == "adapt");
    CHECK(q["hint"] == q["mean"]);
    CHECK(q["timeLimit"].get<int>() == 14);  // 4 + 5*2
  }

  // C: 无到期 → 推进 step 最大的未毕业学习词（step2 → cn2en）
  {
    Progress prog;
    prog["adapt"] = learning("LEARNING", 2, false, kNow + 99999);
    json q = quiz::draw_question(1, prog, "", "", 0, nullptr, 20, kNow);
    CHECK(q["word"] == "adapt");
    CHECK(q["review"].get<bool>() == false);
    CHECK(q["step"].get<int>() == 2);
    CHECK(q["graduated"].get<bool>() == false);
    CHECK(q["qtype"] == "cn2en");
    CHECK(q["correct"] == "adapt");
    CHECK(q["options"].size() == 4);
    CHECK(opt_set(q).count("adapt") == 1);
    CHECK(q["timeLimit"].get<int>() == 6);
  }

  // force 覆盖题型（rec 阶梯本应 judge）
  {
    Progress prog;
    prog["adapt"] = learning("LEARNING", 0, false, kNow - 1000);
    json q = quiz::draw_question(1, prog, "en2cn", "", 0, nullptr, 20, kNow);
    CHECK(q["qtype"] == "en2cn");
    CHECK(q["word"] == "adapt");
  }

  // spell 且 len>8 → 降级 cn2en；任何 spell 题词长 ≤8
  {
    for (int i = 0; i < 60; ++i) {
      json q = quiz::draw_question(1, Progress(), "spell", "", 0, nullptr, 0, kNow);
      if (q["qtype"] == "spell") CHECK(q["word"].get<std::string>().size() <= 8);
    }
    bool saw_long_cn2en = false;
    for (int i = 0; i < 120; ++i) {
      json q = quiz::draw_question(1, Progress(), "spell", "", 0, nullptr, 0, kNow);
      if (q["qtype"] == "cn2en" && q["word"].get<std::string>().size() > 8) {
        saw_long_cn2en = true;
        CHECK(q["correct"] == q["word"]);
      }
    }
    CHECK(saw_long_cn2en);
  }

  // judge 首见：固定正确释义、correct=yes
  {
    json q = quiz::draw_question(1, Progress(), "judge", "", 0, nullptr, 0, kNow);
    CHECK(q["qtype"] == "judge");
    CHECK(q["judgeShown"] == q["mean"]);
    CHECK(q["correct"] == "yes");
    CHECK(q["timeLimit"].get<int>() == 6);
  }

  // run_cap：已答错且 seen>=1 的词本局排除；未被排除的到期词照常抽中
  {
    Progress prog;
    prog["abandon"] = learning("LEARNING", 0, false, kNow - 1000);
    prog["adapt"] = learning("LEARNING", 1, false, kNow - 1000);
    json rs = json::object();
    rs["wrong"] = {{"abandon", true}};
    rs["seen"] = {{"abandon", 1}};
    json q = quiz::draw_question(1, prog, "", "", 0, nullptr, 20, kNow, rs);
    CHECK(q["word"] == "adapt");
    CHECK(q["review"].get<bool>() == true);
    CHECK(q["run_state"]["seen"]["abandon"].get<long long>() == 1);
  }

  // 兜底：全部到期词被 cap 时仍返回词库内合法词
  {
    Progress prog;
    prog["abandon"] = learning("LEARNING", 0, false, kNow - 1000);
    json rs = json::object();
    rs["wrong"] = {{"abandon", true}};
    rs["seen"] = {{"abandon", 1}};
    json q = quiz::draw_question(1, prog, "", "", 0, nullptr, 20, kNow, rs);
    CHECK(bank::find(q["word"].get<std::string>()) != nullptr);
  }

  // 基础键序：qtype,word,pos,mean,review,step,graduated,run_state
  {
    json q = quiz::draw_question(1, Progress(), "judge", "", 0, nullptr, 0, kNow);
    std::vector<std::string> keys;
    for (auto it = q.begin(); it != q.end(); ++it) keys.push_back(it.key());
    CHECK(keys[0] == "qtype");
    CHECK(keys[1] == "word");
    CHECK(keys[2] == "pos");
    CHECK(keys[3] == "mean");
    CHECK(keys[4] == "review");
    CHECK(keys[5] == "step");
    CHECK(keys[6] == "graduated");
    CHECK(keys[7] == "run_state");
  }

  // ---------------- draw_quick ----------------
  {
    json q = quiz::draw_quick("normal", Progress());
    CHECK(q["quickLevel"] == "normal");
    CHECK(q["review"].get<bool>() == false);
    CHECK(bank::find(q["word"].get<std::string>()) != nullptr);
    CHECK(!q["mean"].get<std::string>().empty());
    // 键序：quickLevel 在 run_state 之前
    std::vector<std::string> keys;
    for (auto it = q.begin(); it != q.end(); ++it) keys.push_back(it.key());
    CHECK(keys[7] == "quickLevel");
    CHECK(keys[8] == "run_state");
  }

  // 选择题 / 判断题 timeLimit=8；拼写题 = 4+len*2+spellTimeAdd
  {
    bool saw_choice = false, saw_spell = false;
    for (int i = 0; i < 200; ++i) {
      json q = quiz::draw_quick("hard", Progress());
      if (q["qtype"] == "en2cn" || q["qtype"] == "cn2en" || q["qtype"] == "judge") {
        CHECK(q["timeLimit"].get<int>() == 8);
        saw_choice = true;
      }
      if (q["qtype"] == "spell") {
        int add = 1;  // hard.spellTimeAdd
        CHECK(q["timeLimit"].get<int>() ==
              4 + static_cast<int>(q["word"].get<std::string>().size()) * 2 + add);
        CHECK(q["correct"] == q["word"]);
        saw_spell = true;
      }
    }
    CHECK(saw_choice);
    (void)saw_spell;  // 空进度下 hard 拼写较少，不作硬性要求
  }

  // book 过滤：抽中词属于指定词书
  {
    for (int i = 0; i < 40; ++i) {
      json q = quiz::draw_quick("normal", Progress(), "cet4");
      bool in = false;
      for (const auto& o : bank::by_book("cet4"))
        if (o["w"].get<std::string>() == q["word"].get<std::string>()) in = true;
      CHECK(in);
    }
  }

  // 统计：hell 拼写占比显著高于 normal（step3 进度，大样本宽松界）
  {
    Progress prog;
    int n = 200;
    for (std::size_t i = 0; i < bank::words().size() && static_cast<int>(i) < n; ++i) {
      std::string w = bank::words()[i]["w"].get<std::string>();
      prog[w] = learning("LEARNING", 3, false, 0);
    }
    auto spell_ratio = [&](const std::string& level) {
      int spell = 0, total = 250;
      for (int i = 0; i < total; ++i) {
        json q = quiz::draw_quick(level, prog);
        if (q["qtype"] == "spell") ++spell;
      }
      return static_cast<double>(spell) / total;
    };
    double normal = spell_ratio("normal");
    double hell = spell_ratio("hell");
    CHECK(hell > 0.5);
    CHECK(normal < 0.4);
    CHECK(hell > normal);
  }

  // quick_pass 抑制：无错误且 quick_pass 时权重被压低（间接验证不出错即可，字段齐全）
  {
    Progress prog;
    prog["adapt"] = json::object();
    prog["adapt"]["quick_pass"] = true;
    json q = quiz::draw_quick("hell", prog);
    CHECK(q.contains("quickLevel") && q.contains("run_state"));
  }

  std::printf("test_quiz OK\n");
  return 0;
}
