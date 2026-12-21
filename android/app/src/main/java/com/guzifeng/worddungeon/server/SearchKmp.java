package com.guzifeng.worddungeon.server;

import com.guzifeng.worddungeon.core.WordBank;
import com.guzifeng.worddungeon.core.WordEntry;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 主页搜索 Java 回退引擎（与 C++ searchWords 同契约同语义）。
 * KMP 子串匹配；分级 exact > prefix > substring；排序：match 级 → 词频 f → 当前词书优先 → w 字典序（稳定）。
 * 只读：不碰 progress/State/RNG。
 */
public class SearchKmp {

    /** 标准 KMP（failure 函数）：pat 在 text 首命中下标；未命中 -1；pat 空返回 0。 */
    static int kmpFind(String text, String pat) {
        if (pat.isEmpty()) return 0;
        int n = text.length();
        int m = pat.length();
        int[] fail = new int[m];
        for (int i = 1, j = 0; i < m; ++i) {
            while (j > 0 && pat.charAt(i) != pat.charAt(j)) j = fail[j - 1];
            if (pat.charAt(i) == pat.charAt(j)) ++j;
            fail[i] = j;
        }
        for (int i = 0, j = 0; i < n; ++i) {
            while (j > 0 && text.charAt(i) != pat.charAt(j)) j = fail[j - 1];
            if (text.charAt(i) == pat.charAt(j)) ++j;
            if (j == m) return i - m + 1;
        }
        return -1;
    }

    private static String trimAscii(String s) {
        if (s == null) return "";
        int a = 0, b = s.length();
        while (a < b && s.charAt(a) <= ' ') ++a;
        while (b > a && s.charAt(b - 1) <= ' ') --b;
        return s.substring(a, b);
    }

    private static String foldAscii(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); ++i) {
            char c = s.charAt(i);
            sb.append(c >= 'A' && c <= 'Z' ? (char) (c + 32) : c);
        }
        return sb.toString();
    }

    // 0=exact, 1=prefix, 2=substring, -1=未命中。
    private static int levelOf(String fw, String fq) {
        if (fw.equals(fq)) return 0;
        if (fw.length() >= fq.length() && fw.startsWith(fq)) return 1;
        if (!fq.isEmpty() && kmpFind(fw, fq) >= 0) return 2;
        return -1;
    }

    /** 契约入口：query 先 trim；空/纯空白返回空结果；results 截断 limit，total 为截断前总数。 */
    public static JSONObject query(WordBank bank, String query, String book, int limit) throws Exception {
        String q = trimAscii(query);
        JSONObject out = new JSONObject();
        out.put("query", q);

        if (q.isEmpty()) {
            out.put("total", 0);
            out.put("results", new JSONArray());
            return out;
        }

        String fq = foldAscii(q);
        String bk = book == null ? "" : book;

        List<WordEntry> hits = new ArrayList<>();
        List<Integer> levels = new ArrayList<>();
        for (WordEntry e : bank.words) {
            int lv = levelOf(foldAscii(e.w), fq);
            if (lv < 0) continue;
            hits.add(e);
            levels.add(lv);
        }

        int total = hits.size();
        // Collections.sort 稳定：同键保持词条库序（与 C++ stable_sort 对齐）。
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < hits.size(); ++i) idx.add(i);
        Collections.sort(idx, (x, y) -> {
            WordEntry a = hits.get(x);
            WordEntry b = hits.get(y);
            int la = levels.get(x);
            int lb = levels.get(y);
            if (la != lb) return Integer.compare(la, lb);
            if (a.f != b.f) return Integer.compare(a.f, b.f);
            boolean ai = a.inBook(bk);
            boolean bi = b.inBook(bk);
            if (ai != bi) return (ai ? 0 : 1) - (bi ? 0 : 1);  // 当前词书优先（0 在 1 前）
            return a.w.compareTo(b.w);
        });

        int cap = limit < 0 ? 0 : limit;
        int n = Math.min(hits.size(), cap);
        JSONArray arr = new JSONArray();
        for (int i = 0; i < n; ++i) {
            int hi = idx.get(i);
            WordEntry e = hits.get(hi);
            JSONObject o = new JSONObject();
            o.put("w", e.w);
            o.put("p", e.p);
            o.put("m", e.effM(bk));
            JSONArray bs = new JSONArray();
            for (String x : e.b) bs.put(x);
            o.put("books", bs);
            int lv = levels.get(hi);
            o.put("match", lv == 0 ? "exact" : lv == 1 ? "prefix" : "substring");
            arr.put(o);
        }

        out.put("total", total);
        out.put("results", arr);
        return out;
    }
}
