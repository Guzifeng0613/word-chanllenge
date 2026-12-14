// 词库层实现：加载 server/data/*.json；查询与干扰项语义对齐 server/core.py。
#include "wordbank.h"

#include <sys/stat.h>

#include <cstdlib>
#include <fstream>
#include <unordered_map>
#include <unordered_set>

namespace wd::bank {

namespace {
json g_sample;  // words.json（core.WORDS，示例词库；API 未直接使用，保留加载以对齐）
json g_bank;    // wordbooks.json
json g_groups;  // confuse-groups.json
std::unordered_map<std::string, const json*> g_wmap;
std::unordered_map<std::string, json> g_books;
std::vector<std::string> g_book_ids;
std::vector<int> g_diffs;
bool g_loaded = false;

const json kEmptyArr = json::array();

bool read_json(const std::string& path, json& out) {
  std::ifstream f(path);
  if (!f) return false;
  try {
    f >> out;
  } catch (...) {
    return false;
  }
  return true;
}

bool is_dir(const std::string& p) {
  struct stat st;
  return ::stat(p.c_str(), &st) == 0 && S_ISDIR(st.st_mode);
}

// 干扰候选：先首个含 word 的易混组（组内全量、不封顶），再同词性词补足；
// 注意与 core.py 一致：同词性循环"先追加、后判断 len>=n 再 break"，
// 因此易混组已给满 n 个时仍会多追加 1 个同词性词。最后 shuffle 取前 n。
std::vector<std::string> candidates(const std::string& word, int n) {
  std::vector<std::string> out;
  std::unordered_set<std::string> seen;
  for (const auto& g : g_groups) {
    bool has = false;
    for (const auto& w : g)
      if (w.get<std::string>() == word) { has = true; break; }
    if (!has) continue;
    for (const auto& wj : g) {
      std::string w = wj.get<std::string>();
      if (w != word && g_wmap.count(w) && !seen.count(w)) {
        out.push_back(w);
        seen.insert(w);
      }
    }
    break;  // _confuse_group 只取首个命中组
  }
  const json* e = find(word);
  json p = (e && e->contains("p")) ? (*e)["p"] : json();
  for (const auto& o : words()) {
    std::string w = o["w"].get<std::string>();
    json op = o.contains("p") ? o["p"] : json();
    if (op == p && w != word) {
      if (!seen.count(w)) {
        out.push_back(w);
        seen.insert(w);
      }
    }
    if (static_cast<int>(out.size()) >= n) break;
  }
  shuffle(out);
  if (static_cast<int>(out.size()) > n) out.resize(n);
  return out;
}
}  // namespace

std::string default_data_dir() {
  if (const char* e = std::getenv("WD_DATA"); e && *e) return e;
  if (is_dir("../server/data")) return "../server/data";
  if (is_dir("server/data")) return "server/data";
  return "../server/data";
}

bool load(const std::string& data_dir) {
  json sample, bank, groups;
  if (!read_json(data_dir + "/words.json", sample)) return false;
  if (!read_json(data_dir + "/wordbooks.json", bank)) return false;
  if (!read_json(data_dir + "/confuse-groups.json", groups)) return false;
  if (!bank.contains("words") || !bank["words"].is_array() || !bank.contains("meta"))
    return false;
  g_sample = std::move(sample);
  g_bank = std::move(bank);
  g_groups = std::move(groups);
  g_wmap.clear();
  for (const auto& o : g_bank["words"]) g_wmap[o["w"].get<std::string>()] = &o;
  g_books.clear();
  g_book_ids.clear();
  for (const auto& b : g_bank["meta"]["books"]) {
    std::string id = b["id"].get<std::string>();
    g_books[id] = b;
    g_book_ids.push_back(id);
  }
  g_diffs.clear();
  for (const auto& d : g_bank["meta"]["difficulties"]) g_diffs.push_back(d["id"].get<int>());
  g_loaded = true;
  return true;
}

const json& words() { return g_loaded ? g_bank["words"] : kEmptyArr; }

const json* find(const std::string& w) {
  auto it = g_wmap.find(w);
  return it == g_wmap.end() ? nullptr : it->second;
}

bool has_book(const std::string& id) { return g_books.count(id) != 0; }

bool has_diff(int id) {
  for (int d : g_diffs)
    if (d == id) return true;
  return false;
}

std::string books_csv() {
  std::string out;
  for (std::size_t i = 0; i < g_book_ids.size(); ++i) {
    if (i) out += ",";
    out += g_book_ids[i];
  }
  return out;
}

json meta() {
  json out = json::object();
  out["books"] = g_bank["meta"]["books"];
  out["difficulties"] = g_bank["meta"]["difficulties"];
  out["counts"] = g_bank["meta"]["counts"];
  return out;
}

std::vector<json> by_tier(int tier) {
  std::vector<json> out;
  for (const auto& o : words())
    if (o["t"].get<int>() == tier) out.push_back(o);
  return out;
}

std::vector<json> by_book(const std::string& book, int difficulty) {
  std::vector<json> out;
  for (const auto& o : words()) {
    const json& b = o.contains("b") ? o["b"] : kEmptyArr;
    bool in = false;
    for (const auto& x : b)
      if (x.get<std::string>() == book) { in = true; break; }
    if (!in) continue;
    if (difficulty > 0 && o["t"].get<int>() != difficulty) continue;
    out.push_back(o);
  }
  return out;
}

std::vector<std::string> distractor_means(const std::string& word, int n) {
  std::vector<std::string> out;
  for (const auto& w : candidates(word, n)) out.push_back((*g_wmap.at(w))["m"].get<std::string>());
  return out;
}

std::vector<std::string> distractor_words(const std::string& word, int n) {
  return candidates(word, n);
}

}  // namespace wd::bank