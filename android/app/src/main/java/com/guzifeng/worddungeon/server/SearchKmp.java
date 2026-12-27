package com.guzifeng.worddungeon.server;

import com.guzifeng.worddungeon.core.WordBank;
import com.guzifeng.worddungeon.core.WordEntry;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/** 沿用原版 Java 查词的匹配与排序规则。只读词库，不访问学习记录或出题随机数。 */
public final class SearchKmp {
    private SearchKmp() {}

    public static final class Result {
        public final int total;
        public final List<Hit> hits;

        private Result(int total, List<Hit> hits) {
            this.total = total;
            this.hits = hits;
        }
    }

    public static final class Hit implements Comparable<Hit> {
        public final WordEntry entry;
        public final int level, start;
        private final boolean inBook;
        private final int order;
        private String books;

        private Hit(WordEntry entry, int start, int length, String book, int order) {
            this.entry = entry;
            this.start = start;
            this.level = start != 0 ? 2 : entry.w.length() == length ? 0 : 1;
            this.inBook = entry.inBook(book);
            this.order = order;
        }

        @Override public int compareTo(Hit other) {
            if (level != other.level) return Integer.compare(level, other.level);
            if (entry.f != other.entry.f) return Integer.compare(entry.f, other.entry.f);
            if (inBook != other.inBook) return inBook ? -1 : 1;
            int byName = entry.w.compareTo(other.entry.w);
            return byName != 0 ? byName : Integer.compare(order, other.order);
        }

        public String books() { return books; }

        private void nameBooks(Map<String, String> names) {
            StringBuilder text = new StringBuilder();
            for (String id : entry.b) {
                if (text.length() > 0) text.append("  ·  ");
                String label = names.get(id);
                text.append(label == null ? id : label);
            }
            books = text.toString();
        }
    }

    /** 单次构建模式串的失配表。扫描词条时无需为每个单词生成小写副本。 */
    private static final class Pattern {
        final char[] chars;
        final int[] fail;

        Pattern(String query) {
            chars = query.toCharArray();
            fail = new int[chars.length];
            for (int i = 0, j = 0; i < chars.length; i++) {
                chars[i] = fold(chars[i]);
                if (i == 0) continue;
                while (j > 0 && chars[i] != chars[j]) j = fail[j - 1];
                if (chars[i] == chars[j]) j++;
                fail[i] = j;
            }
        }

        int find(String word) {
            if (word.length() < chars.length) return -1;
            for (int i = 0, j = 0; i < word.length(); i++) {
                char c = fold(word.charAt(i));
                while (j > 0 && c != chars[j]) j = fail[j - 1];
                if (c == chars[j]) j++;
                if (j == chars.length) return i + 1 - j;
            }
            return -1;
        }

        private static char fold(char c) {
            return c >= 'A' && c <= 'Z' ? (char) (c + 32) : c;
        }
    }

    /** 单字母可能命中数千项。统计全部命中数，但只保留并排序前 limit 个候选。 */
    public static Result query(WordBank bank, String query, String book, int limit) {
        String trimmed = query == null ? "" : query.trim();
        if (trimmed.isEmpty()) return new Result(0, Collections.emptyList());
        Pattern pattern = new Pattern(trimmed);
        PriorityQueue<Hit> best = new PriorityQueue<>(Math.max(1, Math.min(limit, 50)),
                (a, b) -> b.compareTo(a));
        int total = 0;
        for (WordEntry entry : bank.words) {
            int start = pattern.find(entry.w);
            if (start < 0) continue;
            total++;
            if (limit <= 0) continue;
            Hit item = new Hit(entry, start, trimmed.length(), book, total);
            if (best.size() == limit) {
                if (item.compareTo(best.peek()) >= 0) continue;
                best.poll();
            }
            best.add(item);
        }
        List<Hit> hits = new ArrayList<>(best);
        Collections.sort(hits);
        Map<String, String> names = new HashMap<>();
        JSONArray books = bank.meta.optJSONArray("books");
        if (books != null) {
            for (int i = 0; i < books.length(); i++) {
                JSONObject def = books.optJSONObject(i);
                if (def != null) names.put(def.optString("id"), def.optString("name"));
            }
        }
        for (Hit hit : hits) hit.nameBooks(names);
        return new Result(total, hits);
    }
}
