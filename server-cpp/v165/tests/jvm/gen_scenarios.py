#!/usr/bin/env python3
"""生成 /quiz/draw 与 /quiz/answer 的确定性差分场景（scenarios/*.json）。
固定 now_ms / seed；进度记录 schema 对齐契约 §3。"""
import json, os

HERE = os.path.dirname(os.path.abspath(__file__))
SC = os.path.join(HERE, "scenarios")
os.makedirs(SC, exist_ok=True)

NOW = 1700000000000
TODAY = NOW // 86400000


def meta(altar=None, souls=0, xp=0, level=1, ach=None):
    return {"level": level, "xp": xp, "streak": 0, "last_day": 0, "endless_best": 0,
            "ach": ach or [], "souls": souls, "essence": 0,
            "altar": altar or {"edge": 0, "greed": 0, "saint": 0}}


def settings(en2en=False, quota=50, done_day=-1, done=0):
    return {"en2en_on": en2en, "review_quota": quota, "review_done_day": done_day,
            "review_done": done, "daily_q": 40, "daily_n": 15}


def agg(new_today=0, mastered=0):
    return {"new_today": new_today, "mastered_count": mastered, "daily_questions": 0,
            "daily_correct": 0, "daily_run": 0, "best_run_correct": 0}


def rec(word, state="LEARNING", step=0, graduated=False, stage=0, lapses=0, streak=0,
        wrong_count=0, due=0, quick_pass=False, wrong_by=None):
    wb = {}
    for lv in ("normal", "hard", "hell"):
        wb[lv] = {qt: 0 for qt in ("judge", "en2cn", "cn2en", "spell")}
    if wrong_by:
        for lv, row in wrong_by.items():
            wb[lv].update(row)
    return {"word": word, "state": state, "step": step, "graduated": graduated, "stage": stage,
            "lapses": lapses, "streak": streak, "wrong_count": wrong_count, "due": due,
            "quick_pass": quick_pass, "wrong_by": wb}


def scenario(seed, state, calls):
    return {"seed": seed, "now_ms": NOW, "state": state, "calls": calls}


def st(progress=None, meta_=None, settings_=None, agg_=None, theta=1.5):
    return {"now_ms": NOW, "rng_state": 0, "theta": theta,
            "meta": meta_ or meta(), "progress": progress or [],
            "settings": settings_ or settings(), "agg": agg_ or agg()}


def dump(name, sc):
    with open(os.path.join(SC, name + ".json"), "w", encoding="utf-8") as f:
        json.dump(sc, f, ensure_ascii=False, indent=1)


# ── draw: 远征各层 ──
calls = [{"route": "/quiz/draw", "body": {"layer": L, "adaptive": True, "mode": "campaign"}}
         for L in range(1, 6)]
dump("draw_campaign", scenario(101, st(theta=1.5), calls))

# ── draw: 自适应开关 / 手动难度 / 词书 ──
calls = [
    {"route": "/quiz/draw", "body": {"layer": 2, "adaptive": False, "mode": "campaign"}},
    {"route": "/quiz/draw", "body": {"layer": 2, "adaptive": False, "difficulty": 2, "mode": "campaign"}},
    {"route": "/quiz/draw", "body": {"adaptive": False, "book": "cet4", "mode": "campaign"}},
    {"route": "/quiz/draw", "body": {"layer": 3, "adaptive": True, "difficulty": 1, "mode": "campaign"}},
]
dump("draw_difficulty", scenario(102, st(), calls))

# ── draw: 无尽 ──
calls = [{"route": "/quiz/draw", "body": {"layer": L, "mode": "endless"}} for L in (1, 4, 7)]
dump("draw_endless", scenario(103, st(), calls))

# ── draw: 易混敌人 ──
calls = [
    {"route": "/quiz/draw", "body": {"layer": 1, "enemy_confuse": True, "mode": "campaign"}},
    {"route": "/quiz/draw", "body": {"mode": "quick", "quick_level": "normal", "enemy_confuse": True}},
]
dump("draw_confuse", scenario(104, st(), calls))

# ── draw: force 题型覆盖 ──
calls = [{"route": "/quiz/draw", "body": {"force": qt, "mode": "campaign"}}
         for qt in ("judge", "en2cn", "cn2en", "spell")]
dump("draw_force", scenario(105, st(), calls))

# ── draw: 快刷三档 ──
calls = [{"route": "/quiz/draw", "body": {"mode": "quick", "quick_level": lv}}
         for lv in ("normal", "hard", "hell")]
dump("draw_quick", scenario(106, st(), calls))

# ── draw: 英英开关 + 毕业词（form/en2en/sense 升级门控）──
grad = rec("say", state="FAMILIAR", step=3, graduated=True, stage=1, due=NOW - 1000)
prog = [grad]
run = {"replay_gap": 0, "form_gap": 0, "en2en_gap": 0, "sense_gap": 0}
calls = [
    {"route": "/quiz/draw", "body": {"mode": "campaign", "run_state": run}},
    {"route": "/quiz/draw", "body": {"mode": "campaign", "run_state": dict(run)}},
]
dump("draw_en2en", scenario(107, st(progress=prog, settings_=settings(en2en=True)), calls))

# ── draw: 本局错词穿插（replay）──
wrong_rec = rec("be", wrong_count=2, due=NOW - 5000)
prog = [wrong_rec]
run = {"wrong": {"be": True}, "seen": {}, "wrong_times": {"be": 1}, "replay_gap": 4}
calls = [{"route": "/quiz/draw", "body": {"mode": "campaign", "run_state": run}}]
dump("draw_replay", scenario(108, st(progress=prog), calls))

# ── draw: 复习配额冻结 ──
dl = rec("have", wrong_count=0, due=NOW - 1000)
dg = rec("do", graduated=True, stage=0, due=NOW - 1000)
prog = [dl, dg]
calls = [{"route": "/quiz/draw", "body": {"mode": "campaign"}}]
dump("draw_review_capped", scenario(109, st(progress=prog,
     settings_=settings(quota=50, done_day=TODAY, done=50)), calls))

# ── answer: 各题型对错 ──
def ans(word, qtype, answer, **kw):
    b = {"word": word, "qtype": qtype, "answer": answer, "book": "",
         "time_limit": 6, "remain": 3, "combo": 0}
    b.update(kw)
    return {"route": "/quiz/answer", "body": b}

calls = [
    ans("be", "en2cn", "是, 表示", remain=5),
    ans("be", "en2cn", "乱七八糟", remain=5),
    ans("be", "cn2en", "be"),
    ans("be", "judge", "yes", shown="是, 表示"),
    ans("be", "judge", "no", shown="是, 表示"),
    ans("be", "spell", "be", time_limit=8, remain=5),
    ans("be", "form", "was", form_key="past"),
    ans("be", "form", "xyz", form_key="past"),
    ans("be", "en2en", "be"),
    ans("say", "sense", "say"),
    ans("be", "en2cn", "是, 表示", remain=1),
]
dump("answer_types", scenario(201, st(), calls))

# ── answer: 战斗结算（暴击/汲血/击杀/冠军/祭坛）──
calls = [
    ans("be", "en2cn", "是, 表示", remain=5, crit=True, combo=5, crit_mult=2.0, card_mult=1.0),
    ans("be", "en2cn", "是, 表示", remain=5, crit=False, crit_chance=0.5, combo=3),
    ans("be", "en2cn", "是, 表示", remain=5, lifesteal_pct=0.3),
    ans("be", "en2cn", "是, 表示", remain=5, kill=True, kill_kind="normal"),
    ans("be", "en2cn", "是, 表示", remain=5, kill=True, kill_kind="elite"),
    ans("be", "en2cn", "是, 表示", remain=5, kill=True, kill_kind="boss"),
    ans("be", "en2cn", "是, 表示", remain=5, kill=True, kill_kind="boss", champion=True),
    ans("be", "spell", "be", time_limit=8, remain=6, kill=True, kill_kind="boss"),
    ans("be", "en2cn", "是, 表示", remain=5, kill=True, kill_kind="boss"),
]
dump("answer_combat", scenario(202, st(meta_=meta(altar={"edge": 2, "greed": 1, "saint": 1}, souls=10)), calls))

# ── answer: XP / 成就 ──
prog = [rec("be", state="LEARNING", step=1)]
calls = [
    ans("go", "en2cn", "去, 走", remain=5),                    # 新词 +5
    ans("be", "en2cn", "是, 表示", remain=5),                 # 旧词 +2
    ans("do", "cn2en", "do", remain=5, combo=10),             # combo10
    ans("have", "en2cn", "有, 怀有", remain=5),               # master30（agg）
    ans("say", "en2cn", "错误", remain=5),                     # 答错 xp 0
]
dump("answer_xp_ach", scenario(203, st(progress=prog, agg_=agg(mastered=30)), calls))

# ── answer: 快刷调度 / 进阶队列 ──
run_fresh = {}
run_sch = {"quick_sch": {"be": [1, 0, -1, 0]}, "drawn_total": 0}
run_sch1 = {"quick_sch": {"be": [1, 1, -1, 0]}, "drawn_total": 1}
calls = [
    ans("be", "en2cn", "是, 表示", mode="quick", quick_level="normal", run_state=run_fresh),
    ans("be", "en2cn", "错误", mode="quick", quick_level="normal", run_state=dict(run_fresh)),
    ans("be", "en2cn", "是, 表示", mode="quick", quick_level="hard", run_state=dict(run_fresh)),
    ans("be", "en2cn", "是, 表示", mode="quick", quick_level="hell", run_state=dict(run_fresh)),
    ans("be", "en2cn", "是, 表示", mode="quick", quick_level="normal", run_state=run_sch),
    ans("be", "en2cn", "是, 表示", mode="quick", quick_level="normal", run_state=run_sch1),
    ans("do", "cn2en", "do", mode="quick", quick_level="normal", run_state=dict(run_fresh)),
]
dump("answer_quick", scenario(204, st(), calls))

# ── answer: 复习配额 / 错词消化 / 毕业跃迁 ──
due_rec = rec("be", state="LEARNING", step=1, due=NOW - 1000)
have_rec = rec("have", state="LEARNING", step=1, due=NOW - 1000)
say_rec = rec("say", state="LEARNING", step=1, due=NOW - 1000)
grad_ready = rec("do", state="LEARNING", step=3)
calls = [
    ans("be", "en2cn", "是, 表示", remain=5, run_state={}),  # wasDue，今日已完成 3 → 配额 +1
    ans("have", "en2cn", "有, 怀有", remain=5,
        run_state={"wrong": {"have": True}, "wrong_times": {"have": 1}}),  # 本局错词不占配额
    ans("say", "en2cn", "说, 讲", remain=5,
        run_state={"wrong": {"say": True}, "wrong_times": {"say": 1}}),  # digested
    ans("do", "spell", "do", time_limit=8, remain=6),  # step3 答对毕业
]
dump("answer_review", scenario(205, st(
    progress=[due_rec, have_rec, say_rec, grad_ready],
    settings_=settings(done_day=TODAY, done=3)), calls))

# ── answer: 未知词条 ──
calls = [ans("nonexistentwordxyz", "en2cn", "x")]
dump("answer_error", scenario(206, st(), calls))

# ── 统计场景：持续 RNG（跨调用不重播种子），大样本对齐题型分布 / 伤害均值 ──
STAT_POOL = ["be", "have", "do", "say", "go", "make", "run", "imitation", "take", "come",
             "see", "know", "get", "give", "think", "look", "want", "use", "find", "tell",
             "ask", "work", "seem", "feel", "leave", "call", "good", "new", "old", "great",
             "small", "large", "high", "long", "big", "little"]
prog = []
for i, w in enumerate(STAT_POOL[:24]):
    prog.append(rec(w, state="LEARNING", step=i % 4, due=NOW - 1000))
for j, w in enumerate(STAT_POOL[24:36]):
    prog.append(rec(w, state="FAMILIAR", graduated=True, stage=j % 6, due=NOW - 1000))
exposed = {w: True for w in STAT_POOL[12:18]}  # step3 拼写词已见过，免守卫降级
run0 = {"exposed": exposed}
N_DRAW = 240
calls = [{"route": "/quiz/draw",
          "body": {"layer": 3, "adaptive": True, "mode": "campaign", "run_state": dict(run0)}}
         for _ in range(N_DRAW)]
sd = scenario(301, st(progress=prog), calls); sd["persist_rng"] = True
dump("stat_draw", sd)

POOL = ["be", "have", "do", "say", "go", "make", "run", "imitation"]
N_ANS = 120
calls = []
for i in range(N_ANS):
    w = POOL[i % len(POOL)]
    remain = 1 + (i % 5)
    if i % 2 == 0:
        calls.append(ans(w, "cn2en", w, remain=remain, combo=i % 9, crit_chance=0.3))
    else:
        calls.append(ans(w, "en2cn", "zzz", remain=remain, combo=i % 9))
sa = scenario(302, st(), calls); sa["persist_rng"] = True
dump("stat_answer", sa)

print("scenarios written:", len(os.listdir(SC)))
