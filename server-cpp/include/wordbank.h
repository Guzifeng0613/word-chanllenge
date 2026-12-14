#pragma once
// 词库层（已实现，勿改语义）：加载 server/data/*.json，提供 core.py 词库查询与干扰项。
#include <string>
#include <vector>

#include "common.h"

namespace wd::bank {

// 加载 words.json / wordbooks.json / confuse-groups.json；失败返回 false。
bool load(const std::string& data_dir);
// 默认数据目录：env WD_DATA → ../server/data → server/data（相对当前工作目录）。
std::string default_data_dir();

const json& words();                    // core.BANK_WORDS：完整词库数组 [{w,p,m,t,b,f}]
const json* find(const std::string& w); // core.WMAP.get(w)，不存在返回 nullptr
bool has_book(const std::string& id);   // core.BOOKS
bool has_diff(int id);                  // core.DIFFS
std::string books_csv();                // "gaokao,cet4,cet6,kaoyan"（meta 顺序，用于 400 文案）

json meta();                            // core.book_meta(): {books,difficulties,counts}
std::vector<json> by_tier(int tier);    // core.words_by_tier：保持词库原顺序
// core.words_by_book：book ∈ o.b；difficulty>0 时再过滤 o.t==difficulty；保持原顺序。
std::vector<json> by_book(const std::string& book, int difficulty = 0);

// core.make_distractors：返回释义列表（先易混组、再同词性补足，shuffle 后取前 n）。
std::vector<std::string> distractor_means(const std::string& word, int n = 3);
// core._distractor_words：同上但返回英文词。
std::vector<std::string> distractor_words(const std::string& word, int n = 3);

}  // namespace wd::bank