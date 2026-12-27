# 单词地下城 · Word Dungeon

**[下载 Android 独立正式版 16.6](https://github.com/Guzifeng0613/word-chanllenge/releases/download/v16.6-mac-ui/word-dungeon-v16.6-mac-ui-release.apk)**  ·  [发布说明与 SHA-256 校验值](https://github.com/Guzifeng0613/word-chanllenge/releases/tag/v16.6-mac-ui)  ·  [保留的 16.5 版本](https://github.com/Guzifeng0613/word-chanllenge/releases/tag/v16.5-mac-ui)

已安装 16.5 独立版的用户可以直接安装 16.6 更新，包名和签名保持一致，无需卸载或导入存档。

安装后，桌面会出现「单词地下城·Mac」。它可与旧版「单词地下城」同时安装，默认各自保存进度。若旧版支持导出，在旧版的「设置 → 数据」中选择「导出学习数据」，再到新版同一位置选择「恢复学习数据」。恢复会覆盖新版现有进度，请先备份。

在单词地下城里，每答对一题就发动一次攻击。你可以带着一本考试词书完成五层远征，也可以在快刷里集中练词，或在无尽模式里挑战个人纪录。系统会根据答题记录安排后续复习。

Android 原生单机应用内置 8,920 个单词和 5 本考试词书，学习进度保存在本机 SQLite 数据库。无需账号和服务器，断网可用。

## 界面速览

`feature/mac-ui` 分支采用浅色磨砂界面。首页保留今日目标、复习入口和开始按钮。点右上角的「我的进度」可查看角色等级、词书和复习配额。战斗中点「详情」可查看敌人、扣血规则、场内目标和已选卡牌。结算时展开「本局收获」查看奖励。

**下拉查词**　把首页滚到顶部，在进度卡、标题或其他位置向下滑，或点右上角的放大镜。输入完整英文单词或部分字母即可搜索全部词书。结果先列精确匹配、再列前缀和包含匹配，最多显示前 50 条。点开词条查看释义和所属词书，返回后保留查询和列表位置。点「收起」或上滑查词顶栏回到首页。查词不会改变学习记录。

答题后，点按答题区域即可跳过释义。自动停留时间默认 1 秒，可在**设置 → 体验 → 答题反馈时长**中调到 0.5～3 秒。同一页还能调整打击音效、震动触感和「减少动态效果」。

<table>
  <tr>
    <td align="center"><b>首页</b><br><img src="docs/mac-ui/home.png" alt="首页" width="240"></td>
    <td align="center"><b>远征答题</b><br><img src="docs/mac-ui/battle.png" alt="远征答题" width="240"></td>
    <td align="center"><b>远征结算</b><br><img src="docs/mac-ui/result.png" alt="远征结算" width="240"></td>
  </tr>
</table>

<details>
<summary>查看原生战斗和奖励动图</summary>

光刃从点按处沿弧线飞向敌人，命中时触发受击动作、伤害数字和碎片，金色血条短暂标出本次伤害。快刷时，光轨指向连击槽。换题时选项依次出现，首帧就能作答。开启「减少动态效果」后可以直接查看判定和数值。

<table>
  <tr>
    <td align="center"><b>光刃与 5 至 10 连击</b><br><img src="docs/mac-ui/combat.webp" alt="从选项发动攻击、击杀、换题与连击爆发" width="300"></td>
    <td align="center"><b>击败敌人后选择奖励</b><br><img src="docs/mac-ui/reward.webp" alt="翻牌、稀有奖励、刷新与选择" width="300"></td>
  </tr>
</table>

</details>

<details>
<summary>查看首页下拉查词、匹配与释义</summary>

<table>
  <tr>
    <td align="center"><b>下拉查词演示</b><br><img src="docs/mac-ui/search.webp" alt="从今日进度下拉，查词、查看释义、返回列表和收起" width="240"></td>
    <td align="center"><b>输入 apple</b><br><img src="docs/mac-ui/search-results.png" alt="精确、前缀和包含三种结果" width="240"></td>
    <td align="center"><b>点开释义</b><br><img src="docs/mac-ui/search-detail.png" alt="词条释义与返回列表" width="240"></td>
  </tr>
</table>

[查看查词页静态截图](docs/mac-ui/search.png)　·　横屏时，点键盘上的搜索键即可收起键盘，查看更多结果。

</details>

<details>
<summary>查看横屏、战斗反馈、快刷、拼写、选卡、商店、复习和设置等 17 张截图</summary>

横屏时左侧保留题干和敌人，右侧显示答案。旋转屏幕不会重置当前题或倒计时。

<table>
  <tr>
    <td align="center"><b>小屏横屏首页</b><br><img src="docs/mac-ui/home-landscape.png" alt="横屏时仍可直接开始" width="380"></td>
    <td align="center"><b>横屏战斗</b><br><img src="docs/mac-ui/battle-landscape.png" alt="横屏题目和答案分栏" width="380"></td>
  </tr>
</table>

<table>
  <tr>
    <td align="center"><b>我的进度</b><br><img src="docs/mac-ui/profile.png" alt="我的进度" width="240"></td>
    <td align="center"><b>战斗详情</b><br><img src="docs/mac-ui/details.png" alt="战斗详情" width="240"></td>
    <td align="center"><b>命中反馈</b><br><img src="docs/mac-ui/hit.png" alt="命中反馈" width="240"></td>
  </tr>
  <tr>
    <td align="center"><b>快刷</b><br><img src="docs/mac-ui/quick.png" alt="快刷" width="240"></td>
    <td align="center"><b>拼写输入</b><br><img src="docs/mac-ui/spelling.png" alt="拼写输入" width="240"></td>
    <td align="center"><b>战斗奖励</b><br><img src="docs/mac-ui/reward.png" alt="战斗奖励" width="240"></td>
  </tr>
  <tr>
    <td align="center"><b>复习之泉</b><br><img src="docs/mac-ui/spring.png" alt="复习之泉" width="240"></td>
    <td align="center"><b>词境商店</b><br><img src="docs/mac-ui/shop.png" alt="词境商店" width="240"></td>
    <td align="center"><b>词魂祭坛</b><br><img src="docs/mac-ui/altar.png" alt="词魂祭坛" width="240"></td>
  </tr>
  <tr>
    <td align="center"><b>错词本</b><br><img src="docs/mac-ui/wrongbook.png" alt="错词本" width="240"></td>
    <td align="center"><b>学习统计</b><br><img src="docs/mac-ui/stats.png" alt="学习统计" width="240"></td>
    <td align="center"><b>成就墙</b><br><img src="docs/mac-ui/achievements.png" alt="成就墙" width="240"></td>
  </tr>
  <tr>
    <td align="center"><b>学习设置</b><br><img src="docs/mac-ui/settings.png" alt="学习设置" width="240"></td>
    <td align="center"><b>体验设置</b><br><img src="docs/mac-ui/experience.png" alt="体验设置" width="240"></td>
    <td align="center"><b>提示框位置</b><br><img src="docs/mac-ui/positions.png" alt="提示框位置" width="240"></td>
  </tr>
</table>

</details>

截图来自 Android 15 模拟器中的原生应用。不同截图来自不同对局，进度以各自的测试记录为准。

## 1. 快速开始

使用 JDK 17 或 21、Android SDK Platform 35 和 Build Tools 35.0.1。工程通过 Gradle Wrapper 构建，最低支持 Android 5.1（API 22），目标 API 为 34。

```powershell
git clone --branch feature/mac-ui https://github.com/Guzifeng0613/word-chanllenge.git
Set-Location word-chanllenge/android
.\gradlew.bat :app:assembleDebug
```

调试包生成在 `android/app/build/outputs/apk/debug/app-debug.apk`。连接调试设备后，可在 `android` 目录运行 `.\gradlew.bat :app:installDebug`。macOS 和 Linux 下请使用 `./gradlew`。

调试包沿用原包名 `com.guzifeng.worddungeon`。它与旧正式版的签名不同，如果需要两者并存，请安装上方的独立正式版。

### 打包独立正式版

Release 使用包名 `com.guzifeng.worddungeon.macui` 和独立签名。后续覆盖更新需使用同一证书。Android 包名与 Java 命名空间不同，入口类仍为 `com.guzifeng.worddungeon.MainActivity`。

发布人员可通过环境变量 `WORD_DUNGEON_MACUI_KEYSTORE` 指定 PKCS#12 密钥库的绝对路径，通过 `WORD_DUNGEON_MACUI_PASSWORD` 提供口令，别名为 `word-dungeon-macui`。请通过本机密钥管理工具或 CI 的受保护变量注入，不要将密钥库或口令提交到 Git。

```powershell
.\gradlew.bat --no-daemon --no-configuration-cache :app:assembleRelease :app:testReleaseUnitTest :app:lintRelease
```

配置签名后，产物为 `android/app/build/outputs/apk/release/app-release.apk`。未提供签名变量时生成未签名的 `app-release-unsigned.apk`，不能直接安装。

## 2. 三种玩法模式

| 模式 | 玩法 | 适合场景 |
| --- | --- | --- |
| **远征** | 逐层闯关的地下城，每层含普通敌人、精英怪与守层 Boss，拼写题比例与敌人强度随层数提升 | 系统学习主线，从新词到通关完整闭环 |
| **无尽** | 无层数上限的深渊，敌人生命每层 +15%、攻击每层 +10%，定期轮换 Boss 模板 | 已有词汇量后的持续挑战与冲榜 |
| **快刷** | 分普通 / 困难 / 地狱三档，按词频加权抽取高频词，普通档启用新词调度状态机 | 考前集中、快速过词 |

## 3. 答题与记忆引擎

**四种题型**在单词毕业前沿阶梯推进：快速判断（judge）→ 看英文选中文（en2cn）→ 看中文选英文（cn2en）→ 单词拼写（spell），毕业后在复习题型中轮换。选择题的三个干扰项优先取同词性、拼写或含义相近的单词，并结合 18 组易混词数据构造，避免随机干扰项缺乏迷惑性。

- **错词三级**：答错 1 次为生疏、2 次为易错、3 次及以上为顽固，出题权重逐级提高；本局答错的单词间隔若干题后重新插入，及时纠正。
- **自适应能力值**：取值 1～3，初始 1.5，答对上升、答错下降；自适应难度下约七成题目匹配当前能力，其余向上下拉伸，难度随能力动态变化。
- **间隔重复**：毕业前走学习阶梯，答错安排 2 / 3 / 5 分钟后的短期到期；毕业后按 `10 分钟 → 1 天 → 3 天 → 7 天 → 16 天 → 30 天` 六级间隔复习，连对晋升、答错回退。
- **快刷状态机**：普通档新词答错隔 5 题重投，答对按连对次数隔 10 / 15 / 25 题重投，同一词出现满 4 次强制毕业，防止无限循环。
- **每日复习配额**：默认每天 50 个（可选不限 / 30 / 50 / 80），中断学习后到期单词平滑顺延到次日，避免“到期堰塞湖”；新词与本局错词不占配额。

## 4. 战斗、经济与成长

- **伤害结算**：以基础伤害 10 为起点，依次乘算速度倍率（1.5 / 1.2 / 1.0）、连击倍率（每级 +0.05、上限 2.0）、熟练度、道具与暴击倍率；本局错过的词再次答对触发复仇倍率（1.5 起、上限 2.0）。
- **心流**：连击达到 5 / 8 / 12 次分别进入更高心流档，提升词魂获取与暴击加成，答错或超时连击清零。
- **词魂经济**：答题获得词魂，在词境商店购买血药（30）、临时祝福、献祭与词典卡；词典卡目录共 25 张，按普通 50 / 稀有 85 / 史诗 150 分档，抽取带稀有度保底。
- **祭坛永久祝福**：以精华升级词锋、体魄、引力、先知、复苏、贪婪六项永久能力，重置学习进度后依然保留。
- **成长体系**：等级经验、四阶称号（词灵使 / 词灵行者 / 词灵领主 / 词灵圣者）、连续打卡火花、15 项成就，称号与火花双满触发“圣者觉醒”彩蛋；每层设复习之泉，回血并复盘本层错词。
- **反馈**　答对时选项先变色，敌人受击回弹并显示掉血数字。重击和击杀有交叉斩痕，答错时选项轻震并标出正解。短音效由本机合成，系统触感可单独关闭。

## 5. 工程结构

Android 工程按以下目录划分职责。

```text
word-chanllenge/
└── android/app/src/main/
    ├── java/com/guzifeng/worddungeon/
    │   ├── App.java                 # 应用入口、数据队列和崩溃日志
    │   ├── MainActivity.java        # 主界面与页面调度
    │   ├── core/                    # 词库、出题、记忆、快刷、伤害、敌人、道具目录
    │   ├── server/
    │   │   └── BackendRouter.java   # 进程内本地路由（方法调用，非网络服务）
    │   ├── store/                   # ProgressStore(SQLite)、Positions(界面位置)
    │   └── ui/                      # 原生页面、控件、插画和动效
    ├── assets/data/
    │   ├── wordbooks.json           # 8920 词 / 5 词书，数据源 ECDICT(MIT)
    │   └── confuse-groups.json      # 18 组易混词
    └── res/                         # 主题、图标、网络与文件配置
```

分层上，界面层只负责展示与收集操作，不直接读写数据库，而是向 `BackendRouter` 发起带路径和参数的请求，由核心逻辑层完成计算、存储层读写后以结构化对象返回；同一套核心逻辑同时服务远征、无尽与快刷三种模式，保证规则口径一致。

## 6. 词库与数据存储

词库随安装包内置，数据源为开源项目 [ECDICT](https://github.com/skywind3000/ECDICT)（MIT 许可证），共 8920 个单词，词条含单词、词性、中文释义、难度、所属词书、词频、柯林斯星级与英英释义等字段。一个单词可同时属于多本词书，因此各词书计数之和大于总词数：

| 词书 | 高考 | 四级 | 六级 | 考研 | 计算机学术 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 单词数 | 3674 | 3846 | 5406 | 4801 | 2186 |

学习数据保存在本地 SQLite 数据库 `word_dungeon.db`（当前数据库版本 7），共四张表：

- `users`：等级、经验、能力值、打卡、成就、词魂与精华 / 祭坛扩展信息
- `progress`：每个单词的学习状态、阶梯序号、到期时间与错词分级
- `answers`：逐题答题记录，供统计与回顾使用
- `runs`：对局记录，供模式成绩与图表使用

数据库升级通过版本号触发迁移回调，以新增列、新建表方式平滑升级，已有学习数据不会因版本更新丢失。

## 7. 界面与动效

- 原生 Java View 和项目自定义组件负责布局。城堡、怪物、图标和目标环由 Canvas 绘制，半透明卡片叠在静态渐变背景上，静止的首页无需持续重绘。
- 首页显示后，应用在主线程空闲时准备战斗的静态控件。其他页面首次打开时创建。后台串行队列负责读写学习数据，首页通过一次每日统计查询获取目标、复习和错词数量。对局记录不计入答题数。
- 开局一次获取角色属性、敌人和首题。松手后立即显示选项反馈，保存成功后按最终伤害更新血条、击杀奖励和局内余额。短动效不阻塞下一题。
- 同一场战斗中，应用在显示释义时准备下一题。点按跳过或读完后才显示新题并启动倒计时。切到后台会自动暂停。
- 拼写题根据键盘高度收起次要信息。横屏高度不足时隐藏重复的字母格，保留题干、倒计时、输入框和确认键。
- 战斗倒计时以系统单调时钟为准。默认动画速度下，进度条通过平移显示剩余时间。减少动态效果或更改系统动画速度后，进度跟随数字更新。
- 结算、商店、复习之泉和抽卡共享同一套视觉样式。设置与学习页面支持逐级返回，按返回键可回到之前的标签页。
- 发音使用设备的文字转语音服务，短音效由 AudioTrack 在本机生成。

## 8. 测试与验证

在 `android` 目录运行以下命令。设备测试需要连接 Android 模拟器或调试设备，建议用独立模拟器。

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest
.\gradlew.bat :app:connectedDebugAndroidTest
```

- 单元测试覆盖攻击轨迹、飞行时长、连击节点、复习到期边界、错词本计数、等级、连续打卡阶段和不同系统语言下的英文词形匹配。
- 设备测试覆盖查词手势、词条排序、详情回退、飞行中跳过或旋转、连击提示位置、奖励翻牌和刷新、模式切换、返回路径、成就卡片、位置预览、考试日期、减少动效、进度条、答题手势、首题、击杀奖励、复习之泉、选卡、购买防重和结算统计。模拟结算在 SQLite 事务内运行，结束时回滚。
- [交互耗时与复测步骤](docs/mac-ui/performance.md)说明了按下和触点反馈 50 ms、判定和切页 200 ms 的测量范围。计时测试默认跳过，请在单独的测试设备上启用。
- 当前独立版为 **V16.6（versionCode 118）**，历史版本见 [CHANGELOG.md](CHANGELOG.md)。

## 9. 隐私与权限

- 不要求注册登录，不收集、不上传任何个人信息，运行过程中不向外部服务器发送学习数据。
- 全部数据仅保存在应用私有目录，由系统沙箱保护，其他应用无法访问。
- `VIBRATE` 权限仅用于答题触感反馈；`INTERNET` 为早期架构遗留声明，当前版本不发起网络请求，亦不含广告插件或数据统计追踪组件。
- 卸载应用时系统同步清除程序与全部本地数据；应用内“数据重置”仅清空学习进度，保留精华与祭坛永久祝福。

## 10. 已知边界

1. 没有云端同步。换设备前可导出 JSON 备份，再从新设备的设置中恢复。卸载或清除应用数据会移除本机进度。
2. 部分游戏画面由 Canvas 绘制，使用屏幕阅读器时可获取的信息有限。
3. 词库随 APK 内置（约 1.5 MB），当前不支持应用内在线下载额外词书。
4. 训练形态面向应试的识别、辨析与拼写，暂不包含口语与听力题型。
5. 仓库根目录保留了早期 Web / Python 原型阶段的 `server/`、`www/` 与 HTML 演示文件，它们**不参与当前原生 Android 构建**，仅作演进留档；以 `android/` 目录为唯一发布真值。

## 相关文档

- [GDD-单词地下城.md](GDD-单词地下城.md)：游戏设计文档，规则与数值的设计真值
- [CHANGELOG.md](CHANGELOG.md)：完整版本演进与修复记录
- [docs/](docs/)：迭代过程、验收报告与界面截图
- 仓库地址：[github.com/Guzifeng0613/word-chanllenge](https://github.com/Guzifeng0613/word-chanllenge)
