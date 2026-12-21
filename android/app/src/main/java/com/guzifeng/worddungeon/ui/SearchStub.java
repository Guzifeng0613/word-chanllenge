package com.guzifeng.worddungeon.ui;

import android.content.Context;

import com.guzifeng.worddungeon.core.WordBank;
import com.guzifeng.worddungeon.core.WordEntry;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 临时搜索数据源 stub（仅 UI 开发期使用）。
 * 集成阶段由 Organizer 换接 BackendRouter.search 后删除本类。
 *
 * 冻结数据契约（与将来真实接口同形）：
 * {"query":<trim 输入>,"total":<int>,"results":[{"w","p","m","books":[…],"match":"exact|prefix|substring"}]}
 * 空/纯空白 → {"query":"","total":0,"results":[]}；results 已排序且 ≤ limit。
 */
public final class SearchStub {

    private SearchStub() {}

    public static JSONObject query(Context ctx, String query, String book, int limit) {
        String q = query == null ? "" : query.trim();
        JSONObject out = new JSONObject();
        JSONArray results = new JSONArray();
        try {
            out.put("query", q);
        } catch (Throwable ignore) {}

        if (q.isEmpty()) {
            try { out.put("total", 0); out.put("results", results); } catch (Throwable ignore) {}
            return out;
        }

        int lim = limit <= 0 ? 50 : limit;
        WordBank bank = WordBank.get();
        List<WordEntry> words = bank == null ? Collections.<WordEntry>emptyList() : bank.words;
        if (words == null || words.isEmpty()) {
            try { out.put("total", 0); out.put("results", results); } catch (Throwable ignore) {}
            return out;
        }

        String ql = q.toLowerCase(Locale.ROOT);
        boolean allBook = book == null || book.isEmpty() || "all".equals(book);

        List<WordEntry> matched = new ArrayList<>();
        List<String> grades = new ArrayList<>();
        for (WordEntry e : words) {
            if (e == null || e.w == null) continue;
            if (!allBook && !e.inBook(book)) continue;
            String wl = e.w.toLowerCase(Locale.ROOT);
            String match;
            if (wl.equals(ql)) match = "exact";
            else if (wl.startsWith(ql)) match = "prefix";
            else if (wl.contains(ql)) match = "substring";
            else continue;
            matched.add(e);
            grades.add(match);
        }

        // 排序：匹配等级 exact > prefix > substring；同级按词频 f 升序（高频优先），再按字母序
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < matched.size(); i++) idx.add(i);
        final List<WordEntry> m = matched;
        final List<String> g = grades;
        Collections.sort(idx, (a, b) -> {
            int c = rank(g.get(a)) - rank(g.get(b));
            if (c != 0) return c;
            c = Integer.compare(m.get(a).f, m.get(b).f);
            if (c != 0) return c;
            return m.get(a).w.compareToIgnoreCase(m.get(b).w);
        });

        int total = matched.size();
        int n = Math.min(lim, total);
        for (int k = 0; k < n; k++) {
            WordEntry e = matched.get(idx.get(k));
            JSONObject row = new JSONObject();
            JSONArray books = new JSONArray();
            if (e.b != null) {
                for (String bid : e.b) books.put(bid);
            }
            try {
                row.put("w", e.w);
                row.put("p", e.p == null ? "" : e.p);
                row.put("m", e.m == null ? "" : e.m);
                row.put("books", books);
                row.put("match", grades.get(idx.get(k)));
                results.put(row);
            } catch (Throwable ignore) {}
        }
        try {
            out.put("total", total);
            out.put("results", results);
        } catch (Throwable ignore) {}
        return out;
    }

    private static int rank(String match) {
        if ("exact".equals(match)) return 0;
        if ("prefix".equals(match)) return 1;
        return 2;
    }
}
