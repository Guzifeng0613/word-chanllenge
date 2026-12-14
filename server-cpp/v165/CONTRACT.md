# V16.5 C++ 移植契约（冻结版）

目标：把 Android 原生 Java 后端（V16.5，BackendRouter 17 路由）的**全部语义**移植进 C++，
经 NDK 编为 `libwdcore.so`，JNI **无状态计算核心**嵌入 APK。Java 保留 ProgressStore 持久化与全部 UI；
`BackendRouter.dispatch` 改为：组装 state JSON → 调 native → 拿 {response, mutations, rng_state} → 落库 → 返回 response。
**零数据迁移、零 UI 改动、老存档无损、零功能回退。** native 加载失败时回退原 Java 引擎（防御）。

## 1. 目录与命名
- C++ 根：`server-cpp/v165/`，命名空间 `wd165`。json 用 `nlohmann::ordered_json`（复用 `server-cpp/third_party/nlohmann/json.hpp`）。
- 共享基础（Organizer 自写，冻结）：`common.h`(JavaRandom+helpers)、`game_config.h`、`word_rec.h`、`word_bank165.h/.cpp`、`srs_engine.h/.cpp`、`state.h/.cpp`、`routes.h`、`jni_bridge.cpp`。
- 路由实现（并行 agent）：`src/routes_quiz.cpp`(A)、`src/routes_game.cpp`(B)、`src/routes_meta.cpp`(C)。
- Java：`android/app/src/main/java/com/guzifeng/worddungeon/server/NativeCore.java`；`BackendRouter.java` 加 native 委托+回退。
- 构建：`server-cpp/v165/CMakeLists.txt`（host 可执行测试 + Android SHARED 库）；gradle `externalNativeBuild`。

## 2. JNI API（NativeCore.java ↔ jni_bridge.cpp）
```
native long   nativeInit(String wordbooksJson, String confuseGroupsJson);   // 返回 handle(指针)，加载词库
native String nativeDispatch(long handle, String route, String method, String bodyJson, String stateJson);
native void   nativeRelease(long handle);
```
`nativeDispatch` 返回 JSON 字符串：`{"response":{...},"mutations":[...],"rng_state":<long>}`；
出错返回 `{"error":"<msg>"}`（Java 侧抛 RuntimeException，与原生一致）。
wordbank 在 init 时一次性传入（Java 读 assets/data/wordbooks.json + confuse-groups.json 原文）。
**C++ 核心不持有跨调用状态**：每次 dispatch 从 stateJson 重建进度/元数据/RNG；rng_state 回传由 Java 保存续用。

## 3. State JSON（Java 每次 dispatch 组装）
```jsonc
{
  "now_ms": 1700000000000,            // System.currentTimeMillis()
  "rng_state": 123456789,             // java.util.Random 内部 48-bit 种子（见 §5）
  "theta": 1.5,                       // store.getTheta()
  "meta": {                           // store.getMeta()（已含 essence/altar）
    "level":1,"xp":0,"streak":0,"last_day":0,"endless_best":0,
    "ach":[],"souls":0,"essence":0,"altar":{}
  },
  "progress": [                       // ★有序数组★ = Java loadProgress() HashMap 迭代序（见 §6）
    {"word":"apple","state":"LEARNING","step":1,"graduated":false,"stage":0,
     "lapses":0,"streak":0,"wrong_count":0,"due":1700000000000,"quick_pass":false,
     "wrong_by":{"normal":{"judge":0,"en2cn":0,"cn2en":0,"spell":0}}}
  ],
  "settings": {                       // SharedPreferences "wd_ui"
    "en2en_on":false,"review_quota":50,"review_done_day":-1,"review_done":0,
    "daily_q":40,"daily_n":15
  },
  "agg": {                            // SQL 聚合（today0Sec = now_ms/1000/86400*86400）
    "new_today":0,"mastered_count":0,"daily_questions":0,"daily_correct":0,
    "daily_run":0,"best_run_correct":0
  },
  "token": "abc..."                   // store.ensureLocalUser()（guest 用）
}
```
- `progress[].due` 单位**毫秒**（对应 DB due_ms）。`wrong_by` 三档×四题型，缺省 0。
- `meta` 不含 theta（单列）。`new_ach` 是 answer 内部瞬态，不入 state。
- review_quota/review_done 的"自然日重置"逻辑由 C++ 按 settings.review_done_day vs today 计算（与 Java reviewDone 一致）。

## 4. Result / Mutations（C++ 返回，Java 落库）
`mutations` 是有序操作数组，Java 按序调用**现有** ProgressStore 方法（包在一个事务里）：
| op | 字段 | Java 落库调用 |
|----|------|--------------|
| `upsert_rec` | word, rec{同 progress 元素}, now_sec | `store.upsertRec(word, rec, now_sec)` |
| `insert_answer` | word, qtype, correct(bool), damage(int), ts(sec) | `store.insertAnswer(...)` |
| `set_theta` | theta(double) | `store.setTheta(theta)` |
| `save_meta` | meta{level,xp,streak,last_day,endless_best,ach,souls,essence,altar} | `store.saveMeta(meta)` |
| `insert_run` | mode,win,layer,questions,correct,wrong,max_combo,kills,souls,ts | `store.insertRun(...)` |
| `reset_all` | — | `store.resetAll()` |
| `prefs_set` | review_done_day,review_done | `prefs.edit().putInt(...).apply()` |
- `save_meta` 的 meta 即 C++ 修改后的完整 meta（含 essence/altar）；Java saveMeta 已处理 extra 列。
- answer 路由 mutations 顺序须与 Java 写库顺序一致：set_theta → upsert_rec → insert_answer → prefs_set(若 wasDue&&!wrong) → save_meta。
  （Java 实际顺序：setTheta, upsertRec, insertAnswer, bumpReviewDone, saveMeta；checkAch 在 saveMeta 前改 meta。）
- `rng_state`：本次 dispatch 结束时的内部 48-bit 种子，Java 保存供下次传入。

## 5. RNG —— 精确复刻 java.util.Random（确定性关键）
`common.h` 提供 `wd165::JavaRandom`，内部 `int64_t seed`（48-bit）。**state.rng_state 即内部种子**（非构造种子）。
- `next(bits)`: `seed=(seed*0x5DEECE66DL+0xB)&((1L<<48)-1); return (int)(seed>>>(48-bits));`
- `nextInt()=next(32)`；`nextInt(bound)`：bound 为 2 幂→`(int)((bound*(long)next(31))>>31)`；否则循环 `bits=next(31);val=bits%bound;` 直到 `bits-val+(bound-1)>=0`（即拒绝溢出，与 Java 一致：`while(bits-val+(bound-1)<0)`）。
- `nextLong()=((long)next(32)<<32)+next(32)`；`nextDouble()=(((long)next(26)<<27)+next(27))*0x1.0p-53`；`nextBoolean()=next(1)!=0`；`nextGaussian()` 极坐标法（带 haveNextNextGaussian 缓存）。
- `shuffle(vec)`＝`Collections.shuffle(list,rnd)`：`for i=n-1..1: swap(i, nextInt(i+1))`。
- 构造种子换算（仅测试用）：内部种子 = `(ctorSeed ^ 0x5DEECE66D) & ((1<<48)-1)`。
- 所有引擎随机消费顺序必须与 Java 逐行一致（同一 JavaRandom 实例贯穿一次 dispatch）。
- Java 侧：NativeCore 维护 `long rngState`（初值 `new java.util.Random().nextLong()` 再换算内部种子，或直接传内部种子）；dispatch 前传 rngState，dispatch 后用 result.rng_state 更新。JNI 模式下 WordBank.rnd 不参与（C++ 自持 RNG）。

## 6. 迭代顺序确定性（★重要★）
Java `HashMap<String,WordRec>` 迭代序 ≠ C++ map 序。解决：**Java 把 loadProgress() 按其 HashMap 迭代序序列化为有序数组**传入；
C++ `State.progress` 用 `std::vector<std::pair<std::string,WordRec>>` **保持该数组顺序**迭代（另建 unordered_map 供 O(1) 查找）。
凡 Java 遍历 progress 产生的有序输出（dueLearning/dueGraduated 列表、wrongBook 行、draw 候选）C++ 按同序遍历→逐位一致。
- `WordBank.words` 是 ArrayList（JSON 数组序）→ C++ vector 同序。`groups` ArrayList 同序。`formPools` 按 key 查找（序无关）。
- wrongBook 排序：grade desc, wrongCount desc，**stable_sort**（ ties 保持 progress 数组序，与 Java TimSort 稳定排序一致）。
- JSONObject 键序无关（org.json 内部 HashMap）；响应比对按 JSON 值语义，JSONArray 顺序敏感。
- 单次 dispatch 内若 C++ 向 progress 增键（answer 的 progress.put），其后不得再依赖遍历序（Java answer 在 put 后不再遍历 progress）。

## 7. 路由清单与归属（17 路由，全部 Java 语义）
- **A（routes_quiz.cpp）**：`/quiz/draw`、`/quiz/answer`。引擎：QuizEngine、QuickEngine、Quiz、RunState、DamageCalc（agent 自读自移植）。
  含 answer 的 XP/成就/meta 逻辑（addXp/checkAch/graduateQuick/V15.7 quickSch/V12.7.14 advQueue/V16.2 复习配额）。
- **B（routes_game.cpp）**：`/enemy/spawn`、`/card/draw`、`/shop/buy`、`/shop/souls`、`/altar/upgrade`、`/reward/xp`。引擎：EnemyModel、CardCatalog（agent 自读自移植）。
- **C（routes_meta.cpp）**：`/auth/guest`、`/bank/meta`、`/review/due`、`/wrongbook`、`/wrongbook/review`、`/stats/daily`、`/stats/book`、`/progress/finish`、`/progress/reset`。主要用共享 SrsEngine/GameConfig + state.agg/meta。
- 共享基础（Organizer 冻结，agent 不得改）：JavaRandom、GameConfig、WordBank165、WordRec、SrsEngine、State/Result、routes.h 注册表、JNI、Java 适配。
- 每路由签名：`wd165::Result route_xxx(const wd165::State& st, const wd165::json& body);`（body 为请求 JSON，GET 传 {}）。
  注册表 `routes.h` 提供 `Result dispatch(const State&, const std::string& route, const std::string& method, const json& body)` 按路由名分发。

## 8. 数值/舍入约定
- Java `Math.round(double)`＝floor(x+0.5)（半数向上，**非**银行家）；`Math.round(float)` 同理。C++ 用 `java_round(double)=std::floor(x+0.5)`（注意负数：Java Math.round(-0.5)=0，floor(-0.5+0.5)=0 ✓；floor(x+0.5) 对负半数与 Java 一致）。
  ⚠ 与第一阶段 server-cpp 的 py_round（银行家）**不同**！V16.5 一律用 java_round。
- `(int)` 强转＝向零截断（C++ static_cast<int> 同）。
- theta 更新 `Math.round(theta*1000.0)/1000.0`；accuracy/pct `Math.round(x*1000.0)/10.0`。
- 浮点比较测试用 1e-9 容差；整数/布尔/字符串精确相等。
- 时间：now_ms 由 state 传入；nowSec=now_ms/1000；today0Sec=nowSec/86400*86400；today0Ms=now_ms/86400000*86400000（review 配额按 UTC 天）。

## 9. 验收（Java↔C++ 逐路由差分）
- **JVM 引擎差分**（模块 agent 自测，快）：引擎类除 WordBank 外纯 Java（org.json+java.util）。用 JDK17 + org.json jar + 最小 android stub（Context/AssetManager→FileInputStream）编译真实引擎，固定 seed/now，跑场景 dump JSON；C++ 同场景 dump；逐字段 diff（JSONArray 序敏感，JSONObject 值语义，due/wrongBook 列表按 §6 同序）。
- **整路由差分**（验收 agent，权威）：emulator instrumentation（androidTest）真实 BackendRouter+ProgressStore vs NativeCore，同 state 同 seed，比对 response + 落库后 DB 行。或 JVM router harness（stub SharedPreferences + 内存 store）。
- 通过标准：17 路由确定性场景逐字段一致 + 随机场景大样本统计一致 + DB 行级一致；APK 模拟器安装运行冒烟可玩、无崩溃。

## 10. 构建
- host 测试：`server-cpp/v165/CMakeLists.txt` 编 test 可执行（链接共享 src + 各 routes src）。
- Android：CMake 编 `libwdcore.so`（arm64-v8a + x86_64），gradle `android.externalNativeBuild.cmake` 指向该 CMakeLists；`ndk.dir`/`ANDROID_NDK` = toolchain ndk/29.0.13113456；minSdk 22。
- JDK17=/home/user/toolchain/jdk-17.0.20.1+1；SDK=/home/user/toolchain/android-sdk；Gradle 9.9.1 缓存二进制；AGP 9.5.3。
- org.json jar（JVM 差分用）：从 maven central 下载 org.json:json:20240303（网络直连可用）。