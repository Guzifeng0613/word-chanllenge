// 词库层冒烟测试：加载真实数据并校验查询语义。
#include <cstdio>
#include <cstdlib>
#include <string>

#include "common.h"
#include "wordbank.h"

#define CHECK(cond)                                                       \
  do {                                                                    \
    if (!(cond)) {                                                        \
      std::fprintf(stderr, "FAIL %s:%d: %s\n", __FILE__, __LINE__, #cond); \
      std::exit(1);                                                       \
    }                                                                     \
  } while (0)

int main() {
  using namespace wd;
  CHECK(bank::load(bank::default_data_dir()));
  CHECK(bank::words().size() == 7388);
  const json* the = bank::find("the");
  CHECK(the && (*the)["t"].get<int>() == 1 && (*the)["m"].get<std::string>() == "那");
  CHECK(!bank::find("no-such-word-xyz"));

  CHECK(bank::has_book("gaokao") && bank::has_book("cet4") &&
        bank::has_book("cet6") && bank::has_book("kaoyan"));
  CHECK(!bank::has_book("toefl"));
  CHECK(bank::has_diff(1) && bank::has_diff(3) && !bank::has_diff(4));
  CHECK(bank::books_csv() == "gaokao,cet4,cet6,kaoyan");

  json meta = bank::meta();
  CHECK(meta["counts"]["gaokao"].get<int>() == 3674);
  CHECK(meta["books"].size() == 4 && meta["difficulties"].size() == 3);

  auto t1 = bank::by_tier(1);
  CHECK(!t1.empty());
  for (const auto& o : t1) CHECK(o["t"].get<int>() == 1);
  // 顺序保持词库原顺序
  CHECK(t1[0]["w"].get<std::string>() == "the");

  auto gk = bank::by_book("gaokao");
  CHECK(gk.size() == 3674);
  auto gk2 = bank::by_book("gaokao", 2);
  CHECK(!gk2.empty());
  for (const auto& o : gk2) {
    CHECK(o["t"].get<int>() == 2);
    bool in = false;
    for (const auto& b : o["b"])
      if (b.get<std::string>() == "gaokao") in = true;
    CHECK(in);
  }

  // 干扰项：数量、非空、来自词库释义
  auto dm = bank::distractor_means("adapt");
  CHECK(dm.size() == 3);
  for (const auto& m : dm) CHECK(!m.empty());
  auto dw = bank::distractor_words("adapt");
  CHECK(dw.size() == 3);
  for (const auto& w : dw) CHECK(bank::find(w) != nullptr);
  auto dm1 = bank::distractor_means("adapt", 1);
  CHECK(dm1.size() == 1);

  // py_round 银行家舍入
  CHECK(py_round_int(0.5) == 0);
  CHECK(py_round_int(1.5) == 2);
  CHECK(py_round_int(2.5) == 2);
  CHECK(py_round(2.675, 2) == 2.67);
  CHECK(strip("  AbC \t") == "AbC");
  CHECK(lower("AbC") == "abc");

  // norm_rec / type_for_word / grade
  json r = norm_rec(nullptr);
  CHECK(r["state"] == "NEW" && r["step"] == 0 && r["graduated"] == false);
  CHECK(type_for_word(nullptr) == "judge");
  json r2 = json::object();
  r2["step"] = 3;
  CHECK(type_for_word(r2) == "spell");
  json r3 = json::object();
  r3["graduated"] = true;
  r3["stage"] = 1;
  CHECK(type_for_word(r3) == "spell");
  CHECK(grade_of(0) == 1 && grade_of(2) == 2 && grade_of(5) == 3);

  // freq_score：the f=1 → 1.0；无 f 词 → 0.05
  CHECK(freq_score("the") == 1.0);

  std::printf("test_wordbank OK\n");
  return 0;
}