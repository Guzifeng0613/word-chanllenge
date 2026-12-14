import org.json.JSONArray;
import org.json.JSONObject;

import com.guzifeng.worddungeon.core.GameConfig;
import com.guzifeng.worddungeon.core.SrsEngine;
import com.guzifeng.worddungeon.core.WordBank;
import com.guzifeng.worddungeon.core.WordEntry;
import com.guzifeng.worddungeon.core.WordRec;
import android.content.Context;

import java.nio.file.*;
import java.util.*;

/**
 * 模块 C JVM 差分参考：直接调用真实 Java 纯引擎（SrsEngine / GameConfig / WordBank），
 * 按 BackendRouter.java 逐行复现 9 条元数据/聚合路由的聚合逻辑，输出期望 response + mutations。
 * 进度表用 LinkedHashMap 保持场景数组序（对应契约 §6 有序 progress）。
 *
 * 用法: java -cp <org.json.jar>:<stub>:<classes> MetaRef <scenarios.json> <assetsDir>
 */
public class MetaRef {

    static WordBank bank;

    static class RefResult {
        JSONObject response = new JSONObject();
        JSONArray mutations = new JSONArray();
    }

    public static void main(String[] args) throws Exception {
        String scenariosPath = args[0];
        String assetsDir = args[1];
        bank = WordBank.init(new Context(assetsDir));

        JSONObject scenarios = new JSONObject(new String(Files.readAllBytes(Paths.get(scenariosPath))));
        JSONObject def = scenarios.getJSONObject("default");
        JSONArray cases = scenarios.getJSONArray("cases");
        JSONArray out = new JSONArray();

        for (int i = 0; i < cases.length(); i++) {
            JSONObject c = cases.getJSONObject(i);
            JSONObject state = mergeShallow(def, c);
            JSONObject body = c.has("body") && !c.isNull("body") ? c.getJSONObject("body") : new JSONObject();
            RefResult r = new RefResult();
            try {
                dispatch(state, body, c.getString("route"), r);
            } catch (Exception e) {
                JSONObject err = new JSONObject();
                err.put("error", e.getMessage());
                out.put(refCase(c, err, new JSONArray()));
                continue;
            }
            out.put(refCase(c, r.response, r.mutations));
        }
        System.out.println(out.toString());
    }

    static JSONObject refCase(JSONObject c, JSONObject response, JSONArray mutations) {
        JSONObject o = new JSONObject();
        o.put("name", c.getString("name"));
        o.put("route", c.getString("route"));
        o.put("response", response);
        o.put("mutations", mutations);
        return o;
    }

    /** 浅合并：case 中出现的 meta/agg/settings/progress 覆盖 default 同名键。 */
    static JSONObject mergeShallow(JSONObject def, JSONObject c) {
        JSONObject s = new JSONObject(def.toString());
        String[] keys = {"meta", "agg", "settings", "progress", "theta", "token", "now_ms"};
        for (String k : keys) if (c.has(k)) s.put(k, c.get(k));
        return s;
    }

    // ── 进度表（有序） ──
    static LinkedHashMap<String, WordRec> loadProgress(JSONObject state) {
        LinkedHashMap<String, WordRec> out = new LinkedHashMap<>();
        JSONArray prog = state.optJSONArray("progress");
        if (prog == null) return out;
        for (int i = 0; i < prog.length(); i++) {
            JSONObject o = prog.getJSONObject(i);
            out.put(o.optString("word"), recFromJson(o));
        }
        return out;
    }

    static WordRec recFromJson(JSONObject o) {
        WordRec r = new WordRec();
        r.state = o.optString("state", "NEW");
        r.step = o.optInt("step", 0);
        r.graduated = o.optBoolean("graduated", false);
        r.stage = o.optInt("stage", 0);
        r.lapses = o.optInt("lapses", 0);
        r.streak = o.optInt("streak", 0);
        r.wrongCount = o.optInt("wrong_count", 0);
        r.due = o.optLong("due", 0);
        r.quickPass = o.optBoolean("quick_pass", false);
        JSONObject wb = o.optJSONObject("wrong_by");
        if (wb != null) {
            for (String lv : new String[]{"normal", "hard", "hell"}) {
                JSONObject row = wb.optJSONObject(lv);
                if (row != null) {
                    Map<String, Integer> m = new HashMap<>();
                    for (String qt : new String[]{"judge", "en2cn", "cn2en", "spell"})
                        m.put(qt, row.optInt(qt, 0));
                    r.wrongBy.put(lv, m);
                }
            }
        }
        return r;
    }

    static JSONObject recToJson(WordRec r) {
        JSONObject o = new JSONObject();
        o.put("state", r.state);
        o.put("step", r.step);
        o.put("graduated", r.graduated);
        o.put("stage", r.stage);
        o.put("lapses", r.lapses);
        o.put("streak", r.streak);
        o.put("wrong_count", r.wrongCount);
        o.put("due", r.due);
        o.put("quick_pass", r.quickPass);
        JSONObject wb = new JSONObject();
        for (String lv : new String[]{"normal", "hard", "hell"}) {
            JSONObject row = new JSONObject();
            Map<String, Integer> m = r.wrongBy.get(lv);
            for (String qt : new String[]{"judge", "en2cn", "cn2en", "spell"})
                row.put(qt, m == null ? 0 : (m.containsKey(qt) ? m.get(qt) : 0));
            wb.put(lv, row);
        }
        o.put("wrong_by", wb);
        return o;
    }

    // ── meta 落库口径（剔除瞬态 new_ach） ──
    static JSONObject cleanMeta(JSONObject meta) {
        JSONObject m = new JSONObject();
        m.put("level", meta.optInt("level", 1));
        m.put("xp", meta.optInt("xp", 0));
        m.put("streak", meta.optInt("streak", 0));
        m.put("last_day", meta.optLong("last_day", 0));
        m.put("endless_best", meta.optInt("endless_best", 0));
        m.put("ach", meta.optJSONArray("ach") == null ? new JSONArray() : meta.optJSONArray("ach"));
        m.put("souls", meta.optInt("souls", 0));
        m.put("essence", meta.optInt("essence", 0));
        JSONObject al = meta.optJSONObject("altar");
        m.put("altar", al == null ? new JSONObject() : al);
        return m;
    }

    static JSONArray achOf(JSONObject meta) {
        return meta.optJSONArray("ach") == null ? new JSONArray() : meta.optJSONArray("ach");
    }

    // ── 成就解锁（与 BackendRouter.unlock 同口径，含瞬态 new_ach） ──
    static boolean unlock(JSONObject meta, String id) {
        JSONArray ach = meta.optJSONArray("ach") == null ? new JSONArray() : meta.optJSONArray("ach");
        for (int i = 0; i < ach.length(); i++) if (id.equals(ach.optString(i))) return false;
        ach.put(id);
        meta.put("ach", ach);
        JSONArray n = meta.optJSONArray("new_ach") == null ? new JSONArray() : meta.optJSONArray("new_ach");
        n.put(id);
        meta.put("new_ach", n);
        return true;
    }

    static boolean markStreak(JSONObject meta, long today0Sec) {
        long last = meta.optLong("last_day", 0);
        if (last == today0Sec) return false;
        long yest = today0Sec - 86400;
        int streak = last == yest ? meta.optInt("streak", 0) + 1 : 1;
        meta.put("streak", streak);
        meta.put("last_day", today0Sec);
        if (streak >= 3) unlock(meta, "streak3");
        if (streak >= 7) unlock(meta, "streak7");
        return true;
    }

    static int reviewQuota(JSONObject settings) {
        return Math.max(0, settings.optInt("review_quota", 50));
    }

    static int reviewDone(JSONObject settings, long nowMs) {
        int todayDay = (int) (nowMs / 86400000L);
        if (settings.optInt("review_done_day", -1) != todayDay) return 0;
        return Math.max(0, settings.optInt("review_done", 0));
    }

    static void dispatch(JSONObject state, JSONObject body, String route, RefResult r) throws Exception {
        switch (route) {
            case "/auth/guest": guest(state, r); return;
            case "/bank/meta": bankMeta(r); return;
            case "/review/due": reviewDue(state, r); return;
            case "/wrongbook": wrongbook(state, r); return;
            case "/wrongbook/review": wrongbookReview(state, body, r); return;
            case "/stats/daily": statsDaily(state, r); return;
            case "/stats/book": bookStats(state, body, r); return;
            case "/progress/finish": progressFinish(state, body, r); return;
            case "/progress/reset": progressReset(r); return;
            default: throw new RuntimeException("未知路由: " + route);
        }
    }

    static void guest(JSONObject state, RefResult r) {
        r.response.put("token", state.optString("token", ""));
        r.response.put("user_id", 1);
        r.response.put("name", "词灵使");
    }

    static void bankMeta(RefResult r) {
        JSONObject meta = WordBank.get().meta;
        r.response.put("books", meta.getJSONArray("books"));
        r.response.put("difficulties", meta.getJSONArray("difficulties"));
        r.response.put("counts", meta.getJSONObject("counts"));
        r.response.put("total", meta.optInt("total", 8920));
        r.response.put("source", meta.optString("source", "ECDICT"));
    }

    static void reviewDue(JSONObject state, RefResult r) {
        long nowMs = state.optLong("now_ms", 0);
        LinkedHashMap<String, WordRec> progress = loadProgress(state);
        List<String> dl = SrsEngine.dueLearning(progress, nowMs);
        List<String> dg = SrsEngine.dueGraduated(progress, nowMs);
        JSONObject settings = state.optJSONObject("settings");
        if (settings == null) settings = new JSONObject();
        JSONObject agg = state.optJSONObject("agg");
        if (agg == null) agg = new JSONObject();

        r.response.put("due_learning", new JSONArray(dl));
        r.response.put("due_graduated", new JSONArray(dg));
        r.response.put("learning_count", dl.size());
        r.response.put("review_count", dg.size());
        r.response.put("new_today", agg.optInt("new_today", 0));
        r.response.put("theta", state.optDouble("theta", 1.5));
        r.response.put("new_cap", 20);
        r.response.put("target_rate", 0.85);
        int quota = reviewQuota(settings), done = reviewDone(settings, nowMs);
        r.response.put("review_quota", quota);
        r.response.put("review_done", done);
        r.response.put("review_remaining", quota == 0 ? -1 : Math.max(0, quota - done));
    }

    static void wrongbook(JSONObject state, RefResult r) {
        LinkedHashMap<String, WordRec> progress = loadProgress(state);
        List<SrsEngine.WrongRow> rows = SrsEngine.wrongBook(progress);
        int hard = 0, easy = 0, nw = 0;
        JSONArray arr = new JSONArray();
        for (SrsEngine.WrongRow row : rows) {
            JSONObject o = new JSONObject();
            o.put("word", row.word);
            o.put("pos", row.pos);
            o.put("mean", row.mean);
            o.put("wrong_count", row.wrongCount);
            o.put("grade", row.grade);
            JSONArray tags = new JSONArray();
            WordRec rec = progress.get(row.word);
            if (rec != null) {
                for (String level : new String[]{"normal", "hard", "hell"}) {
                    Map<String, Integer> rowMap = rec.wrongBy.get(level);
                    if (rowMap == null) continue;
                    for (String qt : new String[]{"judge", "en2cn", "cn2en", "spell"}) {
                        int n = rowMap.getOrDefault(qt, 0);
                        if (n > 0) tags.put(level + "/" + qt + ":" + n);
                    }
                }
            }
            o.put("wrong_by", tags);
            arr.put(o);
            if (row.grade == 3) hard++;
            else if (row.grade == 2) easy++;
            else nw++;
        }
        JSONObject summary = new JSONObject();
        summary.put("total", rows.size());
        summary.put("hard", hard);
        summary.put("easy", easy);
        summary.put("new", nw);
        r.response.put("summary", summary);
        r.response.put("words", arr);
    }

    static void wrongbookReview(JSONObject state, JSONObject b, RefResult r) {
        String word = b.optString("word");
        boolean remembered = b.optBoolean("remembered", false);
        LinkedHashMap<String, WordRec> progress = loadProgress(state);
        WordRec rec = progress.get(word);
        if (rec == null) rec = new WordRec();
        long nowMs = state.optLong("now_ms", 0);
        long nowSec = nowMs / 1000;

        if (remembered) {
            rec.state = SrsEngine.advanceState(rec.state);
            rec.step = Math.max(rec.step, 2);
            rec.due = nowMs;
            rec.wrongCount = 0;
            rec.wrongBy.clear();
            rec.quickPass = true;
        } else {
            rec.wrongCount++;
            rec.state = "LEARNING";
            rec.due = nowMs + 1440 * 60_000L;
        }

        JSONObject m = new JSONObject();
        m.put("op", "upsert_rec");
        m.put("word", word);
        m.put("rec", recToJson(rec));
        m.put("now_sec", nowSec);
        r.mutations.put(m);

        r.response.put("word", word);
        r.response.put("state", rec.state);
        r.response.put("wrong_count", rec.wrongCount);
        r.response.put("grade", rec.wrongCount > 0 ? SrsEngine.gradeOf(rec.wrongCount) : 0);
    }

    static void statsDaily(JSONObject state, RefResult r) {
        long nowMs = state.optLong("now_ms", 0);
        long nowSec = nowMs / 1000;
        long today0Sec = nowSec / 86400 * 86400;
        JSONObject meta = state.optJSONObject("meta");
        if (meta == null) meta = new JSONObject();
        JSONObject settings = state.optJSONObject("settings");
        if (settings == null) settings = new JSONObject();
        JSONObject agg = state.optJSONObject("agg");
        if (agg == null) agg = new JSONObject();
        LinkedHashMap<String, WordRec> progress = loadProgress(state);

        int questions = agg.optInt("daily_questions", 0);
        int correct = agg.optInt("daily_correct", 0);
        double accuracy = questions > 0 ? Math.round((double) correct / questions * 1000.0) / 10.0 : 0;

        int q = settings.optInt("daily_q", 40);
        int n = settings.optInt("daily_n", 15);
        if (q < 5 || q > 200) q = 40;
        if (n < 1 || n > 100) n = 15;

        JSONObject daily = new JSONObject();
        daily.put("questions", questions);
        daily.put("correct", correct);
        daily.put("accuracy", accuracy);
        daily.put("new_words", agg.optInt("new_today", 0));
        daily.put("run", agg.optInt("daily_run", 0));
        daily.put("questions_goal", q);
        daily.put("new_words_goal", n);
        daily.put("run_goal", 1);

        int metaLevel = meta.optInt("level", 1);
        int metaStreak = meta.optInt("streak", 0);
        JSONObject altar = meta.optJSONObject("altar");

        int dueLearning = SrsEngine.dueLearning(progress, nowMs).size();
        int dueGraduated = SrsEngine.dueGraduated(progress, nowMs).size();

        r.response.put("level", metaLevel);
        r.response.put("xp", meta.optInt("xp", 0));
        r.response.put("xp_needed", 120 * metaLevel);
        r.response.put("streak", metaStreak);
        r.response.put("title_stage", GameConfig.titleStage(metaLevel));
        r.response.put("spark_stage", GameConfig.sparkStage(metaStreak));
        r.response.put("saint", altar != null && altar.optInt("saint", 0) == 1);
        r.response.put("theta", state.optDouble("theta", 1.5));
        r.response.put("endless_best", meta.optInt("endless_best", 0));
        r.response.put("ach", achOf(meta));
        r.response.put("daily", daily);
        r.response.put("souls", meta.optInt("souls", 0));
        r.response.put("due_learning", dueLearning);
        r.response.put("due_graduated", dueGraduated);
        r.response.put("new_today", agg.optInt("new_today", 0));
        r.response.put("new_cap", 15);
        r.response.put("target_rate", 0.85);
        r.response.put("mastered_total", agg.optInt("mastered_count", 0));
        r.response.put("best_correct", agg.optInt("best_run_correct", 0));
        r.response.put("essence", meta.optInt("essence", 0));
        r.response.put("altar", altar == null ? new JSONObject() : altar);
    }

    static void bookStats(JSONObject state, JSONObject b, RefResult r) {
        String book = b.isNull("book") ? null : b.optString("book", null);
        if (book == null) throw new RuntimeException("缺少 book 参数");
        LinkedHashMap<String, WordRec> progress = loadProgress(state);
        int total = 0, mastered = 0, seen = 0;
        for (WordEntry e : WordBank.get().words) {
            if (!e.inBook(book)) continue;
            total++;
            WordRec rec = progress.get(e.w);
            if (rec != null) {
                seen++;
                if ("MASTERED".equals(rec.state)) mastered++;
            }
        }
        double pct = total > 0 ? Math.round((double) mastered / total * 1000.0) / 10.0 : 0;
        r.response.put("book", book);
        r.response.put("total", total);
        r.response.put("mastered", mastered);
        r.response.put("seen", seen);
        r.response.put("pct", pct);
    }

    static void progressFinish(JSONObject state, JSONObject b, RefResult r) {
        String mode = b.optString("mode", "campaign");
        int layer = b.optInt("layer", 1);
        boolean win = b.optBoolean("win", false);
        int maxCombo = b.optInt("max_combo", 0);
        long nowSec = state.optLong("now_ms", 0) / 1000;
        long today0Sec = nowSec / 86400 * 86400;

        JSONObject meta = state.optJSONObject("meta");
        if (meta == null) meta = new JSONObject();
        JSONObject agg = state.optJSONObject("agg");
        if (agg == null) agg = new JSONObject();

        int cards = b.optInt("cards", 0);
        if (cards >= 5) unlock(meta, "cards5");
        if (cards >= 10) unlock(meta, "cards10");

        int mastered = agg.optInt("mastered_count", 0);
        if (mastered >= 30) unlock(meta, "master30");
        if (mastered >= 60) unlock(meta, "master60");

        int souls = meta.optInt("souls", 0);

        if ("endless".equals(mode)) {
            int best = meta.optInt("endless_best", 0);
            if (layer > best) {
                meta.put("endless_best", layer);
                best = layer;
            }
            if (best >= 5) unlock(meta, "endless5");
            if (best >= 10) unlock(meta, "endless10");
        }

        // ① insertAnswer("__run__","run",true,0,nowSec)
        JSONObject m1 = new JSONObject();
        m1.put("op", "insert_answer");
        m1.put("word", "__run__");
        m1.put("qtype", "run");
        m1.put("correct", true);
        m1.put("damage", 0);
        m1.put("ts", nowSec);
        r.mutations.put(m1);

        markStreak(meta, today0Sec);

        if ("campaign".equals(mode)) {
            unlock(meta, "first_win");
            if (layer >= 1) unlock(meta, "boss1");
            if (layer >= 2) unlock(meta, "boss2");
            if (layer >= 3) unlock(meta, "boss3");
        }
        if (maxCombo >= 10) unlock(meta, "combo10");
        int correct = b.optInt("correct", 0);
        if (correct >= 50) unlock(meta, "correct50");

        int runSouls = b.optInt("souls", 0);
        int essenceGain;
        if ("quick".equals(mode)) {
            int questions = b.optInt("questions", 0);
            essenceGain = Math.min(15, questions / 10);
        } else if ("endless".equals(mode)) {
            essenceGain = (int) Math.round(runSouls * 0.25);
        } else {
            essenceGain = (int) Math.round(win ? runSouls * 0.30 : runSouls * 0.25);
        }
        int essence = meta.optInt("essence", 0) + essenceGain;
        meta.put("essence", essence);

        boolean saintTriggered = false;
        JSONObject altar = meta.optJSONObject("altar");
        if (altar == null) altar = new JSONObject();
        if (altar.optInt("saint", 0) == 0
                && GameConfig.titleStage(meta.optInt("level", 1)) >= 3
                && GameConfig.sparkStage(meta.optInt("streak", 0)) >= 3) {
            altar.put("saint", 1);
            meta.put("altar", altar);
            unlock(meta, "saint_awakened");
            saintTriggered = true;
        }

        // ③ saveMeta
        JSONObject m2 = new JSONObject();
        m2.put("op", "save_meta");
        m2.put("meta", cleanMeta(meta));
        r.mutations.put(m2);

        // ④ insertRun
        int questions = b.optInt("questions", 0);
        int wrong = b.optInt("wrong", 0);
        int kills = b.optInt("kills", 0);
        JSONObject m3 = new JSONObject();
        m3.put("op", "insert_run");
        m3.put("mode", mode);
        m3.put("win", win);
        m3.put("layer", layer);
        m3.put("questions", questions);
        m3.put("correct", correct);
        m3.put("wrong", wrong);
        m3.put("max_combo", maxCombo);
        m3.put("kills", kills);
        m3.put("souls", runSouls);
        m3.put("ts", nowSec);
        r.mutations.put(m3);

        r.response.put("ok", true);
        r.response.put("endless_best", meta.optInt("endless_best", 0));
        r.response.put("level", meta.optInt("level", 1));
        r.response.put("xp", meta.optInt("xp", 0));
        r.response.put("streak", meta.optInt("streak", 0));
        r.response.put("souls", souls);
        r.response.put("essence", essence);
        r.response.put("essence_gained", essenceGain);
        r.response.put("saint_triggered", saintTriggered);
        r.response.put("ach", achOf(meta));
    }

    static void progressReset(RefResult r) {
        JSONObject m = new JSONObject();
        m.put("op", "reset_all");
        r.mutations.put(m);
        r.response.put("ok", true);
    }
}
