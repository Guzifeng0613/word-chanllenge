#!/usr/bin/env python3
"""C++ 后端 vs Python FastAPI 参考服务 端到端差分测试。
用法：python3 diff_test.py --py http://127.0.0.1:8001 --cpp http://127.0.0.1:8002 \
        --py-db /path/py/word_dungeon.db --cpp-db /path/cpp/word_dungeon.db
两端必须是全新空库。退出码 0=全部通过。
"""
import argparse
import json
import re
import sqlite3
import sys
import urllib.error
import urllib.request

FAILS = []
COUNT = 0


def check(name, cond, extra=""):
    global COUNT
    COUNT += 1
    if cond:
        print(f"  PASS {name}")
    else:
        print(f"  FAIL {name} {extra}")
        FAILS.append(name)


def req(base, method, path, body=None, token=None, headers=None):
    url = base + path
    data = None
    hdrs = dict(headers or {})
    if body is not None:
        data = json.dumps(body, ensure_ascii=False).encode("utf-8")
        hdrs.setdefault("Content-Type", "application/json")
    if token:
        hdrs["Authorization"] = "Bearer " + token
    r = urllib.request.Request(url, data=data, method=method, headers=hdrs)
    try:
        with urllib.request.urlopen(r, timeout=30) as resp:
            raw = resp.read().decode("utf-8")
            status = resp.status
            hh = dict(resp.headers)
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8")
        status = e.code
        hh = dict(e.headers)
    try:
        parsed = json.loads(raw)
    except Exception:
        parsed = raw
    return status, parsed, hh


def norm422(body):
    """剥离 pydantic 的 url/ctx 辅助键，只比较语义字段。"""
    if isinstance(body, dict) and isinstance(body.get("detail"), list):
        out = []
        for e in body["detail"]:
            if isinstance(e, dict):
                out.append({k: v for k, v in e.items() if k in ("type", "loc", "msg", "input")})
            else:
                out.append(e)
        return {"detail": out}
    return body


def eq(name, a, b):
    ok = a == b
    extra = "" if ok else f"\n    PY ={json.dumps(a, ensure_ascii=False)[:400]}\n    CPP={json.dumps(b, ensure_ascii=False)[:400]}"
    check(name, ok, extra)


def both(name, method, path, body=None, tok_a=None, tok_b=None, normalize=None):
    sa, ja, _ = req(PY, method, path, body, tok_a)
    sb, jb, _ = req(CPP, method, path, body, tok_b)
    if normalize:
        ja, jb = normalize(ja), normalize(jb)
    eq(name + " [status]", sa, sb)
    eq(name, ja, jb)
    return ja, jb


def main():
    global PY, CPP
    ap = argparse.ArgumentParser()
    ap.add_argument("--py", required=True)
    ap.add_argument("--cpp", required=True)
    ap.add_argument("--py-db")
    ap.add_argument("--cpp-db")
    args = ap.parse_args()
    PY, CPP = args.py, args.cpp

    print("== 1. 词库端点 ==")
    both("bank/meta", "GET", "/bank/meta")
    for t in (1, 2, 3, 0, 9):
        both(f"bank/tier?tier={t}", "GET", f"/bank/tier?tier={t}")
    both("bank/tier 默认", "GET", "/bank/tier")
    both("bank/tier 非法", "GET", "/bank/tier?tier=abc", normalize=norm422)
    for book in ("gaokao", "cet4", "cet6", "kaoyan"):
        both(f"bank/book {book}", "GET", f"/bank/book?book={book}")
        for d in (1, 2, 3):
            both(f"bank/book {book} d{d}", "GET", f"/bank/book?book={book}&difficulty={d}")
    both("bank/book 未知词书", "GET", "/bank/book?book=toefl")
    both("bank/book 难度4", "GET", "/bank/book?book=gaokao&difficulty=4")
    both("bank/book 难度0", "GET", "/bank/book?book=gaokao&difficulty=0")
    both("bank/book 难度非法", "GET", "/bank/book?book=gaokao&difficulty=abc", normalize=norm422)
    both("bank/book 缺book", "GET", "/bank/book", normalize=norm422)

    _, meta, _h = req(PY, "GET", "/bank/meta")
    _, bk, _h = req(PY, "GET", "/bank/book?book=gaokao&difficulty=1")
    words = bk["words"]
    all_means = set()
    _, full, _h = req(PY, "GET", "/bank/tier?tier=1")
    for t in (1, 2, 3):
        _, fw, _h = req(PY, "GET", f"/bank/tier?tier={t}")
        all_means.update(o["m"] for o in fw["words"])
    samples = [words[0]["w"], words[1]["w"], words[5]["w"], "the", "adapt", "abandon"]
    for w in samples:
        sa, ja, _ = req(PY, "GET", f"/bank/word?word={w}")
        sb, jb, _ = req(CPP, "GET", f"/bank/word?word={w}")
        eq(f"bank/word {w} [status]", sa, sb)
        for k in ("word", "pos", "mean", "tier", "books"):
            eq(f"bank/word {w}.{k}", ja.get(k), jb.get(k))
        ok = (len(jb.get("distractors", [])) == len(ja.get("distractors", [])) and
              all(d in all_means for d in jb["distractors"]))
        check(f"bank/word {w} distractors 结构", ok, str(jb.get("distractors")))
    both("bank/word 不存在", "GET", "/bank/word?word=zzz-not-a-word")
    both("bank/word 缺参", "GET", "/bank/word", normalize=norm422)

    print("== 2. 认证 ==")
    sa, ga, _ = req(PY, "POST", "/auth/guest")
    sb, gb, _ = req(CPP, "POST", "/auth/guest")
    eq("guest [status]", sa, sb)
    eq("guest name", ga["name"], gb["name"])
    eq("guest user_id", ga["user_id"], gb["user_id"])
    check("guest token 格式(py)", bool(re.fullmatch(r"[0-9a-f]{40}", ga["token"])))
    check("guest token 格式(cpp)", bool(re.fullmatch(r"[0-9a-f]{40}", gb["token"])))
    TA, TB = ga["token"], gb["token"]
    both("缺认证", "GET", "/review/due")
    both("坏token", "GET", "/review/due", tok_a="deadbeef", tok_b="deadbeef")
    sa, ja, _ = req(PY, "GET", "/review/due", headers={"Authorization": "Basic abc"})
    sb, jb, _ = req(CPP, "GET", "/review/due", headers={"Authorization": "Basic abc"})
    eq("非Bearer [status]", sa, sb); eq("非Bearer", ja, jb)
    sa, ja, _ = req(PY, "GET", "/review/due", headers={"Authorization": "Bearer "})
    sb, jb, _ = req(CPP, "GET", "/review/due", headers={"Authorization": "Bearer "})
    eq("空token [status]", sa, sb); eq("空token", ja, jb)

    print("== 3. 答题结算（确定性序列） ==")
    short = [o for o in words if len(o["w"]) <= 8]
    W1, W2, W3 = short[0], short[1], short[2]
    m1, m2, m3 = W1["m"], W2["m"], W3["m"]
    w1, w2, w3 = W1["w"], W2["w"], W3["w"]

    def ans(word, qtype, answer, tl, remain, **kw):
        b = {"word": word, "qtype": qtype, "answer": answer,
             "time_limit": tl, "remain": remain}
        b.update(kw)
        return b

    seq = [
        # W1：judge→en2cn→cn2en→spell 全对毕业，再复习升阶与 lapse
        ans(w1, "judge", "yes", 6, 5, shown=m1),
        ans(w1, "en2cn", m1, 6, 5),
        ans(w1, "cn2en", w1.upper(), 6, 1),          # 大小写/慢速
        ans(w1, "spell", w1, 4 + len(w1) * 2, (4 + len(w1) * 2) * 0.7),
        ans(w1, "en2cn", m1, 6, 5),                  # 毕业后 fast 升阶
        ans(w1, "cn2en", "wrong-answer", 6, 5),      # lapse
        ans(w1, "spell", w1, 4 + len(w1) * 2, 1),    # 慢速拼写
        # W2：连错升级 wrong_count 1→2→3
        ans(w2, "judge", "no", 6, 5, shown=m2),
        ans(w2, "en2cn", "乱答", 6, 5),
        ans(w2, "cn2en", "nope", 6, 2),
        ans(w2, "en2cn", m2, 6, 5, combo=7, crit=True, card_mult=1.5),
        # W3：伤害参数组合
        ans(w3, "judge", "yes", 6, 5, shown=m3, combo=12, crit=True, card_mult=2.0),
        ans(w3, "en2cn", m3, 6, 0.5, combo=3),
        ans(w3, "cn2en", " " + w3 + " ", 6, 4),      # strip
        ans(w3, "spell", w3, 10, 6.0),               # pct=60 边界 fast
        ans(w3, "spell", w3, 10, 5.9),               # pct=59 非fast
        ans(w3, "spell", w3, 10, 4.0),               # pct=40 档
        ans(w3, "spell", w3, 10, 2.5),               # pct=25 档
        ans(w3, "spell", w3, 10, 0.0),               # pct=0 档
        # quick 模式
        ans(w2, "en2cn", m2, 8, 7, mode="quick", quick_level="normal"),
        ans(w2, "spell", "bad", 12, 5, mode="quick", quick_level="hard"),
        ans(w3, "judge", "no", 8, 7, shown=m3, mode="quick", quick_level="hell"),
        # judge  shown≠mean 时 truth=no
        ans(w3, "judge", "no", 6, 5, shown="别的释义"),
        ans(w3, "judge", "yes", 6, 5, shown="别的释义"),
    ]
    for i, b in enumerate(seq):
        both(f"answer#{i} {b['word']}/{b['qtype']}", "POST", "/quiz/answer", b, TA, TB)
    both("answer 未知词", "POST", "/quiz/answer",
         ans("zzz-not-a-word", "en2cn", "x", 6, 5), TA, TB)
    both("answer 缺字段", "POST", "/quiz/answer", {"word": w1}, TA, TB, normalize=norm422)
    both("answer 类型错", "POST", "/quiz/answer",
         ans(w1, "en2cn", m1, "abc", 5), TA, TB, normalize=norm422)

    print("== 4. 组卷 ==")
    for force in ("judge", "en2cn", "cn2en", "spell"):
        for base, tok in ((PY, TA), (CPP, TB)):
            s, q, _ = req(base, "POST", "/quiz/draw",
                          {"layer": 1, "force": force, "book": "gaokao", "adaptive": False}, tok)
            tag = "py" if base == PY else "cpp"
            check(f"draw force={force} [{tag}] status", s == 200, str(q))
            if s != 200:
                continue
            eff = "cn2en" if force == "spell" and len(q["word"]) > 8 else force
            check(f"draw force={force} [{tag}] qtype", q["qtype"] == eff, q.get("qtype"))
            if eff in ("en2cn", "cn2en"):
                check(f"draw force={force} [{tag}] options",
                      len(q["options"]) == 4 and q["correct"] in q["options"] and q["timeLimit"] == 6)
            if eff == "spell":
                check(f"draw force={force} [{tag}] spell",
                      q["correct"] == q["word"] and len(q["word"]) <= 8 and
                      q["timeLimit"] == 4 + len(q["word"]) * 2 and q["hint"] == q["mean"])
            if eff == "judge":
                ok = (q["judgeShown"] == q["mean"] and q["correct"] == "yes") or \
                     (q["judgeShown"] != q["mean"] and q["correct"] == "no")
                check(f"draw force={force} [{tag}] judge一致性", ok)
    # 确定性组卷：user2 同步整本 gaokao（全难度，state=MASTERED, interval 未来）
    # → 无新词、无到期，只能抽学习词首位（插入顺序=同步顺序）
    _, g2a, _h = req(PY, "POST", "/auth/guest")
    _, g2b, _h = req(CPP, "POST", "/auth/guest")
    T2A, T2B = g2a["token"], g2b["token"]
    _, full_gk, _h = req(PY, "GET", "/bank/book?book=gaokao")
    gk_words = full_gk["words"]
    sync_words = {o["w"]: {"state": "MASTERED", "wrong_count": 0, "interval_min": 1440}
                  for o in gk_words}
    both("sync 整本gaokao", "POST", "/progress/sync", {"words": sync_words}, T2A, T2B)
    both("draw 确定性(学习词首位)", "POST", "/quiz/draw",
         {"book": "gaokao", "adaptive": False}, T2A, T2B)
    first_w = gk_words[0]["w"]
    capped = {"wrong": {first_w: True}, "seen": {first_w: 1}}
    both("draw run_cap 排除首位", "POST", "/quiz/draw",
         {"book": "gaokao", "adaptive": False, "force": "judge", "run_state": capped}, T2A, T2B)
    for base, tok in ((PY, TA), (CPP, TB)):
        tag = "py" if base == PY else "cpp"
        s, q, _ = req(base, "POST", "/quiz/draw",
                      {"mode": "quick", "quick_level": "hell", "book": "gaokao"}, tok)
        check(f"draw quick hell [{tag}]", s == 200 and q.get("quickLevel") == "hell", str(q)[:200])
        s, q, _ = req(base, "POST", "/quiz/draw",
                      {"mode": "endless", "layer": 7, "book": "gaokao", "adaptive": False}, tok)
        check(f"draw endless [{tag}]", s == 200 and "word" in q, str(q)[:200])
    both("draw 空对象body(全默认)", "POST", "/quiz/draw", {}, TA, TB,
         normalize=lambda j: {k: j[k] for k in ("qtype", "timeLimit", "review", "step", "graduated")} if isinstance(j, dict) and "word" in j else j)
    both("draw 无body", "POST", "/quiz/draw", None, TA, TB, normalize=norm422)
    both("answer 无body", "POST", "/quiz/answer", None, TA, TB, normalize=norm422)
    both("draw 类型错", "POST", "/quiz/draw", {"layer": "abc"}, TA, TB, normalize=norm422)

    print("== 5. 到期复习 ==")
    both("review/due user1", "GET", "/review/due", tok_a=TA, tok_b=TB)
    both("review/due user1 book", "GET", "/review/due?book=gaokao", tok_a=TA, tok_b=TB)
    both("review/due user2 book", "GET", "/review/due?book=cet4", tok_a=T2A, tok_b=T2B)
    # user3：interval_min=0 → 立即到期
    _, g3a, _h = req(PY, "POST", "/auth/guest")
    _, g3b, _h = req(CPP, "POST", "/auth/guest")
    T3A, T3B = g3a["token"], g3b["token"]
    due_words = {w1: {"state": "LEARNING", "wrong_count": 1, "interval_min": 0},
                 w2: {"state": "LEARNING", "wrong_count": 0, "interval_min": 0},
                 "zzz-not-a-word": {"state": "LEARNING", "wrong_count": 2, "interval_min": 0}}
    both("sync 立即到期", "POST", "/progress/sync", {"words": due_words}, T3A, T3B)
    both("review/due user3", "GET", "/review/due", tok_a=T3A, tok_b=T3B)
    both("review/due user3 book过滤", "GET", "/review/due?book=gaokao", tok_a=T3A, tok_b=T3B)

    print("== 6. 错词本 ==")
    both("wrongbook user1", "GET", "/wrongbook", tok_a=TA, tok_b=TB)
    both("wrongbook user3", "GET", "/wrongbook", tok_a=T3A, tok_b=T3B)
    both("wrongbook/review 记住", "POST", "/wrongbook/review",
         {"word": w2, "remembered": True}, TA, TB)
    both("wrongbook/review 未记住", "POST", "/wrongbook/review",
         {"word": w3, "remembered": False}, TA, TB)
    both("wrongbook/review 新词", "POST", "/wrongbook/review",
         {"word": "apple", "remembered": True}, TA, TB)
    both("wrongbook 复查", "GET", "/wrongbook", tok_a=TA, tok_b=TB)
    both("wrongbook/review 缺字段", "POST", "/wrongbook/review", {"word": w1}, TA, TB, normalize=norm422)

    print("== 7. 同步合并 ==")
    both("sync 冲突取大wc", "POST", "/progress/sync",
         {"words": {w2: {"state": "LEARNING", "wrong_count": 1, "interval_min": 10},
                    w3: {"state": "FAMILIAR", "wrong_count": 9, "interval_min": 2880}}}, TA, TB)
    both("sync 空", "POST", "/progress/sync", {"words": {}}, TA, TB)
    both("sync 缺words", "POST", "/progress/sync", {}, TA, TB, normalize=norm422)

    print("== 8. 统计 ==")
    both("stats/daily user1", "GET", "/stats/daily", tok_a=TA, tok_b=TB)
    both("stats/daily 新用户", "GET", "/stats/daily", tok_a=T3A, tok_b=T3B)
    for book in ("gaokao", "cet4", "cet6", "kaoyan"):
        both(f"stats/book {book}", "GET", f"/stats/book?book={book}", tok_a=TA, tok_b=TB)
    both("stats/book 默认", "GET", "/stats/book", tok_a=TA, tok_b=TB)
    both("stats/book 未知", "GET", "/stats/book?book=toefl", tok_a=TA, tok_b=TB)

    print("== 9. CORS 与杂项 ==")
    pre_h = {}
    for base, tag in ((PY, "py"), (CPP, "cpp")):
        s, j, h = req(base, "OPTIONS", "/quiz/draw",
                      headers={"Origin": "http://x.test", "Access-Control-Request-Method": "POST",
                               "Access-Control-Request-Headers": "authorization,content-type"})
        hl = {k.lower(): v for k, v in h.items()}
        pre_h[tag] = hl
        check(f"预检 [{tag}]", s == 200 and hl.get("access-control-allow-origin") == "*", str(h))
        s, j, h = req(base, "GET", "/bank/meta", headers={"Origin": "http://x.test"})
        hl = {k.lower(): v for k, v in h.items()}
        check(f"CORS头(带Origin) [{tag}]", hl.get("access-control-allow-origin") == "*")
        s, j, h = req(base, "GET", "/bank/meta")
        hl = {k.lower(): v for k, v in h.items()}
        check(f"无Origin不加CORS头 [{tag}]", "access-control-allow-origin" not in hl)
        check(f"content-type [{tag}]", "application/json" in hl.get("content-type", ""))
        s, j, h = req(base, "OPTIONS", "/quiz/draw")
        check(f"OPTIONS无Origin→405 [{tag}]", s == 405 and j == {"detail": "Method Not Allowed"}, str(j))
    eq("预检 allow-methods 一致", pre_h["py"].get("access-control-allow-methods"),
       pre_h["cpp"].get("access-control-allow-methods"))
    eq("预检 allow-headers 一致", pre_h["py"].get("access-control-allow-headers"),
       pre_h["cpp"].get("access-control-allow-headers"))
    both("未知路径", "GET", "/nope")
    both("enemy/spawn(未实现)", "POST", "/enemy/spawn", {})
    sa, ja, _ = req(PY, "GET", "/quiz/draw")
    sb, jb, _ = req(CPP, "GET", "/quiz/draw")
    eq("方法不允许 [status]", sa, sb)
    eq("方法不允许", ja, jb)
    for m, p in (("HEAD", "/bank/meta"), ("POST", "/bank/meta"), ("PUT", "/quiz/draw"),
                 ("DELETE", "/wrongbook"), ("HEAD", "/quiz/draw"), ("PATCH", "/bank/tier"),
                 ("GET", "/auth/guest")):
        sa, ja, _ = req(PY, m, p)
        sb, jb, _ = req(CPP, m, p)
        eq(f"405 {m} {p} [status]", sa, sb)
        if m != "HEAD":
            eq(f"405 {m} {p}", ja, jb)

    print("== 10. 数据库行级对比 ==")
    if args.py_db and args.cpp_db:
        pa = sqlite3.connect(args.py_db); pa.row_factory = sqlite3.Row
        pb = sqlite3.connect(args.cpp_db); pb.row_factory = sqlite3.Row
        ua = [dict(r) for r in pa.execute("SELECT * FROM users ORDER BY id")]
        ub = [dict(r) for r in pb.execute("SELECT * FROM users ORDER BY id")]
        eq("users 行数", len(ua), len(ub))
        for ra, rb in zip(ua, ub):
            eq(f"user{ra['id']} name/theta", (ra["name"], ra["theta"]), (rb["name"], rb["theta"]))
        prog_a = {(r["user_id"], r["word"]): dict(r) for r in pa.execute("SELECT * FROM progress")}
        prog_b = {(r["user_id"], r["word"]): dict(r) for r in pb.execute("SELECT * FROM progress")}
        eq("progress 键集", sorted(prog_a.keys()), sorted(prog_b.keys()))
        exact_cols = ("state", "interval_min", "wrong_count", "stage", "lapses", "streak", "step", "graduated")
        time_cols = ("last_review", "due", "created")
        bad = []
        for k in prog_a.keys() & prog_b.keys():
            ra, rb = prog_a[k], prog_b[k]
            for c in exact_cols:
                if ra[c] != rb[c]:
                    bad.append((k, c, ra[c], rb[c]))
            for c in time_cols:
                va, vb = ra[c] or 0, rb[c] or 0
                if abs(va - vb) > 3:
                    bad.append((k, c, va, vb))
        check("progress 行一致(时间±3s)", not bad, str(bad[:8]))
        ans_a = [dict(r) for r in pa.execute("SELECT * FROM answers ORDER BY id")]
        ans_b = [dict(r) for r in pb.execute("SELECT * FROM answers ORDER BY id")]
        eq("answers 行数", len(ans_a), len(ans_b))
        bad = []
        for ra, rb in zip(ans_a, ans_b):
            for c in ("user_id", "word", "qtype", "correct", "damage"):
                if ra[c] != rb[c]:
                    bad.append((ra["id"], c, ra[c], rb[c]))
            if abs(ra["ts"] - rb["ts"]) > 3:
                bad.append((ra["id"], "ts", ra["ts"], rb["ts"]))
        check("answers 行一致(ts±3s)", not bad, str(bad[:8]))
        # schema 对比
        sch_a = {r[0]: r[1] for r in pa.execute("SELECT name, sql FROM sqlite_master WHERE type='table'")}
        sch_b = {r[0]: r[1] for r in pb.execute("SELECT name, sql FROM sqlite_master WHERE type='table'")}
        eq("schema 表集", sorted(sch_a), sorted(sch_b))
        for t in sch_a.keys() & sch_b.keys():
            ca = [(r[1], r[2]) for r in pa.execute(f"PRAGMA table_info({t})")]
            cb = [(r[1], r[2]) for r in pb.execute(f"PRAGMA table_info({t})")]
            eq(f"schema 列 {t}", ca, cb)
    else:
        print("  SKIP（未提供 --py-db/--cpp-db）")

    print(f"\n总计 {COUNT} 项检查，失败 {len(FAILS)} 项")
    if FAILS:
        print("失败项：", FAILS)
        sys.exit(1)
    print("ALL PASS")


if __name__ == "__main__":
    main()