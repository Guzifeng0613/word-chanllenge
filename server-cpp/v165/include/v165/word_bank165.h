// WordBank165 + WordEntry 移植（assets/data/wordbooks.json 扩展 schema）。冻结。
#pragma once
#include "common.h"
#include <string>
#include <vector>
#include <unordered_map>

namespace wd165 {

struct WordEntry {
    std::string w, p, m;
    int t = 1;
    std::vector<std::string> b;
    int f = 999999;
    json x = nullptr;        // 词形表 {plural/past/pastp/ing/comparative/superlative/third}
    std::string d2;
    int o = 0, c = 0;
    json s = nullptr;        // 熟词生义 {pos:[...]}
    std::string cm, cd2, fa;

    bool inBook(const std::string& book) const {
        for (auto& x : b) if (x == book) return true;
        return false;
    }
    std::string effM(const std::string& book) const {
        if (book == "cs" && !cm.empty()) return cm;
        return m;
    }
    std::string effD2(const std::string& book) const {
        if (book == "cs") {
            if (!cd2.empty()) return cd2;
            if (b.size() > 1) return "";
            return d2;
        }
        return d2;
    }
    std::string xForm(const std::string& key) const {
        if (x.is_null() || !x.is_object()) return "";
        return jget_str(x, key.c_str(), "");
    }
};

class WordBank165 {
public:
    std::vector<WordEntry> words;                 // ArrayList 序（JSON words 数组序）
    std::unordered_map<std::string, const WordEntry*> byWord;
    std::vector<std::vector<std::string>> groups; // 易混组
    json meta = json::object();
    std::unordered_map<std::string, std::vector<std::string>> formPools;

    void parse(const std::string& wordbooksJson, const std::string& groupsJson);
    const WordEntry* entry(const std::string& word) const {
        auto it = byWord.find(word);
        return it == byWord.end() ? nullptr : it->second;
    }
    std::vector<const WordEntry*> wordsByBook(const std::string& book, int difficulty = 0) const;
    std::vector<std::string> wordStringsByBook(const std::string& book) const;
    std::vector<std::string> distractorWords(const std::string& word, int n, const std::string& book, bool confuseEnemy, JavaRandom& rnd) const;
    std::vector<std::string> makeDistractors(const std::string& word, int n, const std::string& book, bool confuseEnemy, JavaRandom& rnd) const;
    std::vector<std::string> formDistractors(const std::string& formKey, const std::string& correct, int n, JavaRandom& rnd) const;
    std::string judgeWrongMean(const std::string& word, const std::string& book, JavaRandom& rnd) const;

private:
    const std::vector<std::string>* confuseGroup(const std::string& word) const;
    std::vector<std::string> layerPool(const std::string& word, const std::string& book, JavaRandom& rnd) const;
};

}  // namespace wd165