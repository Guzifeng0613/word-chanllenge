#include "v165/search.h"
#include <algorithm>
#include <vector>

namespace wd165 {

// 去掉首尾 ASCII 空白（字符码 <= 0x20，与 Java String.trim() 同口径）。
static std::string trimAscii(const std::string& s) {
    size_t a = 0, b = s.size();
    while (a < b && static_cast<unsigned char>(s[a]) <= ' ') ++a;
    while (b > a && static_cast<unsigned char>(s[b - 1]) <= ' ') --b;
    return s.substr(a, b - a);
}

// 仅折叠 ASCII A-Z → a-z（非 ASCII 字符原样保留，与 Java 回退同语义）。
static std::string foldAscii(const std::string& s) {
    std::string r = s;
    for (char& c : r) {
        if (c >= 'A' && c <= 'Z') c = static_cast<char>(c + 32);
    }
    return r;
}

int kmpFind(const std::string& text, const std::string& pat) {
    if (pat.empty()) return 0;
    const int n = static_cast<int>(text.size());
    const int m = static_cast<int>(pat.size());
    std::vector<int> fail(m, 0);
    for (int i = 1, j = 0; i < m; ++i) {
        while (j > 0 && pat[i] != pat[j]) j = fail[j - 1];
        if (pat[i] == pat[j]) ++j;
        fail[i] = j;
    }
    for (int i = 0, j = 0; i < n; ++i) {
        while (j > 0 && text[i] != pat[j]) j = fail[j - 1];
        if (text[i] == pat[j]) ++j;
        if (j == m) return i - m + 1;
    }
    return -1;
}

// 0=exact, 1=prefix, 2=substring, -1=未命中。
static int levelOf(const std::string& fw, const std::string& fq) {
    if (fw == fq) return 0;
    if (fw.size() >= fq.size() && fw.compare(0, fq.size(), fq) == 0) return 1;
    if (!fq.empty() && kmpFind(fw, fq) >= 0) return 2;
    return -1;
}

json searchWords(const WordBank165& bank, const std::string& query,
                 const std::string& book, int limit) {
    std::string q = trimAscii(query);
    json out = json::object();
    out["query"] = q;

    if (q.empty()) {
        out["total"] = 0;
        out["results"] = json::array();
        return out;
    }

    const std::string fq = foldAscii(q);

    struct Hit {
        const WordEntry* e;
        int level;
    };
    std::vector<Hit> hits;
    for (const auto& e : bank.words) {
        std::string fw = foldAscii(e.w);
        int lv = levelOf(fw, fq);
        if (lv < 0) continue;
        hits.push_back({&e, lv});
    }

    const int total = static_cast<int>(hits.size());
    std::stable_sort(hits.begin(), hits.end(), [&book](const Hit& a, const Hit& b) {
        if (a.level != b.level) return a.level < b.level;
        if (a.e->f != b.e->f) return a.e->f < b.e->f;
        bool aIn = a.e->inBook(book);
        bool bIn = b.e->inBook(book);
        if (aIn != bIn) return aIn;
        return a.e->w < b.e->w;
    });

    const int cap = limit < 0 ? 0 : limit;
    const int n = std::min(static_cast<int>(hits.size()), cap);
    json arr = json::array();
    for (int i = 0; i < n; ++i) {
        const WordEntry& e = *hits[i].e;
        json o;
        o["w"] = e.w;
        o["p"] = e.p;
        o["m"] = e.effM(book);
        o["books"] = e.b;
        o["match"] = hits[i].level == 0 ? "exact" : hits[i].level == 1 ? "prefix" : "substring";
        arr.push_back(o);
    }

    out["total"] = total;
    out["results"] = arr;
    return out;
}

}  // namespace wd165
