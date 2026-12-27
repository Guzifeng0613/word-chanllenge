## V16.6 · 首页下拉查词与战斗动效（2026-12-27）

- 在首页顶部下拉，或点放大镜，即可离线查词。查询支持英文单词和字母片段，结果按精确、前缀、包含排列。关闭详情会保留输入和列表位置，查词不会写入学习记录。
- 选对答案时，光刃从点按位置沿弧线飞向敌人。斩击、碎片、受击动作、伤害和血条同步出现。连击会改变光轨和爆发效果，快刷时光轨指向连击槽。
- 换题时题目与选项依次就位，首帧即可作答。释义默认停留 1 秒，可点按跳过，或在「设置 → 体验」调到 0.5～3 秒。开启「减少动态效果」可直接查看结果。
- 选卡和刷新会翻开卡面并点亮稀有奖励。结算页隐藏空的词组，展开「本局收获」可看精华、词魂、打卡和经验。
- 独立包名沿用 `com.guzifeng.worddungeon.macui`，版本号为 118。可直接覆盖安装 [16.5 独立版](https://github.com/Guzifeng0613/word-chanllenge/releases/tag/v16.5-mac-ui)，请保留原应用与本地进度。

## V16.5 · 释义弹窗文字改为纯白（2026-11-06）
- 反馈：结算页点击词弹出的释义框（深色卡片+金色边框），单词标题原用琥珀金（#FFD54F），在深蓝卡片上对比不足、不好读。
- 调整：showWordDialog 的标题与正文统一改为纯白（0xFFFFFFFF），深色背景下清晰可读；卡片底、金色边框、无关闭按钮、点空白关闭等既有样式不变。
- 影响面：仅 ResultView.showWordDialog 两处颜色常量，无功能与数据改动。
- 验证方式：云主机无 KVM，compileReleaseJavaWithJavac 通过 + assembleRelease/assembleDebug 构建 + aapt 核验双 APK 版本一致；真机截图为权威验收依据。
- 版本号 versionCode 117 / versionName 16.5。

## V16.4 · 词库标签补全：词性全量补齐（2026-11-05）
- 目标：对单词做好长期记忆从「标签标注」入手，补全词库 8920 词中缺失的数据标签；用可靠、可复核的规则补齐，不编造、不覆盖已有正确标签，不改变功能与公共口径。
- 根因：词性 p 由构建脚本 first_pos() 从中文翻译首段用正则 `^[a-z]{1,4}\.` 提取，三类词漏标——① 前缀超 4 字符（interj. 为 7 字母）；② 首段以「[计]」开头；③ 首段为纯中文。
- 词性补全（702 个，零空词性）：在 build_vocab.py 新增 infer_pos()，按可靠性排序补全——
  1. 翻译首段 interj. → int.（13 个感叹词，如 oh/hey/hello/wow）；
  2. 英英释义首段 WordNet 词性标记（n/v/a/s/r，其中 a/s→adj.、r→adv.）：526 个；
  3. 全大写缩写（正则 `[A-Z0-9-]+`）→ abbr.（96 个，如 SID/ANSI/IBM）；
  4. 首字母大写专有名词 → n.（24 个，如 Gordon/Hitachi/Ferrari）；
  5. 无英英标记的小写普通词手工判定（5 adj./3 v.，其余 35 个归 n.）。
- 连带正向变化：补词性后 parse_exchange 可正常解析，193 个词新增正确词形 x（直接来自 ECDICT exchange 并经严格过滤，如 CPU→plural:cpus、download→完整动词变形）；3 个词的英英 d2 由残句改善为完整名词定义（modus/cut-off/SOC）。
- 柯林斯星级边界（不强行补）：2040 个无 c 的词在 ECDICT 源中本就无真实 collins 标注，62% 为 CS 专业术语（不在柯林斯常用词覆盖范围）；实测各星级与词频 frq 档位严重重叠，无法用单一词频阈值可靠映射到具体星级，强行补会产生大量误判，故保持缺失、不编造。难度 t 已由 frq 词频兜底，功能不缺难度信息。唯一同形特例 ML（源 collins=1 指「法学硕士」等无关义项，词库 ML 为「机器学习」）不继承，保持无 c。
- 影响面：仅 wordbooks.json 一个数据文件，702 个词条变化；原有词性零改动、无重复词条，全字段必填项零缺失、合法值校验通过；无 Java 代码改动。
- 验证方式：云主机无 KVM，构建管线可复现性核对（原始脚本输出与基线 0 差异）+ 补全映射逐条一致 + assembleRelease/assembleDebug 构建 + aapt 核验双 APK 版本一致；真机截图为权威验收依据。
- 版本号 versionCode 116 / versionName 16.4。

## V16.3 · 死代码清理（2026-11-05）
- 目标：在 V15.5 之后对全项目 33 个 Java 文件再做一次静态扫描，清理经逐项引用链确认的死代码，不改变任何功能、对外行为与公共口径。
- 清理内容（7 个文件）：
  1. 未使用 import：MainActivity 的 android.content.Intent / android.net.Uri；ProgressStore 的 java.util.HashSet / java.util.Set；HomeView 的 android.widget.ScrollView；WrongbookView 的 android.graphics.Typeface；
  2. 死字段：MainActivity 的 public static instance（含 onCreate 赋值，全局无读取）；GameConfig 的 SPARK_NAMES（火花实际只显示「🔥 N 天」与样式，名称数组无引用）；BattleView 的 playerName、ResultView 的 bestTxt（声明后从未赋值/读取）；
  3. 死局部变量：BattleView 拼写格子的 ft、选项构建的 rowIdx 与 optNo（声明后均未被使用）。
- 复核排除（非死代码，保留）：AmbientBackground.getOpacity（extends Drawable 的抽象方法实现）、ProgressStore.onUpgrade（extends SQLiteOpenHelper 的抽象方法实现），均为框架回调；33 个顶层类全部有外部引用，无废弃类。
- 验证方式：云主机无 KVM，清理后复扫脚本零候选 + compileReleaseJavaWithJavac 通过 + assembleRelease/assembleDebug 构建 + aapt 核验双 APK 版本一致；真机截图为权威验收依据。
- 版本号 versionCode 115 / versionName 16.3。

## V16.2 · 今日复习节奏：待复习入口 + 每日配额与到期平滑（2026-11-05）
- 背景：单词复习方向优化，先解决两个玩家可感知痛点——① 复习「隐形」，玩家不知道今天该复习什么、还剩多少；② 断档后「到期堰塞湖」，到期词无配额、堆积集中爆发，劝退回归玩家。
- 方向 1（主页今日复习入口与进度）：
  1. 主页 banner 内原「今日复习建议」行升级为带配额进度的展示，消费 /review/due 新增的 review_quota / review_done 字段；
  2. 有限配额时显示「📖 今日复习 已完成/配额 · 到期 N 词」，达配额显示「今日复习已满 · 剩余 N 词顺延明日」，不限制时显示「今日复习 X · 到期 N 词」，无到期保持「✨ 暂无到期复习，去学新词吧」；点击行为不变（进错词本/战斗）。
- 方向 2（每日复习配额封顶 + 到期平滑）：
  1. 新增 GameConfig.REVIEW_QUOTA_DEFAULT=50；每日复习配额持久化 wd_ui/review_quota，当日已完成计数 review_done + 对应 UTC 自然日 review_done_day，跨天自动重置；
  2. QuizEngine.DrawArgs 增加 reviewQuota/reviewDone；达配额（done≥quota）时冻结全部历史到期词（frozenDue），到期队列、学习中推进、最终兜底三条选词路径统一排除，当天不再抽历史到期词；
  3. 被冻结词不修改 WordRec.due，SM-2 数据完整保留，次日配额恢复后自然仍到期、继续抽取，实现平滑顺延，不破坏记忆科学调度；
  4. SettingsView 新增「每日复习配额」卡片，四档单选：不限(0)/30/50(默认)/80。
- 口径边界：配额仅作用于远征/无尽的「历史到期词」；新词（oldRec==null）、本局错词穿插巩固（WRONG_REVIEW_GAP）、快刷（独立 QuickEngine 状态机）均不占配额，学习闭环不受影响。
- 验证方式：云主机无 KVM，代码级核查 + compileReleaseJavaWithJavac 通过 + assembleRelease/assembleDebug 构建 + aapt 核验双 APK 版本一致；真机截图为权威验收依据。
- 版本号 versionCode 114 / versionName 16.2。

## V16.1 · 答题反馈时长改为滑块无极调整（2026-11-04）
- 需求：把 V16.0 的四档固定按钮（0.5/1/2/3 秒）改为 0.5–3 秒之间可连续拖动的无极调整。
- 实现：
  1. SettingsView「答题反馈时长」卡片改用原生 SeekBar，progress 0–2500 对应 500–3000ms（1ms 步进，真正无极），实时显示当前时长（一位小数秒），滑块与圆点按青色主题着色，两端标注 0.5秒 / 3秒；
  2. 持久化仍用 wd_ui/feedback_hold_ms，拖动即保存；
  3. BattleView feedbackHoldMs() 的合法区间兜底由 300–8000 收紧为 500–3000，与滑块范围一致；
  4. 反馈框停留与切题同步逻辑不变，任意无极值都真实生效。
- 验证方式：云主机无 KVM，代码级核查 + compileReleaseJavaWithJavac 通过 + assembleRelease/assembleDebug 构建 + aapt 核验双 APK 版本一致；真机截图为权威验收依据。
- 版本号 versionCode 113 / versionName 16.1。

## V16.0 · 新增答题反馈时长自定义（2026-11-04）
- 需求：设置页新增一条，让答对/答错后屏幕中央「✓答对/✗答错」反馈框的显示时间可自定义，并确保真实生效。
- 实现：
  1. SettingsView 新增「答题反馈时长」卡片，四档单选：0.5 秒 / 1 秒（默认）/ 2 秒 / 3 秒，持久化到 wd_ui/feedback_hold_ms；
  2. BattleView 新增 feedbackHoldMs() 读取该值（含 300–8000ms 合法区间兜底，异常回退 1000ms）；
  3. 三处 showAnswerResult（答对、拼写答错、选项答错）的停留时长全部改用 feedbackHoldMs()，不再硬编码 600/800ms；
  4. 切题同步：答对（远征/无尽 impactEnemy、快刷）、答错 pauseThenNext、死亡结算及各异常兜底的切题延时均跟随自定义时长，保证反馈框停留多久就多久切题、不会被提前切题打断；需要读释义的 meanHold 场景用 max(1450, 自定义时长) 自动延长。
- 验证方式：云主机无 KVM，代码级核查 + compileReleaseJavaWithJavac 通过 + assembleRelease/assembleDebug 构建 + aapt 核验双 APK 版本一致；真机截图为权威验收依据。
- 版本号 versionCode 112 / versionName 16.0。

## V15.9 · 全量代码审查 6 项中等问题修复（2026-11-02）
- 背景：对全部 35 个 Java 文件（约 1.38 万行）做全量代码审查，结论为无严重级问题、可发布；本轮修复其中 6 项中等问题（M4/M5 同根因），47 项轻微问题另议。
- M1（数据正确性，真实可达）快刷普通模式新词调度状态机被绕过：
  - 根因：V15.7 调度块仅在「到期重投抽出」（sc[2]==-1）那一次答题才更新连对/曾错状态；一个词答对后进入进阶队列，可能在重投等待窗口内被路径 1（进阶队列）或路径 3（全池）提前抽出，此时 sc[2]≠-1，整段状态更新被跳过，实际答错的词仍可能走「干净 2 对」毕业通道。
  - 修复：新增 isScheduled 判断（quickSch 中该词 sc[2]>0 即重投等待中）；路径 1 改为遍历队列、跳过调度词挑可用进阶词（不再无脑取队头）；路径 3 全池抽词排除调度词，空池兜底也优先非调度词、仅当全不可用才放行调度词防崩。调度词此后只从路径 0 到期出现，状态机闭合，BackendRouter 现有 sc[2]==-1 逻辑无需改动。
- M2（用户可见数值）无尽 Boss 数值硬编码：spawn 已按层数轮换 Boss 模板，但 HP/ATK 仍写死 boss.get(0)，致 boss2/3 模板标注的数值不生效；改为使用当前轮换模板 t 的 hp/atk。
- M3（边界）BattleView 生成敌人时 tpl 未判空：缺 tpl 键会 NPE 中断后续入场流程；新增 tplObj/tplId 判空、缺省回退默认图标，与同文件已有判空口径一致。
- M4（用户可见）商店购买失败不回滚：点击先本地扣减并立即置灰按钮，后端异步失败时只提示、不回滚，致余额错减、按钮永久置灰；改为点击只临时禁用防连点，新增结果回调，后端成功才扣减并置灰，失败恢复按钮、余额不变、可重试。
- M5（用户可见，与 M4 同根因）商店刷新失败悬空：刷新先本地扣费、后端失败不回滚；同样改为回调驱动，成功才扣减（随后重建商店），失败恢复按钮、余额不变。
- M6（崩溃隐患，当前数据路径不可达）SpringView 排序比较器 Integer.parseInt 无保护：若计数位非数字会抛 NumberFormatException 中断排序；新增 parseCount 安全解析，缺字段或非数字回退 1。
- 验证方式：云主机无 KVM，代码级核查 + compileReleaseJavaWithJavac 通过 + assembleRelease/assembleDebug 构建 + aapt 核验双 APK 版本一致；真机截图为权威验收依据。
- 版本号 versionCode 111 / versionName 15.9。

## V15.8 · 修复结算页新学词窄屏挤压（2026-11-02）
- 真机反馈：普通远征五层通关，顶部「新学词」显示 10，但「本次新学的词」只看到 4 个词，数量对不上。
- 根因（代码级核查，非计数错误）：
  1. 计数本身准确——后端 is_new_word 权威判定（提交瞬间 DB 无该词记录，oldRec==null），前端有 contains 去重、startRun 整局开始才清空、五层跨层累积，数字 10 与列表数据源一致；
  2. 缺陷在 chipsRow 渲染：旧版用普通水平 LinearLayout 只平铺前 4 个词、超出加「等 N 个」标签，窄屏下 4 个 chip 已占满卡片宽度，「等 N 个」被挤压成无文字的竖条，用户无法确认其余新词。
- 修复：chipsRow 改为 HorizontalScrollView 包裹水平容器、隐藏滚动条，显示全部词且每个词保持自然宽度不被挤压，窄屏可横滑查看；chip 点击释义弹窗保留。
- 验证方式：云主机无 KVM，代码级核查 + compileReleaseJavaWithJavac 通过 + assembleRelease/assembleDebug 构建 + aapt 核验双 APK 版本一致；真机截图为权威验收依据。
- 版本号 versionCode 110 / versionName 15.8。

## V15.7 · 快刷普通模式新词调度规则（2026-11-01）
- 按需求重做快刷普通模式「新词→熟词」闭环（hard/hell 不受影响）：
  1. 无拼写题：普通模式任何拼写题型一律转四选一（含进阶队列、毕业词复习题），拼写候选收集跳过普通档；
  2. 新词调度状态机（RunState 新增 drawnTotal 会话答题计数 + quickSch 调度表）：
     - 未毕业词首现即进调度；答错 → 5 道题后重新投入；
     - 答对 → 按连续答对数 10/15/25 道题后重投；
     - 未错过连续 2 次答对、错过过则连续 3 次答对 → 进入长期记忆（graduated，与拼写压轴毕业同口径，随后走 SM-2 长期间隔）；
     - 出现满 4 次兜底强制毕业，防无限循环（中途错/一直错路径由此收敛）；
  3. 调度重投最高优先、到期必出（绕过本局错词重现上限），题型固定四选一。
- 四路径模拟验证（编译期脚本）：未错过 2 次出现毕业；首现错 4 次出现（5/10/15 间隔）毕业；中途错 4 次上限兜底；一直错 5 题间隔 4 次上限兜底。
- 验证方式：云主机无 KVM，代码级核查 + 状态机模拟 + compileReleaseJavaWithJavac 通过 + assembleRelease/assembleDebug 构建 + aapt 核验双 APK 版本一致；真机截图为权威验收依据。
- 版本号 versionCode 109 / versionName 15.7。

## V15.6 · 释义弹窗易读化（2026-11-01）
- 按真机反馈调整结算页/错词本释义弹窗（两处 showWordDialog 同步）：
  1. 易读配色：弹窗卡片底由 CARD 提亮为 CARD2、金色边框加粗 2、标题改亮金 #FFD54F 并加大 19sp、正文改近白 #F8FAFC 并加大 16sp；
  2. 取消「关闭」按钮（删除 setNegativeButton 及其按钮配色）；
  3. 点击弹窗外部空白处关闭（setCanceledOnTouchOutside(true)，show 前设置）。
- 验证方式：云主机无 KVM，代码级核查 + compileReleaseJavaWithJavac 通过 + assembleRelease/assembleDebug 构建 + aapt 核验双 APK 版本一致；真机截图为权威验收依据。
- 版本号 versionCode 108 / versionName 15.6。

## V15.5 · 全项目信息级死代码清理（2026-11-01）
- 在三轮 35 文件检查基础上，清理经逐项 grep 核实的信息级死代码，不改变任何功能与对外行为：
  1. BackendRouter：删除无调用方的 /progress/sync 路由及 progressSync 方法；checkAch 精简为 checkAch(meta, combo)（移除 isNewWord/qtype/isCorrect 三个死参数，同步改调用点）；清理随之失效的 Iterator import；
  2. SrsEngine：删除旧记忆状态机 nextMemory/stateName（间隔字段从未被使用），新增语义明确的 advanceState(state) 只负责错词本「记住了」状态推进（NEW→LEARNING→FAMILIAR→MASTERED，到顶保持），BackendRouter 同步改调用；
  3. WordRec：删除无调用方的 toJson/fromJson 及其专用 JSON/JSONException import（持久化仍走 ProgressStore 手动列映射）；
  4. AmbientBackground：删除外层无调用的 withAlpha（Particle 内部自带同名实现；sin/clamp01 保留）；
  5. RunState：删除 markWrong 中写入默认值的冗余 seen.put；
  6. AltarView：refresh 移除结果未被消费的 /bank/meta 冗余请求与死变量，简化为直接以 /stats/daily 取数（与原实际执行路径一致）；
  7. StatsView：catch 中创建后未挂载的错误 TextView 改为 Toast「数据加载失败」，使错误真正可见；
  8. CardCatalog：更新商店价格陈旧注释（血药30/祝福35/献祭40）；
  9. WrongbookView：删除两处例行调试 Log.d（catch 内 Log.e 保留用于真机排查）；
  10. App：全局 UncaughtExceptionHandler 保存系统原 handler，写盘后链式调用，恢复系统标准崩溃终止流程。
- 纠偏：GameConfig.FOCUS_REVENGE_BONUS 并非死代码（BattleView 复仇加成在用），监督报告误判，已保留。
- 不纳入本次清理：ProgressStore Cursor try-finally（健壮性建议，改动面大、风险/收益不匹配）、RewardDrawView 文案、Ui.pulseLoop 取消接口。
- 验证方式：云主机无 KVM，代码级核查 + compileReleaseJavaWithJavac 通过 + assembleRelease/assembleDebug 构建 + aapt 核验双 APK 版本一致；真机截图为权威验收依据。
- 版本号 versionCode 107 / versionName 15.5。

## V15.4 · 第三轮全项目基座检查修复（2 项）（2026-11-01）
- 监督 agent 第三轮完成全项目剩余 20 个文件检查（35 个源文件三轮全覆盖），修复 2 项缺陷：
  1. 【中危·状态机】ProgressStore.resetAll 未清 extra 列：清空学习进度后彩蛋标记 altar.saint=1 残留，导致重新达到「等级10+连续打卡30天」时 saint_awakened 成就永久无法再次解锁。现 resetAll 同步重置该彩蛋标记（保留精华余额与已购祭坛永久祝福，符合确认框语义）；
  2. 【低-中·价格口径】ShopView 刷新商品费写死 25，无尽模式实际 rerollCost()=min(60,25+2×层) 可能更高，致按钮文案与实际扣费不符、后端失败时本地余额临时错误。现构造注入 rerollCost，文案/拦截/本地扣减统一使用权威值，并为刷新/购买按钮补 Ui.pressable。
- 同步：清空确认框文案补充「精华与祭坛永久祝福将保留」。
- 第三轮检查结论：其余 18 个文件（BackendRouter/App/GameConfig/CardCatalog/DamageCalc/EnemyModel/RunState/Quiz/WordEntry/WordRec/WordBank/MainActivity/Ui/TopToast/Sfx/HpBar/AmbientBackground/SaintAwakeningView）未发现用户可见或数据正确性缺陷，核心业务链路（SRS 状态机、七题型、经济/抽卡保底、SQL 迁移与事务、音效/振动/崩溃落盘）全部正确；仅余信息级死代码与注释。
- 验证方式：云主机无 KVM（模拟器无法开机），代码级验证 + compileReleaseJavaWithJavac 通过 + assembleRelease/assembleDebug 构建 + aapt 核验双 APK 版本一致；真机截图为权威验收依据。
- 版本号 versionCode 106 / versionName 15.4。

## V15.3 · 第二轮逐模块检查的显示口径缺陷修复（7 项）（2026-11-01）
- 监督 agent 第二轮逐模块检查（设置页/主页/泉水/成就墙/祭坛/统计看板），修复全部用户可见「显示/计算常量未跟随配置或权威源」问题：
  1. 设置页词书按钮书名重复：刷新词数行改为只写词数（书名由独立行显示）；
  2. 设置页数据卡「今日目标」不再硬编码 40/15：改读 /stats/daily 动态 questions_goal/new_words_goal/run_goal，与主页目标行同口径；
  3. 设置页词书/难度/每日目标/错词入口/清空按钮补 Ui.pressable 按压反馈；
  4. 主页考试倒计时 roundHint 不再写死每日新学 15 词：改读 /stats/daily 的 new_words_goal，跟随轻松/标准/高强度档；
  5. 泉水 HP 上限不再写死 100：SpringView 构造注入 maxHp（BattleView 传入，=100+10×体魄祝福），初始 30 HP 与每词 +2 均按真实上限 clamp，体魄玩家 HUD 不再虚差；
  6. 泉水「继续/前往商店」金色按钮补 Ui.pressable；
  7. 设置页成就墙 rebuildAch 不再本地硬编码 14 项：改引用 AchievementsView.ACH_DEFS 权威源（15 项，含「圣者觉醒」），行循环与计数分母动态化。
- 未发现缺陷模块：位置存储、战斗页布局、结算页、商店奖励、数据层 SrsEngine、出题引擎、祭坛、统计看板（核心链路全部正确）。
- 验证方式：云主机无 KVM（模拟器无法开机），代码级验证 + compileReleaseJavaWithJavac 通过 + assembleRelease/assembleDebug 构建 + aapt 核验双 APK 版本一致；真机截图为权威验收依据。
- 版本号 versionCode 105 / versionName 15.3。

## V15.2 · 逐模块检查收官的剩余待修项（3 项）（2026-11-01）
- 按监督 agent 逐模块检查（5 模块收官）发现的剩余用户可见问题修复：
  1. 设置页「震动触感 / 打击音效」开关初始态与行为一致（SettingsView audioRow def）：此前非 speak 键 def 恒 false → 开关首次显示「关」但行为默认「开」，关停需点两次；改为 speak 用 act.speak、sfx/vibrate 默认 true，与 Ui.vibrate/Sfx 行为默认对齐；
  2. 错词本词条整行可点击看释义（WrongbookView wordRow + showWordDialog）：复用结算页错词 chip 同款深色地下城风 AlertDialog（词性+当前词书释义），消除两页交互不一致；
  3. 错词复习「✓ 记住了 / ✗ 再复习 / 开始复习 / 空态去远征」按钮补 Ui.pressable 按压反馈。
- 验证方式：云主机无 KVM（模拟器无法开机），本次为代码级验证 + `compileReleaseJavaWithJavac` 编译通过；构建由 `assembleRelease/assembleDebug` 完成，aapt 核验双 APK 版本一致；真机截图是权威验收依据，待用户确认。
- 版本号 versionCode 104 / versionName 15.2。

## V15.1 · 位置编辑器监督清单修复（P1–P11）（2026-11-01）
- 按监督 agent 检查报告（P1–P13）逐项修复位置编辑器模块，全部改在 PositionEditorView.java 内、不触碰真机文件：
  - P1（中）：快刷场景隐藏整张敌卡与玩家 HUD（BattleView L702-706 GONE），弹性空间还原、答题单元垂直居中；
  - P2（中）：快刷顶栏左标题改「快速刷题」（BattleView L707，V13.38 起速刷不显示层数），远征保持「第 1 层 · 词境」——纠正 V15.0 改反的方向；
  - P3（中）：节点圆点第 1 个（对应「第 1 层」）GOLD+1.5dp 金描边，其余 CARD2；
  - P4（低中）：词性徽章改裸「v」+ORANGE+pill(BG_PILL,ORANGE)+padding 7/2（BattleView L1050-1062）；
  - P5（低中）：拼写释义字号 22→19sp（BattleView L1183-1184）；
  - P6（低）：敌卡描边 Ui.LINE→CYAN（applyEnemyGlow）；
  - P7（低）：敌人光晕改 OVAL+径向渐变 CYAN@0.22→0、半径 49dp（自带 alphaColor，与 BattleView 同逻辑）；
  - P8（低）：移除快刷「‹ 退出快刷」与「已刷 12 词」间多余 8dp spacer（L896-901 紧邻）；
  - P9（低）：答题区容器 padding 12/10→10/8（L1095）；
  - P10（低）：复习页补页级 padding 16/14/16/20（WrongbookView L39）；
  - P11（健壮性）：构造器 buildBattle(page,false) 硬编码改为按场景判断（quick 归一化一致）。
- P12/P13 为设计选择/预览式编辑器固有近似，未改（保持静态血条 0.58、整预览区参照系）。
- 验证方式：云主机无 KVM（模拟器无法开机），本次为代码级验证 + `compileReleaseJavaWithJavac` 编译通过；构建由 `assembleRelease/assembleDebug` 完成，aapt 核验双 APK 版本一致；真机截图是权威验收依据，待用户确认。
- 版本号 versionCode 103 / versionName 15.1。

## V15.0 · 走查修复：位置编辑器快刷顶栏标题与真机一致（2026-11-01）
- 对 V14.6/14.7/14.8/14.9 连续四版做全面代码级走查（PositionEditorView SceneBackground 全链路、Positions 键归一化与默认值、Ui.vibrate 开关、WrongbookView 振动、BattleView/TopToast 调用方）。
- 修复：位置编辑器快刷场景预览背景顶栏左侧此前写「快刷」，与真机不一致——真机快刷顶栏左侧仍为「第 1 层 · 词境」（16sp CYAN 加粗，BattleView topTxt），右侧才是「‹ 退出快刷 + 已刷 N 词」。已改为完全一致。
- 清理：移除 V14.6 重写后遗留的未使用 import（android.graphics.Path）。
- 走查确认无问题的部分：SceneBackground 整体等比缩放（min(W/DW,H/DH) clamp 0.2~1.5、中心 pivot、居中）、三场景布局参数与真机同 dp/字号/颜色/结构、hpBar 从左侧填充、远征/快刷弹性上下 weight 分配、Positions 键归一化全链路（编辑器 Tab/拖动/恢复默认/运行期读取均落到同一套）、默认值=用户远征调校套、V14.9 振动沿用 Ui.vibrate 且受「震动触感」开关控制。
- 验证方式：云主机无 KVM（模拟器无法开机），本次为代码级走查 + `compileReleaseJavaWithJavac` 编译通过；构建由 `assembleRelease/assembleDebug` 完成，aapt 核验双 APK 版本一致；真机截图是权威验收依据。
- 版本号 versionCode 102 / versionName 15.0。

## V14.9 · 错词复习按钮点击振动反馈（2026-11-01）
- 用户要求：错词复习页「✓ 记住了 / ✗ 再复习」按钮点击后也要有振动反馈。
- WrongbookView.reviewWord() 两个按钮统一走此处，点击即振：记住了=清脆一击 22ms（与战斗答对同款振感）、再复习=轻双段提示（30/20/40ms）。
- 振感沿用项目统一 Ui.vibrate 口径，受设置页「震动触感」开关控制（默认开）。
- 验证方式：云主机无 KVM（模拟器无法开机），本次为代码级验证 + `compileReleaseJavaWithJavac` 编译通过；构建由 `assembleRelease/assembleDebug` 完成，aapt 核验双 APK 版本一致；真机安装截图/手感是权威验收依据，待用户确认。
- 版本号 versionCode 101 / versionName 14.9。

## V14.8 · 远征/快刷公用一套提示框位置，并把用户调校套设为默认（2026-11-01）
- 用户上传远征场景 7 类提示框位置调校截图（X 均 50：伤害飘字 Y=40 / 召唤横幅 40 / 心流横幅 41 / 心流引导 41 / 答题反馈 42 / 顶部提示 7 / 退出确认框 50），要求「远征，快刷公用一套，把这个设为默认」。
- ① 存储合并：Positions.key() 把快刷场景归一化到远征键——远征/快刷从此公用同一套位置（编辑器点快刷 Tab 显示与远征相同的值、调一处两处同步生效）；错词复习保持独立一套。运行期 BattleView/TopToast 全部经 Positions.getX/getY 读取，归一化一处即全链路生效。
- ② 默认更新：defaultY 按用户真机调校套更新（40/40/41/41/42/7/50），defaultX 保持 50——「恢复本场景默认」与全新安装默认即这套；错词复习默认值不动。
- 说明：快刷此前若存过自定义位置（quick_* 旧键）不再读取，统一落到远征套。
- 验证方式：云主机无 KVM（模拟器无法开机），本次为代码级验证 + `compileReleaseJavaWithJavac` 编译通过；构建由 `assembleRelease/assembleDebug` 完成，aapt 核验双 APK 版本一致；真机安装截图是权威验收依据，待用户确认。
- 版本号 versionCode 100 / versionName 14.8。

## V14.7 · 修复 V14.6 预览背景尺寸 bug：设计画布误写 36dp（应为 432dp）（2026-11-01）
- 用户安装 V14.6 后上传位置编辑器-错词复习截图：预览区只剩「伤害飘字」提示框卡片，**错词复习背景不可见**。
- 根因：V14.6 重写 SceneBackground 时设计画布宽高误写为 `Ui.dp(c, 36f)`（=36dp 像素），而设计意图是旧代码的 `DW = 36 * px`（px = dp(12)）即 **432dp**；page 容器只有 36×44dp，整棵背景 View 树被缩到几乎不可见。
- 修复：`DW = Ui.dp(c, 432f)`；`DH` 按场景 456/528/492dp（快刷/复习/远征 = 38/44/41 × 12dp）。背景恢复为 432dp 宽设计画布、内部布局与真机一致、整体等比缩放居中。
- 验证方式：云主机无 KVM（模拟器无法开机），本次为代码级验证 + `compileReleaseJavaWithJavac` 编译通过；构建由 `assembleRelease/assembleDebug` 完成，aapt 核验双 APK 版本一致；真机安装截图是权威验收依据，待用户确认。
- 版本号 versionCode 99 / versionName 14.7。

## V14.6 · 位置编辑器预览背景「完全一样然后缩小」：View 树复刻真实布局（2026-11-01）
- 用户查看 V14.4 后上传位置编辑器-远征/快刷预览截图，指出「还是不是等比例，我要完全一样然后缩小」：预览背景虽然整体等比缩放居中，但**内部布局比例与真机不一致**（技能徽章行/敌卡/血条、题目卡、答题区、HUD 的相对位置与大小关系与真实页面不同），并否定了「设计画布手绘近似」路径。
- 核心改动：SceneBackground 从 **Canvas 手绘坐标**整体重写为 **静态 View 树复刻**——不再凭视觉估计坐标，而是用与真实页面完全相同的 dp 值、字号、颜色、卡片结构（对照 BattleView.build()/buildTopRight/renderQuiz spell 分支与 WrongbookView.renderReview 逐元素提取）搭建页面：
- ① 战斗页（远征/快刷）：顶栏（远征 5 节点圆点 9dp / 快刷「‹ 退出快刷 + 已刷 N 词」14sp）、敌人卡（48dp 光晕 + 👹 42sp + 名字 18sp + 「普通战」11sp CYAN + 警告 11sp + 红血条 6dp + 「185 / 320」12sp + 微目标行 13sp「本场答对 5 题/已达成」）、连击行（24sp 金数字 + 5 心流圆点 7dp pill 0xFF0E2238/0xFF33507A alpha 0.55）、技能徽章行（远征「⚡ 词锋/💠 贪婪/🛡 复苏」10.5sp 胶囊）、题目卡（释义 22sp + [v.] 词性徽章 12sp 右上 + 深槽计时条 6dp 金渐变 + 「13 秒」13sp 金）、答题区拼写（7 格 32dp/4dp 距/16sp + 输入框 18sp + 「✓ 确认」金渐变按钮 14sp）、玩家 HUD（🧙 26sp + 生命 13sp + 绿血条 10dp weight1 + 💠词魂 14sp 金徽章 0x33FCD34D/0x66FCD34D）。
- ② 快刷差异（与真机 buildTopRight/弹性一致）：顶栏无节点圆点、无微目标行、无技能徽章行、上下弹性 weight=1 把答题单元垂直居中。
- ③ 错词复习页：弹性上下 weight=1 + 词卡（slam [n.] 20sp + 释义 15sp + 答错 4 次 12sp ORANGE + ✓记住了/✗再复习 等分）+ 进度 13sp CYAN。
- 缩放机制保留：固定设计画布（宽 432dp × 战斗 492 / 快刷 456 / 复习 528dp），整体 `scale = min(W/DW, H/DH)`（上限 1.5、下限 0.2）等比缩放、居中显示——内部布局即真机同参数布局，缩小后观感与真机一致。
- 验证方式：云主机无 KVM（模拟器无法开机），本次为代码级验证 + `compileReleaseJavaWithJavac` 编译通过；构建由 `assembleRelease/assembleDebug` 完成，aapt2 核验双 APK 版本一致；真机安装截图是权威验收依据，待用户确认。
- 版本号 versionCode 98 / versionName 14.6。

## V14.5 · 错词本回流闭环：复习过的词重新投入正常闯关/快刷，沿 SM-2 进入长期记忆（2026-11-01）
- 用户诉求：错题本里过一遍后，这些词要重新投入正常闯关与快刷，通过正常答题逐步进入长期记忆。走查后发现链路本身存在（复习词 2 天后会到期回流远征、答对走阶梯可毕业），但有三个体验缺口：
- ① **回流太慢**：错词复习点「记住了」后 `due=+2 天`（旧状态机 nextMemory 的间隔），玩家完全感觉不到「重新投入」。现改为**立即到期**（due=now），复习完下一局远征/快刷就可能遇到。
- ② **回流后阶梯脱节**：旧逻辑只改 state/due、不动 `step`，回流答对一次又退回 LEARNING（状态跳变）。现「记住了」把 `step` 推进到 ≥2——回流后最多再答对 2 次即毕业（拼写关 → FAMILIAR → 长期间隔），随后沿 gradStep 一路到 MASTERED（长期记忆）。
- ③ **快刷侧不生效**：快刷按错误记录加权，「记住了」不清 `wrongBy` 时快刷里仍是顽固错词轰炸。现同时清 `wrongBy` 并置 `quickPass=true`——快刷把它当作「已掌握轮换词」低频出现；若快刷再答错则重新标记、继续强化，直至毕业。
- 闭环（复习「记住了」→ 离开错词本 → 远征/无尽到期池 or 快刷全池 → 正常答题 schedule 推进 → graduated → MASTERED）代码级核对闭合；「再复习」保持原逻辑（wrongCount++、LEARNING、明天再入池，继续留在错词本）。
- 验证方式：云主机无 KVM（模拟器无法开机），本次为代码级验证 + `compileReleaseJavaWithJavac` 编译通过；构建由 `assembleRelease/assembleDebug` 完成，aapt2 核验双 APK 版本一致；真机安装截图是权威验收依据，待用户确认。
- 版本号 versionCode 97 / versionName 14.5。

## V14.4 · 位置编辑器预览背景等比例缩放（2026-11-01）
- 用户回指 V14.3 的「纵向缩放 + 横向自适应」在真机上纵向压缩失真（卡片被压扁），要求**等比例**：整个战斗/快刷/错词复习背景如同一张图整体等比缩放、居中显示，布局、文字、间距与真机同比例。
- SceneBackground.drawBattle/drawReview 重写：以「真机典型画布」为设计坐标系（DW=36·px ≈ 432dp 屏宽；战斗页 DH=快刷 38·px / 远征 41·px，复习页 44·px），`scale = min(W/DW, H/DH)` 整体等比缩放（上限 1.5、下限 0.2，等比优先、宁可整体缩小不裁切），`translate(ox,oy) → scale → 绘制 → restore` 居中呈现；横向坐标全部改按设计画布布局，去掉「纵向 s 压缩 + 横向自适应」。
- **根因修复**：MainActivity POSITION_EDITOR 分支改为 `MATCH_PARENT` 加入 root——编辑器是 LinearLayout(VERTICAL)，预览区 `weight=1f` 只在 MATCH_PARENT 高度下参与剩余空间分配；此前默认 WRAP_CONTENT 导致预览区被压到只占屏上部约 1/3（截图直接观感）。与 V12.7.10 给 battle 修复的根因相同，编辑器漏了。
- 网格参考线与提示框卡片仍按预览区自身坐标系叠加（百分比定位不受缩放影响），三场景各记一套 X/Y（0-100）不变。
- 验证方式：云主机无 KVM（模拟器无法开机），本次为代码级验证 + `compileReleaseJavaWithJavac` 编译通过；构建由 `assembleRelease/assembleDebug` 完成，aapt2 核验双 APK 版本一致；真机安装截图是权威验收依据，待用户确认。
- 版本号 versionCode 96 / versionName 14.4。

## V14.3 · 五轮代码级走查迭代（2026-11-01）
- 用户要求把近几轮反馈的全部事项（拼写自动大写、结算页词魂/新学词、错词点击释义、位置编辑器真实背景）做代码级走查并迭代 5 次；五轮逐项核对后修复 4 处：
- ① 拼写兜底转小写时**保持原光标位置**（不再强制弹到末尾），避免用户在中间插入/删除字母时焦点丢失（迭代1）。
- ② 位置编辑器战斗页背景增加**纵向等比缩放**：矮预览区/小屏不再裁切玩家 HUD；敌血条宽度改为按名字文字自适应，避免挤压右侧 hp 数字；极窄屏拼写格自动收缩（迭代1）。
- ③ **字母格显示小写**（迭代2）：此前 V14.1 只把输入框转小写，字母格仍 `toUpperCase` 显示，输入过程视觉上依旧"自动大写"——现随输入显示小写；答错后揭示正确拼写仍用大写金色（既有反馈设计，保留）。
- ④ 顶部 Toast 首次弹出时**位置偏移半个卡片宽**（迭代4）：repositionBar 用未布局的 `getWidth()`（=0）折算中心偏移，现改为显式 measure 取真实宽高；结算/经济链路核对闭合（击杀词魂即时持久化、精华按局内获得折算、无重复发放），位置系统 placeByCenter/三场景映射核对无误。
- 验证方式：云主机无 KVM（模拟器无法开机），五轮均为代码级走查 + `compileReleaseJavaWithJavac` 编译通过；构建由 `assembleRelease/assembleDebug` 完成，aapt2 核验双 APK 版本一致；真机安装截图是权威验收依据，待用户确认。
- 版本号 versionCode 95 / versionName 14.3。

## V14.2 · 位置编辑器预览区真实界面背景（2026-11-01）
- 按用户要求，位置编辑器的预览区不再只是网格示意：改为绘制**真实界面背景**——远征/快刷场景显示完整战斗页布局（敌区卡：敌人+血条+微目标、连击行、技能徽章行、题目卡+计时条、拼写答题区+输入框、玩家 HUD 生命/词魂），错词复习场景显示复习答题页布局（居中词卡+记住了/再复习+进度）。
- 背景用与真实页面完全相同的色板/圆角/布局结构静态绘制（实时战斗页依赖网络出题与计时，无法在编辑器中嵌入运行实例），网格参考线淡化为辅助线叠加其上。
- 提示框卡片仍以正中心为标点，可在真实背景下拖动或由底部 +/- 数值微调（X/Y 0-100），三场景各记一套。
- 版本号 versionCode 94 / versionName 14.2。

## V14.1 · 拼写小写兜底 + 结算页数据修复 + 错词释义弹窗（2026-11-01）
- 修复拼写题输入仍显示自动大写：除原有 InputFilter 外，新增后置强制小写——无论输入法是否绕过过滤器，输入框与字母格内容统一转小写（保光标在末尾），提交时也兜底转小写。判答本身大小写无关，不受影响。
- 修复结算页「词魂 0」：根因是击杀词魂只进答题响应、从未写回持久存档，而结算页却读持久余额（恒 0）。现击杀词魂即时写入持久 DB；结算页「本局收获」改为显示**本局获得量**（击杀奖励 + 心流奖励累计），带「+」号。
- 修复结算页「新学词 0」：根因是前端用 `state=="NEW"` 判新词，而 SrsEngine 新词状态实为 `LEARNING`，条件永不成立。现后端答题权威返回 `is_new_word`（首次遇见该词即为新），前端收集移到提交公共位置，答对/答错第一次见的词都计入「本次新学的词」。
- 结算页词 chip 点击弹出正确释义：新增深色地下城风提示框，显示单词 + 词性 + 正确释义（新学词与错词均可点击查看）。
- 版本号 versionCode 93 / versionName 14.1。

## V14.0 · 提示框位置自定义系统（2026-11-01）
- 新增设置项「提示框位置自定义」，进入可视化编辑器：可切换 3 个场景（远征 / 快刷 / 错词复习）与 7 类提示框（伤害飘字、召唤横幅、心流横幅、心流引导、答题反馈、顶部提示、退出确认框）。
- 定位口径：以每个提示框的**正中心**为标点，用相对屏幕的百分比记录，横向 X、纵向 Y 均为 0–100；**三个场景各记一套**，互不影响。
- 两种调节方式：在预览区直接拖动提示框（卡片中心有金色十字标点，背景带 25/50/75 网格参考线），或用底部「−/＋」按数值微调；拖动与数值实时双向联动，改动即时写入 SharedPreferences（wd_positions）。提供「恢复本场景默认」。
- 实际应用：BattleView 新增 placeByCenter 通用方法（Gravity.TOP|LEFT + 按视图自身宽高折算 margin，使中心对齐目标点），6 个战斗浮层全部接入；伤害飘字由原来的跟随敌人改为按配置中心定位；退出确认框按配置 x/y 定位窗口；TopToast 改为 WRAP_CONTENT 并按当前所在场景（错词本页=review，战斗页按 mode）定位。
- 默认值对齐各提示框历史位置（水平居中、纵向保持原 y），升级后不改变现有观感。
- 版本号 versionCode 92 / versionName 14.0。

## V13.41 · 错词复习卡片垂直居中（2026-11-01）
- 错词本逐词复习页（√记住了/✗再复习）：原卡片贴在屏幕顶部、下方大片空白，现于复习卡片上下各加一个等权（weight=1）弹性 View，把「卡片+进度（N/总数·记住几个）」整体推到屏幕垂直居中。
- 依赖 ScrollView 的 fillViewport：内容比视口矮时 body 被拉伸到全屏高度，weight 弹性空间才参与分配；内容超高时仍可正常滚动，不影响长列表。
- 仅改复习模式 renderReview，错词列表页 buildList 与其他页面不受影响。
- 版本号 versionCode 91 / versionName 13.41。

## V13.40 · 移除题型阶梯行 + 修复拼写题判错（2026-11-01）
- 移除题目卡内「识/认/选/拼」阶梯行（LadderView）：该阶梯仅展示、无实际交互作用，用户反馈"没有用上"。删除字段、构建/addView、两处 setData 调用及仅服务于它的 step/graduated/stage 局部变量，并删除 LadderView 内部类；题目卡更简洁，倒计时条位置不变。
- 修复拼写题拼对也判错：根因是首字母格子锁定、玩家只输入剩余字母，但 submitSpell 未把锁定首字母补回，导致 "ffend" 与完整答案 "offend" 比较判错；且输入与格子错位。改为玩家输入完整单词——全部格子初始为空、按完整输入逐格同步，hint 改为"输入完整英文拼写，共 N 个字母（自动小写）"。
- 自动大写双重兜底：inputType 不含任何 CAP 变体；letterLowerFilter 对第三方键盘（如 DURGOD）输入的大写字母强制转小写、非字母丢弃；后端判答统一 trim+toLowerCase 忽略大小写，拼对即判对。
- 答错红抖/揭晓正确答案、答对逐格点亮逻辑按完整单词工作，无需改动。
- 版本号 versionCode 90 / versionName 13.40。

## V13.39 · 速刷答题区居中 + 退出确认对话框地下城风化（2026-10-31）
- 速刷答题区垂直居中：quick 模式下在连击行上方/答题区下方各加一个 weight 弹性空间，把「连击行+题目卡+答题区」整体推到屏幕垂直居中，消除下方大片空白（真机截图：题目 y≈180、选项 y≈330，下方 2000+px 空白）。
- 远征/无尽布局不受影响（弹性空间仅 quick 模式 VISIBLE）。
- 退出确认框优化：系统 AlertDialog 替换为自绘地下城风对话框——屏幕垂直居中、金色发光标题、金橙渐变分隔线、深色圆角卡片（0xFF0F1B30 + 金描边）、实色双按钮（继续刷=深底青字 / 退出=金底深字、带按压反馈）、半透明遮罩 dim 0.55；快刷/无尽/远征三模式统一复用。
- 版本号 versionCode 89 / versionName 13.39。

## V13.38 · 4 项修复（2026-10-31）
- 答题卡居中：headRow 改 FrameLayout，单词全宽居中，词性/复习标签右上角 overlay 不挤占。
- 速刷出题规则：双池 90% 高频词(freqScore≥0.5)/10% 全池；新词固定四选一；judge 90% 转四选一；spell 按档门槛控制。
- judge 干扰项相近候选：同词性+长度差≤2+词频对数差≤1 的词中取释义，不足时放宽为同词性任意。
- 速刷左上角标题：进入速刷显示"快速刷题"，不再显示层数。
- versionCode 88 / versionName 13.38。

## V13.37 · 3 张技能卡卡面文案校正（2026-10-31）
- 稳扎稳打：改为"获得时立即恢复 5 点生命"（匹配 healAdd(5) 实现）。
- 连击闪电：改为"造成的伤害固定 +15%"（匹配 bonusDamageMult=1.15 实现）。
- 默写强化：改为"造成的伤害 +20%"（匹配 bonusDamageMult=1.2 实现）。
- 零逻辑改动、零数值改动；其余 22 张卡不动。
- versionCode 87 / versionName 13.37。

## V13.36 · 用户真机反馈 4 项修复（2026-10-31）
- 结算页错词/新词 chips：超 4 个只完整显示前 4 个，后接"等 N 个错词/个"计数 pill，不再 ellipsize 截断单词。
- 无尽失败副标题精简："深渊吞噬了远征，但错词已为你保留。"（原长句"深渊终将吞噬所有词灵使…"）。
- 双刃剑 warnTxt 展示同步：renderEnemy 与 applyCard 买到双刃剑后，显示值含 ×1.2（纯展示，hitPlayer 结算逻辑不变）。
- 题型阶梯标签：cn2en 四选一由"写"改"选"（识/认/选/拼），消除"写=拼写"误导。
- 已核查但本轮不动：连击闪电×1.15、默写强化×1.2、稳扎稳打 healAdd(5) 与卡面文案有偏差，按"结算口径不变"约束保留。
- en2en 长释义截断根因继续记录，本轮不修。
- versionCode 86 / versionName 13.36。

## V13.35 · 整体回归+性能验证（无功能改动，2026-10-31）
- 回归冒烟覆盖：主页/设置/错词本/战斗/结算/商店/成就/祭坛/小屏抽测，各页正常进入、核心流程无崩溃。
- 性能：TOTAL PSS 约 70MB 合理；98% janky 是无 KVM 软件渲染（swiftshader）必然结果，不代表真机；AmbientBackground 已做 shader/画笔缓存零每帧分配、onDetached 正确 stop。
- 未发现在不改变行为下可处理的真实瓶颈；本轮为 10 轮聚焦迭代（V13.26→13.35）收尾。
- en2en 长释义截断根因继续记录，本轮不修。
- versionCode 85 / versionName 13.35。

## V13.34 · 主页复习建议行可点击（2026-10-31）
- 主页"今日复习建议"行补 Ui.pressable 按压反馈并可点击：有到期复习点击进错词本（WRONGBOOK）、无到期"去学新词吧"点击进战斗（BATTLE）、异常隐藏无残留。
- 缩短"看到建议→开始复习"路径；不改 /review/due 数据、可见性规则与文案。
- en2en 长释义截断根因继续记录，本轮不修。
- versionCode 84 / versionName 13.34。

## V13.33 · 设置页词书卡窄屏横滑（2026-10-31）
- 窄屏（screenWidthDp≤340，如 320x480@160）词书卡改为横向滚动+固定 80dp 宽按钮，修复"高考"竖排、词数截断、下排裁切。
- 常规档（>340dp）保留上3下2等宽布局不变；点击切词书行为不变。
- en2en 长释义截断根因继续记录，本轮不修。
- versionCode 83 / versionName 13.33。

## V13.32 · 设置项标题按压反馈（2026-10-31）
- 设置页 11 个带 ⓘ 的说明标题（tipTitle）补 Ui.pressable 按压缩放反馈，让用户可知标题可点击查看说明。
- 点击仍弹原 Toast，不改变任何开关/选择项实际行为与持久化。
- en2en 长释义截断根因继续记录，本轮不修。
- versionCode 82 / versionName 13.32。

## V13.31 · 连击心流引导提示（2026-10-31）
- 战斗页首次达到 3 连击时，在顶部独立 overlay 卡片提示："💫 再连 2 击进入心流，额外获得词魂"，停留约 2.2s 淡出，整场只弹一次，新局重置。
- 实测发现：若复用答对飘字 feedbackLayer，该提示会在同一帧内被紧随其后的伤害数字 setText 覆盖、用户实际看不到；故改用仿照 flowBanner 的独立 overlay（WRAP_CONTENT、平时 GONE、不增页高不挤题目卡），不与伤害飘字冲突。
- 纯文案引导，连击计数/心流触发/词魂结算逻辑一字未动。
- en2en 长释义截断根因继续记录，本轮不修。
- versionCode 81 / versionName 13.31。

## V13.30 · 结算页信息分层+本局收获卡（2026-10-31）
- 结算页加"战斗表现"小标题；新增金色描边"本局收获"卡：本局精华+N、词魂、连续打卡天数（从 /progress/finish 响应异步填充）。
- 奖励数据之前完全没在结算页展示；现在与战斗表现 2×2 分开，层级清晰。
- 不改后端、不改 XP/词魂入库逻辑。
- versionCode 80 / versionName 13.30。

## V13.29 · 技能卡徽章聚合+横向滚动（2026-10-30）
- 战斗 HUD 技能卡徽章按 id 聚合（同名即同 id 合并），多张同名显示"×N"角标；稀有度色取首次出现卡。
- 徽章行包进 HorizontalScrollView（禁滚动条），多徽章时横向滚动，不再竖排/与题目卡重叠。
- 效果结算逻辑一字未动；新局清空聚合结构。
- en2en 长释义换行后选项被挤出屏幕、战斗页无 ScrollView 的根因继续记录，本轮不修。
- versionCode 79 / versionName 13.29。

## V13.28 · 错词本空态补 CTA（2026-10-30）
- 错词本空态（words.length()==0）原来只有"没有错词，继续远征！"文案卡，无任何可点击入口；补金色渐变"⚔ 去远征"按钮（与主页"开始远征"同入口：act.mode=campaign → Screen.BATTLE）。
- 有数据分支布局一字未动；主页/成就墙空态已完整，不动。
- en2en 长释义换行后选项被挤出屏幕、战斗页无 ScrollView 的根因继续记录（本轮明确不修截断）。
- versionCode 78 / versionName 13.28。

## V13.27 · 拼写输入 InputFilter（2026-10-30）
- 拼写题输入框加 InputFilter：仅允许 a-z/A-Z 英文字母，大写自动转小写；数字/空格/标点/中文一律丢弃；长度限词长。
- 普通 QWERTY 键盘（TYPE_CLASS_TEXT|NO_SUGGESTIONS）保持不变；判定逻辑不动。
- versionCode 77 / versionName 13.27。

## V13.26 · 双刃剑受击惩罚补全（2026-10-30）
- 双刃剑卡（doubleedged）：之前只实现 bonusDamageMult=×1.3（伤害增益），卡面承诺的"受到伤害+20%"未实现。
- 修复：hitPlayer 入口处若持有双刃剑，atk = round(atk × 1.2)，先放大再扣盾，与卡面一致；新局开始重置 doubleedged=false。
- versionCode 76 / versionName 13.26。

## V13.25 · 拼写键盘/英英时限/技能卡修复（2026-10-30）
- 拼写题输入框：从 VISIBLE_PASSWORD 密码键盘改普通 QWERTY 键盘（TYPE_CLASS_TEXT|NO_SUGGESTIONS，无 CAP_* 自动大写）。
- 英英模式（en2en）答题时限：9s → 13s（+4s），其他题型不动。
- 英译英显示截断：未修，根因——qBody 位于横向 headRow（与词性标签/复习标签同行），英文释义 d2 较长时虽可换行但战斗页无 ScrollView，qbox 高度增长后选项区被挤出屏幕；后续需将 en2en 的 d2 改为独立全宽多行 TextView 置于 headRow 下方。
- 技能卡生效修复：商店购买卡后 applyCard 写入 BattleView 局内字段（shield/critChance/lifestealPct/soulMagnet/bonusDamageMult 等），字段在答题结算/受击/击杀入账路径均有读取，全链路打通。
- versionCode 75 / versionName 13.25。

## V13.24 · 资源不足禁用按钮点击给解释（2026-10-30）
- 战斗页献祭按钮：词魂不足时仍可点，点击弹 Toast 说明缺口+获取方式，不执行献祭。
- 商店购买/刷新按钮：词魂不足时点击弹 Toast，不执行购买/刷新。
- 祭坛升级按钮：精华不足时点击弹 Toast，不执行升级。
- 置灰视觉完全保持；资源充足时购买/升级/献祭逻辑一字未改。
- versionCode 74 / versionName 13.24。

## V13.23 · 设置页入口标签与卡片标题统一（2026-10-30）
- 回顾看板卡片入口行"战绩回顾"→"回顾看板"，与卡片标题一致。
- 词魂祭坛卡片入口行"永久祝福"→"词魂祭坛"，与卡片标题一致。
- 整行可点+金色›保留；跳转 STATS/ALTAR 逻辑未动。
- versionCode 73 / versionName 13.23。

## V13.22 · 设置页关于区文案动态化（2026-10-29）
- 关于区词数从硬编码 8873 改为从 /bank/meta 动态读取（当前 8920）。
- 版本号两处（顶部小字 + 关于区）改为 BuildConfig.VERSION_NAME，build.gradle 成为唯一版本源。
- BackendRouter fallback total 默认 7388→8920（防御性）。
- versionCode 72 / versionName 13.22。

## V13.21 · 主页 XP 进度条槽可见化（2026-10-29）
- XP 进度条槽背景从 BG_PILL(0xFF0E2238) 改为可见深蓝 0xFF1E3A5F，与 banner 背景区分。
- 填充渐变保持不变；高度/位置不变；不破坏 banner 其他行。
- versionCode 71 / versionName 13.21。

## V13.20 · 主页复习建议行加卡片底（2026-10-29）
- 复习建议行加浅蓝圆角卡片背景（边框 0x223B82F6 + 填充 0x113B82F6，圆角 10dp）。
- 无到期复习时仍 GONE 不占位；文字内容/颜色不变。
- 不增加 banner 总高度、不破坏今日目标行。
- versionCode 70 / versionName 13.20。

## V13.19 · 主页今日目标完成度视觉强化（2026-10-29）
- 单项完成（答对/新学/远征达标）前缀加 ✓ 绿色。
- 超额数字金色加粗。
- 三项全完成：整行金色 + alpha 脉冲动画，行尾追加"✓ 今日目标已完成"。
- 未完成保持灰字。
- 不增加 banner 高度、不破坏复习建议行。
- versionCode 69 / versionName 13.19。

## V13.18 · 倒计时条全宽+紧张变色（2026-10-29）
- 倒计时轨道底色改为可见深槽 0xFF0F1B30，填充条占题目卡全宽（剩余时间缩短时金色填充从右往左消耗）。
- 剩余 >2 秒金色；≤2 秒变红色 + 数字缩放脉冲 + 红条呼吸 alpha。
- "X秒"数字同步金色/红色。
- 不增加题目卡高度、不破坏计时/超时逻辑；超小屏折叠逻辑不变。
- versionCode 68 / versionName 13.18。

## V13.17 · 题型阶梯视觉强化（2026-10-29）
- 题型阶梯（识/认/写/拼 + 复习6间隔）改用 Canvas 圆点绘制，替代字体渲染失败的 ▣/▢。
- 已完成阶段=灰实心圆、当前阶段=金色高亮圆+光晕、未来阶段=空心灰边圆。
- 单行不换行、不增加题目卡高度；超小屏 compactF<0.75 仍折叠。
- 不影响出题/判答/SM-2 调度。
- versionCode 67 / versionName 13.17。

## V13.16 · 答题反馈闭环（2026-10-29）
- 答对：题目卡绿 tint + 显示"✓ 答对"+伤害数字，停留 600ms。
- 答错：题目卡红 tint + 显示"✗ 答错"+正确答案中文释义，停留 800ms。
- 反馈期间按钮/输入不可点（answering=false 锁），总时长 ≤1s 不拖节奏。
- 伤害/扣血/连击/复仇/暴击逻辑不变；nextQuiz 复位题卡底色。
- versionCode 66 / versionName 13.16。

## V12.7 · 战斗页按手绘框架重排 + 主页难度档修复（2026-10-27）
- **战斗页按手绘框架重排**（竖屏：顶=玩家、中=单词题、下=敌人、底=输入）：
  - 顶栏左端新增圆形玩家徽（🧙 金色圆底）+ 连击数标签（连击≥2 显示 🔥xN，随连击实时刷新/回落）；
  - 单词题卡上移至敌人卡上方（先见题后见敌），敌人卡移到答题区上方；
  - 底部保留答题输入 + 连击/对错反馈条。
- **主页模式/难度修复**：
  - 快刷难度档（普通/困难/地狱）按持久化档位**初始即高亮**（金边+深绿底），点击切换同步刷新——不再"看不出选了什么"；
  - 配置行与难度区固定高度 48→58dp，词书行/难度档文字完整显示不再被裁。
- 版本 12.7 / versionCode 35（大改动 +1）。

## V12.6.1 · 修复 NPE 闪退 + 主页/设置 UI 修正（2026-10-27）
- **修复战斗页 NPE 崩溃**：V12.6 移除微目标卡后 `goalBox` 置空，但 `pickGoal`/`refreshGoal` 仍调用 `goalBox.setVisibility/getVisibility` 导致 `NullPointerException`（表现为连击 15+ 时屏幕叠红字报错、无法进入下一关）。已加 null 保护，闯关可正常继续。
- **主页词书行文字截断修复**：「自适应 · θ 配比」缩为「自适应」，配置行字号 14/12→13/11，词书+难度+词数整行完整显示不再截断。
- **底部功能入口沉底**：错词本/成就/设置 dock 前加弹性空隙，压到屏幕最下方。
- **设置页难度选择高亮**：选中档加青色 2px 边框 + 青字（与词书选中风格一致），未选中保持灰底；版本标签改为 V12.6.1。
- 版本 12.6.1 / versionCode 34（修复 +0.1）。

## V12.6 · 战斗页布局分区重构（2026-10-27）
- **布局分区化（一类提示一个区域）**：顶栏（统一 14sp 一行）→ 敌人卡（瘦身）→ 弹性空隙 → 题目卡+答题区（垂直居中，answerArea 改自适应高度修复显示不全）→ 底部反馈条 → 玩家 HUD（最底固定）。
- **敌人卡瘦身**：去掉敌人名字文字与「本场连击达到X」微目标卡，改用等级图标（👑首领/⚡精英/💠普通，champion 金色）。
- **底部反馈条双态**：答题过程中显示连击数+心流 dots；答对显示「✓ 伤害 +N · 连击×M」（900ms），答错显示「✗ 正确答案：xxx」红色大字（2200ms，比原 1.1s 明显延长且不再遮挡单词行），结束后自动恢复连击态。
- **错误提醒强化**：答错提示从全屏中部改到底部反馈条集中显示，红色大字+正确答案，停留 2.2 秒。
- **点击反馈统一**：拼写格子、快刷退出按钮补齐按压态；顶栏右区字号统一 14sp。
- 版本 12.6 / versionCode 33（UI 布局 +0.1）。

## V12.5 · V12.0/V12.1 沉浸感 UI 迁移到原生（2026-10-27）
- **背景**：HTML 版两轮 UI 更新（V12.0 沉浸感改造 4cf87bd、V12.1 UI 优化 2849a86）此前只改了 `word-dungeon-demo.html`，未同步到全原生 APK。本版逐项迁移到原生 View。
- **拼写格子自适应**：按词长动态尺寸——2 词 50dp/gap10、3 词 46/gap8、4 词 42/gap6、5-6 词 36/gap5、7-8 词 32/gap4，整体居中，短词放大、长词收紧。
- **连击里程碑横幅**：每 5 连击全屏 `COMBO ×N` 大横幅，颜色分级（5 手感火热绿/10 连击高手金/15 输出爆表橙/20 势不可挡紫），配 EPIC 琶音与多段震动。
- **快答判定**：答对按速度弹 `PERFECT`（金）/`GOOD`（蓝）——拼写按剩余比例（≥75%/≥45%），选择按耗时（≤3s/≤6s）。
- **战斗入场横幅**：非快刷开局 1.2s 全屏层名+怪物 emoji+敌人名，快刷不打断。
- **抽卡稀有度光柱**：翻牌 r1 蓝/r2 紫光柱从底部升起（1.5s）；**击杀全屏闪光**：白金径向光闪 0.5s。
- **倒计时危机**：最后 3 秒计时数字变红 + 0.5s 缩放脉冲，每秒滴答音（新增 Sfx TICK）。
- **顶部 Toast 系统**：新增 `TopToast`，固定顶部、不遮挡、排队/合并、success/error/info 类型；词性标签 nowrap 不换行。
- 版本 12.5 / versionCode 32（UI 迁移 +0.1）。

## V12.4 · 判断题错误选项 + 答错显示正确释义（2026-10-27）
- **判断题不再全是"正确"**：原逻辑新词（isFirst）100% 出正确释义判断题，闯关遇到的新词为主 → 判断题永远是对的、没有错误选项。改为新词 60% 正确/40% 错误、复习词 45% 正确/55% 错误，用户必须真正理解释义才能答对。
- **答错显示正确释义**：判断题答错时，后端新增返回 `correct_mean`（该词真实释义），前端在"✗ 正确答案：对/错"后追加"释义：<正确释义>"；选择题/拼写照旧显示正确选项/单词。
- 版本 12.4 / versionCode 31（release 交付）。

## V12.3 · 每日新词额度 150 + 交付 release 版（2026-10-27）
- **每日新词上限**：`NEW_CAP` 20 → 150，单日可覆盖更多新词；配合 V12.2 单局冷却，新词额度不再成为重复的诱因。
- **交付形式改为 release**：从本版起交付 `assembleRelease` 产物（使用既有 release 签名 `worddungeon.keystore`，可直接安装），不再交付 debug 包。
- 版本 12.3 / versionCode 30。

## V12.2 · 修复冷却 fallback bug：答对词真正不再回归（2026-10-27）
- **V12.1 遗留 bug（真实引擎 JVM 验证发现）**：V12.1 的回退逻辑用"到期队列为空"作为启用冷却词的条件，但该条件无法区分"没有到期词"与"到期词全被冷却滤掉"——每次冷过滤后队列为空就无条件把冷却词放回来，导致单局冷却形同虚设（真实引擎实测：全答对 15 题仍有 5-9 个重复）。
- **修复**：到期队列拆为"冷过滤队列（dl/dg）"与"含冷却队列（dlAll/dgAll）"分开构建；候选优先级改为线性多级：① 35% 新词穿插 → ② 非冷却到期词 → ③ 非冷却学习词（step 最高同阶组随机）→ ④ 新词兜底 → ⑤ 最终兜底（含冷却到期词 → 已学词全部 → 全词书）。冷却词只在"新词额度满 + 所有非冷却已学词耗尽"时才启用。
- **真实引擎验证（JVM 跑真实编译产物，非模拟）**：全答对 15 题/100 题均 0 重复；80% 答对率时重复数 = 答错词数（每个错词最多重现 1 次）；额度满+30 个已学词 15 题 0 重复；仅 8 个已学词 15 题时 7 次重复（词池客观不足，最终兜底防卡死）。
- 版本 12.2 / versionCode 29（修复 +0.1）。

## V12.1 · 出题去重修复：单局答对词冷却（2026-10-27）
- **根因**：①单局答对的词因 SM-2/阶梯短间隔（step0 答对后 2 分钟、毕业 10 分钟）再次到期，进入到期队列后本局立即回归 → 一局内大量重复；②「无到期时取 step 最高词」固定取第一个、无随机；③新词有每日上限 20，用完后全靠到期/学习中词，叠加前两者放大重复感。
- **修复（后端为主）**：RunState 新增 `drawn`（本局出题次数）+ `correctOnce`（本局答对记录），随 run_state 持久化往返；QuizEngine/QuickEngine 抽题时过滤"本局已答对"的冷却词（答错词仍按原 cap 规则重现 1 次，答对后再冷却）；冷却把所有候选滤空时自动回退（小词库/高难档保证有题可出）；「无到期学习词」改为在 step 最高同阶组内随机抽取；新词插入概率 30%→35%。
- 版本 12.1 / versionCode 28（算法修复，+0.1）。

## V12.0 · 远征 3 层扩 5 层 + 逐层难度阶梯（2026-10-27）
- **五层节奏**：远征由 3 层改为 5 层——1层热身回廊(普通) → 2层精英哨站(守门精英) → 3层词难断层(词档跃升、小怪更多更肉) → 4层精英殿卫(守门精英) → 5层深渊王座(最终 Boss)。每层由「若干普通小怪 + 可选层末守门者」组成，小怪清完才到守门者，守门者击杀才算过层。
- **权威常量（GameConfig）**：`LAYER_COUNT=5`；新增 `CAMPAIGN_TIER={1,2,3,3,3}`、`CAMPAIGN_MINIONS={2,2,3,2,1}`、`CAMPAIGN_CLIMBER={none,elite,none,elite,boss}`、`CAMPAIGN_CHOICE_TIME={8,7,6,5,5}`、`CAMPAIGN_SPELL_BIAS={0,.10,.25,.40,.60}`、`CAMPAIGN_SPELL_TIME_ADD={0,0,0,1,2}`、`CAMPAIGN_LAYER_NAME={热身回廊,精英哨站,词难断层,精英殿卫,深渊王座}`。
- **敌人数值**：普通/精英 hp/atk 模板由 3 元素扩为 5 元素，逐层单调递增；新增第 5 层最终 Boss「词魇·深渊领主」(HP320/攻18/拼写偏好)；原 boss1/2/3 保留供无尽循环，不再被 campaign 下标越界取用。
- **后端接线**：`/enemy/spawn` 新增 `enc`（本层第几场）入参，后端按 MINIONS/CLIMBER 裁决普通/守门者，下发 `enc_index/layer_enc_total/is_layer_final/layer_name`；所有数组下标 clamp 防越界。
- **出题（QuizEngine）**：campaign 以 `CAMPAIGN_TIER` 为词难度下限（手动/自适应取 max）；按层拼写权重在基础题型上升级拼写（超长词不拼写，仍走先见后拼 guardSpell）；非拼写限时逐层收紧、拼写题加逐层额外秒；无尽模式逻辑不变。
- **前端（BattleView/AmbientBackground）**：新增本层场次 `enc`，小怪连打不开泉/商店、轻播报「第L层 i/N」；仅本层末场后走层间链（精英末场翻牌→复习之泉→商店→下一层）；通关只在第 5 层 Boss 末场触发；进度圆点改 5 节点；每层播报层名；第 5 层 Boss 红光冲击+震波+降临播报；氛围背景按层做 青→青蓝→金→橙→红 辉光色相偏移（保留深蓝底）。
- 版本 12.0 / versionCode 27（五层大改）。

## V11.9 · 三轮迭代：连击心流闭环 / 战斗节奏流畅度 / 错词本与稳定性（2026-10-27）
- **R1 连击心流闭环**：1~4 格点亮弹动、答错红闪塌缩清槽、满 5 整槽联动（青色圆环+心流横幅+琶音）、里程碑 10/20/30 文案、击杀消散演出+粒子升级+浮层延迟 550ms。
- **R2 流畅度**：计时渲染去冗余（文本去重+LayoutParams 复用）、切题 180ms 淡入、新怪入场动画、升级字卡 860ms、血条受击闪白、背景零每帧分配。
- **R3 体验与稳定**：成就中文反馈（答题+结算）+ 每日目标上主页 + 错词复习内存缓存与错次降序 + 结算页直达错词本 + 移除无效 BGM 开关 + speak 冷启回读 + onDetachedFromWindow 清理兜底。
- 终期微修：ResultView 快照基线为 null 时跳过成就 diff、不弹错 toast；ACH_NAMES 的 combo10 对齐成就墙显示名「连击高手」；About 卡正文版本号统一为 V11.9。
- 版本 11.9 / versionCode 26（三轮迭代小改动 +0.1）。

## V11.8 · 沉浸感：音效反馈 + 连击前瞻钩子（2026-10-27）
- **游戏音效系统（Sfx 引擎）**：AudioTrack 实时合成短音效（正弦波+指数包络，零外部资产、零权限），全场景接入——答对短促双音、暴击/复仇三音上行、受击低沉下行、击杀胜利琶音、升级长琶音、翻牌滑音、史诗揭晓明亮琶音、结算胜利琶音/失败下行音；与现有震动反馈并置，听觉+触觉双通道反馈。
- **连击前瞻钩子（open loop）**：连击区新增 5 格青色心流槽，答对逐格点亮、满 5 触发心流时闪光；预告文案「⚡ 再答 N 题进入心流」→「💫 心流加成中」→「🔥 输出高涨！」，把心流目标变成看得见的倒计时钩子，答错减半后自动重估。
- 复用 V7.0 已就位的设置页开关：`wd_ui/sfx`（打击音效开/关）+ `vol_sfx` 音量滑条直接生效。
- 修复 V11.7 遗留编译错误：BattleView 投射物起点的 tapX/tapY 引用未声明（并行迁移残留死代码），已移除，投射物固定以敌人中心为起点。
- 版本 11.8 / versionCode 25（小改动 +0.1）。

## V11.6 · 判断题反馈闭环（2026-10-26）
- 对/错按钮纳入答题反馈高亮：答对「对/错」按钮绿框放大、答错选中按钮红抖、正确答案按钮绿框标绿，其余变暗，与其他题型反馈一致。
- 后端 judge 判定结果随 correct_answer 返回 yes/no，答错提示显示「正确答案：对/错」而非释义文本，反馈更直接。
- 版本 11.6 / versionCode 23（小改动 +0.1）。

## V11.5 · 先见后拼：拼写题前置门槛（2026-10-26）
- 用户规则：一个单词必须先以非拼写题型（判断/选义/选词）出现过一次，之后才允许出拼写题。
- 实现：RunState 新增 exposed 集合（本局非拼写题型出现记录）；QuizEngine/QuickEngine 出题时拼写守卫 guardSpell——若目标词本局未以非拼写题型出现过，拼写题自动降级为选词（cn2en），该词先见一次后再进入拼写；force（错词复习手动拼写）尊重用户显式选择，不降级。
- 版本 11.5 / versionCode 22（小改动 +0.1）。

## V11.4 · 正误震动区分（2026-10-26）
- 正确与错误震动彻底区分：答对命中=清脆一击 22ms；答错受击=沉重两段挫败震（70-50-90）；暴击/复仇双段冲击（45-35-60）与击杀/升级长段庆祝震保持不变。
- 版本 11.4 / versionCode 21（小改动 +0.1）。

## V11.3 · UI 沉浸感与成瘾性大改（2026-10-26）
- **氛围背景（AmbientBackground，Drawable 全页面复用）**：基础纵向渐变 + 顶部青/底部金两团缓慢呼吸、漂移的径向辉光 + 28–34 颗缓慢上升、左右漂移、闪烁的符文粒子；主页/战斗/结算接入，告别纯色留白。
- **主页动效**：banner/发射卡/CTA/dock 依次淡入上浮（overshoot）；开始按钮持续发光脉动 + 按压变暗（Ui.ctaGlow）；模式 tab、快刷档、配置行、dock 全部按压反馈（Ui.pressable）。
- **战斗页动效**：敌人 emoji 持续待机浮动；敌人卡按类型发光（Boss 红 / 精英橙 / 普通青，冠军金）+ 径向光晕；答对玩家头顶飘「✨ +X XP」；升级全屏金色光爆 + LEVEL UP；心流里程碑（每 5 连）紫色圆环扩散。
- **战利品翻牌抽卡（RewardDrawView）**：击杀远征精英（第 2 层）/ 无尽冠军（每 5 层）后 3 张暗牌点 1 张水平翻转，其余自动翻开；三级稀有度（普通青/稀有金/史诗紫），奖励含回血/伤害增益/时间延长/XP；快刷不打断、远征通关直接结算。
- **结算页**：改为 FrameLayout 承载 body + 庆祝粒子层；模块逐项入场、数字计数动画；胜利时 34 条彩色彩带下落 + 旋转。
- **震动默认开启**（设置可关）；新增 /reward/xp 持久化战利品 XP、answer 返回 xp_gained。
- 版本 11.3 / versionCode 20（表现层大改，+0.1）。

## V11.2 · 手机震动反馈（2026-10-26）
- 新增真实震动触感（Vibrator，兼容 API 22+）：答对命中短震 30ms；暴击/复仇模式震（45-35-60）；答错受击 50ms；击杀/层数推进胜利震（50-40-70-40-90）；结算页通关胜利震（60-50-90-60-120）。
- 设置页「震动触感」开关联动（SharedPreferences wd_ui/vibrate，默认关）；AndroidManifest 补 VIBRATE 权限。
- 版本 11.2 / versionCode 19（小改动 +0.1）。

## V11.1 · 战斗打击感与计时优化（2026-10-26）
- 打击动效强化：命中顿帧（敌人瞬间放大1.35→回弹）+ 敌人卡整卡震动 + 金色伤害飘字（上浮/放大/淡出，暴击 💥 前缀、复仇紫色）+ 金色粒子爆发（普通8颗/暴击·复仇14颗更大范围）+ 连击数字弹跳 + 玩家受击溅射红粒子。
- 倒计时显示规则：剩余 >3 秒显示整数（6/5/4 秒），最后 3 秒才显示一位小数（3.0→2.5→…），紧张感更强。
- 计时条平滑：宽度改为 90ms ValueAnimator 线性插值（原 100ms 跳变 → 流畅流动）；玩家/敌人血条同样 160ms 平滑过渡。
- 版本 11.1 / versionCode 18（小改动 +0.1）。

## V11.0 · 按 V7.0 前端 UI 仿制全原生页面 + 并行迭代优化（2026-10-26）
- **用户目标**：仿照 V7.0（快速刷题版 HTML 前端，commit 5fe92b5）的 UI 重做全原生页面，前后端匹配，结束后迭代优化三轮。
- **UI 仿制（全部原生 View，零 WebView）**：
  - 主页：hb-lvl 金色等级圆徽 + 标题 + 🔥连续天数 + XP 条 → launch-card（远征/无尽/快刷三模式 tab 选中发光 + 配置行 + 金色渐变大按钮）→ home-dock 三入口（错词本·成就·设置，含待复习数/成就进度）。
  - 战斗页：enemy face 大字 + rtag（普通/精英/Boss）+ 反击警告 + 血条 hp 数字 + combo-line 金字 + 题卡（qhead 大字 + 词性徽章 + 复仇徽章 + 题型阶梯 ☑识☑认□写□拼 + 金色计时条 + 动态剩余秒数）+ 四选项格 / 判断对错 / 拼写格 + 玩家 HUD。
  - 设置页：词书四格（每格词数，选中高亮）+ 难度五格（自适应/全部/简单/中等/困难）+ 范围行 + 掌握进度条 + 声音四开关（打击音效/BGM/震动/发音，SharedPreferences "wd_ui"）+ 数据面板（等级/打卡/θ/今日目标/到期复习）+ 错词本入口 + 成就墙（14 条 2 列网格，未解锁半透明）+ 怎么玩/关于 + 清空进度（/progress/reset）。
  - 错词本：顽固3/易错2/生疏1 三档分组列表（词+词性+释义+×次数+wrong_by 标签 pill「普通拼写×2」）+ 开始复习（顽固优先）逐词记住/忘记。
  - 结算页：result-face（远征通关/战败/无尽抵达第 N 层）+ level-card（等级徽+XP 条）+ statgrid（答题数/正确率/最高连击/新学词或击败数）+ 新学/错词 chips + 金色再来一局；onFinish 后台调 /progress/finish。
- **后端适配（DB_VERSION 2→3）**：users 表加 xp/level/streak/last_day/endless_best/ach；progress 表加 wrong_by（快刷档×题型错误计数 JSON）。/stats/daily 大幅扩展（level/xp/streak/theta/endless_best/ach/daily goals），内含 ensureDaily 打卡与 streak3/7 成就；/wrongbook 返回 wrong_by 标签；新增 /progress/finish（每日目标/无尽纪录/远征成就）、/progress/reset；XP 奖励（新词+5/常规+2）与成就解锁（combo10/master30/master60）。
- **并行迭代（组织者 + 子 agent，临时分支 feature/v11-parallel）**：
  - A 轮（UI 稳定）：版本号 V10.1→V11.0；返回键左上对齐；主页 dock 布局固定不抖动（动态文本单行+ellipsize、XP 条只重建填充、配置区固定高度）；错词本加固（滚动高度补偿、逐词 try/catch、渲染日志）。
  - B 轮（战斗体验）：拼写四项（回车提交收键盘、防自动纠错/反向、系统删除键可用、答错红抖→显示正确答案→1.6s 进下一题）；修复计时器核心 bug（startTimer 内 stopTimer 曾把计时条/自动提交链路置死）。
- **验证**：debug+release 编译通过；模拟器环境受沙箱周期回收+无 KVM 阻塞，软模拟 boot 无法完成，交互回归未闭环（待有 KVM 环境终验）。版本 11.0 / versionCode 17（大改动 +1）。

# 单词地下城 · 迭代日志（CHANGELOG）

> 项目：单词地下城（Word Dungeon）｜定位：应试学生向背单词战斗 Roguelike（完全离线）
> 版本规则：**小改动 +0.1，大改动 +1**（用户锁定，见偏好）

## V10.0.3 · 模拟器定位并修复原生 UI 崩溃三连（2026-10-26）
- **背景**：V10.0 全原生重构（零 WebView/零网络，UI 全 Android 原生 View，引擎内存直调）后，V10.0/10.0.1/10.0.2 真机（一加13）均"闪退"。沙箱无 KVM，用 Android 14 x86_64 模拟器（-no-accel 软件模拟）复现并定位到**确定的代码根因**。
- **根因 1（核心）：`Ui.spacer` 未设置 LayoutParams**。旧实现只 `setMinimumHeight`，空 View 被 addView 到 LinearLayout 时拿到默认 LayoutParams，测量异常（一个 spacer 撑满剩余高度，bounds 356→2221），把主页后续所有内容（状态/词书/难度/模式/按钮）挤掉——主页只显示标题。修复：spacer 明确设置 `LinearLayout.LayoutParams(px, px)` 固定宽高（垂直容器作竖向间距、水平容器作横向间距）。
- **根因 2：`SettingsView.row()` 重复 addView**。row() 内部已把 box 加入容器并返回内部 TextView，调用处又 addView 返回值 → `IllegalStateException: The specified child already has a parent`。修复：row() 返回 box（不 addView），调用处 addView(box) 并通过 getChildAt(0) 取 TextView，监听设到 box。
- **根因 3：`AchievementsView.card()` 同型重复 addView**。card() 内部 addView 后返回，调用处又 addView。修复：card() 只返回 box，spacer 由调用处补。
- **模拟器全流程验证（release 真机等同代码）**：主页完整渲染、后端就绪（词库 7388 词，高考3674/四级3846/六级5406/考研4801）、战斗页四题型、答对攻击敌人掉血、答错玩家受击、连击/击杀/进入第2层/精英敌人（金色血条）、词性标注（N./ADV.）、错词归档（按错误次数+难度）、错词复习（记住/再复习）全部正常。
- 版本 10.0.3 / versionCode 16（小改动 +0.1）。

## V10.0 · 全原生重构（零 WebView/零网络）（2026-10-26）
- 用户拍板"用全原生的去写"：彻底移除 WebView/JS 桥/HTTP/Capacitor 通道，UI 全部 Android 原生 View（HomeView/BattleView/ResultView/WrongbookView/SettingsView/AchievementsView + Ui/HpBar），后端引擎全部 Java 类内存直调 BackendRouter——物理上不存在"连接"环节。
- 新增 App.java（Application，未捕获异常落盘 crash.log + takeCrash 自诊断）；MainActivity 改为 FrameLayout 容器 + Screen 枚举切换。
- V10.0.1：崩溃落盘 + 主页红字 + View 构造 try-catch；V10.0.2：onCreate 全兜底 + show 判空 + Toast。大改动 +1（10.0），修复 +0.1/+0.2。

## V9.0 · 后端通道架构重构：Capacitor 插件桥（2026-10-26）
- **根因定位**：真机"本地后端未启动"的根因是前端 HTTP fetch 本地端口整条链路在 WebView 中不可靠（页面 scheme 与 mixed content、CORS、WebView 网络限制任一环都可能阻断，无 logcat 无法精确定位）；已排除词库丢失、NanoHTTPD 未打包、cleartext 未放行、CSP、minify。
- **根治方案**：新增 `bridge/WordDungeonPlugin`（@CapacitorPlugin + call 方法），前端通过 `Capacitor.Plugins.WordDungeon.call({route,payload})` **直调 Java 后端**，彻底绕开 HTTP/端口/cleartext/CORS/mixed-content 网络层。
- **单一逻辑源**：新增 `server/BackendRouter`（纯逻辑分发，不依赖 NanoHTTPD），插件与 HTTP 服务共用；`LocalServer` 精简为委托 BackendRouter（保留浏览器调试/云端通道）。
- `MainActivity.onCreate` 注册插件桥；HTTP 服务仍启动（后台线程）。
- 前端 API 层：App 内优先插件桥（init/req 全部走 call），浏览器仍走 HTTP 配置；等待/重试逻辑保留。
- JVM 编译通过；APK 内已确认含插件桥代码（apkanalyzer 145 个 com.guzifeng 类；dexdump 对 6MB dex 误报，弃用）。版本 9.0 / versionCode 10（大改动 +1）。

## V9.0.1 · 插件桥时序修复：动态获取 + 轮询等待 + 失败原因诊断（2026-10-26）
- 真机截图证实后端启动正常（系统 Toast「本地后端已启动:8080」），但前端仍报"未启动"——原因：Capacitor 原生插件是**页面加载后注入**的，前端在页面加载时静态判断 `window.Capacitor.Plugins.WordDungeon` 会拿到 null，导致回退到被 WebView 阻断的 HTTP 探测。
- 修复：插件改为**动态获取 getCap()**；App 内 init 时**轮询等待插件注入（至多 10 秒）**；失败时记录 `capFail` 并把原因拼进页面提示（插件不可用/插件调用失败:xx/HTTP 探测失败），下次截图自带诊断信息。
## V8.0.2 · 后端本地部署确认 + 失败诊断（2026-10-26）
- 用户确认：后端必须本地部署（App 内 NanoHTTPD + SQLite），**不上云**——架构方向不变，完全离线。
- 真机后端仍连不上（V8.0.1 后 toast 显示"本地后端未启动"）：为定位根因，加固诊断能力：
  - `MainActivity.startLocalServer` 捕获 **Throwable**（含 Error），每端口失败 Logcat + **系统 Toast 直接显示失败原因与端口**；成功 Toast 显示实际端口。
  - 启动尝试 8→10 端口；`backendStatus` 静态变量记录最终状态。
  - 前端后端就绪等待 12 轮→**40 轮**（词库 653KB 解析在真机需数秒）；失败后 **15 秒自动重试**。
## V8.0.1 · 修复真机词书全 0（2026-10-26）
- **现象**：真机（一加13）安装 V8.0 后设置页词书全部 0 词、掌握进度 0/0、无法开始游戏。
- **根因**：`capacitor.config.json` 默认 `androidScheme:"https"`——页面运行在 `https://localhost`，WebView 混合内容策略拦截 fetch `http://127.0.0.1:8080`，本地 Java 后端连不上；而 V8.0 已删除前端内嵌词库，词书数据全靠后端 → 全 0、无法出题。
- **修复**：`androidScheme` 改为 `http`、`allowMixedContent` 置 true；`MainActivity` 额外 `setMixedContentMode(ALWAYS_ALLOW)` 双保险；后端启动/失败写 Logcat（Tag: WordDungeon）；前端版本号更新为 V8.0 · Java 后端版，后端未启动时明确 toast 提示。
- **验证**：APK 内 `assets/capacitor.config.json` 已确认 http+allowMixedContent；index.html 已同步；release+debug 构建成功。
## V8.0 · 原生 Java 后端架构重构（2026-10-26）
- **核心诉求**：用户要求"不要把代码全部用 HTML 写，要有后端"，并拍板**用 Java**——不引入 Python 运行时，完全离线。
- **技术架构**：App 内用 **NanoHTTPD**（单依赖 `org.nanohttpd:nanohttpd:2.3.1`）在后台线程启动 `127.0.0.1` 本地 HTTP 服务；前端瘦身为纯 UI + 接口调用；词库放 `assets/data/` 由 Java 读取。
- **Java 后端 14 个类**（包 `com.guzifeng.worddungeon`）：
  - 模型：`WordEntry`、`WordRec`（含快刷字段）、`Quiz`、`GameConfig`（全部数值常量）。
  - 引擎：`WordBank`（词库加载/查询/干扰词）、`SrsEngine`（θ 自适应 + SM-2 + 题型阶梯 + 到期队列）、`QuizEngine`（闯关/无尽出题）、`QuickEngine`（快刷三档）、`DamageCalc`（速度/连击/复仇/暴击）、`EnemyModel`（normal/elite/boss + 无尽缩放 + 冠军）、`RunState`（单局错词 2 次封顶）。
  - 服务/存储：`LocalServer`（NanoHTTPD，13 条路由对齐 FastAPI + Bearer 鉴权）、`ProgressStore`（SQLite，单用户 id=1）、`MainActivity`（启动/停止服务）。
- **前端瘦身**：`word-dungeon-demo.html` 从 824KB 降到 **174KB**——删除内嵌 7388 词（单行 584KB）；`WMAP` 改为渲染缓存（`cacheEntry`）；App 内自动探测端口（8080–8087）并等待后端就绪；出题/敌人/统计全部走 API。
- **修复的真实 bug**：
  - 无尽模式普通/精英敌人在冠军层（每 5 层）未应用冠军强化且标记写死 false → 已应用 HP×1.25、ATK+3、名称前缀"冠军·"。
  - `MainActivity.onDestroy()` 访问权限弱于父类（protected vs public）导致编译失败 → 改 public。
  - 非自适应难度字段缺失时被解析为 0（无效档）→ 改为仅在字段存在且非 null 时取值。
- **验证**：纯 JVM 综合测试 **53 项全部通过**（词库加载、题型阶梯、毕业、回退、到期队列、四题型、无尽难度、快刷三档、伤害各倍率、敌人生成、冠军、单局封顶）；release + debug APK 均构建成功。
- 版本号：`versionCode 9 / versionName 8.0`、package.json 8.0.0；Python FastAPI 保留作浏览器开发/云端可选。

## V6.1 · 美式真人发音（2026-10-26）
- 进入每个新单词卡片时自动播放**美式真人发音**；每题只发音一次，不重复。
- **联网**→在线发音（有道词典 dictvoice，`type=2` 美音，URL 直出 MP3，无需 key、覆盖全）；**离线**→不发音、不发请求，自动适配，不影响离线游玩。
- 全程异步、**非阻塞**：音频在后台加载播放，不阻塞渲染与交互，用户无卡顿感知；播放失败静默降级。
- 设置页「声音与触感」新增「单词发音」开关，默认开启并持久化。

## V7.0 · 快速刷题模式（2026-10-26）
- **新增快速刷题模式**：主页第三 tab「快刷」，分**普通 / 困难 / 地狱**三档，连续战斗、击杀后立刻下一个、不抽卡。
- **词频 × 错误驱动动态出题**：
  - 词频排名转高频度分 `freqScore=max(0,1−log10(f)/log10(10000))`；普通档 freqPow=1.0（高频优先）、地狱 0.2（低频难词也出）。
  - 错误分级矩阵 `wrong_by`：记录「在哪个档 × 哪个题型错过」；错误加权 `errorBoost=Σ wrong_by×档位系数(1/1.5/2)×题型系数(1/1/1.3/1.6)`，错误跟随到困难/地狱、反复出现。
  - 高频词一次答对被「刷掉」→ 困难/地狱抑制到 5%~8% + 3% 轮播；答错 → 权重显著抬高。
- **地狱拼写为主、拼写压轴**：spellBias=0.75 从已走完识别阶梯（step≥3、词长≤8）的词抽拼写；新词先识别、绝不拼写；拼写限时地狱 +3s。
- 错词本新增「在哪里错过」标签（如 普通判断×1 / 地狱拼写×2）。
- 后端 `core.draw_quick` + `/quiz/draw`、`/quiz/answer` 支持 mode=quick；前端 API 优先 + 本地等价函数（drawQuickLocal）离线兜底。
- 文献依据：Coxhead(2000)、Dang & Webb(2016) 高频词；Edge(2012)、Settles & Meeder(2016) 自适应/间隔重复。

## V6.0 · 完全离线版（2026-10-26）
- **产品形态**：完全离线。默认不发起任何网络请求；全部 7388 词（高考/四级/六级/考研）内置本地打包。
- 设置页新增「云端后端（可选）」：留空=纯离线；填入自建 FastAPI 地址可启用多设备进度同步（可选增强，不影响离线游玩）。
- API 层：未配置后端地址时 `init()` 直接返回离线，不联网。
- 关于页/页头版本号更新为 V6.0 · 完全离线版。
- 归档：新增本日志 + `docs/troubleshooting-archive.md`（问题档案）。

## V5.2 · 卡死修复（2026-10-26）
- **问题**：API 模式下后端断连，`/quiz/answer` 请求挂起无超时 → `locked` 永久卡死，界面无法点击。
- **修复**：全部 API 请求 8s 超时（登录握手 5s）；超时自动解锁并降级为本地结算；弹出「网络异常 · 已切换离线模式」提示。
- **验证**：playwright 拦截 answer 挂起，8s 后解锁、本地结算、可继续连续作答。

## V5.1 · 返回键修复（2026-10-26）
- **问题**：系统返回键默认退出 App，且首次修复因未安装 `@capacitor/app` 插件而失效。
- **修复**：安装 `@capacitor/app@6.0.3` 并 `cap sync`（AppPlugin 编入 classes2.dex 已验证）；返回键改为按页面层级返回上一级，战斗中先弹「放弃本层战斗？」确认框，主页再按才退出。
- **验证**：浏览器模拟三场景（设置→主页 / 战斗→确认框→再按离开 / 主页退出）。

## V5.0 · 前后端接入（2026-10-25 前后）
- 前端新增 API 层（init/req/draw/answer/due/wrongbook/wrongReview/stats/bankMeta）；`API.base` 可被 `localStorage.wd_api_base` 覆盖；后端加 CORS。
- 后端 FastAPI 完整实现：θ 自适应、SM-2、题型阶梯、错词分级、单局封顶、无尽、复习队列、统计。
- 离线降级保留：后端不可达时自动回退内嵌词库本地逻辑。

## V4.8 · 音频与设置（V4.8 系列，含 V4.7.x）
- 程序化合成音效（Web Audio，零音频文件）：命中/暴击/复仇/受击/升级/心流；BGM 音序器随场景切换；声音开关 + 音量滑条；震动反馈。

## V4.7 · UI 改版（手绘线框主页）
- 主页：横幅 + 发射卡（模式 tab / 设置行 / 开始按钮）+ 底部三入口；设置页收纳次级内容；词书/难度迁入设置；成就/设置并列；一加13（412dp）撑满全屏。
- 修复释义框抖动：删除整屏震动，震动只作用于敌人卡；模式 tab 去掉两个 ⓘ 解释（用户：这两个解释不要）。
- ⓘ 角标点击弹小窗（无需在页面铺解释文本）。

## V4.5 期 · 图标
- 西式奇幻版图标 + 像素风图标（16-bit，已集成 Android）。

## V4.4 · 拼写输入修复（用户多点反馈）
- 输入自动反字 → 权威输入序列 `seq`（keydown 维护，value 只回显，防输入法乱序/联想/自动纠错）。
- 手机自带删除键无效 → keydown 显式处理 Backspace。
- 拼写题回车才确认；计时结束自动按内容提交；限时=基础 4s + 每字母 2s（含反应余量）。
- 拼写答错展示正确答案并停留 1 秒。

## V4.3 · 题型阶梯重构
- step0 判断 → step1 英选中 → step2 中选英 → step3 拼写（压轴）→ 毕业；超长词（>8 字母）不拼写。
- 前端离线逻辑与后端 core.py 同步实现（θ/SM-2/阶梯/封顶）。

## V4.2 期 · 错词与复习
- 错词归档按错误次数分级（1=生疏/2=易错/≥3=顽固）；错词本与泉水复习按「顽固→易错→生疏」优先；答对降级。
- 单局错词 2 次封顶（run_state wrong/seen）；新词每日上限 20。

## V4.1 期 · 核心循环确认（用户多次拍板）
- 确认玩法「答对=攻击、答错=受击」；词性标注（同拼写不同词性需区分）；成瘾/心流机制（连击/凝神/每日目标/成就/等级）；打击/升级/复仇动效；无尽模式（normal/elite/spring/shop/boss 节点链，每 5 层冠军 Boss）。
- 词库：开源 ECDICT，7388 词，释义取常用义、相近释义做干扰项。

## 交付口径（长期规则）
- **双交付**：飞书 GDD（线上文档）+ 可玩 Demo/APK；最新版本以 present_files 交付。
- 绝大多数操作如后端，前端只负责 UI 接口（用户偏好）。
- 保留现有色系 `:root`（深蓝地下城 #0d1828 系）。


## [12.1] - 2026-10-27 快刷无敌人形态

### 变更
- 快刷模式按用户要求改为**无敌人、纯快速答题**：隐藏敌人卡片与玩家血条/词魂 HUD，不 spawnEnemy。
- 答对：仅振动（普通 20ms 清脆 / 暴击复仇双段 40+55）+ 音效（HIT/CRIT），300ms 快速下一题。
- 答错：不扣血（无敌人攻击），仅沉重振动（60+80+100 三段）+ HURT 音效，显示正确答案后停留进下一题。
- 心流/连击保留（成瘾性），心流不再发词魂（快刷无词魂）。
- onKill 快刷分支改为安全 return（不再触发）。

### 版本
- versionCode 28 / versionName 12.1（小改动 +0.1）。

## [12.0] - 2026-10-27 快刷持续模式修复

### 修复
- 快刷模式"击杀即结算"导致一局只刷 2-3 个单词：敌人 HP 30/45/60（普通/困难/地狱）两题即击杀，旧实现击杀后 `finishRun` 结束。
- 改为**持续刷模式**：击杀一个敌人后立刻召唤下一个敌人（420ms 节奏）继续刷，不结算、不翻牌、不进层间，直到用户主动点「退出快刷」。
- 顶栏「已刷 N 词」随击杀刷新（spawnEnemy 内 buildTopRight）。
- 每连续击杀 5 个敌人播报进度（已连续击杀 N · 已刷 N 词）。
- 退出快刷弹窗专属文案：「退出快刷？本次已刷 N 词；学习进度已保存，错词已记入错词本」。
- 快刷击杀不发词魂（后端 kill 入账已排除 quick，快刷无商店）。
- 出题池=整词书（3674-5406 词），V12.1 冷却防止本局答对词立刻重复。

### 版本
- versionCode 27 / versionName 12.0（小改动 +0.1）。
