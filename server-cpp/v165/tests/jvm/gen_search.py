#!/usr/bin/env python3
"""生成 search 差分场景（search_scenarios.json）：覆盖 exact/prefix/substring/大小写混合/
空/纯空白/无命中/query 长于词/非 ASCII/随机子串，以及词书优先与 limit 截断分支。
固定随机种子，产物可复现；JVM 参考产物由 SearchRef.java 生成到 ref-output/search_ref.json。
"""
import json, os, random, sys

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.normpath(os.path.join(HERE, "..", "..", "..", "..", "android",
                                        "app", "src", "main", "assets", "data"))


def load_words():
    with open(os.path.join(ASSETS, "wordbooks.json"), encoding="utf-8") as f:
        return json.load(f)["words"]


def main():
    words = load_words()
    rnd = random.Random(20260721)
    cases = []

    def add(name, query, book="", limit=50):
        cases.append({"name": name, "query": query, "book": book, "limit": limit})

    # ── exact 抽样 ──
    add("exact_the", "the")
    add("exact_mid", words[3721]["w"])
    add("exact_program", "program", book="")
    add("exact_program_cs", "program", book="cs")      # effM: cm 计算机义
    add("exact_program_gaokao", "program", book="gaokao")

    # ── prefix 1..4 字符 ──
    add("prefix1_a", "a")
    add("prefix1_e", "e")
    add("prefix2_ap", "ap")
    add("prefix2_co", "co")
    add("prefix3_pro", "pro")
    add("prefix3_th", "th")
    add("prefix4_prog", "prog")
    add("prefix4_ther", "ther")

    # ── substring ──
    add("substring_tion", "tion")
    add("substring_ing", "ing")
    add("substring_man", "man")
    add("substring_com", "com")

    # ── 大小写混合（ASCII fold）──
    add("mixed_tHe", "tHe")
    add("mixed_PROgram", "PROgram")
    add("mixed_AbAnDoN", "AbAnDoN")

    # ── 空 / 纯空白 ──
    add("empty", "")
    add("whitespace_only", "   ")
    add("whitespace_pad", "  the  ")

    # ── 无命中 ──
    add("nohit_zzzzq", "zzzzq")

    # ── query 长于任何词 ──
    add("longer_than_word", "antidisestablishmentarianism")

    # ── 非 ASCII / unicode（词表全 ASCII，应 0 命中）──
    add("unicode_cn", "程序")
    add("unicode_accent", "éclair")
    add("unicode_diaeresis", "zö")

    # ── limit 截断 / 边界 ──
    add("limit3_tion", "tion", limit=3)
    add("limit0_ing", "ing", limit=0)
    add("limit_huge", "a", limit=100000)
    add("limit_book_cs", "pro", book="cs", limit=5)

    # ── 随机子串 / 前缀（固定种子，可复现）──
    for i in range(20):
        w = rnd.choice(words)["w"]
        mode = rnd.choice(["sub", "sub", "prefix"])
        if len(w) <= 2:
            continue
        if mode == "prefix":
            k = rnd.randint(1, min(4, len(w)))
            q = w[:k]
        else:
            k = rnd.randint(2, min(4, len(w)))
            s = rnd.randint(0, len(w) - k)
            q = w[s:s + k]
        if rnd.random() < 0.3:
            q = q.swapcase()
        book = rnd.choice(["", "", "cs", "cet4", "gaokao"])
        limit = rnd.choice([3, 10, 50, 100000])
        add(f"random_{i:02d}", q, book=book, limit=limit)

    out = {"cases": cases}
    with open(os.path.join(HERE, "search_scenarios.json"), "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False, indent=1)
    print(f"wrote {len(cases)} cases -> search_scenarios.json")


if __name__ == "__main__":
    sys.exit(main())
