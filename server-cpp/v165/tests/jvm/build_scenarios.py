#!/usr/bin/env python3
"""生成 meta_scenarios.json（C++ 测试与 JVM 参考共享的确定性场景输入）。"""
import json, os

LEVELS = ["normal", "hard", "hell"]
QTYPES = ["judge", "en2cn", "cn2en", "spell"]


def rec(word, state="NEW", step=0, graduated=False, stage=0, lapses=0, streak=0,
        wrong_count=0, due=0, quick_pass=False, wrong_by=None):
    wb = {}
    wb_src = wrong_by or {}
    for lv in LEVELS:
        row = {}
        src = wb_src.get(lv, {})
        for qt in QTYPES:
            row[qt] = src.get(qt, 0)
        wb[lv] = row
    return {
        "word": word, "state": state, "step": step, "graduated": graduated,
        "stage": stage, "lapses": lapses, "streak": streak,
        "wrong_count": wrong_count, "due": due, "quick_pass": quick_pass,
        "wrong_by": wb,
    }


DEFAULT = {
    "now_ms": 1700000000000,
    "theta": 1.5,
    "token": "tok_guest_001",
    "meta": {"level": 1, "xp": 0, "streak": 0, "last_day": 0, "endless_best": 0,
             "ach": [], "souls": 0, "essence": 0, "altar": {}},
    "settings": {"en2en_on": False, "review_quota": 50, "review_done_day": -1,
                 "review_done": 0, "daily_q": 40, "daily_n": 15},
    "agg": {"new_today": 3, "mastered_count": 2, "daily_questions": 10,
            "daily_correct": 7, "daily_run": 2, "best_run_correct": 12},
    "progress": [],
}

TODAY0 = 1699920000
YEST0 = TODAY0 - 86400
NOW = 1700000000000
FUTURE = NOW + 99999

cases = []

cases.append({"name": "guest", "route": "/auth/guest", "body": {}})
cases.append({"name": "bankmeta", "route": "/bank/meta", "body": {}})

cases.append({
    "name": "review_due", "route": "/review/due", "body": {},
    "settings": {"review_quota": 50, "review_done_day": 19675, "review_done": 12},
    "progress": [
        rec("apple", "LEARNING", 1, due=NOW),
        rec("run", "FAMILIAR", 3, True, 1, streak=1, due=NOW),
        rec("make", "LEARNING", 1, wrong_count=1, due=FUTURE),
        rec("go", "FAMILIAR", 3, True, 2, due=FUTURE),
    ],
})

cases.append({
    "name": "review_due_unlimited", "route": "/review/due", "body": {},
    "settings": {"review_quota": 0, "review_done_day": 19675, "review_done": 3},
    "progress": [
        rec("apple", "LEARNING", 1, due=NOW),
        rec("run", "FAMILIAR", 3, True, 1, streak=1, due=NOW),
    ],
})

cases.append({
    "name": "wrongbook", "route": "/wrongbook", "body": {},
    "progress": [
        rec("apple", "LEARNING", 1),
        rec("run", "LEARNING", 1, wrong_count=2,
            wrong_by={"hard": {"en2cn": 2}}),
        rec("make", "LEARNING", 1, wrong_count=3,
            wrong_by={"normal": {"judge": 1}, "hell": {"spell": 3}}),
        rec("go", "FAMILIAR", 3, True, 1, lapses=1, wrong_count=4,
            wrong_by={"hell": {"cn2en": 1}, "hard": {"judge": 2}}),
        rec("good", "FAMILIAR", 3, True, 0, wrong_count=1,
            wrong_by={"normal": {"spell": 1}}),
    ],
})

cases.append({
    "name": "wrongbook_review_remember", "route": "/wrongbook/review",
    "body": {"word": "apple", "remembered": True},
    "progress": [
        rec("apple", "LEARNING", 1, wrong_count=1, due=1699900000000,
            wrong_by={"normal": {"judge": 1}}),
    ],
})

cases.append({
    "name": "wrongbook_review_forget", "route": "/wrongbook/review",
    "body": {"word": "run", "remembered": False},
    "progress": [
        rec("run", "LEARNING", 1, wrong_count=2, due=1699900000000,
            wrong_by={"hard": {"en2cn": 2}}),
    ],
})

cases.append({
    "name": "wrongbook_review_new", "route": "/wrongbook/review",
    "body": {"word": "water", "remembered": False}, "progress": [],
})

cases.append({"name": "stats_daily_base", "route": "/stats/daily", "body": {}})

cases.append({
    "name": "stats_daily_invalid_goals_saint", "route": "/stats/daily", "body": {},
    "settings": {"daily_q": 3, "daily_n": 0},
    "meta": {"level": 10, "xp": 40, "streak": 30, "last_day": TODAY0,
             "endless_best": 12, "ach": ["endless10"], "souls": 25,
             "essence": 8, "altar": {"saint": 1}},
    "agg": {"new_today": 1, "mastered_count": 60, "daily_questions": 0,
            "daily_correct": 0, "daily_run": 1, "best_run_correct": 50},
})

cases.append({
    "name": "stats_daily_mid", "route": "/stats/daily", "body": {},
    "meta": {"level": 6, "xp": 90, "streak": 7, "last_day": YEST0,
             "endless_best": 4, "ach": ["streak7"], "souls": 3,
             "essence": 2, "altar": {"edge": 1}},
    "agg": {"daily_questions": 3, "daily_correct": 1},
})

cases.append({
    "name": "stats_book_cet4", "route": "/stats/book", "body": {"book": "cet4"},
    "progress": [
        rec("code", "MASTERED", 3, True, 5),
        rec("apple", "LEARNING", 1, wrong_count=1),
    ],
})

cases.append({"name": "stats_book_missing", "route": "/stats/book", "body": {}})

cases.append({
    "name": "finish_campaign", "route": "/progress/finish",
    "body": {"mode": "campaign", "layer": 2, "win": True, "max_combo": 12,
             "cards": 7, "correct": 8, "questions": 20, "wrong": 3,
             "kills": 2, "souls": 5},
    "meta": {"level": 3, "xp": 10, "streak": 0, "last_day": 0,
             "endless_best": 0, "ach": [], "souls": 5, "essence": 4, "altar": {}},
    "agg": {"mastered_count": 32},
})

cases.append({
    "name": "finish_endless", "route": "/progress/finish",
    "body": {"mode": "endless", "layer": 7, "win": False, "max_combo": 4,
             "questions": 15, "correct": 9, "wrong": 6, "kills": 1, "souls": 8},
    "meta": {"level": 2, "xp": 5, "streak": 1, "last_day": TODAY0,
             "endless_best": 3, "ach": [], "souls": 8, "essence": 0, "altar": {}},
})

cases.append({
    "name": "finish_quick", "route": "/progress/finish",
    "body": {"mode": "quick", "questions": 25, "souls": 4},
    "meta": {"level": 1, "xp": 0, "streak": 0, "last_day": 0,
             "endless_best": 0, "ach": [], "souls": 4, "essence": 1, "altar": {}},
})

cases.append({
    "name": "finish_saint", "route": "/progress/finish",
    "body": {"mode": "campaign", "layer": 1, "win": True, "max_combo": 10,
             "correct": 50, "questions": 60, "wrong": 10, "kills": 3, "souls": 10},
    "meta": {"level": 10, "xp": 110, "streak": 30, "last_day": TODAY0,
             "endless_best": 12, "ach": [], "souls": 10, "essence": 0, "altar": {}},
    "agg": {"mastered_count": 60},
})

cases.append({
    "name": "finish_streak_continue", "route": "/progress/finish",
    "body": {"mode": "campaign", "layer": 1, "win": False, "max_combo": 3,
             "questions": 8, "correct": 3, "wrong": 5, "kills": 0, "souls": 1},
    "meta": {"level": 1, "xp": 0, "streak": 2, "last_day": YEST0,
             "endless_best": 0, "ach": [], "souls": 1, "essence": 0, "altar": {}},
})

cases.append({"name": "reset", "route": "/progress/reset", "body": {}})

out = {"default": DEFAULT, "cases": cases}
here = os.path.dirname(os.path.abspath(__file__))
with open(os.path.join(here, "meta_scenarios.json"), "w", encoding="utf-8") as f:
    json.dump(out, f, ensure_ascii=False, indent=2)
print("wrote", len(cases), "cases")
