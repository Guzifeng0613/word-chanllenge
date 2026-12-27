package com.guzifeng.worddungeon.ui;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.guzifeng.worddungeon.App;
import com.guzifeng.worddungeon.MainActivity;
import com.guzifeng.worddungeon.core.RunState;
import com.guzifeng.worddungeon.core.GameConfig;
import com.guzifeng.worddungeon.core.CardCatalog;
import com.guzifeng.worddungeon.core.WordBank;
import com.guzifeng.worddungeon.store.Positions;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 战斗页（全原生）：敌人 / 血量 / 四题型答题 / 计时 / 打击动效 / 复仇 / 层数结算。
 * 直接内存调用 BackendRouter.dispatch，零网络。
 */
public class BattleView extends FrameLayout {

    private final MainActivity act;
    private final Handler main = new Handler(Looper.getMainLooper());
    private enum PauseCause { USER, INTERRUPTION }
    private int runId;
    private boolean paused, leaving, resolving, timed;
    private PauseCause pendingPause;
    private Runnable deferred;
    // 自动推进、手动跳过和暂停恢复共用一个待执行动作。只在判答完成后注册。
    private Runnable feedbackAction, tappedAction;
    private final Runnable autoAdvance = this::advanceFeedback;
    private long feedbackDeadline, feedbackRemaining, lastSkipAt;
    private float touchX, touchY, skipX, skipY;
    private boolean consumeTap, releasing;
    private float releaseX, releaseY;
    private final android.animation.ValueAnimator deal = android.animation.ValueAnimator.ofFloat(0, 1);
    private final android.animation.ValueAnimator kick = android.animation.ValueAnimator.ofFloat(0, 1);
    private float recoil;
    private final int touchSlop;
    private double remainSec;

    // 战斗状态
    private String mode;
    private String book;
    private String difficulty;
    // Only BackendRouter needs a mutable RunState. Pass its snapshots back unchanged
    // so the UI thread never has to copy every word in a long run on each tap.
    private JSONObject runState = new RunState().toJson();
    private int layer = 1;
    private int enc = 0;                  // V12.0：本层内第几场（0 起），过层归零
    private int layerEncTotal = 1;        // 本层总场数（后端下发 layer_enc_total）
    private boolean layerFinal = false;    // 刚召唤的这场是否本层末场（后端下发 is_layer_final）
    private String layerName = "";        // 层名（后端下发）
    private int hp = 100;
    private int maxHp = 100;   // V12.9 体魄：最大生命（100 + 10×vigor）
    // V12.9 祭坛永久祝福（开局读 meta.altar，局内只读）
    private int reviveLv = 0;    // 复苏：每局免死复活次数
    private int reviveUsed = 0;  // 本局已用复活次数
    private boolean saintLv = false;   // V13.0 彩蛋圣辉：开局+15魂、产出+15%（后端）、每局1次圣辉复活
    private boolean saintReviveUsed = false;
    private boolean sacrificeUsed = false;  // V12.9 献祭：每场限1
    private boolean killViaSacrifice = false;  // V12.9 标记本次击杀来自献祭（不发击杀词魂）
    private TextView sacrificeBtn = null;  // 献祭按钮引用（随敌人显隐）
    private int combo = 0;
    private int wrongInRun = 0;
    private int questionsInRun = 0;
    private int correctInRun = 0;
    private int maxCombo = 0;
    private int killsInRun = 0;
    private JSONObject enemy;
    private JSONObject quiz;
    private boolean answering = false;
    private int playerLevel = 1;
    // V11.3 战利品增益
    private double bonusDamageMult = 1.0;   // 作用于下一个敌人
    private int bonusTime = 0;             // 下题时间 +秒
    private boolean focusRevenge = false;   // P0-2 凝神复仇标记：连错2次后下一题答对伤害额外+25%（一次性）
    // V11.7 对齐 V7.0：商店祝福（下一层伤害+25%）
    private boolean pendingBless = false;
    // R2-A：25 词典卡机制标志（按 V7.0 CARDS 语义接线）
    private double critChance = 0.0;        // 暴击率（灵光乍现+15% / 暴击风暴+25%）
    private double critMult = 2.0;         // 暴击倍率（致命一击改 ×3）
    private boolean comboHalved = false;   // 势如破竹：答错连击减半而非清零
    private int shield = 0;                // 错词护盾：开局 6 点，按次抵挡受击
    private boolean soulMagnet = false;    // 词魂引力：胜利词魂 +30%
    private double lifestealPct = 0.0;     // 汲词：答对按伤害 10% 回血
    private boolean immortal = false;      // 不朽：致命伤以 1 HP 存活一次
    private boolean immortalUsed = false;
    private boolean doubleedged = false;    // V13.26：双刃剑——受到的伤害 ×1.2
    // GAP-10：当前战斗内浮层（翻牌/泉/商店），返回键先关浮层而非弹退出确认
    private View overlayView = null;
    // GAP-01：抽卡 pity 计数（普通保底 / 史诗保底），由后端 /card/draw 返回值驱动
    private int pity = 0;
    private int epicPity = 0;
    // V11.7 对齐 V7.0：心流/凝神/微目标/词魂/层间泉与商店
    private int wrongStreak = 0;           // 连错计数（凝神触发：≥2）
    private boolean flowOn = false;        // 当前是否在心流状态
    private int flowTier = 0;               // 心流档（P0-1）：0=无 1=≥5 2=≥8 3=≥12，用于升档一次性加深演出
    private String goalKind = "";           // streak4 / hit5 / flawless
    private int wrongBeforeEnemy;
    private boolean lastGoalDone = false;   // UI-iteration-07：记录目标达成跳变帧，只跳一次
    private int lastHp = -1, lastSouls = -1;
    private int quickDone = 0;             // 快刷已刷词数
    private final java.util.Map<String, String[]> layerWrong = new java.util.LinkedHashMap<>(); // 本层错词 word→[pos,mean]
    private android.speech.tts.TextToSpeech tts;
    private boolean ttsReady = false;

    // UI
    private LinearLayout content;
    private LinearLayout board, questionPanel, controlsPanel;
    private View enemyGap, questionFlex, controlsFlex;
    private boolean split, shortWindow;
    private ScrollView scroll;
    private TextView topTxt, enemyName, quickCount;
    private MonsterPortrait portrait;
    private View heart;
    private TextView enemyTag, warnTxt, hpNumTxt, comboNum, comboSub;
    private LinearLayout topRight;
    private HpBar enemyHp, playerHp;
    private TextView posTag, revTag, promptTxt, qBody, faTxt;
    private LinearLayout enemySummary, enemyDetails;
    private TextView detailsLabel;
    private View detailsChevron;
    private View submittedOption;
    private boolean impactStarted;
    private FrameLayout answerArea;
    private LinearLayout qbox, enemyCard, playerHudBox;
    private LinearLayout enemySection, comboSection, playerSection;
    private final GradientDrawable questionGlass = Ui.glass(24);
    private final GradientDrawable questionRight = Ui.card(24, 0xFFF0FCF6, 1, 0xFF9FDAC2);
    private final GradientDrawable questionWrong = Ui.card(24, 0xFFFFF2F2, 1, 0xFFFFBEC1);
    private final GradientDrawable pickedRight = Ui.card(17, 0xFFD7F9E7, 2, Ui.GREEN);
    private final GradientDrawable pickedWrong = Ui.card(17, 0xFFFFE1E4, 2, Ui.RED);
    private BattleClock clock;
    private BattleEffects effects;
    private EditText spellInput;
    private TextView confirmBtn;
    private TextView goalTxt, goalState;
    private TextView soulNum, hpLab;
    // 生效的技能卡在展开的战斗详情中查看。
    private LinearLayout activeCardsRow;
    private android.widget.HorizontalScrollView activeCardsScroll;
    // V13.29：按 id 聚合（同名即同 id），id→(name,count,rarityColor)
    private final java.util.LinkedHashMap<String, String> activeCardNames = new java.util.LinkedHashMap<>();
    private final java.util.HashMap<String, Integer> activeCardCounts = new java.util.HashMap<>();
    private final java.util.HashMap<String, Integer> activeCardColors = new java.util.HashMap<>();
    private final int[] pointInWindow = new int[2], originInWindow = new int[2];
    private final List<BattleMessage> messages = new ArrayList<>();
    private final Rect anchorRect = new Rect();
    private BattleMessage feed, feedback, flowBanner, comboHint, summonBanner, damagePop;
    private FrameLayout pauseOverlay;
    private boolean compact;
    // V11.5 答题反馈：选项引用（对错高亮）+ 拼写字母格
    private final List<View> optionViews = new ArrayList<>();
    private final List<String> optionValues = new ArrayList<>();
    private final TextPaint optionMeasure = new TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    private LinearLayout tileRow;                 // 拼写字母格容器
    private final List<TextView> tileViews = new ArrayList<>();
    private int tileLen = 0;
    // V11.8 连击心流槽：5 格青色 dots，答对点亮、满 5 触发心流时闪光（open loop 前瞻钩子）
    private final View[] comboDots = new View[5];
    private final GradientDrawable[] comboFills = new GradientDrawable[comboDots.length];
    private boolean comboHintShown = false;   // V13.31：首次3连击心流引导只弹一次
    // R1-1：上次已点亮格数，用于判定 off→on 的新点亮格触发轻微弹动
    private int dotFillApplied = 0;

    private TextView judgeMeaning;

    public BattleView(Context c) {
        super(c);
        act = (MainActivity) c;
        touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        compact = getResources().getConfiguration().screenHeightDp < 630;

        content = column();
        content.setPadding(dp(16), dp(6), dp(16), dp(10));
        addView(content, new LayoutParams(-1, -1, Gravity.CENTER));
        buildHeader();

        scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroll.setClipToPadding(false);
        scroll.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (spellInput != null && spellInput.hasFocus() && b - t < oldB - oldT) {
                scroll.post(this::showSpellingArea);
            }
        });
        content.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        board = row();
        board.setOrientation(LinearLayout.VERTICAL);
        board.setPadding(0, dpc(7), 0, dpc(10));
        scroll.addView(board, new LayoutParams(-1, -2));
        questionPanel = column();
        controlsPanel = column();
        board.addView(questionPanel, new LinearLayout.LayoutParams(-1, -2, .95f));
        board.addView(controlsPanel, new LinearLayout.LayoutParams(-1, -2, 1f));
        enemySection = column();
        buildEnemy(enemySection);
        questionPanel.addView(enemySection);
        enemyGap = spacer(compact ? 10 : 14);
        questionPanel.addView(enemyGap);
        questionFlex = new View(c);
        questionPanel.addView(questionFlex, new LinearLayout.LayoutParams(-1, 0, 1f));
        buildQuestion(questionPanel);
        controlsPanel.setPadding(0, dp(compact ? 8 : 12), 0, 0);
        answerArea = new FrameLayout(c);
        controlsPanel.addView(answerArea, new LinearLayout.LayoutParams(-1, -2));
        comboSection = column();
        buildCombo(comboSection);
        controlsPanel.addView(comboSection);
        controlsFlex = new View(c);
        controlsPanel.addView(controlsFlex, new LinearLayout.LayoutParams(-1, 0, 1f));
        buildPlayer();
        deal.setDuration(178);
        deal.setInterpolator(new android.view.animation.LinearInterpolator());
        deal.addUpdateListener(a -> poseQuestion(a.getAnimatedFraction()));
        kick.setInterpolator(new android.view.animation.LinearInterpolator());
        kick.addUpdateListener(a -> {
            float t = a.getAnimatedFraction();
            float bounce = (float) Math.cos(t * 3.4f * Math.PI) * (1 - t) * (1 - t);
            enemyCard.setTranslationX(-recoil * bounce);
            enemyCard.setTranslationY(-.55f * recoil * bounce);
        });
        effects = new BattleEffects(c);
        addView(effects, new LayoutParams(-1, -1));

        feedback = message(Positions.ANCHOR_FEEDBACK);
        feedback.setOnClickListener(v -> skipFeedback());
        feed = message(Positions.ANCHOR_TOAST);
        flowBanner = message(Positions.ANCHOR_FLOW);
        comboHint = message(Positions.ANCHOR_COMBO_HINT);
        damagePop = message(Positions.ANCHOR_DMG);
        summonBanner = message(Positions.ANCHOR_SUMMON);
    }

    private void buildHeader() {
        Context c = getContext();
        LinearLayout top = row();
        FrameLayout pause = new FrameLayout(c);
        pause.setContentDescription("暂停或退出");
        View glyph = Ui.icon(c, "pause", 19, Ui.BLUE);
        glyph.setPadding(dp(9), dp(9), dp(9), dp(9));
        glyph.setBackground(Ui.glass(20));
        pause.addView(glyph, new LayoutParams(dp(38), dp(38), Gravity.CENTER));
        Ui.pressable(pause);
        pause.setOnClickListener(v -> pause(PauseCause.USER));
        top.addView(pause, new LinearLayout.LayoutParams(dp(46), dp(46)));
        top.addView(spacer(8));
        topTxt = Ui.text(c, "", compact ? 14 : 16, Ui.TXT, true);
        topTxt.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(topTxt, weight());
        top.addView(spacer(6));
        topRight = row();
        top.addView(topRight);
        quickCount = Ui.text(c, "", 14, Ui.MUT, true);
        content.addView(top);
    }

    private void buildEnemy(LinearLayout page) {
        Context c = getContext();
        enemyCard = column();
        enemyCard.setBackground(Ui.glass(20));
        page.addView(enemyCard);

        enemySummary = row();
        enemySummary.setPadding(dp(11), dpc(9), dp(12), dpc(9));
        portrait = new MonsterPortrait(c, "wordfiend");
        int size = dp(compact ? 44 : 56);
        enemySummary.setClipChildren(false);
        enemySummary.setClipToPadding(false);
        enemySummary.addView(portrait, new LinearLayout.LayoutParams(size, size));
        enemySummary.addView(spacer(10));
        LinearLayout health = column();
        LinearLayout line = row();
        enemyName = Ui.text(c, "", compact ? 14 : 15, Ui.TXT, true);
        line.addView(enemyName, weight());
        hpNumTxt = Ui.text(c, "", 12, Ui.MUT, true);
        line.addView(hpNumTxt);
        health.addView(line);
        health.addView(spacer(6));
        enemyHp = new HpBar(c, Ui.RED, Ui.BG_PILL);
        health.addView(enemyHp, new LinearLayout.LayoutParams(-1, dp(7)));
        enemySummary.addView(health, weight());
        enemySummary.addView(spacer(14));
        detailsLabel = Ui.text(c, "", 13, Ui.BLUE, true);
        enemySummary.addView(detailsLabel);
        enemySummary.addView(spacer(3));
        detailsChevron = Ui.icon(c, "chevron", 16, Ui.BLUE);
        enemySummary.addView(detailsChevron, new LinearLayout.LayoutParams(dp(16), dp(16)));
        Ui.pressable(enemySummary);
        enemySummary.setOnClickListener(v -> {
            if (!paused && !leaving && !resolving && feedbackAction == null) {
                setDetailsExpanded(enemyDetails.getVisibility() != VISIBLE, true);
            }
        });
        enemyCard.addView(enemySummary);

        enemyDetails = column();
        enemyDetails.setPadding(dp(14), 0, dp(14), dpc(12));
        View divider = new View(c);
        divider.setBackgroundColor(Ui.LINE);
        enemyDetails.addView(divider, new LinearLayout.LayoutParams(-1, 1));
        LinearLayout rule = row();
        rule.setPadding(0, dpc(10), 0, dpc(10));
        enemyTag = Ui.text(c, "", 12, Ui.CYAN, true);
        enemyTag.setPadding(dp(8), dp(3), dp(8), dp(3));
        rule.addView(enemyTag);
        rule.addView(spacer(8));
        warnTxt = Ui.text(c, "", 13, Ui.MUT, false);
        rule.addView(warnTxt, weight());
        enemyDetails.addView(rule);

        LinearLayout actions = row();
        actions.addView(Ui.icon(c, "target", 18, Ui.BLUE));
        actions.addView(spacer(8));
        LinearLayout goal = column();
        goalTxt = Ui.text(c, "", 13, Ui.TXT, true);
        goalState = Ui.text(c, "", 12, Ui.MUT, false);
        goal.addView(goalTxt);
        goal.addView(goalState);
        actions.addView(goal, weight());
        actions.addView(spacer(6));
        sacrificeBtn = Ui.text(c, "", 12, Ui.MUT, true);
        sacrificeBtn.setGravity(Gravity.CENTER);
        sacrificeBtn.setMinHeight(dp(46));
        sacrificeBtn.setPadding(dp(11), dp(4), dp(11), dp(4));
        Ui.pressable(sacrificeBtn);
        sacrificeBtn.setOnClickListener(v -> doSacrifice());
        actions.addView(sacrificeBtn);
        enemyDetails.addView(actions);

        activeCardsRow = row();
        activeCardsRow.setPadding(0, dpc(10), 0, 0);
        activeCardsScroll = new android.widget.HorizontalScrollView(c);
        activeCardsScroll.setHorizontalScrollBarEnabled(false);
        activeCardsScroll.addView(activeCardsRow);
        activeCardsScroll.setVisibility(GONE);
        enemyDetails.addView(activeCardsScroll);
        enemyCard.addView(enemyDetails);
        setDetailsExpanded(false, false);
    }

    private void setDetailsExpanded(boolean expanded, boolean animate) {
        enemyDetails.setVisibility(expanded ? VISIBLE : GONE);
        detailsLabel.setText(expanded ? "收起" : "详情");
        enemySummary.setContentDescription(expanded ? "收起战斗详情" : "展开战斗详情");
        detailsChevron.animate().cancel();
        float rotation = expanded ? -90f : 90f;
        if (animate && Ui.motion(getContext())) {
            detailsChevron.animate().rotation(rotation).setDuration(120).setInterpolator(Ui.EASE).start();
            if (expanded) reveal(enemyDetails);
        } else detailsChevron.setRotation(rotation);
    }

    private void buildCombo(LinearLayout page) {
        Context c = getContext();
        LinearLayout comboRow = row();
        comboRow.setPadding(dp(6), dpc(13), dp(6), dpc(5));
        comboRow.setGravity(Gravity.CENTER);
        comboRow.addView(Ui.icon(c, "bolt", 18, Ui.BLUE), new LinearLayout.LayoutParams(dp(18), dp(18)));
        comboRow.addView(spacer(4));
        comboRow.addView(Ui.text(c, "连击", 13, Ui.MUT, true));
        comboNum = Ui.text(c, "0", 16, Ui.TXT, true);
        comboNum.setPadding(dp(6), 0, dp(10), 0);
        comboRow.addView(comboNum);
        for (int i = 0; i < comboDots.length; i++) {
            View slot = new View(c);
            comboFills[i] = Ui.pill(0x240B539C, 0);
            slot.setBackground(comboFills[i]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(compact ? 9 : 12), dp(5));
            if (i > 0) lp.leftMargin = dp(3);
            comboRow.addView(slot, lp);
            comboDots[i] = slot;
        }
        comboSub = Ui.text(c, "", 12, Ui.MUT, false);
        comboSub.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        comboSub.setPadding(dp(6), 0, 0, 0);
        comboRow.addView(comboSub, weight());
        page.addView(comboRow);
    }

    private void buildQuestion(LinearLayout page) {
        Context c = getContext();
        qbox = column();
        qbox.setPadding(dp(18), dpc(16), dp(18), dpc(18));
        qbox.setBackground(questionGlass);
        LinearLayout head = row();
        posTag = Ui.text(c, "", 12, Ui.BLUE, true);
        head.addView(posTag);
        revTag = Ui.text(c, "", 12, Ui.PURPLE, true);
        revTag.setPadding(dp(7), 0, dp(4), 0);
        head.addView(revTag, weight());
        TextView timer = Ui.text(c, "", 14, Ui.BLUE, true);
        timer.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        timer.setMinWidth(dp(50));
        timer.setFontFeatureSettings("tnum");
        head.addView(timer);
        qbox.addView(head);
        qBody = Ui.text(c, "", 42, Ui.TXT, true);
        qBody.setGravity(Gravity.CENTER);
        qBody.setLineSpacing(dp(2), 1f);
        qBody.setPadding(0, dpc(14), 0, dpc(6));
        qbox.addView(qBody);
        faTxt = Ui.text(c, "", 13, Ui.MUT, false);
        faTxt.setGravity(Gravity.CENTER);
        qbox.addView(faTxt);
        judgeMeaning = Ui.text(c, "", compact ? 21 : 24, Ui.CYAN, true);
        judgeMeaning.setGravity(Gravity.CENTER);
        judgeMeaning.setPadding(0, dpc(3), 0, dpc(6));
        qbox.addView(judgeMeaning);
        promptTxt = Ui.text(c, "", 13, Ui.MUT, false);
        promptTxt.setGravity(Gravity.CENTER);
        promptTxt.setPadding(0, dpc(7), 0, 0);
        qbox.addView(promptTxt);
        clock = new BattleClock(c, main, timer, () -> submit("", null));
        LinearLayout.LayoutParams clockLp = new LinearLayout.LayoutParams(-1, dp(5));
        clockLp.topMargin = dpc(17);
        qbox.addView(clock, clockLp);
        page.addView(qbox);
    }

    private void buildPlayer() {
        Context c = getContext();
        playerHudBox = row();
        playerHudBox.setPadding(dp(13), dpc(13), dp(13), dpc(13));
        heart = Ui.icon(c, "heart", 20, Ui.GREEN);
        playerHudBox.addView(heart, new LinearLayout.LayoutParams(dp(20), dp(20)));
        playerHudBox.addView(spacer(6));
        hpLab = Ui.text(c, "", 13, Ui.TXT, true);
        playerHudBox.addView(hpLab);
        playerHudBox.addView(spacer(10));
        playerHp = new HpBar(c, Ui.GREEN, Ui.BG_PILL);
        playerHp.setDynamicColor(true);
        playerHudBox.addView(playerHp, new LinearLayout.LayoutParams(0, dp(7), 1f));
        playerHudBox.addView(spacer(12));
        playerHudBox.addView(Ui.icon(c, "spark", 17, Ui.GOLD), new LinearLayout.LayoutParams(dp(17), dp(17)));
        playerHudBox.addView(spacer(4));
        soulNum = Ui.text(c, "", 13, Ui.GOLD, true);
        playerHudBox.addView(soulNum);
        playerSection = column();
        playerSection.addView(playerHudBox);
        content.addView(playerSection);
    }

    private BattleMessage message(String position) {
        BattleMessage m = new BattleMessage(getContext(), position);
        messages.add(m);
        addView(m, new LayoutParams(-2, -2));
        return m;
    }

    /** 只调整现有面板的位置，旋转或拉出键盘不重新出题，不重启倒计时。 */
    private void arrangeBoard(boolean landscape, boolean shortHeight) {
        split = landscape;
        shortWindow = shortHeight;
        board.setOrientation(split ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        board.setPadding(0, shortHeight ? 0 : dpc(7), 0, shortHeight ? dp(3) : dpc(10));
        LinearLayout.LayoutParams left = (LinearLayout.LayoutParams) questionPanel.getLayoutParams();
        LinearLayout.LayoutParams right = (LinearLayout.LayoutParams) controlsPanel.getLayoutParams();
        left.width = right.width = split ? 0 : LayoutParams.MATCH_PARENT;
        right.leftMargin = split ? dp(14) : 0;
        questionFlex.setVisibility(split ? GONE : VISIBLE);
        controlsFlex.setVisibility(split ? GONE : VISIBLE);
        controlsPanel.setPadding(0, split ? 0 : dp(compact ? 8 : 12), 0, 0);
        content.setPadding(dp(16), shortHeight ? 0 : dp(6), dp(16), shortHeight ? dp(4) : dp(10));
        enemyGap.getLayoutParams().height = shortHeight ? dp(5) : dp(compact ? 10 : 14);
        int avatar = dp(shortHeight ? 40 : compact ? 44 : 56);
        portrait.getLayoutParams().width = portrait.getLayoutParams().height = avatar;
        int edge = shortHeight ? dp(4) : dpc(9);
        enemySummary.setPadding(dp(11), edge, dp(12), edge);
        int pad = shortHeight ? dp(6) : dpc(13);
        playerHudBox.setPadding(dp(13), pad, dp(13), pad);
        qbox.setPadding(dp(split ? 13 : 18), shortHeight ? dp(7) : dpc(16),
                dp(split ? 13 : 18), shortHeight ? dp(7) : dpc(18));
        qBody.setPadding(0, shortHeight ? dp(3) : dpc(14), 0, shortHeight ? 0 : dpc(6));
        ((LinearLayout.LayoutParams) clock.getLayoutParams()).topMargin = shortHeight ? dp(5) : dpc(17);
    }

    @Override protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w), height = MeasureSpec.getSize(h);
        boolean landscape = width >= dp(532) && width > height;
        boolean shortHeight = height < dp(landscape ? 390 : 620);
        if (split != landscape || shortWindow != shortHeight) arrangeBoard(landscape, shortHeight);
        int cap = dp(split ? 980 : 620);
        content.getLayoutParams().width = width > cap ? cap : LayoutParams.MATCH_PARENT;
        feedback.getLayoutParams().width = split ? Math.min(width, cap) / 2 : LayoutParams.WRAP_CONTENT;
        // adjustResize 会在键盘展开后给出实际可用高度。按空间逐级收起辅助信息，
        // 让题干、倒计时和输入框同时可见，不改变当前模式本身的显隐状态。
        // 横屏软键盘会把可用高度压至约 145 dp。此时输入框已显示拼写，
        // 隐藏放不下的重复字母格，避免右侧滚动同时裁掉左侧的计时和题干。
        boolean shallow = split && height < dp(220);
        boolean typing = spellInput != null && (spellInput.hasFocus() || shallow);
        if (tileRow != null) {
            int lines = (tileRow.getChildCount() + 1) / 2;
            tileRow.setVisibility(split && height < dp(134 + 47 * lines) ? GONE : VISIBLE);
        }
        enemySection.setVisibility(typing && height < dp(550) ? GONE : VISIBLE);
        comboSection.setVisibility(typing && height < dp(420) ? GONE : VISIBLE);
        comboSub.setVisibility(split && width < dp(665) ? GONE : VISIBLE);
        boolean small = typing && height < dp(380);
        playerSection.setVisibility(small ? GONE : VISIBLE);
        boolean form = quiz != null && "form".equals(quiz.optString("qtype"));
        promptTxt.setVisibility((small || (split && shortWindow)) && !form ? GONE : VISIBLE);
        super.onMeasure(w, h);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        int questionTop = 0, questionBottom = 0, hitY = 0;
        if (feedback.getVisibility() == VISIBLE) {
            qBody.getDrawingRect(anchorRect);
            offsetDescendantRectToMyCoords(qBody, anchorRect);
            questionTop = anchorRect.top + qBody.getPaddingTop();
            qbox.getDrawingRect(anchorRect);
            offsetDescendantRectToMyCoords(qbox, anchorRect);
            questionBottom = anchorRect.bottom;
        }
        if ((feedback.getVisibility() == VISIBLE || damagePop.getVisibility() == VISIBLE
                || feed.getVisibility() == VISIBLE)
                && enemySummary.isShown()) {
            enemySummary.getDrawingRect(anchorRect);
            offsetDescendantRectToMyCoords(enemySummary, anchorRect);
            hitY = anchorRect.centerY();
        }
        int leftCenter = 0, rightCenter = 0;
        if (split) {
            controlsPanel.getDrawingRect(anchorRect);
            offsetDescendantRectToMyCoords(controlsPanel, anchorRect);
            rightCenter = anchorRect.centerX();
            questionPanel.getDrawingRect(anchorRect);
            offsetDescendantRectToMyCoords(questionPanel, anchorRect);
            leftCenter = anchorRect.centerX();
        }
        int comboBottom = 0;
        if (flowBanner.getVisibility() == VISIBLE || comboHint.getVisibility() == VISIBLE) {
            comboSection.getDrawingRect(anchorRect);
            offsetDescendantRectToMyCoords(comboSection, anchorRect);
            comboBottom = anchorRect.bottom;
        }
        topTxt.getDrawingRect(anchorRect);
        offsetDescendantRectToMyCoords(topTxt, anchorRect);
        boolean covered = false;
        for (BattleMessage message : messages) {
            message.place(r - l, b - t, messages, questionTop, questionBottom,
                    hitY, leftCenter, rightCenter, comboBottom);
            if (message.getVisibility() == VISIBLE && anchorRect.intersects(message.getLeft(),
                    message.getTop(), message.getRight(), message.getBottom())) covered = true;
        }
        // Temporarily replace the room title while its area shows an achievement or a kill.
        topTxt.setAlpha(covered ? 0f : 1f);
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(getContext());
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setBaselineAligned(false);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(getContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, -2, 1f);
    }

    private int dpc(float value) { return dp(compact ? value * .68f : value); }

    private void showSpellingArea() {
        if (spellInput != null && spellInput.hasFocus()) {
            // 只滚到输入框完整可见，避免把下方连击栏一同拉进来挤掉题目和计时。
            int bottom = controlsPanel.getTop() + answerArea.getBottom() + dpc(6);
            scroll.scrollTo(0, Math.max(0, bottom - scroll.getHeight()));
        }
    }

    // ── 战斗流程 ─────────────────────────────

    private interface Response { void accept(JSONObject result); }

    /** 请求体在主线程构造，队列不读取会变化的本局字段。旧对局的结果不得进入新局。 */
    private void request(String route, JSONObject body, Response response) {
        final int id = runId;
        App.DATA.execute(() -> {
            JSONObject data = null;
            try {
                data = act.router().dispatch(route, body == null ? "GET" : "POST", body);
            } catch (Exception e) {
                android.util.Log.w("BattleView", route, e);
            }
            final JSONObject result = data;
            main.post(() -> {
                if (id == runId && !leaving) whenPlaying(() -> response.accept(result));
            });
        });
    }

    /** 题目、命中、过层是串行的。暂停期间只会有一个待续步骤，恢复时继续同一题。 */
    private void whenPlaying(Runnable step) {
        if (leaving) return;
        if (paused) deferred = step;
        else step.run();
    }

    /** 结算和过层也经过此处。动画只显示结果，永远不负责推进游戏。 */
    private void afterFeedback(Runnable step) {
        if (feedback.getVisibility() != VISIBLE) {
            step.run();
            return;
        }
        feedbackAction = step;
        feedbackRemaining = feedbackHoldMs();
        resumeFeedback();
    }

    private void resumeFeedback() {
        feedback.setVisibility(VISIBLE);
        feedbackDeadline = SystemClock.uptimeMillis() + feedbackRemaining;
        main.postAtTime(autoAdvance, feedbackDeadline);
    }

    private void advanceFeedback() {
        if (feedbackAction == null || paused) return;
        Runnable next = feedbackAction;
        feedbackAction = null;
        main.removeCallbacks(autoAdvance);
        stopStrike(true);
        feedback.hideNow();
        damagePop.hideNow();
        comboHint.hideNow();
        flowBanner.hideNow();
        next.run();
    }

    private void skipFeedback() {
        if (feedbackAction == null || paused) return;
        lastSkipAt = SystemClock.uptimeMillis();
        skipX = touchX;
        skipY = touchY;
        advanceFeedback();
    }

    /** 只接管判定之后开始的点按，保留顶部暂停键。手势途中自动换题时，抬手不会落在新题上。 */
    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            touchX = event.getX();
            touchY = event.getY();
            tappedAction = null;
            consumeTap = false;
            if (!paused && touchY >= scroll.getTop()) {
                // 连点不能穿透到下一题或刚打开的选卡、泉水和商店。新局首题没有禁用时段。
                boolean repeat = lastSkipAt > 0 && SystemClock.uptimeMillis() - lastSkipAt < 150
                        && Math.abs(touchX - skipX) < dp(24) && Math.abs(touchY - skipY) < dp(24);
                if (!repeat && overlayView == null) tappedAction = feedbackAction;
                consumeTap = repeat || tappedAction != null || resolving;
            }
        }
        if (!consumeTap) {
            if (action != MotionEvent.ACTION_UP) return super.dispatchTouchEvent(event);
            releaseX = event.getX();
            releaseY = event.getY();
            releasing = true;
            try { return super.dispatchTouchEvent(event); }
            finally { releasing = false; }
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN || Math.abs(touchX - event.getX()) > touchSlop
                || Math.abs(touchY - event.getY()) > touchSlop) tappedAction = null;
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            consumeTap = false;
            if (action == MotionEvent.ACTION_UP && tappedAction != null && tappedAction == feedbackAction
                    && !paused && overlayView == null) feedback.performClick();
            tappedAction = null;
        }
        return true;
    }

    private void settled() {
        resolving = false;
        if (pendingPause != null) {
            PauseCause cause = pendingPause;
            pendingPause = null;
            pause(cause);
        }
    }

    private final Runnable restoreHpColor = () -> hpLab.setTextColor(hp <= 30 ? Ui.RED : Ui.TXT);

    private void updateHud() {
        if (hp != lastHp) {
            main.removeCallbacks(restoreHpColor);
            hpLab.setText("生命 " + hp + "/" + maxHp);
            if (hp < lastHp) {
                hpLab.setTextColor(Ui.RED);
                main.postDelayed(restoreHpColor, 350);
            } else restoreHpColor.run();
            playerHp.setRatio(hp / (float) Math.max(1, maxHp));
            boolean critical = hp <= 30;
            if (lastHp < 0 || critical != (lastHp <= 30)) {
                playerHp.setCritical(critical);
                playerHudBox.setBackground(critical
                        ? Ui.card(20, 0xFFFFF1F1, 1, 0xFFFFCDD1) : Ui.glass(20));
            }
            lastHp = hp;
        }
        if (lastSouls != act.souls) {
            soulNum.setText("词魂 " + act.souls);
            if (lastSouls >= 0 && act.souls > lastSouls && soulNum.isShown()) pulse(soulNum);
            lastSouls = act.souls;
        }
    }

    /** V16.1：答题反馈框自定义显示时长（wd_ui/feedback_hold_ms，默认 1000ms），设置页 0.5–3 秒滑块无极可调。 */
    private int feedbackHoldMs() {
        try {
            SharedPreferences sp = getContext().getSharedPreferences("wd_ui", Context.MODE_PRIVATE);
            int ms = sp.getInt("feedback_hold_ms", 1000);
            // 合法区间兜底（500–3000ms），与滑块范围一致，防异常值
            return Math.max(500, Math.min(3000, ms));
        } catch (Throwable t) {
            return 1000;
        }
    }

    private void showAnswerResult(boolean ok, String text) {
        int color = ok ? Ui.GREEN : Ui.RED;
        String title = ok ? "答对" : "答错";
        if (ok && clock.getVisibility() == VISIBLE) {
            double total = quiz.optDouble("timeLimit", 6);
            boolean spell = "spell".equals(quiz.optString("qtype"));
            boolean fast = spell ? remainSec >= total * .75 : total - remainSec <= GameConfig.FAST_T;
            boolean good = spell ? remainSec >= total * .45 : total - remainSec <= GameConfig.NORMAL_T;
            if (fast) title += "  ·  PERFECT";
            else if (good) title += "  ·  GOOD";
        }
        feedback.show(title, text, color, 0);
        qbox.setBackground(ok ? questionRight : questionWrong);
    }

    public void startRun() {
        // 新一局前清掉上一局悬挂的全部回调（计时/自动提交/题链/飘字），防旧回调串题
        main.removeCallbacksAndMessages(null);
        stopStrike(false);
        finishDeal();
        hideKeyboard();
        mode = act.mode;
        runId++;
        leaving = paused = resolving = answering = false;
        pendingPause = null;
        feedbackAction = tappedAction = null;
        submittedOption = null;
        impactStarted = false;
        lastSkipAt = 0;
        consumeTap = false;
        setDetailsExpanded(false, false);
        timed = getContext().getSharedPreferences("wd_ui", Context.MODE_PRIVATE)
                .getBoolean("time_limit_on", true);
        deferred = null;
        clearOverlays();
        for (BattleMessage message : messages) message.reset(Positions.sceneFromMode(mode));
        clock.start(0);
        enemy = quiz = null;
        spellInput = null;
        sacrificeUsed = killViaSacrifice = pendingBless = false;
        bonusDamageMult = 1;
        bonusTime = 0;
        goalKind = "";
        act.setBattleLayer(1);
        scroll.scrollTo(0, 0);
        book = act.book;
        difficulty = act.difficulty;
        runState = new RunState().toJson();
        layer = 1;
        // The data task and the remaining resets can run in parallel. Its response
        // is always delivered through the main queue after startRun returns.
        loadOpening();
        enc = 0;          // V12.0：本层场次归零
        layerEncTotal = 1;
        layerFinal = false;
        hp = 100;
        combo = 0;
        comboHintShown = false;   // V13.31
        wrongInRun = 0;
        questionsInRun = 0;
        correctInRun = 0;
        maxCombo = 0;
        killsInRun = 0;
        wrongStreak = 0;
        flowOn = false;
        flowTier = 0;   // P0-1：每局心流档归零
        focusRevenge = false;   // P0-2：每局凝神复仇标记归零
        quickDone = 0;
        layerWrong.clear();
        act.runNewWords.clear();
        act.runWrongWords.clear();
        act.runCards = 0;   // GAP-05：每局选卡计数归零
        pity = 0;
        epicPity = 0;
        // R2-A：卡机制标志每局重置
        critChance = 0.0; critMult = 2.0; comboHalved = false;
        shield = 0; soulMagnet = false; lifestealPct = 0.0;
        immortal = false; immortalUsed = false;
        doubleedged = false;   // V13.26
        // V13.25：已生效卡状态行清空（V13.29 改聚合结构）
        activeCardNames.clear(); activeCardCounts.clear(); activeCardColors.clear();
        if (activeCardsRow != null) activeCardsRow.removeAllViews();
        if (activeCardsScroll != null) activeCardsScroll.setVisibility(GONE);
        // 词魂局内制（V11.8）：闯关/无尽各自一局，开局清零、局内获得局内使用，不跨局
        act.souls = 0;
        act.soulsGained = 0;   // V14.0.1 结算页本局词魂获得量
        comboNum.setText("0");
        comboSub.setText(comboSubText(0));
        refreshComboNumStyle();
        applyComboDots(0, false);
        topTxt.setText("quick".equals(mode) ? "快速刷题" : "endless".equals(mode) ? "无尽" : "远征");
        buildTopRight();
        enemyCard.setVisibility(GONE);
        playerHudBox.setVisibility(GONE);
        qbox.setVisibility(INVISIBLE);
        answerArea.setVisibility(INVISIBLE);
    }

    private void loadOpening() {
        request("/battle/start", quizParams(), this::beginBattle);
    }

    private void beginBattle(JSONObject stats) {
        boolean quick = "quick".equals(mode);
        if (stats == null || stats.optJSONObject("quiz") == null
                || (!quick && stats.optJSONObject("enemy") == null)) {
            showRetry("未能载入首题", this::loadOpening);
            return;
        }
        JSONObject altar = stats.optJSONObject("altar");
        if (altar == null) altar = new JSONObject();
        playerLevel = stats.optInt("level", 1);
        reviveLv = altar.optInt("revive", 0);
        reviveUsed = 0;
        saintLv = altar.optInt("saint", 0) == 1;
        saintReviveUsed = false;
        maxHp = 100 + 10 * altar.optInt("vigor", 0);
        hp = maxHp;
        // 磁石每级 +15 开局魂；V13.0 圣辉额外 +15
        act.souls = 15 * altar.optInt("magnet", 0) + (saintLv ? 15 : 0);
        lastHp = lastSouls = -1;
        updateHud();
        if (!quick) {
            playerHudBox.setVisibility(VISIBLE);
            Sfx.play(getContext(), Sfx.FLIP);
            showEnemy(stats.optJSONObject("enemy"));
        }
        displayQuestion(stats.optJSONObject("quiz"));
        // Let the first playable frame through before binding system audio services.
        int id = runId;
        main.post(() -> {
            if (id != runId || leaving || !isAttachedToWindow()) return;
            if (!paused) Sfx.prepare(getContext());
            initTts();
        });
    }

    /** 离线 TTS（零网络）：设置页「单词发音」开关联动；不可用则静默不发音。 */
    private void initTts() {
        releaseTts();
        if (!act.speak) return;
        int id = runId;
        try {
            tts = new android.speech.tts.TextToSpeech(getContext(), status -> main.post(() -> {
                if (id != runId || tts == null || status != android.speech.tts.TextToSpeech.SUCCESS) return;
                try {
                    ttsReady = tts.setLanguage(Locale.US) >= 0;
                    if (ttsReady && answering && !paused && !leaving && quiz != null) {
                        speakWord(quiz.optString("word"));
                    }
                } catch (RuntimeException error) {
                    android.util.Log.w("BattleView", "英语发音不可用", error);
                }
            }));
        } catch (RuntimeException error) {
            android.util.Log.w("BattleView", "单词发音不可用", error);
        }
    }

    private void releaseTts() {
        ttsReady = false;
        if (tts == null) return;
        tts.stop();
        tts.shutdown();
        tts = null;
    }

    private void speakWord(String w) {
        try {
            if (!act.speak || tts == null || !ttsReady || w == null || w.isEmpty()) return;
            tts.speak(w, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "wd_" + w);
        } catch (Throwable ignore) {}
    }

    private static JSONObject params(Object... pairs) {
        JSONObject out = new JSONObject();
        try {
            for (int i = 0; i < pairs.length; i += 2) out.put((String) pairs[i], pairs[i + 1]);
            return out;
        } catch (org.json.JSONException e) {
            throw new IllegalArgumentException(e);
        }
    }

    private void spawnEnemy() {
        boolean campaign = "campaign".equals(mode);
        JSONObject body = params("mode", mode, "layer", layer, campaign ? "enc" : "kind",
                campaign ? enc : "normal");
        request("/enemy/spawn", body, e -> {
            if (e == null) {
                showRetry("未能载入敌人", this::spawnEnemy);
                return;
            }
            showEnemy(e);
            nextQuiz();
        });
    }

    private void showEnemy(JSONObject e) {
        boolean campaign = "campaign".equals(mode);
        enemy = e;
        setDetailsExpanded(false, false);
        if (campaign) {
            layerEncTotal = Math.max(1, e.optInt("layer_enc_total", 1));
            layerFinal = e.optBoolean("is_layer_final", false);
            layerName = e.optString("layer_name", "");
            act.setBattleLayer(layer);
        }
        String name = e.optString("name", "词魔");
        enemyName.setText(name);
        JSONObject tpl = e.optJSONObject("tpl");
        portrait.setMonster(tpl == null ? "" : tpl.optString("id"));
        portrait.animate().cancel();
        portrait.setScaleX(1);
        portrait.setScaleY(1);
        portrait.setTranslationY(0);
        portrait.setAlpha(1);
        if (Ui.motion(getContext())) {
            portrait.setScaleX(.87f);
            portrait.setScaleY(.87f);
            portrait.setTranslationY(dp(5));
            portrait.setAlpha(.45f);
            portrait.animate().alpha(1).translationY(0).scaleX(1).scaleY(1)
                    .setInterpolator(Ui.EASE).setDuration(135).start();
        }
        enemyCard.setVisibility(VISIBLE);
        enemyHp.setColor(Ui.RED);
        enemyHp.setRatio(1);
        enemyHp.setCritical(false);
        int full = e.optInt("maxHp", 100);
        hpNumTxt.setText(full + " / " + full);
        hpNumTxt.setTextColor(Ui.MUT);
        int atk = e.optInt("atk", 10);
        boolean boss = e.optBoolean("boss");
        boolean elite = e.optBoolean("elite");
        boolean champion = e.optBoolean("champion");
        int tint = boss ? Ui.RED : elite ? Ui.ORANGE : champion ? Ui.GOLD : Ui.CYAN;
        enemyTag.setText(boss ? "首领战" : elite ? "精英战" : champion ? "冠军战" : "普通战");
        enemyTag.setTextColor(tint);
        enemyTag.setBackground(Ui.pill(0x15000000 | (tint & 0xFFFFFF), 0));
        int shownAtk = doubleedged ? (int) Math.round(atk * 1.2) : atk;
        showAttackCost(shownAtk);
        if (campaign) {
            topTxt.setText("第 " + layer + " 层 · " + layerName + "  " + (enc + 1) + "/" + layerEncTotal);
            if (layer >= GameConfig.LAYER_COUNT && boss) {
                Ui.vibrate(getContext(), 36);
            }
        } else {
            topTxt.setText("无尽 · 第 " + layer + " 层");
        }
        buildTopRight();
        if (boss || elite || champion) {
            summonBanner.show((boss ? "首领降临  ·  " : "遭遇  ·  ") + name, tint, 500);
        }
        pickGoal();
        sacrificeUsed = false;
        setupSacrifice();
        updateHud();
    }

    private void showAttackCost(int attack) {
        warnTxt.setText((timed ? "答错或超时扣 " : "答错扣 ") + attack + " 点生命");
    }

    private void setupSacrifice() {
        if ("quick".equals(mode) || sacrificeUsed) {
            sacrificeBtn.setVisibility(INVISIBLE);
            return;
        }
        boolean afford = act.souls >= CardCatalog.PRICE_SACRIFICE;
        sacrificeBtn.setVisibility(VISIBLE);
        sacrificeBtn.setText("献祭 " + CardCatalog.PRICE_SACRIFICE + " 词魂\n造成 " +
                CardCatalog.SACRIFICE_DAMAGE + " 伤害");
        sacrificeBtn.setTextColor(afford ? Ui.BLUE : Ui.MUT);
        sacrificeBtn.setBackground(Ui.card(13, afford ? Ui.CARD2 : Ui.BG_PILL, 0, 0));
    }

    /** 献祭与判答共用锁。扣款成功才放出攻击，失败恢复当前题原有的剩余时间。 */
    private void doSacrifice() {
        if (!answering || paused || leaving || sacrificeUsed || enemy == null) return;
        if (act.souls < CardCatalog.PRICE_SACRIFICE) {
            showFeed("还差 " + (CardCatalog.PRICE_SACRIFICE - act.souls) + " 词魂才能献祭", Ui.MUT);
            return;
        }
        resolving = true;
        answering = false;
        clock.stop();
        request("/shop/buy", params("item", "sacrifice", "souls", act.souls), buy -> {
            if (buy == null || !buy.optBoolean("ok", false)) {
                showFeed("未能献祭，请重试", Ui.RED);
                answering = true;
                clock.resume();
            } else {
                sacrificeUsed = true;
                act.souls = buy.optInt("souls", act.souls);
                int damage = buy.optInt("damage", CardCatalog.SACRIFICE_DAMAGE);
                updateHud();
                hideKeyboard();
                sacrificeBtn.setVisibility(INVISIBLE);
                killViaSacrifice = damage >= enemy.optInt("hp", 0);
                hitEnemy(damage, false, false, 0);
            }
            settled();
        });
    }

    private void refreshComboNumStyle() {
        comboNum.setTextColor(combo >= 5 ? Ui.TEAL : combo >= 3 ? Ui.ORANGE : Ui.BLUE);
        comboSub.setTextColor(combo >= 5 ? Ui.TEAL : Ui.MUT);
    }

    private void buildTopRight() {
        topRight.removeAllViews();
        if ("quick".equals(mode)) {
            quickCount.setText("已刷 " + quickDone + " 词");
            topRight.addView(quickCount);
            return;
        }
        int nodes = "campaign".equals(mode) ? GameConfig.LAYER_COUNT : 5;
        int current = (layer - 1) % nodes + 1;
        for (int i = 1; i <= nodes; i++) {
            View step = new View(getContext());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(i == current ? 16 : 6), dp(6));
            if (i > 1) lp.leftMargin = dp(4);
            step.setBackground(Ui.pill(i <= current ? Ui.BLUE : 0x3305589B, 0));
            topRight.addView(step, lp);
        }
    }

    /** R2-C：微目标改读后端下发 goal（streak4/hit5/flawless），缺省时本地兜底。 */
    private void pickGoal() {
        goalKind = enemy.optString("goal", "");
        if (!"streak4".equals(goalKind) && !"hit5".equals(goalKind) && !"flawless".equals(goalKind)) {
            String[] fallback = {"streak4", "hit5", "flawless"};
            goalKind = fallback[(int) (Math.random() * fallback.length)];
        }
        if ("streak4".equals(goalKind)) goalTxt.setText("本局连击达到 4");
        else if ("hit5".equals(goalKind)) goalTxt.setText("本局累计答对 5 题");
        else goalTxt.setText("本场无错击败敌人");
        wrongBeforeEnemy = wrongInRun;
        lastGoalDone = true; // 已累积完成的目标不再重复播放动效
        refreshGoal();
    }

    /** 微目标进度实时刷新（答题/击杀时调用）。 */
    private void refreshGoal() {
        if (goalKind.isEmpty()) return;
        boolean done = false;
        boolean failed = "flawless".equals(goalKind) && wrongInRun > wrongBeforeEnemy;
        if ("streak4".equals(goalKind)) done = maxCombo >= 4;
        else if ("hit5".equals(goalKind)) done = correctInRun >= 5;
        else if ("flawless".equals(goalKind)) done = !failed && enemy.optInt("hp", 1) <= 0;
        // UI-iteration-13：可累积目标（streak4/hit5）过程中徽章带实时进度计数，flawless 保持二态
        String prog = "";
        if (!done) {
            if ("streak4".equals(goalKind)) prog = " " + Math.min(maxCombo, 4) + "/4";
            else if ("hit5".equals(goalKind)) prog = " " + Math.min(correctInRun, 5) + "/5";
        }
        goalState.setText(done ? "已达成" : failed ? "本场未达成" : "进行中" + prog);
        goalState.setTextColor(done ? Ui.GREEN : Ui.MUT);
        if (done && !lastGoalDone) pulse(goalState);
        lastGoalDone = done;
    }

    /** 卡片抽包用敌人类型：按当前敌人实际身份（V12.0：不再按固定层数，直接读敌人标签）。 */
    private String layerKind() {
        if ("endless".equals(mode)) return "normal";
        if (enemy != null && enemy.optBoolean("boss", false)) return "boss";
        if (enemy != null && enemy.optBoolean("elite", false)) return "elite";
        return "normal";
    }

    private JSONObject quizParams() {
        boolean adaptive = "adaptive".equals(difficulty);
        return params("layer", layer, "mode", mode, "book", "all".equals(book) ? null : book,
                "adaptive", adaptive, "difficulty", adaptive || "all".equals(difficulty) ? null : diffLevel(),
                "run_state", runState, "quick_level", "quick".equals(mode) ? act.quickLevel : null);
    }

    private void nextQuiz() {
        drawNextQuiz(false);
    }

    /** 同一场战斗的下一题只抽一次。释义结束和抽题完成不分先后，两者齐备才切换题目并开始倒计时。 */
    private final class NextQuestion implements Runnable, Response {
        private boolean feedbackDone, dataReady;
        private JSONObject question;

        @Override public void accept(JSONObject data) {
            question = data;
            dataReady = true;
            if (feedbackDone) displayQuestion(question);
        }

        @Override public void run() {
            feedbackDone = true;
            answering = false;
            quiz = null;
            submittedOption = null;
            impactStarted = false;
            hideKeyboard();
            if (dataReady) displayQuestion(question);
        }
    }

    private void drawNextQuiz(boolean duringFeedback) {
        NextQuestion next = new NextQuestion();
        try {
            JSONObject body = quizParams();
            // GAP-07：当前敌人为 confuser 时下发 enemy_confuse=true（后端同组干扰项优先）
            if (enemy != null && enemy.optJSONObject("tpl") != null
                    && "confuser".equals(enemy.optJSONObject("tpl").optString("id", ""))) {
                body.put("enemy_confuse", true);
            }
            request("/quiz/draw", body, next);
        } catch (Exception error) {
            next.accept(null);
        }
        if (duringFeedback) afterFeedback(next);
        else next.run();
    }

    private void displayQuestion(JSONObject data) {
        if (data == null) {
            showRetry("未能加载题目", this::nextQuiz);
            return;
        }
        quiz = data;
        JSONObject state = quiz.optJSONObject("run_state");
        if (state != null) runState = state;
        feedback.hideNow();
        qbox.setBackground(questionGlass);
        qbox.setVisibility(VISIBLE);
        answerArea.setVisibility(VISIBLE);
        setupSacrifice();
        scroll.scrollTo(0, 0);
        try {
            answering = true;
            renderQuiz();
        } catch (RuntimeException problem) {
            android.util.Log.w("BattleView", "无法显示题目", problem);
            showRetry("未能显示题目", this::nextQuiz);
        }
    }

    private void showRetry(String message, Runnable action) {
        stopStrike(false);
        finishDeal();
        clock.stop();
        feedbackAction = null;
        main.removeCallbacks(autoAdvance);
        feedback.hideNow();
        answering = false;
        qbox.setVisibility(GONE);
        answerArea.removeAllViews();
        answerArea.setVisibility(VISIBLE);
        TextView retry = Ui.button(getContext(), message + "，点击重试", Ui.CARD, Ui.BLUE, false);
        retry.setMinHeight(dp(48));
        Ui.pressable(retry);
        retry.setOnClickListener(v -> {
            retry.setEnabled(false);
            action.run();
        });
        answerArea.addView(retry, new LayoutParams(-1, -2));
    }

    private int diffLevel() {
        switch (difficulty) {
            case "easy": return 1;
            case "normal": return 2;
            case "hard": return 3;
            case "hell": return 3;
            case "all": return 0;
            default: return 2;
        }
    }

    private void renderQuiz() {
        if (quiz == null) return;
        String qtype = quiz.optString("qtype", "en2cn");
        String word = quiz.optString("word", "");
        String pos = quiz.optString("pos", "");
        String mean = quiz.optString("mean", "");
        String fa = quiz.optString("fa", "");
        if (fa.isEmpty()) faTxt.setVisibility(GONE);
        else { faTxt.setText(fa); faTxt.setVisibility(VISIBLE); }
        boolean review = quiz.optBoolean("review", false);
        int wrongCount = quiz.optInt("wrongCount", 0);

        // 词性徽章（V7.0 POS_COLOR：n→cyan / v→orange / adj→green / adv→teal / prep→purple / 其余→mut）
        if (pos.isEmpty()) {
            posTag.setVisibility(GONE);
        } else {
            String pl = pos.toLowerCase(Locale.ROOT);
            int color = Ui.MUT;
            if (pl.startsWith("n")) color = Ui.CYAN;
            else if (pl.startsWith("v")) color = Ui.ORANGE;
            else if (pl.startsWith("adj")) color = Ui.GREEN;
            else if (pl.startsWith("adv")) color = Ui.TEAL;
            else if (pl.startsWith("prep")) color = Ui.PURPLE;
            posTag.setText(pos + (review ? " · 复习" : ""));
            posTag.setTextColor(color);
            posTag.setPadding(dp(8), dp(3), dp(8), dp(3));
            posTag.setBackground(Ui.pill(0x15000000 | (color & 0xFFFFFF), 0));
            posTag.setVisibility(VISIBLE);
            posTag.setSingleLine(true);
        }
        // 新单词卡自动离线朗读美式发音（V7.0 行为；零网络，走系统 TTS）
        if (!"".equals(word)) speakWord(word);
        // 复仇徽章（V7.0 revbadge：错过该词后答对伤害更高）
        if (wrongCount > 0 && quiz.optBoolean("revEngaged", false)) {
            double mult = Math.min(1.5 + 0.25 * (wrongCount - 1), 2.0);
            revTag.setText("再战 · 伤害 ×" + mult);
            revTag.setVisibility(VISIBLE);
        } else {
            revTag.setText("");
            revTag.setVisibility(INVISIBLE);
        }
        // 题目提示
        String prompt;
        if ("en2cn".equals(qtype)) prompt = "选择正确的中文释义";
        else if ("cn2en".equals(qtype)) prompt = "选择正确的英文单词";
        else if ("judge".equals(qtype)) prompt = "这个释义对吗？";
        else if ("form".equals(qtype)) prompt = "一词多形 · 选择正确的变形";
        else if ("en2en".equals(qtype)) prompt = "英英模式 · 根据英文释义选单词";
        else if ("sense".equals(qtype)) prompt = "熟词生义 · 根据释义选单词";
        else prompt = "根据释义默写英文单词";
        promptTxt.setText(prompt);

        spellInput = null;
        answerArea.removeAllViews();
        tileRow = null;
        confirmBtn = null;
        judgeMeaning.setVisibility(GONE);
        optionViews.clear();
        optionValues.clear();
        tileViews.clear();
        tileLen = 0;

        LinearLayout col = column();
        col.setGravity(Gravity.CENTER);
        answerArea.addView(col, new LayoutParams(-1, -2));

        boolean quick = "quick".equals(mode);
        qBody.setTextSize(word.length() > 14 ? 24 : word.length() > 10 ? 30
                : word.length() > 8 ? 36 : compact ? 37 : quick ? 46 : 42);
        qBody.setText(word);
        switch (qtype) {
            case "judge": {
                String shown = quiz.optString("judgeShown", "");
                judgeMeaning.setText(shown.isEmpty() ? mean : shown);
                judgeMeaning.setVisibility(VISIBLE);
                LinearLayout buttons = row();
                buttons.addView(judgementButton(true), weight());
                buttons.addView(spacer(10));
                buttons.addView(judgementButton(false), weight());
                col.addView(buttons);
                break;
            }
            case "en2cn":
                addOptions(col, quiz.optJSONArray("options"));
                break;
            case "cn2en":
                qBody.setText(mean);
                qBody.setTextSize(mean.length() > 12 ? 23 : compact ? 27 : 31);
                addOptions(col, quiz.optJSONArray("options"));
                break;
            case "form": {
                String label = quiz.optString("formLabel", "");
                if (!label.isEmpty()) promptTxt.setText("选择这个词的" + label);
                addOptions(col, quiz.optJSONArray("options"));
                break;
            }
            case "en2en":
                qBody.setText(quiz.optString("d2", ""));
                qBody.setTextSize(20);
                addOptions(col, quiz.optJSONArray("options"));
                break;
            case "sense":
                qBody.setText(quiz.optString("senseMean", ""));
                qBody.setTextSize(25);
                addOptions(col, quiz.optJSONArray("options"));
                break;
            case "spell": {
                qBody.setText(mean);
                qBody.setTextSize(mean.length() > 12 ? 21 : compact ? 24 : 27);
                buildTiles(col, word.length());
                LinearLayout spellRow = row();
                spellInput = new EditText(getContext());
                spellInput.setSingleLine(true);
                // V13.25：普通 QWERTY 键盘（非密码变体、无自动大写、无联想纠错）。
                // 仅 TYPE_CLASS_TEXT | NO_SUGGESTIONS，不含 VISIBLE_PASSWORD/CAP_* 变体。
                spellInput.setInputType(InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                // V13.27：仅允许英文字母（大写自动转小写），过滤数字/空格/标点/中文；长度限词长
                final int spellLen = word.length();
                InputFilter letterLowerFilter = (source, start, end, dest, dstart, dend) -> {
                    boolean changed = false;
                    StringBuilder sb = new StringBuilder();
                    for (int i = start; i < end; i++) {
                        char c = source.charAt(i);
                        if (c >= 'A' && c <= 'Z') { sb.append(Character.toLowerCase(c)); changed = true; }
                        else if (c >= 'a' && c <= 'z') { sb.append(c); }
                        else { changed = true; } // 丢弃非字母
                    }
                    return changed ? sb.toString() : null;
                };
                spellInput.setFilters(new InputFilter[]{ letterLowerFilter, new InputFilter.LengthFilter(spellLen) });
                spellInput.setFocusable(true);
                spellInput.setFocusableInTouchMode(true);
                spellInput.setTextColor(Ui.TXT);
                spellInput.setHintTextColor(Ui.MUT);
                spellInput.setHint(word.isEmpty() ? "输入英文拼写" : "输入 " + word.length() + " 个字母");
                spellInput.setContentDescription("输入英文拼写，自动转为小写");
                spellInput.setBackground(Ui.card(15, Ui.WHITE, 1, Ui.LINE));
                spellInput.setMinHeight(dp(50));
                spellInput.setPadding(dp(14), dp(9), dp(14), dp(9));
                spellInput.setTextSize(17);
                spellInput.setOnFocusChangeListener((field, focused) -> {
                    if (answering) field.setBackground(Ui.card(15, Ui.WHITE, 1, focused ? Ui.BLUE : Ui.LINE));
                });
                spellInput.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
                // V11.5 字母格实时同步（只读不回写，绝不干扰输入顺序/删除键）
                // V14.0.1 后置强制小写：部分输入法可绕过 InputFilter 直接提交大写，这里兜底
                //   把 EditText 内容统一转小写（保光标在末尾），保证输入框与字母格永不出现大写。
                final android.text.TextWatcher spellWatcher = new android.text.TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                    @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
                    @Override public void afterTextChanged(android.text.Editable e) {
                        if (spellInput == null || e != spellInput.getText() || !answering) return;
                        String s = e.toString();
                        boolean hasUpper = false;
                        for (int i = 0; i < s.length(); i++) {
                            char ch = s.charAt(i);
                            if (ch >= 'A' && ch <= 'Z') { hasUpper = true; break; }
                        }
                        if (hasUpper) {
                            // 迭代1：转小写时保持原光标位置（clamp 到安全范围），不再强制弹到末尾，
                            //   避免用户在中间插入/删除字母时焦点丢失。
                            int sel = spellInput.getSelectionStart();
                            if (sel < 0) sel = s.length();
                            String lower = s.toLowerCase(Locale.ROOT);
                            spellInput.removeTextChangedListener(this);
                            spellInput.setText(lower);
                            spellInput.setSelection(Math.min(sel, lower.length()));
                            spellInput.addTextChangedListener(this);
                            s = lower;
                        }
                        syncTiles(s);
                    }
                };
                spellInput.addTextChangedListener(spellWatcher);
                // 回车/完成：走与选项提交完全一致的 submit() 判定逻辑
                spellInput.setOnEditorActionListener((v, id, ev) -> {
                    if (v != spellInput || !v.isAttachedToWindow()) return false;
                    if (id == EditorInfo.IME_ACTION_DONE || id == EditorInfo.IME_ACTION_GO
                            || id == EditorInfo.IME_ACTION_SEND || id == EditorInfo.IME_ACTION_SEARCH
                            || id == EditorInfo.IME_ACTION_NEXT || id == EditorInfo.IME_ACTION_UNSPECIFIED) {
                        submitSpell();
                        return true;
                    }
                    return false;
                });
                spellRow.addView(spellInput, new LinearLayout.LayoutParams(0, -2, 1f));
                confirmBtn = Ui.button(getContext(), "确认", Ui.BLUE, Ui.WHITE, false);
                confirmBtn.setMinHeight(dp(50));
                confirmBtn.setMinWidth(dp(74));
                confirmBtn.setBackground(Ui.card(15, Ui.BLUE, 0, 0));
                Ui.answerButton(confirmBtn);
                confirmBtn.setOnClickListener(v -> {
                    if (v == confirmBtn && v.isAttachedToWindow()) submitSpell();
                });
                spellRow.addView(spacer(9));
                spellRow.addView(confirmBtn);
                col.addView(spellRow);
                EditText current = spellInput;
                current.post(() -> {
                    if (current == spellInput && current.isAttachedToWindow()) focusSpell();
                });
                break;
            }
            default:
                showRetry("不支持当前题型", this::nextQuiz);
                return;
        }
        clock.start(timed ? quiz.optDouble("timeLimit", 6) + bonusTime : 0);
        bonusTime = 0;
        if (Ui.motion(getContext())) {
            deal.cancel();
            poseQuestion(0f);
            deal.start();
        } else poseQuestion(1f);
    }

    /** Cards arrive in reading order on a single clock. Never fade out or disable a fresh answer. */
    private void poseQuestion(float t) {
        float travel = settle(Math.min(1f, t * 1.24f));
        qbox.setTranslationY(dp(11) * travel);
        qbox.setScaleX(1f - .037f * travel);
        qbox.setScaleY(1f - .037f * travel);
        qbox.setAlpha(1f - .23f * Math.max(0f, travel));
        if (optionViews.isEmpty()) {
            float rise = settle(t);
            answerArea.setTranslationY(dp(13) * rise);
            answerArea.setAlpha(1f - .20f * Math.max(0, rise));
        } else {
            answerArea.setTranslationY(0f);
            answerArea.setAlpha(1f);
            for (int i = 0; i < optionViews.size(); i++) {
                float delay = .08f + .06f * Math.min(3, i);
                float slide = settle(Math.min(1f, Math.max(0f, (t - delay) / .74f)));
                View card = optionViews.get(i);
                card.setTranslationY(dp(17) * slide);
                card.setAlpha(1f - .26f * Math.max(0f, slide));
            }
        }
    }

    private static float settle(float t) {
        return (1f - t) * (1f - t) * (1f - 1.95f * t);
    }

    private void finishDeal() {
        if (!deal.isStarted()) return;
        deal.cancel();
        poseQuestion(1f);
    }

    private void reveal(View v) {
        v.animate().cancel();
        if (!Ui.motion(getContext())) {
            v.setAlpha(1);
            v.setTranslationY(0);
            return;
        }
        v.setAlpha(.84f);
        v.setTranslationY(dp(4));
        v.animate().alpha(1f).translationY(0f).setDuration(110)
                .setInterpolator(Ui.EASE).start();
    }

    private View judgementButton(boolean yes) {
        String value = yes ? "yes" : "no";
        LinearLayout button = row();
        button.setGravity(Gravity.CENTER);
        button.setMinimumHeight(dp(compact ? 62 : 78));
        button.setBackground(Ui.glass(19));
        button.addView(Ui.icon(getContext(), yes ? "check" : "close", 22, yes ? Ui.GREEN : Ui.RED),
                new LinearLayout.LayoutParams(dp(22), dp(22)));
        button.addView(spacer(8));
        button.addView(Ui.text(getContext(), yes ? "对" : "错", 20, Ui.TXT, true));
        bindOption(button, value);
        return button;
    }

    private void bindOption(LinearLayout button, String answer) {
        optionViews.add(button);
        optionValues.add(answer);
        Ui.answerButton(button);
        button.setOnClickListener(v -> {
            if (!answering || paused || !v.isAttachedToWindow()) return;
            submit(answer, v);
        });
    }

    /** 根据面板实际宽度选择行列。窗口变化只布局一次，不重新绑定答案。 */
    private void addOptions(LinearLayout col, JSONArray options) {
        if (options == null || options.length() == 0) throw new IllegalArgumentException("无可用选项");
        Context c = getContext();
        ChoiceGrid grid = new ChoiceGrid(c, options.length());
        optionMeasure.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 17,
                getResources().getDisplayMetrics()));
        for (int i = 0; i < options.length(); i++) {
            String option = options.optString(i);
            boolean canWrap = option.indexOf(' ') >= 0;
            for (int j = 0; j < option.length() && !canWrap; j++) {
                char ch = option.charAt(j);
                canWrap = ch >= '一' && ch <= '鿿';
            }
            float textWidth = optionMeasure.measureText(option) / (canWrap ? 2 : 1);
            grid.minCellWidth = Math.max(grid.minCellWidth, textWidth + dp(58));
            LinearLayout button = row();
            button.setBackground(Ui.glass(17));
            TextView number = Ui.text(c, Integer.toString(i + 1), 13, Ui.BLUE, true);
            number.setGravity(Gravity.CENTER);
            number.setBackground(Ui.card(9, Ui.CARD2, 0, 0));
            button.addView(number, new LinearLayout.LayoutParams(dp(26), dp(26)));
            button.addView(spacer(9));
            TextView label = Ui.text(c, option, 17, Ui.TXT, false);
            label.setLineSpacing(dp(2), 1f);
            button.addView(label, weight());
            button.setContentDescription("选项 " + (i + 1) + "，" + option);
            bindOption(button, option);
            grid.addView(button);
        }
        col.addView(grid, new LinearLayout.LayoutParams(-1, -2));
    }

    private final class ChoiceGrid extends FrameLayout {
        private final int[] heights;
        private int columns, gap, cell;
        private float minCellWidth;
        private boolean tight;

        ChoiceGrid(Context c, int count) {
            super(c);
            heights = new int[count];
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            gap = dp(compact || shortWindow ? 7 : 10);
            boolean stack = !split && (("quick".equals(mode) && width < dp(480))
                    || (width - gap) * .5f < minCellWidth);
            int count = stack ? 1 : 2;
            if (columns != count || tight != shortWindow) {
                columns = count;
                tight = shortWindow;
                for (int i = 0; i < getChildCount(); i++) {
                    LinearLayout button = (LinearLayout) getChildAt(i);
                    button.setMinimumHeight(dp(tight ? 58 : stack ? (compact ? 50 : 64) : (compact ? 58 : 72)));
                    int pad = dp(tight ? 6 : 9);
                    button.setPadding(dp(tight ? 7 : 11), pad, dp(tight ? 7 : 10), pad);
                    button.getChildAt(1).getLayoutParams().width = dp(tight ? 5 : 9);
                    ((TextView) button.getChildAt(2)).setTextSize(tight ? 16 : stack ? 18 : 17);
                }
            }
            cell = (width - gap * (columns - 1)) / columns;
            int w = MeasureSpec.makeMeasureSpec(cell, MeasureSpec.EXACTLY);
            int total = 0;
            for (int row = 0; row < getChildCount(); row += columns) {
                int end = Math.min(row + columns, getChildCount());
                int h = 0;
                for (int j = row; j < end; j++) {
                    View item = getChildAt(j);
                    item.measure(w, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                    h = Math.max(h, item.getMeasuredHeight());
                }
                for (int j = row; j < end; j++) {
                    View item = getChildAt(j);
                    if (item.getMeasuredHeight() != h) item.measure(w, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
                }
                heights[row] = h;
                total += h + (row == 0 ? 0 : gap);
            }
            setMeasuredDimension(width, total);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int top = 0;
            for (int row = 0; row < getChildCount(); row += columns) {
                for (int j = 0; j < columns && row + j < getChildCount(); j++) {
                    int x = j * (cell + gap);
                    getChildAt(row + j).layout(x, top, x + cell, top + heights[row]);
                }
                top += gap + heights[row];
            }
        }
    }

    /** 长单词自动换行。每行等分宽度，避免固定尺寸字母格挤掉右边几个字母。 */
    private void buildTiles(LinearLayout col, int length) {
        tileLen = length;
        tileRow = column();
        int max = getResources().getConfiguration().fontScale > 1.25f ? 6 : 8;
        int rows = Math.max(1, (length + max - 1) / max);
        int columns = (length + rows - 1) / rows;
        for (int i = 0; i < length; i += columns) {
            LinearLayout line = row();
            line.setGravity(Gravity.CENTER);
            line.setWeightSum(Math.max(6, columns));
            if (i > 0) tileRow.addView(spacer(5));
            for (int j = i; j < Math.min(i + columns, length); j++) {
                TextView tile = Ui.text(getContext(), "", columns > 6 ? 16 : 19, Ui.TXT, true);
                tile.setGravity(Gravity.CENTER);
                tile.setBackground(Ui.glass(10));
                tile.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                tile.setOnClickListener(v -> focusSpell());
                if (j > i) line.addView(spacer(4));
                line.addView(tile, new LinearLayout.LayoutParams(0, dp(42), 1f));
                tileViews.add(tile);
            }
            tileRow.addView(line);
        }
        tileRow.setPadding(0, 0, 0, dp(12));
        col.addView(tileRow);
    }

    /** 只更新改变的字母，避免每次输入都重建整行背景。 */
    private void syncTiles(String typed) {
        if (tileViews.isEmpty()) return;
        String t = typed == null ? "" : typed;
        for (int i = 0; i < tileViews.size(); i++) {
            TextView tile = tileViews.get(i);
            String next = i < t.length() ? String.valueOf(t.charAt(i)) : "";
            if (next.contentEquals(tile.getText())) continue;
            tile.setText(next);
            tile.setTextColor(Ui.BLUE);
            tile.setBackground(next.isEmpty() ? Ui.glass(10) : Ui.card(10, Ui.CARD2, 1, Ui.BLUE));
        }
        if (confirmBtn != null && tileLen > 0 && t.length() == tileLen) pulse(confirmBtn);
    }

    /** 聚焦拼写输入框并弹键盘（点格子/提示时）。 */
    private void focusSpell() {
        try {
            if (!answering || paused || leaving || spellInput == null) return;
            spellInput.requestFocus();
            InputMethodManager imm = (InputMethodManager)
                    getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(spellInput, InputMethodManager.SHOW_IMPLICIT);
            showSpellingArea();
        } catch (Throwable ignore) {}
    }

    /** 选项题对错高亮：答对绿色放大，答错红色抖动；正确答案始终绿框，其余变暗。
     *  V12.9.1 修复：匹配改为 trim+忽略大小写（后端 correct_answer 与选项值可能有
     *  大小写/空格差异），答对项与选中项的文字同步变色，保证答对=绿、答错=红。 */
    private void highlightOptions(String picked, String correct) {
        String c = correct == null ? "" : correct.trim();
        String p = picked == null ? "" : picked.trim();
        for (int i = 0; i < optionViews.size(); i++) {
            View v = optionViews.get(i);
            if (v == null) continue;
            String val = i < optionValues.size() ? optionValues.get(i) : "";
            String vv = val == null ? "" : val.trim();
            boolean isCorrect = vv.equalsIgnoreCase(c);
            boolean isPicked = vv.equalsIgnoreCase(p);
            if (isCorrect) {
                if (v.getBackground() != pickedRight) v.setBackground(Ui.card(17, 0xFFD7F9E7, 2, Ui.GREEN));
                setOptionTextColor(v, Ui.GREEN);
            } else if (isPicked) {
                if (v.getBackground() != pickedWrong) v.setBackground(Ui.card(17, 0xFFFFE1E4, 2, Ui.RED));
                setOptionTextColor(v, Ui.RED);
                shake(v, 135);
            } else {
                v.setAlpha(.68f);
            }
            v.setClickable(false);
        }
    }

    /** V12.9.1 选项内文字（字母徽章+单词）同步变色：答对整卡绿、答错整卡红。 */
    private void setOptionTextColor(View v, int color) {
        try {
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) {
                    View c = g.getChildAt(i);
                    if (c instanceof TextView) ((TextView) c).setTextColor(color);
                    else setOptionTextColor(c, color);
                }
            }
        } catch (Throwable ignore) {}
    }

    /** 纠错揭示在最短反馈时长内完成，长单词末尾不会拖到下一题。 */
    private void spellTilesReveal(String word, boolean correct) {
        boolean animate = Ui.motion(getContext());
        long delay = correct || !animate ? 0 : 65;
        long interval = animate ? 72 / Math.max(1, tileViews.size()) : 0;
        for (int i = 0; i < tileViews.size(); i++) {
            final TextView tile = tileViews.get(i);
            if (!correct) {
                tile.setTextColor(Ui.RED);
                tile.setBackground(Ui.card(10, 0xFFFFECEC, 1, Ui.RED));
            }
            char ch = i < word.length() ? word.charAt(i) : ' ';
            main.postDelayed(() -> {
                if (!tile.isAttachedToWindow()) return;
                tile.setText(String.valueOf(ch));
                tile.setTextColor(Ui.GREEN);
                tile.setBackground(Ui.card(10, 0xFFE3F9EF, 1, 0xFF9FDAC2));
            }, delay + interval * i);
        }
        final EditText input = spellInput;
        input.clearFocus();
        input.setKeyListener(null);
        input.setTextColor(correct ? Ui.GREEN : Ui.RED);
        if (!correct) {
            shake(tileRow, 125);
            main.postDelayed(() -> {
                if (spellInput != input) return;
                input.setText(word);
                input.setTextColor(Ui.GREEN);
            }, delay);
        }
        hideKeyboard();
    }

    private void submitSpell() {
        if (spellInput == null || !answering || paused) return;
        String t = spellInput.getText().toString().trim();
        submit(t.toLowerCase(Locale.ROOT), spellInput);
    }

    /** 按出题时已有的答案立即上色。这里不改血量、连击、进度，也不提前播放结算音效。 */
    private void previewAnswer(String answer, View selected) {
        String truth = quiz.optString("correct", "");
        boolean correct;
        if ("judge".equals(quiz.optString("qtype"))) {
            // 与判题端一致，判断题以当前词书释义和实际展示值为准。
            boolean matches = quiz.optString("mean").equals(quiz.optString("judgeShown", null));
            correct = (matches ? "yes" : "no").equals(answer);
        } else {
            correct = !truth.isEmpty() && truth.trim().toLowerCase(Locale.ROOT)
                    .equals(answer.trim().toLowerCase(Locale.ROOT));
        }
        submittedOption = selected;
        if (selected != null) {
            GradientDrawable tint = correct ? pickedRight : pickedWrong;
            tint.setCornerRadius(dp(selected == spellInput ? 15 : 17));
            selected.setBackground(tint);
            float x = releaseX, y = releaseY;
            if (!releasing) {
                int[] center = location(selected);
                x = center[0];
                y = center[1];
            }
            effects.release(x, y, correct, attackTarget(combo + 1), combo + 1);
        } else {
            qbox.setBackground(questionWrong);
        }
        impactStarted = true;
    }

    private void submit(String answer, View selected) {
        if (!answering || quiz == null || paused || leaving) return;
        answering = false;
        resolving = true;
        remainSec = clock.stop();
        finishDeal();
        previewAnswer(answer, selected);
        try {
            // R2-A：暴击由卡驱动（默认 critChance=0），roll < critChance 则暴击；致命一击改 ×3
            // P0-1：连击≥12 心流沸腾额外 +5% 暴击率（与卡叠加，无卡也可暴击）
            double flowCrit = combo >= GameConfig.FLOW_MAX_COMBO ? GameConfig.FLOW_MAX_CRIT : 0.0;
            double effCrit = critChance + flowCrit;
            boolean crit = effCrit > 0 && Math.random() < effCrit;
            double critMultSend = crit ? this.critMult : 1.0;
            JSONObject body = new JSONObject();
            body.put("word", quiz.optString("word"));
            body.put("qtype", quiz.optString("qtype"));
            body.put("answer", answer);
            body.put("time_limit", quiz.optDouble("timeLimit", 6));
            body.put("remain", remainSec);
            body.put("combo", combo);
            body.put("souls", act.souls);   // V11.8 局内词魂余额随答题上报（击杀增量在后端累加返回）
            body.put("crit", crit);
            body.put("crit_mult", critMultSend);
            body.put("card_mult", bonusDamageMult);   // V11.3 战利品伤害增益
            body.put("shown", quiz.isNull("judgeShown") ? JSONObject.NULL : quiz.optString("judgeShown"));
            body.put("form_key", quiz.optString("formKey", quiz.optString("form_key", "")));
            body.put("book", act.book);   // V13.13：活动词书（CS 书用 cm 判答）
            body.put("mode", mode);
            if ("quick".equals(mode)) body.put("quick_level", act.quickLevel);
            body.put("focus_revenge", focusRevenge);
            if (!"quick".equals(mode) && enemy != null) {
                body.put("enemy_hp", enemy.optInt("hp"));
                body.put("soul_magnet", soulMagnet);
                body.put("kill_kind", enemy.optBoolean("boss", false) ? "boss"
                        : (enemy.optBoolean("elite", false) ? "elite" : "normal"));
                body.put("champion", enemy.optBoolean("champion", false));
            }
            body.put("run_state", runState);
            request("/quiz/answer", body, result -> {
                try {
                    if (result == null) {
                        answerFailed();
                    } else {
                        resolveAnswer(result, answer, crit);
                    }
                } finally {
                    settled();
                }
            });
        } catch (Exception problem) {
            android.util.Log.w("BattleView", "判答请求失败", problem);
            answerFailed();
            settled();
        }
    }

    private void answerFailed() {
        stopStrike(false);
        if (impactStarted) qbox.setBackground(questionGlass);
        impactStarted = false;
        if (submittedOption != null) {
            submittedOption.setBackground(submittedOption == spellInput
                    ? Ui.card(15, Ui.WHITE, 1, Ui.BLUE) : Ui.glass(17));
            submittedOption = null;
        }
        showFeed("未能保存答案，请重试", Ui.RED);
        answering = true;
        if (remainSec > 0) clock.resume();
    }

    private void resolveAnswer(JSONObject res, String answer, boolean crit) {
        try {
            // 回传 run_state（含错词重现）
            JSONObject rs = res.optJSONObject("run_state");
            if (rs != null) runState = rs;
            boolean ok = res.optBoolean("correct", false);
            if (spellInput != null && spellInput.getBackground() != (ok ? pickedRight : pickedWrong)) {
                spellInput.setBackground(Ui.card(15, ok ? 0xFFD7F9E7 : 0xFFFFE1E4, 2, ok ? Ui.GREEN : Ui.RED));
            }
            int damage = res.optInt("damage", 0);
            int wrongCnt = res.optInt("wrong_count", 0);
            // V13.1：本题是否为「错词消化闭环」按比例穿插的错词；答对则给绿色「已攻克」反馈（与紫色复仇区分）
            boolean wasReplay = quiz.optBoolean("wrongReplay", false);
            // P0-2 凝神复仇：连错2次挂的"下一题"标记是一次性——无论本题对错都消耗；答对则伤害额外+25%
            boolean focusRevengeHit = focusRevenge && ok;
            focusRevenge = false;
            int xpGain = res.optInt("xp_gained", 0);
            int newLevel = res.optInt("level", 1);
            String correctAnswer = res.optString("correct_answer", "");
            // R2-B：以权威 souls 余额刷新展示（后端 answer 响应携带）
            if (res.has("souls")) {
                act.souls = res.optInt("souls", act.souls);
                updateHud();
            }
            // V14.0.1 本局词魂获得量累计（击杀奖励 soul_gain，与结算页「本局收获」同源）
            int soulGain = res.optInt("soul_gain", 0);
            act.soulsGained += soulGain;
            // V14.0.1 新学词收集（结算页 chip）：以后端 is_new_word 权威判定。
            //   旧条件 state=="NEW" 永不成立（SrsEngine 新词 state 是 LEARNING），导致「新学词 0」。
            //   移到公共位置：答对/答错第一次见的词都算「本次新学」。
            if (res.optBoolean("is_new_word", false)
                    && !act.runNewWords.contains(quiz.optString("word"))) {
                act.runNewWords.add(quiz.optString("word"));
            }

            if (ok) {
                combo++;
                questionsInRun++;
                quickDone++;
                correctInRun++;
                maxCombo = Math.max(maxCombo, combo);
                wrongStreak = 0;
                comboNum.setText(String.valueOf(combo));
                quickCount.setText("已刷 " + quickDone + " 词");
                pulse(comboNum);
                // R1-5/6：连击副文案走统一档位助手（5/8 心流档 + 10/20/30 里程碑档）
                comboSub.setText(comboSubText(combo));
                refreshComboNumStyle();   // UI-iteration-05：三档字号+变色（替代旧 setColor）
                updateComboDots(combo);
                // V13.31：首次3连击提示心流（整场一次）
                if (!comboHintShown && combo == 3) {
                    comboHintShown = true;
                    comboHint.show("3 连击  ·  再连 2 击进入心流", Ui.PURPLE, 850);
                }
                if (combo > 5 && combo % 5 == 0) showComboBanner(combo);
                if (combo >= GameConfig.FLOW_BASE_COMBO) {
                    if (!flowOn) { flowOn = true; flowTier = 1; triggerFlow(); }
                    if (!"quick".equals(mode)) {
                        int flowGain = flowSoulPerAnswer(combo);
                        act.souls += flowGain;
                        act.soulsGained += flowGain;   // V14.0.1 心流奖励计入本局获得
                        updateHud();
                    }
                    maybeEscalateFlow(combo);
                }
                // V14.0.1 新学词收集已移到 submit 公共位置（对错都算），此处删除旧 state=="NEW" 条件
                // V7.0 成就解锁金色 toast（后端 new_ach 数组）；R3：key 经 MainActivity.achName 集中映射为中文名，不再直弹英文 key
                JSONArray na = res.optJSONArray("new_ach");
                if (na != null && na.length() > 0) {
                    StringBuilder sb = new StringBuilder("解锁成就 · ");
                    for (int i = 0; i < na.length(); i++) {
                        if (i > 0) sb.append("、");
                        sb.append(MainActivity.achName(na.optString(i)));
                    }
                    feed.show(sb.toString(), Ui.GOLD, 1800);
                }
                // V13.2 毕业里程碑：拼写走完4步毕业瞬间的轻量小庆祝（短横幅+光环，≤1s，非模态不阻塞下一题）
                if (res.optBoolean("just_graduated", false)) showGraduationSpark();
                refreshGoal();
                // V11.5 答题反馈：选项题高亮答对的选项（绿框+放大，其余变暗）；拼写题格子逐个点亮
                boolean isSpell = "spell".equals(quiz.optString("qtype"));
                if (isSpell) {
                    spellTilesReveal(correctAnswer, true);
                } else {
                    highlightOptions(answer, correctAnswer);
                }
                // 英文与中文的正解都在同一反馈层展示，不用全屏飘字遮住释义。
                hideKeyboard();
                boolean judgeWrongOk = "judge".equals(quiz.optString("qtype")) && "no".equals(correctAnswer);
                // V13.4 form 题同选择题：答对也展示「正确单词：xxx」，1.2s 可读
                boolean choiceOk = "en2cn".equals(quiz.optString("qtype"))
                        || "cn2en".equals(quiz.optString("qtype"))
                        || "form".equals(quiz.optString("qtype"))
                        || "en2en".equals(quiz.optString("qtype"))
                        || "sense".equals(quiz.optString("qtype"));
                String jmOk = judgeWrongOk ? res.optString("correct_mean", "") : "";
                String okTxt = "";
                if (enemyDetails.isShown()) {
                    okTxt = "伤害 +" + damage;
                    if (xpGain > 0) okTxt += "  ·  +" + xpGain + " XP";
                    if (combo > 1) okTxt += "  ·  连击 ×" + combo;
                }
                if (wasReplay && res.optBoolean("digested", false)) okTxt += "\n已攻克错词";
                else if (focusRevengeHit) okTxt += "\n凝神复仇 · 伤害 +25%";
                if (judgeWrongOk && !jmOk.isEmpty()) {
                    okTxt += "\n正确释义：" + jmOk;
                } else if (choiceOk && !correctAnswer.isEmpty()) {
                    okTxt += "\n正确" + ("en2cn".equals(quiz.optString("qtype")) ? "释义：" : "单词：") + correctAnswer;
                }
                showAnswerResult(true, okTxt.trim());
                if (newLevel > playerLevel) {
                    playerLevel = newLevel;
                    onLevelUp();
                } else playerLevel = newLevel;
                // R2-A：汲词 lifesteal——答对按造成伤害 10% 回血
                if (lifestealPct > 0 && hp < maxHp) {
                    int heal = (int) Math.round(damage * lifestealPct);
                    if (heal > 0) {
                        hp = Math.min(maxHp, hp + heal);
                        updateHud();
                        showFeed("汲词 · 生命 +" + heal, Ui.GREEN);
                    }
                }
                if ("quick".equals(mode)) {
                    boolean big = crit || wrongCnt > 0 || focusRevengeHit;
                    boolean emphatic = big || AttackPath.milestone(combo);
                    View slot = attackTarget(combo);
                    effects.confirm(slot, emphatic, false, combo, comboNum, animated -> {
                        if (!paused) impact(emphatic ? Sfx.CRIT : Sfx.HIT);
                        if (animated) pulse(slot);
                    });
                    drawNextQuiz(true);
                } else {
                    hitEnemy(damage, crit, wrongCnt > 0 || focusRevengeHit, soulGain);
                }
            } else {
                questionsInRun++;
                // R2-A：势如破竹 unstop——答错连击减半（向下取整）而非清零
                int prevFill = Math.max(0, Math.min(5, combo));   // R1-2：清槽前已点亮格数
                combo = comboHalved ? combo / 2 : 0;
                comboNum.setText(String.valueOf(combo));          // comboNum 同步回落
                refreshComboNumStyle();   // UI-iteration-05：答错断连击自然回落 24 金
                // R1-2：答错槽「红闪→塌缩清空」动画（≤350ms），结束后回到新连击态
                collapseComboDots(prevFill, combo);
                comboSub.setText(comboSubText(combo));
                wrongInRun++;
                flowOn = false;
                flowTier = 0;   // P0-1：断连击复位心流档，不残留 +2/+3 或 +5%
                wrongStreak++;
                // P0-2 凝神策略化：连错 2 次 → 显式紫色横幅 + 下一题限时 +2 秒 + 挂复仇标记（下一题答对伤害+25%）
                if (wrongStreak >= 2) {
                    bonusTime += 2;
                    if (timed) showFlowBanner("连错 2 次 · 下一题加 2 秒", Ui.PURPLE);
                    else if (!"quick".equals(mode)) showFlowBanner("凝神复仇 · 下题答对伤害 +25%", Ui.PURPLE);
                    focusRevenge = true;
                    wrongStreak = 0;
                }
                // 记录本层错词（复习之泉素材，按出错次数累计≈顽固优先）+ 结算页错词 chip
                String w = quiz.optString("word", "");
                if (!w.isEmpty()) {
                    String pos = quiz.optString("pos", "");
                    String mean = quiz.optString("mean", "");
                    String[] prev = layerWrong.get(w);
                    int cnt = prev == null ? 1 : Integer.parseInt(prev[2]) + 1;
                    layerWrong.put(w, new String[]{pos, mean, String.valueOf(cnt)});
                    if (!act.runWrongWords.contains(w)) act.runWrongWords.add(w);
                }
                quickDone++;
                quickCount.setText("已刷 " + quickDone + " 词");
                int healthBefore = hp;
                if ("quick".equals(mode)) {
                    impact(Sfx.HURT);
                } else {
                    hitPlayer(enemy.optInt("atk", 10));
                }
                int dmgTaken = Math.max(0, healthBefore - hp);
                String hurtPre = dmgTaken > 0 ? "生命 -" + dmgTaken + " · " : "";
                refreshGoal();
                if ("spell".equals(quiz.optString("qtype")) && spellInput != null) {
                    showAnswerResult(false, hurtPre + "正确答案：" + correctAnswer);
                    spellTilesReveal(correctAnswer, false);
                } else {
                    // V11.6 judge 题把 yes/no 转成 对/错 展示，与按钮高亮一致
                    // V12.4：判断题答错补上正确释义（correct_mean），选择题照旧显示正确选项
                    String display;
                    if ("judge".equals(quiz.optString("qtype"))) {
                        String jm = res.optString("correct_mean", "");
                        display = ("yes".equals(correctAnswer) ? "对" : "错")
                                + (jm.isEmpty() ? "" : "，释义：" + jm);
                    } else {
                        display = correctAnswer;
                    }
                    // V16.0：答错反馈停留自定义时长
                    showAnswerResult(false, hurtPre + "正确答案：" + display);
                    // V11.5 选项题答错：选中项红抖 + 正确答案绿框高亮
                    highlightOptions(answer, correctAnswer);
                }
                if (hp <= 0) finishRun(false);
                else drawNextQuiz(true);
            }
        } catch (RuntimeException error) {
            // 后端已经记过一次答案，不能重提同一道题。
            android.util.Log.w("BattleView", "判答显示失败", error);
            showRetry("未能显示结果", this::nextQuiz);
        }
    }

    // ── 敌人/玩家受击 ─────────────────────────

    private void impact(int kind) {
        Sfx.play(getContext(), kind);
        Ui.impact(getContext(), kind);
    }

    private View attackTarget(int nextCombo) {
        if (!"quick".equals(mode)) return portrait;
        return comboDots[Math.min(comboDots.length, Math.max(1, nextCombo)) - 1];
    }

    private void stopStrike(boolean settle) {
        effects.clear(settle);
        kick.cancel();
        enemyCard.setTranslationX(0);
        enemyCard.setTranslationY(0);
    }

    /** HP and progression are committed immediately. The shot owns only the visible reaction. */
    private void hitEnemy(int damage, boolean crit, boolean revenge, int soulGain) {
        int left = Math.max(0, enemy.optInt("hp", 0) - damage);
        int full = Math.max(1, enemy.optInt("maxHp", 100));
        try {
            enemy.put("hp", left);
        } catch (org.json.JSONException invalid) {
            stopStrike(false);
            showRetry("无法刷新敌人", this::nextQuiz);
            return;
        }
        boolean defeated = left == 0;
        boolean heavy = crit || revenge || defeated || AttackPath.milestone(combo);
        int accent = crit || defeated ? Ui.GOLD : revenge ? Ui.PURPLE : Ui.RED;
        boolean sacrifice = killViaSacrifice;
        float ratio = left / (float) full;
        effects.confirm(portrait, heavy, defeated, combo, comboNum, animated -> {
            enemyHp.setRatio(ratio);
            enemyHp.setCritical(ratio > 0 && ratio <= .30f);
            hpNumTxt.setText(left + " / " + full);
            hpNumTxt.setTextColor(Ui.RED);
            if (paused) return;
            impact(defeated ? Sfx.KILL : heavy ? Sfx.CRIT : Sfx.HIT);
            if (animated) {
                enemyHp.flashHit();
                pulse(hpNumTxt);
                portrait.strike(heavy, defeated);
                kick.cancel();
                recoil = dp(defeated ? 8 : heavy ? 6 : 3.5f);
                kick.setDuration(heavy ? 178 : 142);
                kick.start();
            }
            String label = crit ? "暴击  " : revenge ? "复仇  " : "";
            damagePop.show(label + "−" + damage, accent, heavy ? 480 : 390);
            if (defeated) {
                showFeed(sacrifice ? "献祭击杀 · 未获得词魂" : "击败敌人 · 词魂 +" + soulGain, Ui.GOLD);
            }
        });
        refreshGoal();
        if (defeated) onKill();
        else drawNextQuiz(true);
    }

    private void hitPlayer(int atk) {
        // V13.26：双刃剑——受到的伤害 ×1.2（先放大再扣盾，与卡面"受到伤害+20%"一致）
        if (doubleedged) atk = (int) Math.round(atk * 1.2);
        // R2-A：错词护盾 shield——按点抵挡伤害（优先扣盾）
        if (shield > 0) {
            int absorbed = Math.min(shield, atk);
            shield -= absorbed;
            atk -= absorbed;
            if (absorbed > 0) showFeed("护盾抵挡 " + absorbed + " 点", Ui.CYAN);
        }
        hp = Math.max(0, hp - atk);
        // R2-A：不朽 immortal——致命伤以 1 HP 存活一次
        if (hp <= 0 && immortal && !immortalUsed) {
            immortalUsed = true;
            hp = 1;
            showFeed("不朽 · 抵挡致命伤害，保留 1 点生命", Ui.GOLD);
        }
        // V12.9 复苏——祭坛永久祝福，每局免死复活（1HP 存活），按等级计次
        if (hp <= 0 && reviveUsed < reviveLv) {
            reviveUsed++;
            hp = 1;
            showFeed("复苏 · 恢复 1 点生命（" + reviveUsed + "/" + reviveLv + "）", Ui.GOLD);
        }
        // V13.0 圣辉复活——彩蛋专属，与复苏独立，每局 1 次
        if (hp <= 0 && saintLv && !saintReviveUsed) {
            saintReviveUsed = true;
            hp = 1;
            showFeed("圣辉 · 恢复 1 点生命", Ui.PURPLE);
        }
        updateHud();
        impact(Sfx.HURT);
        playerHp.flashHit();
        if (heart.isShown()) {
            shake(heart, 135);
            effects.hurt(heart);
        }
    }

    private void updateComboDots(int combo) { applyComboDots(combo, true); }

    private void applyComboDots(int combo, boolean animate) {
        int fill = Math.max(0, Math.min(comboDots.length, combo));
        for (int i = 0; i < comboDots.length; i++) {
            boolean on = i < fill;
            comboFills[i].setColor(on ? (combo >= 5 ? Ui.TEAL : Ui.BLUE) : 0x240B539C);
            if (animate && on && i >= dotFillApplied) pulse(comboDots[i]);
        }
        dotFillApplied = fill;
    }

    private void collapseComboDots(int from, int to) {
        if (!Ui.motion(getContext()) || from == 0) {
            applyComboDots(to, false);
            return;
        }
        for (int i = to; i < from; i++) comboFills[i].setColor(Ui.RED);
        main.postDelayed(() -> { if (combo == to) applyComboDots(to, false); }, 125);
    }

    private void triggerFlow() {
        showFlowBanner("5 连击  ·  进入心流", Ui.TEAL);
        for (View slot : comboDots) pulse(slot);
    }

    private String comboSubText(int combo) {
        if (combo >= 30) return "登峰造极";
        if (combo >= 20) return "势不可挡";
        if (combo >= 12) return "心流沸腾 · 暴击 +5%";
        if (combo >= 10) return "势如破竹";
        if (combo >= 8) return "心流高涨";
        if (combo >= 5) return "心流加成中";
        if (combo > 0) return "再答对 " + (5 - combo) + " 题进入心流";
        return "连续答对 5 题进入心流";
    }

    /** P0-1：心流每答对词魂分档——≥12 +3 / ≥8 +2 / ≥5 +1。 */
    private int flowSoulPerAnswer(int combo) {
        if (combo >= GameConfig.FLOW_MAX_COMBO) return GameConfig.FLOW_SOUL_MAX;
        if (combo >= GameConfig.FLOW_HIGH_COMBO) return GameConfig.FLOW_SOUL_HIGH;
        return GameConfig.FLOW_SOUL_BASE;
    }

    /** 心流升档仅提示一次。 */
    private void maybeEscalateFlow(int combo) {
        int tier;
        if (combo >= GameConfig.FLOW_MAX_COMBO) tier = 3;
        else if (combo >= GameConfig.FLOW_HIGH_COMBO) tier = 2;
        else tier = 1;
        if (tier <= flowTier) return;
        flowTier = tier;
        if (tier >= 3) {
            showFlowBanner(combo + " 连击  ·  暴击 +5%", Ui.TEAL);
        } else if (tier == 2) {
            showFlowBanner(combo + " 连击  ·  心流高涨", Ui.CYAN);
        }
    }

    private void onKill() {
        killsInRun++;
        bonusDamageMult = 1.0;   // 上一轮伤害增益作用于刚击杀的敌人，到此结算重置
        sacrificeBtn.setVisibility(INVISIBLE);
        killViaSacrifice = false;
        if ("campaign".equals(mode)) {
            if (!layerFinal) {
                enc++;
                afterFeedback(this::spawnEnemy);
                return;
            }
            if (layer >= GameConfig.LAYER_COUNT) {
                finishRun(true);
                return;
            }
        }
        afterFeedback(shouldDrawReward() ? this::openRewardDraw : this::openSpring);
    }

    /** 是否翻牌：远征刚击杀的本层末场是精英（自然覆盖第 2、4 层；最终Boss前不翻牌）；无尽冠军（每 5 层）。 */
    private boolean shouldDrawReward() {
        if ("campaign".equals(mode)) return enemy != null && enemy.optBoolean("elite", false);
        if ("endless".equals(mode)) return layer % 5 == 0;
        return false;
    }

    /** 进入下一层。 */
    private void advanceLayer() {
        layer++;
        enc = 0;   // V12.0：进入新层，本层场次归零
        if (pendingBless) {
            bonusDamageMult = 1.30;   // V12.9 临时祝福：下一层伤害 +30%
            pendingBless = false;
        }
        spawnEnemy();
    }

    /** 关卡浮层不复用旧页面的输入焦点和倒计时。 */
    private void showSheet(BattleSheet sheet) {
        stopStrike(false);
        if (overlayView != null) removeView(overlayView);
        for (BattleMessage message : messages) message.hideNow();
        content.setVisibility(INVISIBLE);
        overlayView = sheet;
        addView(sheet, new LayoutParams(-1, -1));
    }

    private void clearOverlays() {
        if (overlayView != null) removeView(overlayView);
        if (pauseOverlay != null) removeView(pauseOverlay);
        overlayView = pauseOverlay = null;
        content.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        content.setVisibility(VISIBLE);
    }

    private void openRewardDraw() { drawCards(false); }

    private void drawCards(boolean rerolled) {
        JSONObject body = params("kind", layerKind(), "layer", layer, "mode", mode,
                "pity", pity, "epic_pity", epicPity);
        request("/card/draw", body, draw -> {
            if (draw != null) {
                pity = draw.optInt("pity", pity);
                epicPity = draw.optInt("epicPity", epicPity);
            }
            showSheet(new RewardDrawView(getContext(), draw, rerollCost(), act.souls,
                    new RewardDrawView.OnReward() {
                        @Override public void onReward(JSONObject card) {
                            if (card != null) {
                                act.runCards++;
                                applyCard(card);
                            }
                            openSpring();
                        }

                        @Override public void onReroll() {
                            if (rerolled) return;
                            buyReroll(success -> {
                                if (success) drawCards(true);
                                else if (overlayView instanceof RewardDrawView)
                                    ((RewardDrawView) overlayView).refreshFailed();
                            });
                        }
                    }, rerolled));
        });
    }

    private void buyReroll(ShopView.Result result) {
        request("/shop/buy", params("item", "reroll", "price", rerollCost(), "souls", act.souls),
                buy -> {
                    boolean ok = buy != null && buy.optBoolean("ok", false);
                    if (ok) {
                        act.souls = buy.optInt("souls", act.souls);
                        updateHud();
                    }
                    result.done(ok);
                });
    }

    private void openSpring() {
        showSheet(new SpringView(getContext(), layerWrong, hp, maxHp, new SpringView.OnSpring() {
            @Override public void onHeal(int newHp) {
                hp = Math.max(0, Math.min(maxHp, newHp));
                updateHud();
            }
            @Override public void onDone() {
                openShop();
            }
        }));
    }

    private void openShop() {
        layerWrong.clear();
        showSheet(new ShopView(getContext(), act.souls, buildShopItems(), rerollCost(), new ShopView.OnShop() {
            @Override public void onBuy(String kind, int price, JSONObject card, ShopView.Result result) {
                String item = "heal".equals(kind) ? "potion" : kind;
                JSONObject body = params("item", item, "price", price, "souls", act.souls,
                        "rarity", card != null ? card.optInt("rarity") : price >= 150 ? 2 : price >= 85 ? 1 : 0);
                request("/shop/buy", body, buy -> {
                    boolean success = buy != null && buy.optBoolean("ok", false);
                    result.done(success);
                    if (!success) return;
                    act.souls = buy.optInt("souls", act.souls);
                    switch (kind) {
                        case "heal":
                            healAdd(30);
                            break;
                        case "bless":
                            pendingBless = true;
                            break;
                        case "card":
                            act.runCards++;
                            JSONObject chosen = card != null ? card : buy.optJSONObject("card");
                            if (chosen != null) applyCard(chosen);
                            else applyShopCard(price);
                            break;
                    }
                    updateHud();
                });
            }

            @Override public void onReroll(ShopView.Result result) {
                buyReroll(success -> {
                    result.done(success);
                    if (success) openShop();
                });
            }

            @Override public void onLeave() {
                clearOverlays();
                advanceLayer();
            }
        }));
    }

    /** V12.9 刷新费：远征固定 25；无尽 25 + 2×层，封顶 60（后期通胀出口）。 */
    private int rerollCost() {
        if ("endless".equals(mode)) return Math.min(60, CardCatalog.REROLL_COST + 2 * layer);
        return CardCatalog.REROLL_COST;
    }

    /** V12.8.3 商店商品动态生成：血药/祝福固定价，三卡槽按当前难度（敌人类型+层数）抽稀有度，卡价随层数上浮。 */
    private java.util.List<ShopView.Item> buildShopItems() {
        java.util.List<ShopView.Item> out = new java.util.ArrayList<>();
        out.add(new ShopView.Item("heal", "血药", "恢复 30 点生命", CardCatalog.PRICE_POTION, null));
        out.add(new ShopView.Item("bless", "临时祝福", "对下个敌人的伤害 +30%", CardCatalog.PRICE_BLESS, null));
        JSONArray slots = CardCatalog.shopSlots(layerKind(), layer, "endless".equals(mode), WordBank.get().rnd);
        for (int i = 0; i < slots.length(); i++) {
            JSONObject s = slots.optJSONObject(i);
            JSONObject c = s != null ? s.optJSONObject("card") : null;
            if (c == null) continue;
            int rare = c.optInt("rarity", 0);
            int base = rare >= 2 ? CardCatalog.PRICE_CARD_EPIC
                    : rare == 1 ? CardCatalog.PRICE_CARD_RARE : CardCatalog.PRICE_CARD_COMMON;
            int price = CardCatalog.shopPrice(base, layer);
            String prefix = rare >= 2 ? "史诗卡" : rare == 1 ? "稀有卡" : "普通卡";
            out.add(new ShopView.Item("card", prefix + " · " + c.optString("name", "词典卡"),
                    c.optString("effect", "战斗加成"), price, c));
        }
        return out;
    }

    /** GAP-01：商店买卡真实效果（普通=回血15 / 稀有=攻击增益+25% / 史诗=攻击增益+50%）。 */
    private void applyShopCard(int price) {
        if (price >= 150) {
            bonusDamageMult = 1.5;
        } else if (price >= 85) {
            bonusDamageMult = 1.25;
        } else {
            healAdd(15);
        }
    }

    /** V12.9 统一回血：不超过最大生命（体魄），同步血条。 */
    private void healAdd(int add) {
        hp = Math.min(maxHp, hp + add);
        playerHp.setRatio(maxHp > 0 ? hp / (float) maxHp : 0f);
    }

    /** GAP-01：应用后端词典卡（card={id,name,rarity,effect}），按 id 接线战斗效果。 */
    private void applyCard(JSONObject card) {
        if (card == null) return;
        try {
            String id = card.optString("id", "");
            String name = card.optString("name", "词典卡");
            int rarity = card.optInt("rarity", 0);
            int color = rarity >= 2 ? Ui.PURPLE : rarity == 1 ? Ui.GOLD : Ui.CYAN;
            // 同名卡按 id 聚合，兼容 API 22 的 Map。
            if (!activeCardNames.containsKey(id)) activeCardNames.put(id, name);
            Integer count = activeCardCounts.get(id);
            activeCardCounts.put(id, count == null ? 1 : count + 1);
            if (!activeCardColors.containsKey(id)) activeCardColors.put(id, color);
            refreshActiveCardsRow(color);
            switch (id) {
                // ── 暴击类（R2-A：接暴击机制）──
                case "flash":        critChance += 0.15; break;                 // 灵光乍现：15% 暴击
                case "critstorm":    critChance += 0.25; break;                 // 暴击风暴：+25% 暴击率
                case "deadly":       critMult = 3.0; critChance += 0.10; break;  // 致命一击：暴击×3 + 10% 暴击率
                // ── 连击类 ──
                case "unstop":       comboHalved = true; break;                 // 势如破竹：答错连击减半
                case "combolightning": bonusDamageMult = Math.max(bonusDamageMult, 1.15); break; // 连击闪电
                case "combomaster":  bonusDamageMult = Math.max(bonusDamageMult, 1.1); break;      // 连击大师
                // ── 护盾/吸血/词魂/不朽（R2-A：机制型卡）──
                case "shield":       shield = 6; break;                        // 错词护盾：开局 6 盾
                case "lifesteal":    lifestealPct = 0.10; break;                // 汲词：答对按伤害 10% 回血
                case "soulmagnet":   soulMagnet = true; break;                  // 词魂引力：胜利词魂 +30%
                case "immortal":     immortal = true; break;                    // 不朽：致命伤以 1 HP 存活一次
                // ── 时间类 ──
                case "warmup":      bonusTime += 2; break;                     // 热身：战斗前 3 题限时+2s
                case "timectrl":    bonusTime += 3; break;                     // 时间掌控：限时+3s
                case "timewarp":    bonusTime += 4; break;                    // 时间扭曲：限时+4s
                // ── 拼写/伤害类 ──
                case "spellboost":   bonusDamageMult = Math.max(bonusDamageMult, 1.2); break;
                case "spellmaster":  bonusDamageMult = Math.max(bonusDamageMult, 1.1);
                                     healAdd(4); break;
                case "spellchain":   bonusDamageMult = Math.max(bonusDamageMult, 1.2); break;
                case "retreat":      bonusDamageMult = Math.max(bonusDamageMult, 1.15); break;
                case "braver":       bonusDamageMult = Math.max(bonusDamageMult, 1.1); break;
                case "firstblood":   bonusDamageMult = Math.max(bonusDamageMult, 1.2); break;
                case "speednote":    bonusDamageMult = Math.max(bonusDamageMult, 1.1); break;
                case "buildup":      bonusDamageMult = Math.max(bonusDamageMult, 1.1); break;
                case "steady":       healAdd(5); break;
                case "doubleedged":  bonusDamageMult = Math.max(bonusDamageMult, 1.3); doubleedged = true;
                    // V13.36：买到双刃剑后同步刷新 warnTxt 显示含×1.2 的数值
                    if (enemy != null && warnTxt != null) {
                        int baseAtk = enemy.optInt("atk", 10);
                        showAttackCost(Math.round(baseAtk * 1.2f));
                    }
                    break;
                case "wordfire":     bonusDamageMult = Math.max(bonusDamageMult, 1.3); break;
                case "glasscannon":  bonusDamageMult = Math.max(bonusDamageMult, 1.5); break;
                default:
                    // 未识别 id：按稀有度给温和本局增益（不静默拍平为零效果）
                    if (rarity >= 2) bonusDamageMult = Math.max(bonusDamageMult, 1.3);
                    else if (rarity == 1) bonusDamageMult = Math.max(bonusDamageMult, 1.1);
                    else healAdd(5);
                    break;
            }
        } catch (Throwable ignore) {}
    }

    /** 可横向查看所有已生效词典卡。 */
    private void refreshActiveCardsRow(int lastColor) {
        if (activeCardsRow == null) return;
        activeCardsRow.removeAllViews();
        if (activeCardNames.isEmpty()) {
            activeCardsRow.setVisibility(GONE);
            if (activeCardsScroll != null) activeCardsScroll.setVisibility(GONE);
            return;
        }
        activeCardsRow.setVisibility(VISIBLE);
        int i = 0;
        for (java.util.Map.Entry<String, String> e : activeCardNames.entrySet()) {
            String id = e.getKey();
            String name = e.getValue();
            int n = activeCardCounts.containsKey(id) ? activeCardCounts.get(id) : 1;
            int c = activeCardColors.containsKey(id) ? activeCardColors.get(id) : lastColor;
            String label = n > 1 ? name + " ×" + n : name;
            TextView chip = Ui.text(getContext(), label, 12, c, true);
            chip.setPadding(dp(9), dp(4), dp(9), dp(4));
            chip.setBackground(Ui.glass(10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            if (i > 0) lp.leftMargin = dpc(5);
            activeCardsRow.addView(chip, lp);
            i++;
        }
        if (activeCardsScroll != null) activeCardsScroll.setVisibility(VISIBLE);
    }

    private void finishRun(boolean win) {
        if (leaving) return;
        // 结算已确定。最后一次反馈仍可看完，返回键和切后台均不可把战绩改为放弃。
        leaving = true;
        afterFeedback(() -> {
            act.result().onFinish(win, mode, layer, wrongInRun, combo,
                    questionsInRun, correctInRun, maxCombo, killsInRun);
            act.show(MainActivity.Screen.RESULT);
        });
    }

    /** 返回键优先处理当前浮层。消费提交期间不能穿透到下一层。 */
    public void onBack() {
        if (leaving) return;
        if (paused) {
            resumeGame();
            return;
        }
        if (overlayView instanceof RewardDrawView) {
            if (!((RewardDrawView) overlayView).isPending()) openSpring();
            return;
        }
        if (overlayView instanceof SpringView) {
            openShop();
            return;
        }
        if (overlayView instanceof ShopView) {
            if (((ShopView) overlayView).isPending()) return;
            clearOverlays();
            advanceLayer();
            return;
        }
        if (enemyDetails.isShown() && feedbackAction == null) {
            setDetailsExpanded(false, true);
            return;
        }
        pause(PauseCause.USER);
    }

    /** 来电或进入后台只暂停战斗，不触发返回键的跳过选卡、前往商店或推进楼层。 */
    public void onHostPause() {
        pause(PauseCause.INTERRUPTION);
    }

    private void pause(PauseCause cause) {
        if (paused || leaving || overlayView != null) return;
        // 最后一击已生效时直接等候结算。
        if (hp <= 0 || ("campaign".equals(mode) && layerFinal && layer >= GameConfig.LAYER_COUNT
                && enemy != null && enemy.optInt("hp", 1) <= 0)) return;
        if (resolving) {
            if (pendingPause == null) pendingPause = cause;
            return;
        }
        paused = true;
        stopStrike(true);
        finishDeal();
        if (feedbackAction != null) {
            main.removeCallbacks(autoAdvance);
            feedbackRemaining = Math.max(0, feedbackDeadline - SystemClock.uptimeMillis());
            feedback.setVisibility(INVISIBLE);
        }
        clock.stop();
        hideKeyboard();
        if (spellInput != null) spellInput.clearFocus();
        boolean interrupted = cause == PauseCause.INTERRUPTION;
        if ("quick".equals(mode)) {
            showConfirmDialog(interrupted ? "快刷已暂停" : "退出快刷？",
                    "已刷 " + quickDone + " 词，学习进度和错词已保存。",
                    "继续刷", "退出");
        } else if ("endless".equals(mode)) {
            showConfirmDialog(interrupted ? "无尽已暂停" : "退出无尽？",
                    "第 " + layer + " 层，答对 " + correctInRun
                    + " 题。\n退出后战绩将记入回顾看板，错词会保留。", "继续战斗", "退出");
        } else {
            showConfirmDialog(interrupted ? "战斗已暂停" : "放弃本层战斗？",
                    "放弃后本局进度和词魂清零，错词会保留。",
                    "继续战斗", "放弃");
        }
    }

    private void showConfirmDialog(String title, String message, String resume, String exit) {
        Context c = getContext();
        content.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        String scene = Positions.sceneFromMode(mode);
        int x = Positions.getX(c, scene, Positions.ANCHOR_CONFIRM);
        int y = Positions.getY(c, scene, Positions.ANCHOR_CONFIRM);
        ScrollView viewport = new ScrollView(c);
        // 按确认框中心坐标重新测量，旋转、分屏和软键盘收起后也不会超出窗口。
        pauseOverlay = new FrameLayout(c) {
            @Override protected void onMeasure(int w, int h) {
                int usable = MeasureSpec.getSize(w) - getPaddingLeft() - getPaddingRight();
                viewport.getLayoutParams().width = Math.max(0, Math.min(dp(348), usable));
                super.onMeasure(w, h);
            }

            @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
                int w = viewport.getMeasuredWidth(), h = viewport.getMeasuredHeight();
                int px = Math.max(getPaddingLeft(), Math.min(r - l - w - getPaddingRight(),
                        Math.round((r - l) * x / 100f) - w / 2));
                int py = Math.max(getPaddingTop(), Math.min(b - t - h - getPaddingBottom(),
                        Math.round((b - t) * y / 100f) - h / 2));
                viewport.layout(px, py, px + w, py + h);
            }
        };
        pauseOverlay.setBackgroundColor(0x47172B47);
        pauseOverlay.setElevation(dp(16));
        pauseOverlay.setOnClickListener(v -> resumeGame());
        pauseOverlay.setPadding(dp(16), dp(12), dp(16), dp(12));

        viewport.setBackground(Ui.card(24, 0xFCFFFFFF, 1, Ui.WHITE));
        viewport.setClickable(true);
        viewport.setClipToOutline(true);
        viewport.setVerticalScrollBarEnabled(false);
        LinearLayout panel = column();
        panel.setPadding(dp(20), dp(22), dp(20), dp(20));
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.addView(Ui.icon(c, "pause", 26, Ui.BLUE), new LinearLayout.LayoutParams(dp(26), dp(26)));
        panel.addView(spacer(10));
        TextView header = Ui.text(c, title, 20, Ui.TXT, true);
        header.setGravity(Gravity.CENTER);
        panel.addView(header);
        TextView detail = Ui.text(c, message, 14, Ui.MUT, false);
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            detail.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED);
        }
        detail.setGravity(Gravity.CENTER);
        detail.setPadding(0, dp(8), 0, dp(20));
        detail.setLineSpacing(dp(4), 1f);
        panel.addView(detail);
        LinearLayout actions = row();
        TextView leave = Ui.button(c, exit, Ui.BG_PILL, Ui.RED, false);
        TextView keep = Ui.button(c, resume, Ui.BLUE, Ui.WHITE, false);
        keep.setMinHeight(dp(46));
        leave.setMinHeight(dp(46));
        Ui.pressable(leave);
        Ui.pressable(keep);
        leave.setOnClickListener(v -> confirmExit());
        keep.setOnClickListener(v -> resumeGame());
        actions.addView(leave, weight());
        actions.addView(spacer(10));
        actions.addView(keep, weight());
        panel.addView(actions);
        viewport.addView(panel, new LayoutParams(-1, -2));
        pauseOverlay.addView(viewport, new LayoutParams(-1, -2));
        addView(pauseOverlay, new LayoutParams(-1, -1));
        reveal(panel);
        header.announceForAccessibility(title + " " + message);
    }

    private void resumeGame() {
        if (!paused || leaving) return;
        paused = false;
        clearOverlays();
        Runnable next = deferred;
        deferred = null;
        // 暂停时后台可能已准备好下一题。恢复阅读计时，也要接收这份结果。
        if (feedbackAction != null) resumeFeedback();
        if (next != null) next.run();
        else if (feedbackAction == null && answering) {
            clock.resume();
            if (spellInput != null) focusSpell();
        }
    }

    /** 快刷和无尽退出时保存本局，远征放弃不记录。等待保存期间不再受理点击。 */
    private void confirmExit() {
        if (!paused || leaving) return;
        leaving = true;
        main.removeCallbacksAndMessages(null);
        feedbackAction = tappedAction = null;
        deferred = null;
        int id = ++runId;
        if ("campaign".equals(mode) || questionsInRun == 0) {
            act.show(MainActivity.Screen.HOME);
            return;
        }
        boolean quick = "quick".equals(mode);
        JSONObject body = params("mode", mode, "layer", quick ? 1 : layer, "win", quick,
                "max_combo", maxCombo, "correct", correctInRun, "questions", questionsInRun,
                "wrong", wrongInRun, "kills", killsInRun, "souls", act.souls, "cards", act.runCards);
        App.DATA.execute(() -> {
            try {
                act.router().dispatch("/progress/finish", "POST", body);
            } catch (Exception problem) {
                android.util.Log.w("BattleView", "保存本局失败", problem);
            }
            main.post(() -> { if (id == runId) act.show(MainActivity.Screen.HOME); });
        });
    }

    @Override protected void onDetachedFromWindow() {
        runId++;
        leaving = true;
        finishDeal();
        stopStrike(false);
        feedbackAction = tappedAction = null;
        deferred = null;
        main.removeCallbacksAndMessages(null);
        clock.stop();
        hideKeyboard();
        releaseTts();
        super.onDetachedFromWindow();
    }

    /** 收起输入法（拼写题提交/切题/退出时调用）。 */
    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager)
                    getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && spellInput != null) {
                imm.hideSoftInputFromWindow(spellInput.getWindowToken(), 0);
            }
        } catch (Throwable ignore) {}
    }

    // ── 短动效与战斗提示 ─────────────────────

    /** 复用主线程坐标缓冲区，调用方在下一次换算前读取坐标值。 */
    private int[] location(View v) {
        v.getLocationInWindow(pointInWindow);
        getLocationInWindow(originInWindow);
        pointInWindow[0] += v.getWidth() / 2 - originInWindow[0];
        pointInWindow[1] += v.getHeight() / 2 - originInWindow[1];
        return pointInWindow;
    }

    private void shake(View v, long ms) {
        if (!Ui.motion(getContext())) return;
        float dx = dp(3);
        ObjectAnimator.ofFloat(v, "translationX", 0, -dx, dx, -dx * .6f, dx * .6f, 0)
                .setDuration(ms).start();
    }

    private void pulse(View v) {
        if (!Ui.motion(getContext())) return;
        v.animate().cancel();
        v.setScaleX(1);
        v.setScaleY(1);
        float scale = v.getWidth() > dp(90) ? 1.02f : 1.09f;
        v.animate().scaleX(scale).scaleY(scale).setDuration(42)
                .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(108).start()).start();
    }

    private void showFeed(String text, int color) {
        feed.show(text, color, 1100);
    }

    private void onLevelUp() {
        feed.show("升级 · " + GameConfig.TITLE_NAMES[GameConfig.titleStage(playerLevel)] + " Lv." + playerLevel,
                Ui.GOLD, 1200);
        main.postDelayed(() -> { if (!paused && !leaving) Sfx.play(getContext(), Sfx.LEVEL); }, 145);
    }

    private void showComboBanner(int n) {
        int color = n >= 20 ? Ui.PURPLE : n >= 15 ? Ui.ORANGE : n >= 10 ? Ui.GOLD : Ui.GREEN;
        showFlowBanner("连续答对 " + n + " 题", color);
    }

    private void showFlowBanner(String text, int color) {
        flowBanner.show(text, color, 900);
    }

    private void showGraduationSpark() {
        showFeed("单词毕业 · 进入长期记忆", Ui.GREEN);
    }

    private int dp(float v) { return Ui.dp(getContext(), v); }
    private View spacer(int h) { return Ui.spacer(getContext(), h); }
}
