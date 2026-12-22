// wordcli —— CLI 背单词主程序：core(背单词) + tui(REPL/TUI) + pixel(像素动画) 集成。
// 仅背单词：词库/组卷/答题/SRS 复习/错词/搜索/统计；无 XP/商店/卡牌/祭坛/伤害/连击。
#include "cli/core.h"
#include "tui/tui.h"
#include "pixel/pixel.h"
#include "v165/common.h"

#include <cstdio>
#include <cstdlib>
#include <iostream>
#include <sstream>
#include <string>
#include <vector>

using namespace cli;

namespace {

struct App {
    Core core;
    Tui tui;
    Repl repl;
    LineEditor editor;
    bool inQuiz = false;
    Question cur;
    bool haveQ = false;
    bool pendingNext = false;
    int animType = 0;   // 0 idle / 1 correct / 2 wrong
    int animT = 0;
    int tick = 0;
    std::string dataDir;
    std::string profile;

    void nextQuestion() {
        cur = core.draw();
        haveQ = true;
        std::ostringstream os;
        os << "[" << cur.qtype << "] " << cur.prompt;
        repl.system(os.str());
        for (size_t i = 0; i < cur.options.size(); ++i) {
            std::ostringstream o; o << "  " << (i + 1) << ". " << cur.options[i];
            repl.system(o.str());
        }
        if (cur.qtype == "spell") repl.system("  (输入单词拼写)");
        else repl.system("  (输入选项序号或选项文本)");
    }

    void answer(const std::string& line) {
        if (!haveQ) { repl.system("当前无题目，/learn 开始。"); return; }
        std::string ans = line;
        // 选择题允许输入序号
        if (!cur.options.empty()) {
            bool numeric = !ans.empty();
            for (char c : ans) if (c < '0' || c > '9') numeric = false;
            if (numeric) {
                int idx = atoi(ans.c_str());
                if (idx >= 1 && idx <= (int)cur.options.size()) ans = cur.options[idx - 1];
            }
        }
        AnswerResult r = core.submit(cur, ans);
        core.save();
        std::ostringstream os;
        os << (r.correct ? "✔ 正确 " : "✘ 错误 ") << r.word
           << "  期望: " << r.expected;
        repl.system(os.str());
        animType = r.correct ? 1 : 2;
        animT = 0;
        pendingNext = true;
    }

    void cmdLearn(const std::vector<std::string>&) {
        inQuiz = true;
        repl.system("进入答题会话（/exit 退出）。");
        nextQuestion();
    }
    void cmdReview(const std::vector<std::string>&) {
        auto due = core.reviewDue();
        std::ostringstream os; os << "到期复习 " << due.size() << " 词。进入复习会话。";
        repl.system(os.str());
        inQuiz = true;
        nextQuestion();
    }
    void cmdExit(const std::vector<std::string>&) {
        inQuiz = false; haveQ = false; pendingNext = false;
        repl.system("已退出答题会话。");
    }
    void cmdSearch(const std::vector<std::string>& args) {
        std::string q;
        for (size_t i = 0; i < args.size(); ++i) { if (i) q += " "; q += args[i]; }
        if (q.empty()) { repl.system("用法: /search <查询词>"); return; }
        wd165::json o = wd165::json::parse(core.searchJson(q, 20));
        std::ostringstream os; os << "搜索 \"" << q << "\" 共 " << o.value("total", 0) << " 条:";
        repl.system(os.str());
        for (auto& r : o["results"]) {
            std::ostringstream l;
            l << "  " << r.value("w", "") << "  " << r.value("p", "")
              << "  " << r.value("m", "") << "  [" << r.value("match", "") << "]";
            repl.system(l.str());
        }
    }
    void cmdStats(const std::vector<std::string>&) {
        Stats s = core.stats();
        std::ostringstream os;
        os << "词书=" << (s.book.empty() ? "全部" : s.book)
           << " 总=" << s.total << " 在学=" << s.learned << " 掌握=" << s.mastered
           << " 到期=" << s.due << " θ=" << s.theta
           << " 今日新=" << s.new_today << " 答对=" << s.correct_today << "/" << s.questions_today;
        repl.system(os.str());
    }
    void cmdWrong(const std::vector<std::string>&) {
        auto rows = core.wrong();
        std::ostringstream os; os << "错词本 " << rows.size() << " 条:";
        repl.system(os.str());
        int n = 0;
        for (auto& r : rows) {
            if (n++ >= 20) { repl.system("  …(仅显示前20)"); break; }
            std::ostringstream l;
            l << "  " << r.word << "  " << r.mean << "  错" << r.wrongCount << " 级" << r.grade;
            repl.system(l.str());
        }
    }
    void cmdBook(const std::vector<std::string>& args) {
        if (args.empty()) { repl.system("当前词书: " + (core.book().empty() ? "全部" : core.book())); return; }
        core.setBook(args[0]);
        core.save();
        repl.system("词书切换为: " + (core.book().empty() ? "全部" : core.book()));
    }

    void registerCommands() {
        repl.registerCommand("learn", [this](auto& a) { cmdLearn(a); }, "开始答题会话");
        repl.registerCommand("review", [this](auto& a) { cmdReview(a); }, "到期复习会话");
        repl.registerCommand("exit", [this](auto& a) { cmdExit(a); }, "退出答题会话");
        repl.registerCommand("search", [this](auto& a) { cmdSearch(a); }, "搜索词库 /search <q>");
        repl.registerCommand("stats", [this](auto& a) { cmdStats(a); }, "统计");
        repl.registerCommand("wrong", [this](auto& a) { cmdWrong(a); }, "错词本");
        repl.registerCommand("book", [this](auto& a) { cmdBook(a); }, "切换词书 /book <id>");
    }

    void route(const std::string& line) {
        if (!line.empty() && line[0] == '/') { repl.submit(line); return; }
        if (inQuiz) { answer(line); return; }
        repl.submit(line);
    }

    // ── headless / 管道：纯文本 REPL，便于脚本验收 ──
    void plainLoop() {
        std::cout << "wordcli (headless). 命令: /learn /review /search /stats /wrong /book /help /quit\n";
        std::string line;
        while (std::getline(std::cin, line)) {
            if (line == "/quit") break;
            route(line);
            for (auto& l : repl.lines()) std::cout << (l.who == "user" ? "> " : "") << l.text << "\n";
            // 清空 transcript 避免重复打印
            const_cast<std::vector<TranscriptLine>&>(repl.lines()).clear();
            if (repl.quitRequested()) break;
            if (pendingNext) { pendingNext = false; nextQuestion();
                for (auto& l : repl.lines()) std::cout << l.text << "\n";
                const_cast<std::vector<TranscriptLine>&>(repl.lines()).clear();
            }
        }
        core.save();
        std::cout << "bye\n";
    }

    // ── 真实终端：TUI 渲染循环 ──
    void tuiLoop() {
        editor.setPrompt("› ");
        repl.system("wordcli 就绪。/help 查看命令；/learn 开始背单词。");
        while (!repl.quitRequested()) {
            Event ev = tui.pollEvent(33);
            if (ev.type == Event::Eof) break;
            if (ev.type == Event::Resize) { tui.refreshSize(); }
            else if (ev.type == Event::Key && ev.key == Event::Enter) {
                std::string line = editor.value();
                editor.commit();
                if (!line.empty()) route(line);
            } else if (ev.type == Event::Key || ev.type == Event::Text) {
                editor.handle(ev);
            }
            // 动画推进
            tick++;
            if (animType != 0) {
                animT++;
                if (animT >= 12) { animType = 0; animT = 0;
                    if (pendingNext) { pendingNext = false; nextQuestion(); } }
            }
            render();
        }
        core.save();
        tui.shutdown();
    }

    void render() {
        int C = tui.cols(), R = tui.rows();
        tui.beginFrame();
        // 顶部状态栏
        Stats s = core.stats();
        std::ostringstream st;
        st << " wordcli  书:" << (s.book.empty() ? "全部" : s.book)
           << "  θ:" << s.theta << "  到期:" << s.due
           << "  今日:" << s.correct_today << "/" << s.questions_today;
        tui.put(0, 0, ansiFg(Color{252, 211, 77}) + st.str() + "\x1b[0m");
        // 像素画布（右上）
        pixel::Canvas cv = animType == 1 ? pixel::animCorrectFrame(animT)
                         : animType == 2 ? pixel::animWrongFrame(animT)
                         : pixel::idleFrame(tick / 6);
        std::string art = cv.toAnsi();
        // 逐行放置画布（8 cell 行）
        {
            std::istringstream is(art);
            std::string row; int y = 1;
            int ax = C - 18; if (ax < 0) ax = 0;
            while (std::getline(is, row) && y < R - 3) { tui.put(ax, y, row); y++; }
        }
        // transcript（左侧，避开画布列）
        int tw = C - 20; if (tw < 20) tw = C;
        auto& lines = repl.lines();
        int maxLines = R - 4; if (maxLines < 1) maxLines = 1;
        int start = (int)lines.size() > maxLines ? (int)lines.size() - maxLines : 0;
        int y = 1;
        for (int i = start; i < (int)lines.size() && y < R - 3; ++i, ++y) {
            std::string t = lines[i].text;
            // 截断到 transcript 宽
            if ((int)t.size() > tw) t = t.substr(0, tw);
            Color c = lines[i].who == "user" ? Color{148, 163, 184} : Color{226, 232, 240};
            tui.put(0, y, ansiFg(c) + t + "\x1b[0m");
        }
        // 输入框
        tui.put(0, R - 2, ansiFg(Color{34, 211, 238}) + editor.render() + "\x1b[0m");
        tui.put(0, R - 1, ansiFg(Color{100, 116, 139}) +
                std::string(inQuiz ? "答题中: 输入答案 / 序号, /exit 退出" : "命令: /learn /review /search /stats /wrong /book /help /quit") +
                "\x1b[0m");
        tui.endFrame();
    }
};

std::string argVal(int argc, char** argv, const std::string& key, const std::string& def) {
    for (int i = 1; i < argc - 1; ++i) if (key == argv[i]) return argv[i + 1];
    return def;
}

}  // namespace

int main(int argc, char** argv) {
    App app;
    app.dataDir = argVal(argc, argv, "--data", "../android/app/src/main/assets/data");
    const char* home = getenv("HOME");
#ifdef _WIN32
    if (!home) home = getenv("USERPROFILE");  // Windows 回退用户目录
#endif
    app.profile = argVal(argc, argv, "--profile",
                         std::string(home ? home : ".") + "/.wordcli-profile.json");
    if (!app.core.load(app.dataDir + "/wordbooks.json",
                       app.dataDir + "/confuse-groups.json", app.profile)) {
        std::cerr << "词库加载失败: " << app.dataDir << "\n";
        return 1;
    }
    app.registerCommands();
    if (!app.tui.init()) { /* 非 tty 降级 */ }
    if (app.tui.isTty()) app.tuiLoop();
    else app.plainLoop();
    return 0;
}