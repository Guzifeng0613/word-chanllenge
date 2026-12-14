// SRS 模块单测：期望值取自 server/core.py 参考实现（固定 now=1000000000000ms 运行生成）。
#include <cstdio>
#include <cstdlib>
#include <string>
#include <vector>

#include "common.h"
#include "wordbank.h"
#include "srs.h"

#define CHECK(cond)                                                       \
  do {                                                                    \
    if (!(cond)) {                                                        \
      std::fprintf(stderr, "FAIL %s:%d: %s\n", __FILE__, __LINE__, #cond); \
      std::exit(1);                                                       \
    }                                                                     \
  } while (0)

using namespace wd;

namespace {
constexpr long long NOW = 1000000000000LL;

json base_rec() {
  return json::object({
      {"state", "NEW"}, {"step", 0}, {"graduated", false}, {"stage", 0},
      {"lapses", 0}, {"streak", 0}, {"wrong_count", 0}, {"due", 0}});
}
}  // namespace

int main() {
  CHECK(bank::load(bank::default_data_dir()));

  // ---------------- learn_step：阶梯爬升 ----------------
  json l1 = srs::learn_step(base_rec(), true, true, NOW);
  CHECK(l1["step"].get<int>() == 1);
  CHECK(l1["state"] == "LEARNING");
  CHECK(l1["graduated"] == false);
  CHECK(l1["due"].get<long long>() == NOW + 120000LL);

  json r2 = base_rec(); r2["step"] = 1;
  json l2 = srs::learn_step(r2, true, false, NOW);
  CHECK(l2["step"].get<int>() == 2);
  CHECK(l2["due"].get<long long>() == NOW + 180000LL);

  json r3 = base_rec(); r3["step"] = 2;
  json l3 = srs::learn_step(r3, true, false, NOW);
  CHECK(l3["step"].get<int>() == 3);
  CHECK(l3["due"].get<long long>() == NOW + 300000LL);

  json r4 = base_rec(); r4["step"] = 3;
  json l4 = srs::learn_step(r4, true, false, NOW);
  CHECK(l4["graduated"] == true);
  CHECK(l4["state"] == "FAMILIAR");
  CHECK(l4["stage"].get<int>() == 0);
  CHECK(l4["streak"].get<int>() == 0);
  CHECK(l4["step"].get<int>() == 3);  // 毕业前 step 保留
  CHECK(l4["due"].get<long long>() == NOW + 600000LL);

  // ---------------- learn_step：答错退回 ----------------
  json w1 = srs::learn_step(base_rec(), false, false, NOW);
  CHECK(w1["step"].get<int>() == 0);
  CHECK(w1["wrong_count"].get<int>() == 1);
  CHECK(w1["state"] == "LEARNING");
  CHECK(w1["due"].get<long long>() == NOW + 120000LL);

  json rw2 = base_rec(); rw2["step"] = 2;
  json w2 = srs::learn_step(rw2, false, false, NOW);
  CHECK(w2["step"].get<int>() == 1);
  CHECK(w2["wrong_count"].get<int>() == 1);
  CHECK(w2["due"].get<long long>() == NOW + 180000LL);

  json rw3 = base_rec(); rw3["step"] = 3;
  json w3 = srs::learn_step(rw3, false, false, NOW);
  CHECK(w3["step"].get<int>() == 2);
  CHECK(w3["due"].get<long long>() == NOW + 300000LL);

  // ---------------- grad_step：答错 lapse 回退 ----------------
  json g1 = base_rec(); g1["graduated"] = true; g1["stage"] = 0;
  json e1 = srs::grad_step(g1, false, false, NOW);
  CHECK(e1["wrong_count"].get<int>() == 1);
  CHECK(e1["lapses"].get<int>() == 1);
  CHECK(e1["graduated"] == false);
  CHECK(e1["state"] == "LEARNING");
  CHECK(e1["stage"].get<int>() == 0);
  CHECK(e1["streak"].get<int>() == 0);
  CHECK(e1["step"].get<int>() == 2);  // wc=1 <2 → step2
  CHECK(e1["due"].get<long long>() == NOW + 300000LL);

  json g2 = base_rec(); g2["graduated"] = true; g2["stage"] = 0; g2["wrong_count"] = 1;
  json e2 = srs::grad_step(g2, false, false, NOW);
  CHECK(e2["wrong_count"].get<int>() == 2);
  CHECK(e2["step"].get<int>() == 1);  // wc=2 ≥2 → step1
  CHECK(e2["due"].get<long long>() == NOW + 180000LL);

  // ---------------- grad_step：fast 路径直接升阶 ----------------
  json g3 = base_rec(); g3["graduated"] = true; g3["stage"] = 0;
  json f3 = srs::grad_step(g3, true, true, NOW);
  CHECK(f3["stage"].get<int>() == 1);
  CHECK(f3["streak"].get<int>() == 0);
  CHECK(f3["state"] == "FAMILIAR");
  CHECK(f3["due"].get<long long>() == NOW + 86400000LL);

  // ---------------- grad_step：非 fast 走 streak 累计 ----------------
  json g4 = base_rec(); g4["graduated"] = true; g4["stage"] = 0; g4["streak"] = 0;
  json s4 = srs::grad_step(g4, true, false, NOW);
  CHECK(s4["streak"].get<int>() == 1);
  CHECK(s4["stage"].get<int>() == 0);
  CHECK(s4["due"].get<long long>() == NOW + 600000LL);

  json g5 = base_rec(); g5["graduated"] = true; g5["stage"] = 0; g5["streak"] = 1;
  json s5 = srs::grad_step(g5, true, false, NOW);
  CHECK(s5["streak"].get<int>() == 0);
  CHECK(s5["stage"].get<int>() == 1);
  CHECK(s5["due"].get<long long>() == NOW + 86400000LL);

  // 封顶与 MASTERED 判定
  json g6 = base_rec(); g6["graduated"] = true; g6["stage"] = 5;
  json f6 = srs::grad_step(g6, true, true, NOW);
  CHECK(f6["stage"].get<int>() == 5);
  CHECK(f6["state"] == "MASTERED");
  CHECK(f6["due"].get<long long>() == NOW + 2592000000LL);

  json g7 = base_rec(); g7["graduated"] = true; g7["stage"] = 4; g7["streak"] = 1;
  json s7 = srs::grad_step(g7, true, false, NOW);
  CHECK(s7["stage"].get<int>() == 5);
  CHECK(s7["state"] == "MASTERED");
  CHECK(s7["due"].get<long long>() == NOW + 2592000000LL);

  // ---------------- schedule：按 graduated 分派 ----------------
  json sc1 = base_rec(); sc1["step"] = 1;
  json sch1 = srs::schedule(sc1, true, false, NOW);
  CHECK(sch1["graduated"] == false);
  CHECK(sch1["step"].get<int>() == 2);
  CHECK(sch1["due"].get<long long>() == NOW + 180000LL);

  json sc2 = base_rec(); sc2["graduated"] = true; sc2["stage"] = 0;
  json sch2 = srs::schedule(sc2, true, true, NOW);
  CHECK(sch2["graduated"] == true);
  CHECK(sch2["stage"].get<int>() == 1);
  CHECK(sch2["due"].get<long long>() == NOW + 86400000LL);

  // ---------------- update_theta：增减、上下限、3 位舍入 ----------------
  CHECK(srs::update_theta(1.5, true, true) == 1.6);
  CHECK(srs::update_theta(1.5, true, false) == 1.55);
  CHECK(srs::update_theta(1.5, false, false) == 1.4);
  CHECK(srs::update_theta(3.0, true, true) == 3.0);   // 上限 clamp
  CHECK(srs::update_theta(1.0, false, false) == 1.0); // 下限 clamp
  CHECK(srs::update_theta(2.3456, true, false) == 2.396);
  CHECK(srs::update_theta(1.2344, false, false) == 1.134);
  CHECK(srs::update_theta(2.9996, true, true) == 3.0);

  // ---------------- speed_mult / is_fast ----------------
  struct SpCase { const char* q; double tl; double rem; double mult; bool fast; };
  std::vector<SpCase> sp_cases = {
      {"spell", 12, 8.0, 2.0, true},   // 66.7% ≥60
      {"spell", 12, 5.0, 1.6, false},  // 41.7% ≥40
      {"spell", 12, 3.0, 1.25, false}, // 25% ≥25
      {"spell", 12, 1.0, 1.0, false},  // 8.3% <25
      {"spell", 12, 7.2, 2.0, true},   // 60% 边界
      {"spell", 0, 5.0, 1.0, false},   // time_limit=0 → pct=0
      {"spell", 10, 6.0, 2.0, true},   // 60% 边界
      {"spell", 10, 4.0, 1.6, false},   // 40% 边界
      {"spell", 10, 2.5, 1.25, false},  // 25% 边界
      {"spell", 10, 2.0, 1.0, false},  // 20%
      {"en2cn", 6, 3.0, 1.5, true},    // remain ≥ limit-3
      {"en2cn", 6, 2.0, 1.2, false},
      {"judge", 6, 6.0, 1.5, true},
      {"cn2en", 6, 4.0, 1.5, true},
      {"judge", 6, 2.999, 1.2, false},
  };
  for (const auto& c : sp_cases) {
    CHECK(srs::speed_mult(c.q, c.tl, c.rem) == c.mult);
    CHECK(srs::is_fast(c.q, c.tl, c.rem) == c.fast);
  }

  // ---------------- combo_mult / revenge_mult ----------------
  CHECK(srs::combo_mult(0) == 1.0);
  CHECK(srs::combo_mult(5) == 1.25);
  CHECK(srs::combo_mult(10) == 1.5);
  CHECK(srs::combo_mult(20) == 1.5);  // 封顶 10
  CHECK(srs::revenge_mult(0) == 0);
  CHECK(srs::revenge_mult(1) == 1.5);
  CHECK(srs::revenge_mult(2) == 1.75);
  CHECK(srs::revenge_mult(3) == 2.0);
  CHECK(srs::revenge_mult(4) == 2.0);  // 封顶 2.0
  CHECK(srs::revenge_mult(5) == 2.0);

  // ---------------- calc_damage ----------------
  auto [d1, det1] = srs::calc_damage("w", "NEW", 0, "en2cn", 6, 3, 0, false, 1.0);
  CHECK(d1 == 15);
  CHECK(det1["base"].get<int>() == 10);
  CHECK(det1["speed"].get<double>() == 1.5);
  CHECK(det1["combo"].get<double>() == 1.0);
  CHECK(det1["proficiency"].get<double>() == 1.0);
  CHECK(det1["revenge"].is_number_integer() && det1["revenge"].get<int>() == 0);
  CHECK(det1["crit"] == false);
  CHECK(det1["total"].get<int>() == 15);

  auto [d2, det2] = srs::calc_damage("w", "LEARNING", 5, "judge", 6, 2, 0, false, 1.0);
  CHECK(d2 == 16);
  CHECK(det2["speed"].get<double>() == 1.2);
  CHECK(det2["combo"].get<double>() == 1.25);
  CHECK(det2["proficiency"].get<double>() == 1.05);
  CHECK(det2["total"].get<int>() == 16);

  auto [d3, det3] = srs::calc_damage("w", "FAMILIAR", 10, "cn2en", 6, 6, 2, false, 1.0);
  CHECK(d3 == 47);
  CHECK(det3["speed"].get<double>() == 1.5);
  CHECK(det3["combo"].get<double>() == 1.5);
  CHECK(det3["proficiency"].get<double>() == 1.2);
  CHECK(det3["revenge"].get<double>() == 1.75);
  CHECK(det3["total"].get<int>() == 47);

  auto [d4, det4] = srs::calc_damage("w", "MASTERED", 3, "spell", 12, 8, 1, true, 1.0);
  CHECK(d4 == 97);
  CHECK(det4["speed"].get<double>() == 2.0);
  CHECK(det4["combo"].get<double>() == 1.15);
  CHECK(det4["proficiency"].get<double>() == 1.4);
  CHECK(det4["revenge"].get<double>() == 1.5);
  CHECK(det4["crit"] == true);
  CHECK(det4["total"].get<int>() == 97);

  auto [d5, det5] = srs::calc_damage("w", "UNKNOWN", 0, "judge", 6, 3, 3, true, 1.25);
  CHECK(d5 == 75);
  CHECK(det5["proficiency"].get<double>() == 1.0);  // 未知状态缺省 1.0
  CHECK(det5["revenge"].get<double>() == 2.0);
  CHECK(det5["total"].get<int>() == 75);

  auto [d6, det6] = srs::calc_damage("w", "NEW", 20, "spell", 12, 1, 0, false, 1.0);
  CHECK(d6 == 15);
  CHECK(det6["speed"].get<double>() == 1.0);
  CHECK(det6["combo"].get<double>() == 1.5);

  auto [d7, det7] = srs::calc_damage("w", "FAMILIAR", 7, "en2cn", 6, 3, 0, false, 1.0);
  CHECK(d7 == 24);
  CHECK(det7["combo"].get<double>() == 1.35);

  auto [d8, det8] = srs::calc_damage("w", "MASTERED", 1, "spell", 10, 6, 0, false, 1.0);
  CHECK(d8 == 29);
  CHECK(det8["combo"].get<double>() == 1.05);

  auto [d9, det9] = srs::calc_damage("w", "LEARNING", 4, "cn2en", 6, 2, 4, true, 1.0);
  CHECK(d9 == 60);
  CHECK(det9["revenge"].get<double>() == 2.0);
  CHECK(det9["crit"] == true);

  // ---------------- next_memory：全状态 ----------------
  CHECK(srs::next_memory("NEW", true) == std::make_pair(std::string("LEARNING"), 1440));
  CHECK(srs::next_memory("NEW", false) == std::make_pair(std::string("LEARNING"), 1440));
  CHECK(srs::next_memory("LEARNING", true) == std::make_pair(std::string("FAMILIAR"), 2880));
  CHECK(srs::next_memory("LEARNING", false) == std::make_pair(std::string("LEARNING"), 1440));
  CHECK(srs::next_memory("FAMILIAR", true) == std::make_pair(std::string("MASTERED"), 1440));
  CHECK(srs::next_memory("FAMILIAR", false) == std::make_pair(std::string("LEARNING"), 1440));
  CHECK(srs::next_memory("MASTERED", true) == std::make_pair(std::string("MASTERED"), 1440));
  CHECK(srs::next_memory("MASTERED", false) == std::make_pair(std::string("LEARNING"), 1440));

  // ---------------- wrong_book：入选、分级、稳定排序 ----------------
  Progress progress = json::object({
      {"the", json::object({{"state", "LEARNING"}, {"wrong_count", 0}})},
      {"adapt", json::object({{"state", "LEARNING"}, {"wrong_count", 2}})},
      {"abandon", json::object({{"state", "FAMILIAR"}, {"wrong_count", 3}})},
      {"no-such-word-xyz", json::object({{"state", "LEARNING"}, {"wrong_count", 1}})},
      {"quiet", json::object({{"state", "FAMILIAR"}, {"wrong_count", 0}})},
  });
  json book = srs::wrong_book(progress);
  CHECK(book.size() == 4);  // quiet 排除
  CHECK(book[0]["word"] == "abandon");
  CHECK(book[0]["wrong_count"].get<int>() == 3);
  CHECK(book[0]["grade"].get<int>() == 3);
  CHECK(book[0]["pos"] == "v.");
  CHECK(book[0]["mean"] == "放弃, 抛弃");
  CHECK(book[1]["word"] == "adapt");
  CHECK(book[1]["wrong_count"].get<int>() == 2);
  CHECK(book[1]["grade"].get<int>() == 2);
  CHECK(book[1]["pos"] == "v.");
  CHECK(book[1]["mean"] == "使适应, 改编");
  CHECK(book[2]["word"] == "no-such-word-xyz");
  CHECK(book[2]["wrong_count"].get<int>() == 1);
  CHECK(book[2]["grade"].get<int>() == 1);
  CHECK(book[2]["pos"] == "");
  CHECK(book[2]["mean"] == "");
  CHECK(book[3]["word"] == "the");
  CHECK(book[3]["wrong_count"].get<int>() == 0);
  CHECK(book[3]["grade"].get<int>() == 1);  // wc=0 → grade 1
  CHECK(book[3]["pos"] == "art.");
  CHECK(book[3]["mean"] == "那");

  // ---------------- review_order ----------------
  auto ro2 = srs::review_order(progress, 2);
  CHECK(ro2.size() == 2 && ro2[0] == "abandon" && ro2[1] == "adapt");
  auto ro3 = srs::review_order(progress, 3);
  CHECK(ro3.size() == 3 && ro3[2] == "no-such-word-xyz");
  auto ro_all = srs::review_order(progress, 100);
  CHECK(ro_all.size() == 4);

  // ---------------- mark_quick_wrong ----------------
  json qw = srs::mark_quick_wrong(base_rec(), "normal", "spell");
  CHECK(qw["wrong_by"]["normal"]["spell"].get<int>() == 1);
  CHECK(qw["wrong_by"]["hard"]["spell"].get<int>() == 0);
  CHECK(qw["quick_pass"].get<bool>() == false);

  json qw_bad_level = srs::mark_quick_wrong(base_rec(), "xyz", "spell");
  CHECK(qw_bad_level["wrong_by"]["normal"]["spell"].get<int>() == 0);
  CHECK(qw_bad_level["quick_pass"].get<bool>() == false);

  json qw_bad_type = srs::mark_quick_wrong(base_rec(), "normal", "xyz");
  CHECK(qw_bad_type["wrong_by"]["normal"]["judge"].get<int>() == 0);

  json qw_keep = srs::mark_quick_wrong(
      json::object({{"wrong_by", json::object({{"normal", json::object({{"judge", 1}})}})}}),
      "hard", "en2cn");
  CHECK(qw_keep["wrong_by"]["normal"]["judge"].get<int>() == 1);
  CHECK(qw_keep["wrong_by"]["hard"]["en2cn"].get<int>() == 1);

  // ---------------- mark_quick_pass ----------------
  json qp_err = srs::mark_quick_pass(
      json::object({{"wrong_by", json::object({{"normal", json::object({{"judge", 1}})}})}}));
  CHECK(qp_err["wrong_by"]["normal"]["judge"].get<int>() == 1);
  CHECK(!qp_err.contains("quick_pass"));  // 有错误时不置位

  json qp_clean = srs::mark_quick_pass(base_rec());
  CHECK(qp_clean["quick_pass"].get<bool>() == true);
  CHECK(qp_clean["wrong_by"]["normal"]["spell"].get<int>() == 0);

  json qp_flag = srs::mark_quick_pass(json::object({{"quick_pass", false}}));
  CHECK(qp_flag["quick_pass"].get<bool>() == true);

  std::printf("test_srs OK\n");
  return 0;
}
