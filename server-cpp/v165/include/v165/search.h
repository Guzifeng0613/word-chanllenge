// 主页搜索（只读）：KMP 子串匹配 + exact/prefix/substring 分级排序。冻结契约，Java 回退同语义。
#pragma once
#include "common.h"
#include "word_bank165.h"
#include <string>

namespace wd165 {

// 标准 KMP（failure 函数）：返回 pat 在 text 中首命中下标；未命中 -1；pat 空返回 0。
int kmpFind(const std::string& text, const std::string& pat);

// search(query, book, limit)：query 先 trim（ASCII 折叠大小写）；空/纯空白返回空结果。
// 排序：match 级(exact=0,prefix=1,substring=2) → 词频 f 升序 → 当前词书优先 → w 字典序（稳定）。
// results 截断到 limit；total 为截断前命中总数。只读：不消费 RNG、不产生 mutations、不读 State。
json searchWords(const WordBank165& bank, const std::string& query,
                 const std::string& book, int limit);

}  // namespace wd165
