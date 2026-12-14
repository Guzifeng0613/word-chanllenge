import android.content.Context;
import com.guzifeng.worddungeon.core.*;
import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * JVM 差分参考：用真实 core 引擎（QuizEngine/QuickEngine/Quiz/RunState/DamageCalc/SrsEngine/WordBank）
 * 复刻 BackendRouter.draw/answer 的薄胶水（进度/meta/prefs/theta 在内存中维护），按场景逐个调用，
 * dump {response, mutations, rng_state} 信封，供 C++ test_quiz 逐字段对拍。
 *
 * 用法: java -cp org.json.jar:ref-classes QuizRef <scenario.json> <assetsDir>
 */
public class QuizRef {

    static final List<String> LEVELS = List.of("normal", "hard", "hell");
    static final List<String> QTYPES = List.of("judge", "en2cn", "cn2en", "spell");

    // ── WordRec 序列化（对齐契约 progress 元素 / upsert_rec.rec）──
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
        for (String lv : LEVELS) {
            JSONObject row = new JSONObject();
            Map<String, Integer> rr = r.wrongBy.get(lv);
            for (String qt : QTYPES) row.put(qt, rr == null ? 0 : rr.getOrDefault(qt, 0));
            wb.put(lv, row);
        }
        o.put("wrong_by", wb);
        return o;
    }

    static WordRec recFromJson(JSONObject o) {
        WordRec r = new WordRec();
        if (o == null) return r;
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
            for (String lv : LEVELS) {
                JSONObject row = wb.optJSONObject(lv);
                if (row == null) continue;
                Map<String, Integer> m = new LinkedHashMap<>();
                for (String qt : QTYPES) m.put(qt, row.optInt(qt, 0));
                r.wrongBy.put(lv, m);
            }
        }
        return r;
    }

    static JSONObject deepCopy(JSONObject o) {
        if (o == null) return null;
        JSONObject c = new JSONObject();
        for (String k : o.keySet()) c.put(k, deepCopy(o.opt(k)));
        return c;
    }

    static JSONArray deepCopy(JSONArray a) {
        if (a == null) return null;
        JSONArray c = new JSONArray();
        for (int i = 0; i < a.length(); i++) c.put(deepCopy(a.opt(i)));
        return c;
    }

    static Object deepCopy(Object v) {
        if (v instanceof JSONObject) return deepCopy((JSONObject) v);
        if (v instanceof JSONArray) return deepCopy((JSONArray) v);
        return v;
    }

    static long internalSeed(Random r) throws Exception {
        Field f = Random.class.getDeclaredField("seed");
        f.setAccessible(true);
        Object al = f.get(r);  // AtomicLong
        return (Long) al.getClass().getMethod("get").invoke(al);
    }

    // ── XP / 成就（复刻 BackendRouter.addXp/unlock/checkAch）──
    static void addXp(JSONObject meta, int n) {
        int xp = meta.optInt("xp", 0) + n;
        int level = meta.optInt("level", 1);
        while (xp >= 120 * level) { xp -= 120 * level; level++; }
        meta.put("xp", xp);
        meta.put("level", level);
    }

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

    static void checkAch(JSONObject meta, int combo, int mastered) {
        if (combo >= 10) unlock(meta, "combo10");
        if (mastered >= 30) unlock(meta, "master30");
        if (mastered >= 60) unlock(meta, "master60");
    }

    static void graduateQuick(WordRec rec, long nowMs) {
        rec.graduated = true;
        rec.state = "FAMILIAR";
        rec.stage = 0;
        rec.streak = 0;
        rec.due = nowMs + (long) GameConfig.SRS_LADDER[0] * 60_000L;
    }

    public static void main(String[] args) throws Exception {
        String scenarioPath = args[0];
        String assetsDir = args[1];
        String scenario = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(scenarioPath)));
        JSONObject sc = new JSONObject(scenario);

        WordBank.init(new Context(assetsDir));

        long seed = sc.optLong("seed", 42);
        long nowMs = sc.optLong("now_ms", 1700000000000L);
        JSONObject state = sc.optJSONObject("state");
        JSONObject settings = state.optJSONObject("settings");
        if (settings == null) settings = new JSONObject();
        JSONObject agg = state.optJSONObject("agg");
        if (agg == null) agg = new JSONObject();

        Map<String, WordRec> progress = new LinkedHashMap<>();
        JSONArray prog = state.optJSONArray("progress");
        if (prog != null) {
            for (int i = 0; i < prog.length(); i++) {
                JSONObject e = prog.getJSONObject(i);
                progress.put(e.optString("word"), recFromJson(e));
            }
        }
        JSONObject meta = state.optJSONObject("meta");
        if (meta == null) meta = new JSONObject();
        double theta = state.optDouble("theta", 1.5);
        int mastered = agg.optInt("mastered_count", 0);

        JSONArray calls = sc.optJSONArray("calls");
        JSONArray results = new JSONArray();
        boolean persistRng = sc.optBoolean("persist_rng", false);

        for (int ci = 0; ci < calls.length(); ci++) {
            JSONObject call = calls.getJSONObject(ci);
            String route = call.optString("route");
            JSONObject body = call.optJSONObject("body");
            if (body == null) body = new JSONObject();

            if (!persistRng || ci == 0) WordBank.get().rnd.setSeed(seed);
            Random rnd = WordBank.get().rnd;

            JSONObject out;
            JSONArray mutations = new JSONArray();
            JSONObject envelope = new JSONObject();
            try {
                if ("/quiz/draw".equals(route)) {
                    out = handleDraw(body, progress, settings, agg, theta, nowMs);
                } else {
                    JSONObject[] res = handleAnswer(body, progress, meta, settings, agg, theta, nowMs, mutations);
                    out = res[0];
                    theta = res[1].optDouble("__theta__", theta);
                }
                envelope.put("response", out);
                envelope.put("mutations", mutations);
            } catch (Exception e) {
                envelope.put("error", e.getMessage());
            }
            envelope.put("rng_state", internalSeed(rnd));
            results.put(envelope);
        }

        JSONObject all = new JSONObject();
        all.put("results", results);
        System.out.println(all.toString());
    }

    static JSONObject handleDraw(JSONObject b, Map<String, WordRec> progress, JSONObject settings,
                                 JSONObject agg, double theta, long nowMs) {
        int layer = b.optInt("layer", 1);
        String force = b.isNull("force") ? null : b.optString("force", null);
        String book = b.isNull("book") ? null : b.optString("book", null);
        Integer difficulty = (b.has("difficulty") && !b.isNull("difficulty")) ? b.optInt("difficulty") : null;
        boolean adaptive = b.optBoolean("adaptive", true);
        String mode = b.optString("mode", "campaign");
        String quickLevel = b.isNull("quick_level") ? null : b.optString("quick_level", null);
        boolean enemyConfuse = b.optBoolean("enemy_confuse", false);
        RunState runState = RunState.fromJson(b.optJSONObject("run_state"));
        int newToday = agg.optInt("new_today", 0);

        Quiz q;
        if ("quick".equals(mode) && quickLevel != null) {
            q = new QuickEngine(quickLevel).draw(progress, book, runState, nowMs);
        } else {
            QuizEngine.DrawArgs a = new QuizEngine.DrawArgs();
            a.layer = layer;
            a.progress = progress;
            a.force = force;
            a.book = book;
            a.difficulty = difficulty;
            a.theta = adaptive ? theta : null;
            a.newToday = newToday;
            a.runState = runState;
            a.mode = mode;
            a.confuse = enemyConfuse;
            a.en2en = settings.optBoolean("en2en_on", false);
            a.reviewQuota = Math.max(0, settings.optInt("review_quota", 50));
            int todayDay = (int) (nowMs / 86400000L);
            a.reviewDone = settings.optInt("review_done_day", -1) != todayDay ? 0
                    : Math.max(0, settings.optInt("review_done", 0));
            q = new QuizEngine().draw(a);
        }
        return q.toJson();
    }

    static JSONObject[] handleAnswer(JSONObject b, Map<String, WordRec> progress, JSONObject meta,
                                     JSONObject settings, JSONObject agg, double theta, long nowMs,
                                     JSONArray mutations) {
        String word = b.optString("word");
        String qtype = b.optString("qtype");
        String answer = b.optString("answer", "");
        String book = b.optString("book", "");
        double timeLimit = b.optDouble("time_limit", 6);
        double remain = b.optDouble("remain", 0);
        int combo = b.optInt("combo", 0);
        boolean crit = b.optBoolean("crit", false);
        double critMult = b.optDouble("crit_mult", 2.0);
        double cardMult = b.optDouble("card_mult", 1.0);
        double critChance = b.optDouble("crit_chance", 0.0);
        double lifestealPct = b.optDouble("lifesteal_pct", 0.0);
        boolean kill = b.optBoolean("kill", false);
        String killKind = b.optString("kill_kind", "normal");
        boolean champion = b.optBoolean("champion", false);
        String shown = b.isNull("shown") ? null : b.optString("shown", null);
        String mode = b.optString("mode", "campaign");
        String quickLevel = b.isNull("quick_level") ? null : b.optString("quick_level", null);
        RunState runState = RunState.fromJson(b.optJSONObject("run_state"));
        String formKey = b.optString("form_key", "");

        WordEntry entry = WordBank.get().entry(word);
        if (entry == null) throw new RuntimeException("词条不存在: " + word);

        boolean isCorrect;
        if ("judge".equals(qtype)) {
            String truth = entry.effM(book).equals(shown) ? "yes" : "no";
            isCorrect = truth.equals(answer);
        } else if ("form".equals(qtype)) {
            String truth = entry.x == null ? "" : entry.x.optString(formKey, "");
            isCorrect = !truth.isEmpty() && answer.trim().toLowerCase().equals(truth.trim().toLowerCase());
        } else {
            String correctVal = "en2cn".equals(qtype) ? entry.effM(book) : entry.w;
            isCorrect = answer.trim().toLowerCase().equals(correctVal.trim().toLowerCase());
        }

        boolean fast = isCorrect && DamageCalc.isFast(qtype, timeLimit, remain);
        long nowSec = nowMs / 1000;

        if (!isCorrect) runState.markWrong(word);
        else runState.correctOnce.put(word, true);

        WordRec oldRec = progress.get(word);
        String state = oldRec == null ? "NEW" : oldRec.state;
        int runMisses = runState.runMisses(word);

        JSONObject altar = meta.optJSONObject("altar");
        if (altar == null) altar = new JSONObject();
        int edgeLv = altar.optInt("edge", 0);
        int greedLv = altar.optInt("greed", 0);
        int saintLv = altar.optInt("saint", 0);
        int baseDamage = GameConfig.BASE_DAMAGE + edgeLv;

        int dmg = 0, healBack = 0;
        DamageCalc.Result dr = null;
        if (isCorrect) {
            if (!crit && critChance > 0 && WordBank.get().rnd.nextDouble() < critChance) crit = true;
            dr = DamageCalc.calc(word, state, combo, qtype, timeLimit, remain, runMisses,
                    crit, critMult, cardMult, baseDamage);
            dmg = dr.total;
            if (lifestealPct > 0) healBack = (int) Math.round(dmg * lifestealPct);
        }

        int souls = b.optInt("souls", 0);
        int soulGain = 0;
        if (isCorrect && kill && !"quick".equals(mode)) {
            int reward = "boss".equals(killKind) ? 60 : "elite".equals(killKind) ? 35 : 15;
            if (champion) reward = Math.round(reward * 1.5f);
            double quality = "spell".equals(qtype) ? 1.2 : (fast ? 1.3 : 1.0);
            reward = (int) Math.round(reward * quality
                    * (1.0 + 0.08 * greedLv + 0.15 * saintLv));
            soulGain = reward;
            souls += reward;
            meta.put("souls", meta.optInt("souls", 0) + reward);
        }

        WordRec newRec = oldRec == null ? new WordRec() : oldRec;
        boolean wasGraduated = oldRec != null && oldRec.graduated;
        boolean wasDue = oldRec != null && oldRec.due <= nowMs;
        SrsEngine.schedule(newRec, isCorrect, fast, nowMs);

        if ("quick".equals(mode) && quickLevel != null) {
            if (!isCorrect) QuickEngine.markQuickWrong(newRec, quickLevel, qtype);
            else QuickEngine.markQuickPass(newRec);
            runState.drawnTotal++;
            if ("normal".equals(quickLevel) && !newRec.graduated) {
                int[] sc = runState.quickSch.get(word);
                if (sc == null) {
                    sc = new int[]{1, 0, -1, 0};
                    runState.quickSch.put(word, sc);
                }
                if (sc[2] == -1) {
                    if (isCorrect) {
                        sc[1]++;
                        boolean clean = sc[3] == 0;
                        if ((clean && sc[1] >= 2) || sc[1] >= 3) {
                            graduateQuick(newRec, nowMs);
                            runState.quickSch.remove(word);
                        } else {
                            sc[2] = runState.drawnTotal + (sc[1] == 1 ? 10 : sc[1] == 2 ? 15 : 25);
                        }
                    } else {
                        sc[1] = 0;
                        sc[3] = 1;
                        sc[2] = runState.drawnTotal + 5;
                    }
                    if (sc[0] >= 4 && runState.quickSch.containsKey(word)) {
                        if (!newRec.graduated) graduateQuick(newRec, nowMs);
                        runState.quickSch.remove(word);
                    }
                }
            }
            if (isCorrect && !newRec.graduated
                    && !runState.advQueue.contains(word)
                    && runState.advQueue.size() < GameConfig.QUICK_ADV_QUEUE_MAX) {
                runState.advQueue.add(word);
            }
        }

        double newTheta = SrsEngine.updateTheta(theta, isCorrect, fast);
        theta = newTheta;
        int intervalMin = (int) Math.max(1, (newRec.due - nowMs) / 60_000L);

        progress.put(word, newRec);

        // mutations：set_theta → upsert_rec → insert_answer → prefs_set → save_meta
        JSONObject mTheta = new JSONObject(); mTheta.put("op", "set_theta"); mTheta.put("theta", newTheta);
        mutations.put(mTheta);
        JSONObject mUp = new JSONObject(); mUp.put("op", "upsert_rec"); mUp.put("word", word);
        mUp.put("rec", recToJson(newRec)); mUp.put("now_sec", nowSec);
        mutations.put(mUp);
        JSONObject mAns = new JSONObject(); mAns.put("op", "insert_answer"); mAns.put("word", word);
        mAns.put("qtype", qtype); mAns.put("correct", isCorrect); mAns.put("damage", dmg);
        mAns.put("ts", nowSec);
        mutations.put(mAns);

        if (wasDue && !runState.wrong.containsKey(word)) {
            int todayDay = (int) (nowMs / 86400000L);
            int done = settings.optInt("review_done_day", -1) == todayDay
                    ? Math.max(0, settings.optInt("review_done", 0)) : 0;
            settings.put("review_done_day", todayDay);
            settings.put("review_done", done + 1);
            JSONObject mPref = new JSONObject(); mPref.put("op", "prefs_set");
            mPref.put("review_done_day", todayDay); mPref.put("review_done", done + 1);
            mutations.put(mPref);
        }

        boolean isNewWord = oldRec == null;
        int xpGain = isCorrect ? (2 + (isNewWord ? 5 : 0)) : 0;
        if (isCorrect) addXp(meta, xpGain);
        checkAch(meta, combo, agg.optInt("mastered_count", 0));
        JSONObject mMeta = new JSONObject(); mMeta.put("op", "save_meta");
        mMeta.put("meta", deepCopy(meta));  // 深拷贝快照：meta/嵌套集合后续会继续累加
        mutations.put(mMeta);

        JSONObject out = new JSONObject();
        out.put("correct", isCorrect);
        out.put("fast", fast);
        out.put("damage", dmg);
        out.put("detail", dr == null ? new JSONObject() : dr.detail);

        String correctAnswerVal;
        if ("form".equals(qtype)) {
            correctAnswerVal = entry.x == null ? "" : entry.x.optString(formKey, "");
        } else if ("spell".equals(qtype)) {
            correctAnswerVal = entry.w;
        } else if ("judge".equals(qtype)) {
            correctAnswerVal = entry.effM(book).equals(shown) ? "yes" : "no";
        } else if ("cn2en".equals(qtype) || "en2en".equals(qtype) || "sense".equals(qtype)) {
            correctAnswerVal = entry.w;
        } else {
            correctAnswerVal = entry.effM(book);
        }
        out.put("correct_answer", correctAnswerVal);
        if ("judge".equals(qtype)) out.put("correct_mean", entry.effM(book));

        out.put("state", newRec.state);
        out.put("wrong_count", newRec.wrongCount);
        out.put("grade", newRec.wrongCount > 0 ? SrsEngine.gradeOf(newRec.wrongCount) : 0);
        out.put("digested", isCorrect && Boolean.TRUE.equals(runState.wrong.get(word)));
        out.put("just_graduated", isCorrect && !wasGraduated && newRec.graduated);
        out.put("theta", newTheta);
        out.put("due_min", intervalMin);
        out.put("step", newRec.step);
        out.put("graduated", newRec.graduated);
        out.put("stage", newRec.stage);
        out.put("run_state", runState.toJson());
        out.put("xp", meta.optInt("xp", 0));
        out.put("xp_gained", xpGain);
        out.put("level", meta.optInt("level", 1));
        out.put("crit", crit);
        out.put("heal_back", healBack);
        out.put("souls", souls);
        out.put("soul_gain", soulGain);
        out.put("is_new_word", oldRec == null);
        JSONArray newAch = meta.optJSONArray("new_ach");
        JSONArray newAchCopy = new JSONArray();
        if (newAch != null) for (int i = 0; i < newAch.length(); i++) newAchCopy.put(newAch.optString(i));
        out.put("new_ach", newAchCopy);
        meta.remove("new_ach");

        JSONObject[] wrap = new JSONObject[2];
        wrap[0] = out;
        JSONObject thetaHolder = new JSONObject(); thetaHolder.put("__theta__", theta);
        wrap[1] = thetaHolder;
        return wrap;
    }
}
