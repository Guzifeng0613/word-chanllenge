package com.guzifeng.worddungeon.server;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.guzifeng.worddungeon.core.WordRec;
import com.guzifeng.worddungeon.store.ProgressStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * V16.5 C++ 计算核心 JNI 适配（无状态）。
 * dispatch：组装 state JSON → native 计算 → 拿 {response, mutations, rng_state} → 落库 → 返回 response。
 * Java 保留 ProgressStore 持久化与全部 UI；native 失败时由 BackendRouter 回退原 Java 引擎。
 * 零数据迁移、零 UI 改动、老存档无损。
 */
public class NativeCore {
    private static final String TAG = "NativeCore";
    private static boolean libLoaded = false;
    private static synchronized void ensureLib() {
        if (!libLoaded) { System.loadLibrary("wdcore"); libLoaded = true; }
    }

    private final Context ctx;
    private final ProgressStore store;
    private long handle = 0;
    private long rngState;   // java.util.Random 内部 48-bit 种子
    private boolean ready = false;

    public NativeCore(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.store = ProgressStore.get(this.ctx);
        try {
            ensureLib();
            String wb = readAsset("data/wordbooks.json");
            String cg = readAsset("data/confuse-groups.json");
            handle = nativeInit(wb, cg);
            ready = handle != 0;
            long ctor = System.nanoTime();
            rngState = (ctor ^ 0x5DEECE66DL) & ((1L << 48) - 1);
        } catch (Throwable t) {
            Log.e(TAG, "native 初始化失败，回退 Java 引擎", t);
            ready = false;
        }
    }

    public boolean ok() { return ready; }

    private String readAsset(String path) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (InputStream is = ctx.getAssets().open(path);
             BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            char[] buf = new char[8192]; int n;
            while ((n = br.read(buf)) != -1) sb.append(buf, 0, n);
        }
        return sb.toString();
    }

    private SharedPreferences prefs() { return ctx.getSharedPreferences("wd_ui", Context.MODE_PRIVATE); }

    /** 组装 state JSON（progress 按 HashMap 迭代序，见 CONTRACT §6）。 */
    private JSONObject buildState() throws Exception {
        long nowMs = System.currentTimeMillis();
        long nowSec = nowMs / 1000;
        long today0 = nowSec / 86400 * 86400;
        SharedPreferences sp = prefs();
        JSONObject s = new JSONObject();
        s.put("now_ms", nowMs);
        s.put("rng_state", rngState);
        s.put("theta", store.getTheta());
        s.put("meta", store.getMeta());
        s.put("token", store.ensureLocalUser());
        // progress 有序数组
        JSONArray prog = new JSONArray();
        Map<String, WordRec> map = store.loadProgress();
        for (Map.Entry<String, WordRec> e : map.entrySet()) {
            prog.put(recToJson(e.getKey(), e.getValue()));
        }
        s.put("progress", prog);
        JSONObject settings = new JSONObject();
        settings.put("en2en_on", sp.getBoolean("en2en_on", false));
        settings.put("review_quota", sp.getInt("review_quota", 50));
        settings.put("review_done_day", sp.getInt("review_done_day", -1));
        settings.put("review_done", sp.getInt("review_done", 0));
        settings.put("daily_q", sp.getInt("daily_q", 40));
        settings.put("daily_n", sp.getInt("daily_n", 15));
        s.put("settings", settings);
        JSONObject agg = new JSONObject();
        agg.put("new_today", store.newToday(today0));
        agg.put("mastered_count", store.masteredCount());
        int[] ds = store.dailyStats(today0);
        agg.put("daily_questions", ds[0]);
        agg.put("daily_correct", ds[1]);
        agg.put("daily_run", store.dailyRun(today0));
        agg.put("best_run_correct", store.bestRunCorrect());
        s.put("agg", agg);
        return s;
    }

    private static JSONObject recToJson(String word, WordRec r) throws Exception {
        JSONObject o = new JSONObject();
        o.put("word", word);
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

    private static WordRec recFromJson(JSONObject o) {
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
                    java.util.Map<String, Integer> m = new java.util.HashMap<>();
                    for (String qt : new String[]{"judge", "en2cn", "cn2en", "spell"})
                        m.put(qt, row.optInt(qt, 0));
                    r.wrongBy.put(lv, m);
                }
            }
        }
        return r;
    }

    /** 落库 mutations（单事务）。 */
    private void applyMutations(JSONArray muts) throws Exception {
        android.database.sqlite.SQLiteDatabase db = store.getWritableDatabase();
        db.beginTransaction();
        try {
            for (int i = 0; i < muts.length(); i++) {
                JSONObject m = muts.getJSONObject(i);
                String op = m.optString("op");
                switch (op) {
                    case "upsert_rec":
                        store.upsertRec(m.optString("word"), recFromJson(m.getJSONObject("rec")), m.optLong("now_sec"));
                        break;
                    case "insert_answer":
                        store.insertAnswer(m.optString("word"), m.optString("qtype"),
                                m.optBoolean("correct"), m.optInt("damage"), m.optLong("ts"));
                        break;
                    case "set_theta":
                        store.setTheta(m.optDouble("theta"));
                        break;
                    case "save_meta":
                        store.saveMeta(m.getJSONObject("meta"));
                        break;
                    case "insert_run":
                        store.insertRun(m.optString("mode"), m.optBoolean("win"), m.optInt("layer"),
                                m.optInt("questions"), m.optInt("correct"), m.optInt("wrong"),
                                m.optInt("max_combo"), m.optInt("kills"), m.optInt("souls"), m.optLong("ts"));
                        break;
                    case "reset_all":
                        store.resetAll();
                        break;
                    case "prefs_set":
                        prefs().edit().putInt("review_done_day", m.optInt("review_done_day"))
                                .putInt("review_done", m.optInt("review_done")).apply();
                        break;
                    default:
                        Log.w(TAG, "未知 mutation: " + op);
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /** 主入口：与 BackendRouter.dispatch 同签名语义。失败抛异常由上层回退。 */
    public JSONObject dispatch(String route, String method, JSONObject body) throws Exception {
        if (!ready) throw new IllegalStateException("native 未就绪");
        String stateJson = buildState().toString();
        String bodyJson = body == null ? "{}" : body.toString();
        String res = nativeDispatch(handle, route, method == null ? "POST" : method, bodyJson, stateJson);
        JSONObject o = new JSONObject(res);
        if (o.has("error")) throw new RuntimeException(o.optString("error"));
        rngState = o.optLong("rng_state", rngState);
        JSONArray muts = o.optJSONArray("mutations");
        if (muts != null && muts.length() > 0) applyMutations(muts);
        return o.getJSONObject("response");
    }

    /** 主页搜索（只读）：native 未就绪抛 IllegalStateException；返回契约 JSON。 */
    public JSONObject search(String query, String book, int limit) throws Exception {
        if (!ready) throw new IllegalStateException("native 未就绪");
        String res = nativeSearch(handle, query == null ? "" : query, book == null ? "" : book, limit);
        JSONObject o = new JSONObject(res);
        if (o.has("error")) throw new RuntimeException(o.optString("error"));
        return o;
    }

    private native long nativeInit(String wordbooksJson, String confuseGroupsJson);
    private native String nativeDispatch(long handle, String route, String method, String bodyJson, String stateJson);
    private native void nativeRelease(long handle);
    private native String nativeSearch(long handle, String query, String book, int limit);
}