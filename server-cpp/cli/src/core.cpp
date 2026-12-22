#include "cli/core.h"

#include <chrono>
#include <fstream>
#include <sstream>
#include <unordered_set>
#include <algorithm>
#include <filesystem>

namespace cli {

namespace fs = std::filesystem;

static std::string readfile(const std::string& p) {
    std::ifstream f(p, std::ios::binary);
    std::stringstream ss;
    ss << f.rdbuf();
    return ss.str();
}

int64_t Core::nowMs() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(
               std::chrono::system_clock::now().time_since_epoch())
        .count();
}

void Core::rollDayIfNeeded(int64_t nowMs) {
    int day = (int)(nowMs / 86400000LL);
    if (todayDay < 0) {
        todayDay = day;
        return;
    }
    if (todayDay != day) {
        todayDay = day;
        newToday = 0;
        correctToday = 0;
        questionsToday = 0;
    }
}

const wd165::WordRec* Core::recOf(const std::string& word) const {
    return wd165::progress_get(progress, word);
}

std::vector<std::string> Core::bookWords() const {
    std::vector<std::string> out;
    if (curBook.empty()) {
        for (const auto& e : bank.words) out.push_back(e.w);
    } else {
        out = bank.wordStringsByBook(curBook);
    }
    return out;
}

bool Core::load(const std::string& wordbooks, const std::string& groups,
                const std::string& profilePath) {
    this->profilePath = profilePath;

    std::string wbJson = readfile(wordbooks);
    std::string cgJson = readfile(groups);
    if (wbJson.empty()) return false;
    // 崩溃级小修（评测 B-2，须注明）：词库 JSON 非法时 parse 抛异常原先未捕获致 SIGABRT(134)；
    // 现捕获后返回 false，由 main 走与"词库缺失"一致的友好报错 + exit 1。
    try {
        bank.parse(wbJson, cgJson);
    } catch (...) {
        return false;
    }

    // 默认状态
    theta = 1.5;
    progress.clear();
    curBook.clear();
    rng = wd165::JavaRandom(0);
    todayDay = -1;
    newToday = 0;
    correctToday = 0;
    questionsToday = 0;

    std::error_code ec;
    if (fs::exists(profilePath, ec)) {
        std::string body = readfile(profilePath);
        if (!body.empty()) {
            try {
                wd165::json o = wd165::json::parse(body);
                theta = wd165::jget_double(o, "theta", 1.5);
                curBook = wd165::jget_str(o, "book", "");
                int64_t seed = wd165::jget_long(o, "rng_seed", 0);
                rng = wd165::JavaRandom(seed);
                todayDay = wd165::jget_int(o, "today_day", -1);
                auto st = o.find("stats");
                if (st != o.end() && st->is_object()) {
                    newToday = wd165::jget_int(*st, "new_today", 0);
                    correctToday = wd165::jget_int(*st, "correct_today", 0);
                    questionsToday = wd165::jget_int(*st, "questions_today", 0);
                }
                auto pr = o.find("progress");
                if (pr != o.end() && pr->is_array()) {
                    for (const auto& e : *pr) {
                        std::string w = wd165::jget_str(e, "word", "");
                        if (w.empty()) continue;
                        progress.emplace_back(w, wd165::rec_from_json(e));
                    }
                }
            } catch (...) {
                // 存档损坏：回退到空档，不影响词库加载。
                progress.clear();
                theta = 1.5;
            }
        }
    }

    rollDayIfNeeded(nowMs());
    return true;
}

void Core::save() {
    wd165::json o;
    o["theta"] = theta;
    o["book"] = curBook;
    o["rng_seed"] = rng.internalSeed();
    o["today_day"] = todayDay;

    wd165::json st = wd165::json::object();
    st["new_today"] = newToday;
    st["correct_today"] = correctToday;
    st["questions_today"] = questionsToday;
    o["stats"] = st;

    wd165::json pr = wd165::json::array();
    for (const auto& kv : progress) {
        wd165::json e = wd165::rec_to_json(kv.second);
        e["word"] = kv.first;
        pr.push_back(e);
    }
    o["progress"] = pr;

    // 原子写：临时文件 + rename，避免中断留下半档。
    fs::path tmp = fs::path(profilePath).string() + ".tmp";
    {
        std::ofstream out(tmp, std::ios::binary | std::ios::trunc);
        out << o.dump();
    }
    std::error_code ec;
    fs::rename(tmp, profilePath, ec);
}

Question Core::buildQuestion(const std::string& word, const std::string& qtype,
                             const wd165::WordRec* /*rec*/) {
    Question q;
    q.word = word;
    q.qtype = qtype;

    const wd165::WordEntry* e = bank.entry(word);
    std::string pos = e ? e->p : "";
    std::string mean = e ? e->effM(curBook) : "";

    if (qtype == "en2cn" || qtype == "judge") {
        std::vector<std::string> opts =
            bank.makeDistractors(word, 3, curBook, false, rng);
        opts.push_back(mean);
        rng.shuffle(opts);
        q.options = opts;
        q.answer = mean;
        if (qtype == "en2cn") {
            q.prompt = pos.empty() ? word : pos + "  " + word;
        } else {
            q.prompt = (pos.empty() ? word : pos + "  " + word) + " — 判断正确释义";
        }
    } else if (qtype == "cn2en") {
        std::vector<std::string> opts =
            bank.distractorWords(word, 3, curBook, false, rng);
        opts.push_back(word);
        rng.shuffle(opts);
        q.options = opts;
        q.answer = word;
        q.prompt = pos.empty() ? mean : mean + "（" + pos + "）";
    } else {  // spell
        q.options.clear();
        q.answer = word;
        q.prompt = pos.empty() ? mean : mean + "（" + pos + "）";
    }
    return q;
}

Question Core::draw() {
    int64_t now = nowMs();
    rollDayIfNeeded(now);

    std::vector<std::string> words = bookWords();
    std::unordered_set<std::string> bookSet(words.begin(), words.end());

    std::vector<std::string> dl, dg;
    for (const auto& w : wd165::srs::dueLearning(progress, now)) {
        if (bookSet.count(w)) dl.push_back(w);
    }
    for (const auto& w : wd165::srs::dueGraduated(progress, now)) {
        if (bookSet.count(w)) dg.push_back(w);
    }

    std::string word;
    if (!dl.empty()) {
        word = dl[rng.nextInt((int)dl.size())];
    } else if (!dg.empty()) {
        word = dg[rng.nextInt((int)dg.size())];
    } else {
        // 补新词：进度表中尚未出现者。
        std::vector<std::string> unseen;
        for (const auto& w : words) {
            if (!wd165::progress_get(progress, w)) unseen.push_back(w);
        }
        if (!unseen.empty()) {
            word = unseen[rng.nextInt((int)unseen.size())];
        } else if (!dl.empty()) {
            word = dl[rng.nextInt((int)dl.size())];
        } else if (!dg.empty()) {
            word = dg[rng.nextInt((int)dg.size())];
        } else if (!words.empty()) {
            word = words[rng.nextInt((int)words.size())];
        }
    }

    const wd165::WordRec* rec = recOf(word);
    std::string qtype = wd165::srs::typeForWord(rec);
    // 超长词不拼写：降级中译英（与冻结核心资格口径一致）。
    if (qtype == "spell" && word.size() > 8) qtype = "cn2en";

    return buildQuestion(word, qtype, rec);
}

AnswerResult Core::submit(const Question& q, const std::string& userAnswer) {
    int64_t now = nowMs();
    rollDayIfNeeded(now);

    AnswerResult res;
    res.word = q.word;
    res.qtype = q.qtype;
    res.expected = q.answer;

    bool isCorrect;
    if (q.qtype == "spell") {
        isCorrect = wd165::to_lower(wd165::trim(userAnswer)) ==
                    wd165::to_lower(wd165::trim(q.word));
    } else {
        isCorrect = wd165::to_lower(wd165::trim(userAnswer)) ==
                    wd165::to_lower(wd165::trim(q.answer));
    }
    res.correct = isCorrect;

    const wd165::WordRec* old = recOf(q.word);
    bool isNew = (old == nullptr);
    wd165::WordRec rec = old ? *old : wd165::WordRec();

    // 调度 + 能力值；fast 固定 false（CLI 无连击/限时玩法）。
    wd165::srs::schedule(rec, isCorrect, /*fast=*/false, now);
    theta = wd165::srs::updateTheta(theta, isCorrect, /*fast=*/false);

    if (old) {
        for (auto& kv : progress) {
            if (kv.first == q.word) {
                kv.second = rec;
                break;
            }
        }
    } else {
        progress.emplace_back(q.word, rec);
    }

    questionsToday++;
    if (isCorrect) correctToday++;
    if (isNew) newToday++;

    return res;
}

std::vector<std::string> Core::reviewDue() {
    int64_t now = nowMs();
    std::vector<std::string> words = bookWords();
    std::unordered_set<std::string> bookSet(words.begin(), words.end());
    std::vector<std::string> out;
    for (const auto& w : wd165::srs::dueLearning(progress, now)) {
        if (bookSet.count(w)) out.push_back(w);
    }
    for (const auto& w : wd165::srs::dueGraduated(progress, now)) {
        if (bookSet.count(w)) out.push_back(w);
    }
    return out;
}

std::vector<wd165::srs::WrongRow> Core::wrong() {
    return wd165::srs::wrongBook(progress, bank);
}

std::string Core::searchJson(const std::string& q, int limit) {
    return wd165::searchWords(bank, q, curBook, limit).dump();
}

Stats Core::stats() {
    int64_t now = nowMs();
    rollDayIfNeeded(now);

    Stats s;
    s.book = curBook;
    s.theta = theta;

    std::vector<std::string> words = bookWords();
    std::unordered_set<std::string> bookSet(words.begin(), words.end());
    s.total = (int)words.size();
    for (const auto& kv : progress) {
        if (!curBook.empty() && !bookSet.count(kv.first)) continue;
        const wd165::WordRec& r = kv.second;
        if (r.state == "MASTERED") s.mastered++;
        else s.learned++;
        if (r.due > 0 && r.due <= now) s.due++;
    }

    s.new_today = newToday;
    s.correct_today = correctToday;
    s.questions_today = questionsToday;
    return s;
}

void Core::setBook(const std::string& book) {
    curBook = book;
}

std::string Core::book() const {
    return curBook;
}

}  // namespace cli
