// CLI 背单词核心层（namespace cli）。
// 仅保留背单词能力：词库 / 组卷 / 答题 / SRS 复习 / 错词 / 搜索 / 统计。
// 复用 server-cpp/v165 冻结核心（WordBank165 / srs_engine / search / WordRec / Progress），
// 不引入 XP / 商店 / 卡牌 / 祭坛 / 伤害 / 连击等任何游戏玩法。
#pragma once

#include "v165/srs_engine.h"
#include "v165/word_bank165.h"
#include "v165/word_rec.h"
#include "v165/search.h"

#include <string>
#include <vector>

namespace cli {

// 一道题目。
// qtype ∈ judge | en2cn | cn2en | spell。
// judge / en2cn / cn2en：options 含正确项；spell：options 为空，answer=目标词。
struct Question {
    std::string word;                       // 目标单词
    std::string qtype;                      // judge | en2cn | cn2en | spell
    std::string prompt;                     // 题干（展示给用户）
    std::string answer;                     // 正确答案
    std::vector<std::string> options;       // 选项（spell 为空）
};

// 一次答题判定结果。
struct AnswerResult {
    bool correct;
    std::string expected;                   // 正确答案（与 Question.answer 一致）
    std::string word;
    std::string qtype;
};

// 当日 / 总体统计快照。
struct Stats {
    int total = 0;                          // 当前词书词条总数
    int learned = 0;                        // 进度表中未毕业（NEW/LEARNING/FAMILIAR）词条数
    int mastered = 0;                       // state == MASTERED 词条数
    int due = 0;                            // 当前到期（含学习期 + 已毕业）词条数
    int new_today = 0;
    int correct_today = 0;
    int questions_today = 0;
    double theta = 1.5;
    std::string book;
};

// 背单词核心。load 之后方可调用其余接口；save 把进度/theta/当日统计写入 profile JSON。
class Core {
public:
    // 加载词库与档案。wordbooks/groups 为 JSON 文件路径（绝对或相对调用方 CWD）；
    // profilePath 为 CLI 私有存档路径（与 android 存档完全隔离）。文件不存在则初始化新档。
    bool load(const std::string& wordbooks, const std::string& groups,
              const std::string& profilePath);

    // 原子落盘：先写临时文件再 rename。
    void save();

    // 组卷：SRS 到期（学习期 + 已毕业）优先，不足补新词；按当前 book；
    // qtype 由 wd165::srs::typeForWord(rec) 决定。
    Question draw();

    // 判定 + 调度：correct → srs::schedule(rec, correct, fast=false, now)，
    // srs::updateTheta 更新 theta，写回 Progress，并累计当日统计。
    // spell 比对词（大小写不敏感、去首尾空白）；其余题型比对选项文本。
    AnswerResult submit(const Question& q, const std::string& userAnswer);

    // 当前到期待复习词（学习期 + 已毕业，限当前 book）。
    std::vector<std::string> reviewDue();

    // 错词本（wrongCount>0 或仍在 LEARNING），按等级/错次排序。
    std::vector<wd165::srs::WrongRow> wrong();

    // 搜索结果 JSON 字符串，直接复用 wd165::searchWords。
    std::string searchJson(const std::string& q, int limit);

    Stats stats();

    void setBook(const std::string& book);
    std::string book() const;

private:
    wd165::WordBank165 bank;
    wd165::Progress progress;
    wd165::JavaRandom rng{0};
    double theta = 1.5;
    std::string profilePath;
    std::string curBook;
    int todayDay = -1;
    int newToday = 0;
    int correctToday = 0;
    int questionsToday = 0;

    static int64_t nowMs();
    void rollDayIfNeeded(int64_t nowMs);
    const wd165::WordRec* recOf(const std::string& word) const;
    std::vector<std::string> bookWords() const;
    Question buildQuestion(const std::string& word, const std::string& qtype,
                           const wd165::WordRec* rec);
};

}  // namespace cli
