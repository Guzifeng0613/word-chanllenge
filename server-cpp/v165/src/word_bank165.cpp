#include "v165/word_bank165.h"
#include <cmath>

namespace wd165 {

static bool vec_contains(const std::vector<std::string>& v, const std::string& x) {
    for (auto& s : v) if (s == x) return true;
    return false;
}

void WordBank165::parse(const std::string& wordbooksJson, const std::string& groupsJson) {
    json root = json::parse(wordbooksJson);
    if (root.contains("meta") && root["meta"].is_object()) meta = root["meta"];
    const json& arr = root["words"];
    words.clear(); byWord.clear(); formPools.clear();
    words.reserve(arr.size());
    for (const auto& o : arr) {
        WordEntry e;
        e.w = jget_str(o, "w", "");
        e.p = jget_str(o, "p", "");
        e.m = jget_str(o, "m", "");
        e.t = jget_int(o, "t", 1);
        e.f = jget_int(o, "f", 999999);
        auto bs = o.find("b");
        if (bs != o.end() && bs->is_array()) for (const auto& x : *bs) e.b.push_back(x.get<std::string>());
        auto xx = o.find("x"); if (xx != o.end() && xx->is_object()) e.x = *xx;
        e.d2 = jget_str(o, "d2", "");
        e.o = jget_int(o, "o", 0);
        e.c = jget_int(o, "c", 0);
        auto ss = o.find("s"); if (ss != o.end() && ss->is_object()) e.s = *ss;
        e.cm = jget_str(o, "cm", "");
        e.cd2 = jget_str(o, "cd2", "");
        e.fa = jget_str(o, "fa", "");
        words.push_back(std::move(e));
    }
    for (const auto& e : words) {
        byWord[e.w] = &e;
        if (!e.x.is_null()) {
            for (auto it = e.x.begin(); it != e.x.end(); ++it) {
                std::string val = it.value().is_string() ? it.value().get<std::string>() : "";
                if (val.empty()) continue;
                formPools[it.key()].push_back(val);
            }
        }
    }
    groups.clear();
    try {
        json g = json::parse(groupsJson);
        if (g.is_array()) for (const auto& r : g) {
            std::vector<std::string> row;
            for (const auto& x : r) row.push_back(x.get<std::string>());
            groups.push_back(std::move(row));
        }
    } catch (...) { /* 易混组缺失不影响核心 */ }
}

std::vector<const WordEntry*> WordBank165::wordsByBook(const std::string& book, int difficulty) const {
    std::vector<const WordEntry*> out;
    for (const auto& e : words) {
        if (!e.inBook(book)) continue;
        if (difficulty > 0 && e.t != difficulty) continue;
        out.push_back(&e);
    }
    return out;
}
std::vector<std::string> WordBank165::wordStringsByBook(const std::string& book) const {
    std::vector<std::string> out;
    for (const auto& e : words) if (e.inBook(book)) out.push_back(e.w);
    return out;
}
const std::vector<std::string>* WordBank165::confuseGroup(const std::string& word) const {
    for (const auto& g : groups) if (vec_contains(g, word)) return &g;
    return nullptr;
}
std::vector<std::string> WordBank165::layerPool(const std::string& word, const std::string& book, JavaRandom& rnd) const {
    const std::vector<std::string>* g = confuseGroup(word);
    std::vector<std::string> pool;
    for (const auto& e : words) {
        if (e.w == word) continue;
        if (!book.empty() && !e.inBook(book)) continue;   // book 空＝null＝不过滤
        if (g && vec_contains(*g, e.w)) continue;
        pool.push_back(e.w);
    }
    rnd.shuffle(pool);
    return pool;
}
std::vector<std::string> WordBank165::distractorWords(const std::string& word, int n, const std::string& book, bool confuseEnemy, JavaRandom& rnd) const {
    std::vector<std::string> out;
    if (confuseEnemy) {
        const std::vector<std::string>* g = confuseGroup(word);
        if (g) for (const auto& w : *g)
            if (w != word && byWord.count(w) && !vec_contains(out, w)) out.push_back(w);
    }
    for (const auto& x : layerPool(word, book, rnd)) {
        if ((int)out.size() >= n) break;
        if (!vec_contains(out, x)) out.push_back(x);
    }
    if ((int)out.size() > n) out.resize(n);
    return out;
}
std::vector<std::string> WordBank165::makeDistractors(const std::string& word, int n, const std::string& book, bool confuseEnemy, JavaRandom& rnd) const {
    std::vector<std::string> out;
    if (confuseEnemy) {
        const std::vector<std::string>* g = confuseGroup(word);
        if (g) for (const auto& w : *g) {
            if (w != word && byWord.count(w)) {
                const std::string& m = byWord.at(w)->m;
                if (!vec_contains(out, m)) out.push_back(m);
            }
        }
    }
    for (const auto& x : layerPool(word, book, rnd)) {
        if ((int)out.size() >= n) break;
        const std::string& m = byWord.at(x)->m;
        if (!vec_contains(out, m)) out.push_back(m);
    }
    if ((int)out.size() > n) out.resize(n);
    return out;
}
std::vector<std::string> WordBank165::formDistractors(const std::string& formKey, const std::string& correct, int n, JavaRandom& rnd) const {
    std::vector<std::string> out;
    auto it = formPools.find(formKey);
    if (it != formPools.end()) {
        std::vector<std::string> bag = it->second;
        rnd.shuffle(bag);
        std::string c = to_lower(trim(correct));
        for (const auto& x : bag) {
            if ((int)out.size() >= n) break;
            if (to_lower(trim(x)) == c) continue;
            if (!vec_contains(out, x)) out.push_back(x);
        }
    }
    return out;
}
std::string WordBank165::judgeWrongMean(const std::string& word, const std::string& book, JavaRandom& rnd) const {
    const std::vector<std::string>* g = confuseGroup(word);
    if (g) for (const auto& w : *g)
        if (w != word && byWord.count(w)) return byWord.at(w)->m;
    const WordEntry* src = entry(word);
    std::vector<std::string> near, samePos;
    for (const auto& e : words) {
        if (e.w == word) continue;
        if (src && e.p != src->p) continue;
        samePos.push_back(e.w);
        if (std::abs((int)e.w.size() - (int)word.size()) <= 2) {
            double lf = std::log10(std::max(1, e.f));
            double ls = std::log10(std::max(1, src ? src->f : 1000));
            if (std::abs(lf - ls) <= 1.0) near.push_back(e.w);
        }
    }
    if (!near.empty()) return byWord.at(near[rnd.nextInt((int)near.size())])->m;
    if (!samePos.empty()) return byWord.at(samePos[rnd.nextInt((int)samePos.size())])->m;
    std::vector<std::string> pool = layerPool(word, book, rnd);
    if (pool.empty()) return byWord.at(word)->m;
    return byWord.at(pool[rnd.nextInt((int)pool.size())])->m;
}

}  // namespace wd165