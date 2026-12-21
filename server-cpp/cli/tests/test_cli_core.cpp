// CLI 核心层测试：
//  ① SRS 差分：submit 后落盘的 rec 与直接 srs::schedule 逐字段一致；theta 与 updateTheta 一致。
//  ② 持久化 round-trip：save → reload 后 progress / theta / stats 一致。
//  ③ draw/answer：judge / en2cn / cn2en / spell 四题型，正确 / 错误各例判定。
//  ④ searchJson 与 wd165::searchWords 逐字段一致。
//  ⑤ due / reviewDue / wrong 非空且合理。
#include "cli/core.h"

#include "v165/common.h"
#include "v165/word_bank165.h"
#include "v165/srs_engine.h"
#include "v165/search.h"
#include "v165/word_rec.h"

#include <cstdio>
#include <fstream>
#include <sstream>
#include <filesystem>
#include <chrono>
#include <algorithm>
#include <unordered_set>
#include <set>
#include <map>
#include <cctype>

using namespace wd165;
using cli::AnswerResult;
using cli::Core;
using cli::Question;
using cli::Stats;
namespace fs = std::filesystem;

static int failures = 0, checks = 0;
#define CHECK(cond) do{ ++checks; if(!(cond)){ ++failures; std::printf("FAIL %s:%d %s\n",__FILE__,__LINE__,#cond);} }while(0)
#define CHECK_EQ(a,b) do{ ++checks; if(!((a)==(b))){ ++failures; std::printf("FAIL %s:%d %s != %s\n",__FILE__,__LINE__,#a,#b);} }while(0)

static std::string readfile(const std::string& p) {
    std::ifstream f(p, std::ios::binary);
    std::stringstream ss; ss << f.rdbuf(); return ss.str();
}

// ── JSON 逐字段比对（对象键集合一致；数组顺序敏感；数值 1e-9 容差；其余精确）──
static bool jsonEqual(const json& a, const json& b, const std::string& path,
                      std::string& firstDiff) {
    if (a.is_object() && b.is_object()) {
        if (a.size() != b.size()) {
            if (firstDiff.empty()) firstDiff = path + " (size " +
                std::to_string(a.size()) + " vs " + std::to_string(b.size()) + ")";
            return false;
        }
        for (auto it = a.begin(); it != a.end(); ++it) {
            auto jt = b.find(it.key());
            if (jt == b.end()) {
                if (firstDiff.empty()) firstDiff = path + "." + it.key() + " missing";
                return false;
            }
            if (!jsonEqual(it.value(), jt.value(), path + "." + it.key(), firstDiff)) return false;
        }
        return true;
    }
    if (a.is_array() && b.is_array()) {
        if (a.size() != b.size()) {
            if (firstDiff.empty()) firstDiff = path + " (array size " +
                std::to_string(a.size()) + " vs " + std::to_string(b.size()) + ")";
            return false;
        }
        for (size_t i = 0; i < a.size(); ++i)
            if (!jsonEqual(a[i], b[i], path + "[" + std::to_string(i) + "]", firstDiff)) return false;
        return true;
    }
    if (a.is_number() && b.is_number()) return std::abs(a.get<double>() - b.get<double>()) <= 1e-9;
    if (a.is_boolean() && b.is_boolean()) return a.get<bool>() == b.get<bool>();
    if (a.is_string() && b.is_string()) return a.get<std::string>() == b.get<std::string>();
    if (a.is_null() && b.is_null()) return true;
    if (firstDiff.empty()) firstDiff = path + " type mismatch";
    return false;
}

static int64_t nowMs() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::system_clock::now().time_since_epoch()).count();
}

// ── 资产路径：扫描候选位置（CWD 可能是 server-cpp 或构建目录）──
struct AssetPaths { std::string wb, cg; };
static AssetPaths resolveAssets() {
    const std::vector<std::string> prefixes = {
        "../android/app/src/main/assets/data/",
        "../../android/app/src/main/assets/data/",
        "../../../android/app/src/main/assets/data/",
        "android/app/src/main/assets/data/",
    };
    for (const auto& pre : prefixes) {
        fs::path wb(pre + "wordbooks.json");
        if (fs::exists(wb)) return {pre + "wordbooks.json", pre + "confuse-groups.json"};
    }
    return {"../android/app/src/main/assets/data/wordbooks.json",
            "../android/app/src/main/assets/data/confuse-groups.json"};
}

static json loadProfile(const std::string& p) {
    std::string body = readfile(p);
    if (body.empty()) return json::object();
    return json::parse(body);
}

static const json* progressFind(const json& prof, const std::string& word) {
    auto it = prof.find("progress");
    if (it == prof.end() || !it->is_array()) return nullptr;
    for (const auto& e : *it) {
        if (jget_str(e, "word", "") == word) return &e;
    }
    return nullptr;
}

// 选词：按词书取前 n 个长度 ≤ maxLen 的短词，便于覆盖 spell 题型。
static std::vector<std::string> pickWords(const WordBank165& bank, const std::string& book,
                                         int n, size_t maxLen) {
    std::vector<std::string> out;
    for (const auto* e : bank.wordsByBook(book)) {
        if (e->w.size() > maxLen) continue;
        out.push_back(e->w);
        if ((int)out.size() >= n) break;
    }
    return out;
}

// 手工构造档：progress 中写入指定 rec（due=1 即到期，保证 draw 走复习队列）。
static void writeProfile(const std::string& path, const std::string& book,
                         const std::vector<std::pair<std::string, WordRec>>& entries,
                         double theta) {
    json prog = json::array();
    for (const auto& [w, r] : entries) {
        json e = rec_to_json(r);
        e["word"] = w;
        prog.push_back(e);
    }
    json o;
    o["theta"] = theta;
    o["book"] = book;
    o["rng_seed"] = 0;
    o["today_day"] = (int)(nowMs() / 86400000LL);
    o["stats"] = json::object({{"new_today", 0}, {"correct_today", 0}, {"questions_today", 0}});
    o["progress"] = prog;
    std::ofstream out(path, std::ios::binary | std::ios::trunc);
    out << o.dump();
}

static void recFieldsEqual(const WordRec& expected, const json& got, const std::string& tag) {
    CHECK_EQ(jget_str(got, "state", ""), expected.state);
    CHECK_EQ(jget_int(got, "step", 0), expected.step);
    CHECK_EQ(jget_bool(got, "graduated", false), expected.graduated);
    CHECK_EQ(jget_int(got, "stage", 0), expected.stage);
    CHECK_EQ(jget_int(got, "lapses", 0), expected.lapses);
    CHECK_EQ(jget_int(got, "streak", 0), expected.streak);
    CHECK_EQ(jget_int(got, "wrong_count", 0), expected.wrongCount);
    CHECK_EQ(jget_bool(got, "quick_pass", false), expected.quickPass);
    // wrong_by 逐档逐题型核对
    for (const auto& lv : WB_LEVELS()) {
        for (const auto& qt : WB_QTYPES()) {
            int exp = expected.wrongByGet(lv, qt);
            int act = 0;
            auto wit = got.find("wrong_by");
            if (wit != got.end() && wit->is_object()) {
                auto lit = wit->find(lv);
                if (lit != wit->end() && lit->is_object()) act = jget_int(*lit, qt.c_str(), 0);
            }
            CHECK_EQ(act, exp);
        }
    }
    (void)tag;
}

int main() {
    AssetPaths assets = resolveAssets();
    WordBank165 bank;
    bank.parse(readfile(assets.wb), readfile(assets.cg));
    CHECK(bank.words.size() > 0);

    fs::path tmpDir = fs::temp_directory_path() / "cli_core_test";
    fs::create_directories(tmpDir);
    std::string profile = (tmpDir / "profile.json").string();
    if (fs::exists(profile)) fs::remove(profile);

    const std::string book = "cet4";

    // ══════════ ① SRS 差分：答对 / 答错各一例 ══════════
    {
        cli::Core core;
        CHECK(core.load(assets.wb, assets.cg, profile));
        core.setBook(book);

        double thetaBefore = core.stats().theta;

        // —— 答对 ——
        Question q1 = core.draw();
        CHECK(!q1.word.empty());
        int64_t tBefore = nowMs();
        AnswerResult r1 = core.submit(q1, q1.answer);
        CHECK(r1.correct);
        CHECK_EQ(r1.word, q1.word);
        CHECK_EQ(r1.expected, q1.answer);
        core.save();

        WordRec m1;
        srs::schedule(m1, true, false, tBefore);
        double mTheta = srs::updateTheta(thetaBefore, true, false);

        json p1 = loadProfile(profile);
        const json* g1 = progressFind(p1, q1.word);
        CHECK(g1 != nullptr);
        if (g1) {
            recFieldsEqual(m1, *g1, "correct");
            int64_t due = jget_long(*g1, "due", 0);
            CHECK(due >= m1.due - 5000 && due <= m1.due + 5000);  // now 同毫秒级
        }
        CHECK(std::abs(jget_double(p1, "theta", 0) - mTheta) <= 1e-9);

        // —— 答错 ——
        Question q2 = core.draw();
        CHECK(!q2.word.empty());
        tBefore = nowMs();
        AnswerResult r2 = core.submit(q2, "__wrong_answer__");
        CHECK(!r2.correct);
        CHECK_EQ(r2.expected, q2.answer);
        core.save();

        WordRec m2;
        srs::schedule(m2, false, false, tBefore);
        mTheta = srs::updateTheta(mTheta, false, false);

        json p2 = loadProfile(profile);
        const json* g2 = progressFind(p2, q2.word);
        CHECK(g2 != nullptr);
        if (g2) {
            recFieldsEqual(m2, *g2, "wrong");
            int64_t due = jget_long(*g2, "due", 0);
            CHECK(due >= m2.due - 5000 && due <= m2.due + 5000);
        }
        CHECK(std::abs(jget_double(p2, "theta", 0) - mTheta) <= 1e-9);

        Stats st = core.stats();
        CHECK_EQ(st.questions_today, 2);
        CHECK_EQ(st.correct_today, 1);
        CHECK_EQ(st.new_today, 2);
    }

    // ══════════ ② 持久化 round-trip ══════════
    {
        if (fs::exists(profile)) fs::remove(profile);
        cli::Core core1;
        CHECK(core1.load(assets.wb, assets.cg, profile));
        core1.setBook(book);
        for (int i = 0; i < 3; ++i) {
            Question q = core1.draw();
            core1.submit(q, i == 1 ? "__nope__" : q.answer);
        }
        core1.save();
        json snap1 = loadProfile(profile);
        Stats s1 = core1.stats();

        cli::Core core2;
        CHECK(core2.load(assets.wb, assets.cg, profile));
        Stats s2 = core2.stats();

        CHECK_EQ(s2.book, s1.book);
        CHECK(std::abs(s2.theta - s1.theta) <= 1e-9);
        CHECK_EQ(s2.new_today, s1.new_today);
        CHECK_EQ(s2.correct_today, s1.correct_today);
        CHECK_EQ(s2.questions_today, s1.questions_today);
        CHECK_EQ(s2.total, s1.total);

        core2.save();
        json snap2 = loadProfile(profile);
        std::string diff;
        bool ok = jsonEqual(snap1, snap2, "profile", diff);
        CHECK(ok);
        if (!ok) std::printf("  round-trip diff: %s\n", diff.c_str());
    }

    // ══════════ ③ 四题型判定（正确 / 错误各例）══
    {
        if (fs::exists(profile)) fs::remove(profile);
        auto words = pickWords(bank, book, 6, 8);
        CHECK(words.size() >= 4);

        std::vector<std::pair<std::string, WordRec>> entries;
        // step0 judge / step1 en2cn / step2 cn2en / step3 spell（均未毕业，到期）
        for (int step = 0; step < 4; ++step) {
            WordRec r;
            r.state = "LEARNING";
            r.step = step;
            r.graduated = false;
            r.due = 1;
            entries.emplace_back(words[step], r);
        }
        writeProfile(profile, book, entries, 1.5);

        cli::Core core;
        CHECK(core.load(assets.wb, assets.cg, profile));
        core.setBook(book);

        std::set<std::string> seen;
        std::map<std::string, Question> sample;
        for (int i = 0; i < 60 && sample.size() < 4; ++i) {
            Question q = core.draw();
            if (sample.count(q.qtype)) continue;
            sample[q.qtype] = q;
            seen.insert(q.qtype);
        }

        for (const auto& qt : std::vector<std::string>{"judge", "en2cn", "cn2en", "spell"}) {
            CHECK(sample.count(qt));
        }

        for (auto& [qt, q] : sample) {
            if (qt == "spell") {
                CHECK(q.options.empty());
                CHECK_EQ(q.answer, q.word);
                // 正确：大小写 + 首尾空白不敏感
                std::string mixed = q.word;
                std::transform(mixed.begin(), mixed.end(), mixed.begin(),
                               [](unsigned char c){ return (char)std::toupper(c); });
                AnswerResult ok = core.submit(q, "  " + mixed + " ");
                CHECK(ok.correct);
                // 错误
                AnswerResult bad = core.submit(q, "zzzzz");
                CHECK(!bad.correct);
            } else {
                CHECK(q.options.size() >= 2);
                bool hasAnswer = std::find(q.options.begin(), q.options.end(), q.answer)
                                 != q.options.end();
                CHECK(hasAnswer);
                // 正确
                AnswerResult ok = core.submit(q, q.answer);
                CHECK(ok.correct);
                // 错误：挑一个非正确选项
                std::string wrongOpt;
                for (const auto& o : q.options) if (o != q.answer) { wrongOpt = o; break; }
                if (!wrongOpt.empty()) {
                    AnswerResult bad = core.submit(q, wrongOpt);
                    CHECK(!bad.correct);
                }
            }
        }
    }

    // ══════════ ④ searchJson 与 searchWords 一致 ══════════
    {
        cli::Core core;
        CHECK(core.load(assets.wb, assets.cg, profile));
        core.setBook(book);
        const std::vector<std::string> queries = {"the", "tion", "pro", "a", ""};
        const std::vector<std::string> books = {"", book};
        for (const auto& q : queries) {
            for (const auto& bk : books) {
                core.setBook(bk);
                json got = json::parse(core.searchJson(q, 10));
                json exp = searchWords(bank, q, bk, 10);
                std::string diff;
                bool ok = jsonEqual(exp, got, "search", diff);
                CHECK(ok);
                if (!ok) std::printf("  search diff q='%s' book='%s': %s\n",
                                     q.c_str(), bk.c_str(), diff.c_str());
            }
        }
    }

    // ══════════ ⑤ due / reviewDue / wrong ══════════
    {
        if (fs::exists(profile)) fs::remove(profile);
        auto words = pickWords(bank, book, 4, 8);

        WordRec learnDue; learnDue.state = "LEARNING"; learnDue.step = 1; learnDue.due = 1;
        WordRec gradDue;  gradDue.state = "FAMILIAR"; gradDue.graduated = true;
                          gradDue.stage = 0; gradDue.due = 1;
        WordRec wrongOne; wrongOne.state = "LEARNING"; wrongOne.step = 0;
                          wrongOne.wrongCount = 2; wrongOne.due = 0;

        std::vector<std::pair<std::string, WordRec>> entries = {
            {words[0], learnDue}, {words[1], gradDue}, {words[2], wrongOne},
        };
        writeProfile(profile, book, entries, 1.5);

        cli::Core core;
        CHECK(core.load(assets.wb, assets.cg, profile));
        core.setBook(book);

        std::vector<std::string> due = core.reviewDue();
        CHECK(due.size() >= 2);
        std::unordered_set<std::string> dueSet(due.begin(), due.end());
        CHECK(dueSet.count(words[0]));
        CHECK(dueSet.count(words[1]));

        auto rows = core.wrong();
        CHECK(!rows.empty());
        bool found = false;
        for (const auto& r : rows) {
            if (r.word == words[2]) { found = true; CHECK_EQ(r.wrongCount, 2); CHECK(r.grade > 0); }
        }
        CHECK(found);

        Stats st = core.stats();
        CHECK(st.total > 0);
        CHECK(st.learned + st.mastered >= 1);
        CHECK(st.due >= 2);
    }

    std::error_code ec;
    fs::remove(profile, ec);
    fs::remove(tmpDir, ec);

    std::printf("test_cli_core: %d checks, %d failures\n", checks, failures);
    return failures ? 1 : 0;
}
