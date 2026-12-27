package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.guzifeng.worddungeon.App;
import com.guzifeng.worddungeon.MainActivity;

import java.util.concurrent.Callable;

/** 设置、回顾和复习共用的轻量页面。标题栏固定，列表可独立滚动。 */
abstract class LibraryPage extends LinearLayout {
    private volatile int revision;
    final MainActivity act;
    final LinearLayout header;

    LibraryPage(Context c, String title) {
        super(c);
        act = (MainActivity) c;
        setOrientation(VERTICAL);
        setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        header = Ui.header(c, title, act::onBackPressed);
        addView(header, lp(-1, -2));
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int margin = Math.max(dp(width < dp(350) ? 12 : 16), (width - dp(620)) / 2);
        if (margin != getPaddingLeft()) setPadding(margin, dp(7), margin, 0);
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override protected void onDetachedFromWindow() {
        revision++;
        super.onDetachedFromWindow();
    }

    interface Result<T> { void accept(T value); }

    /** 一个页面只接收最后一次请求的结果，避免快速切换词书或统计周期时回跳。 */
    final <T> void load(Callable<T> query, Result<T> render, Runnable onError) {
        submit(query, render, onError, false);
    }

    /** 已确认的写入不能因为切换页面而取消。 */
    final <T> void write(Callable<T> change, Result<T> render, Runnable onError) {
        submit(change, render, onError, true);
    }

    private <T> void submit(Callable<T> job, Result<T> render, Runnable onError, boolean writing) {
        int token = ++revision;
        App.DATA.execute(() -> {
            // 过时的只读请求无需再占用串行数据队列。
            if (!writing && token != revision) return;
            try {
                T result = job.call();
                act.main().post(() -> {
                    if (token == revision) render.accept(result);
                });
            } catch (Exception e) {
                Log.w("WordDungeon", "读取或保存学习数据失败", e);
                act.main().post(() -> {
                    if (token == revision) onError.run();
                });
            }
        });
    }

    final ScrollView scroll(View content) {
        ScrollView sv = new ScrollView(act);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipToPadding(false);
        sv.setPadding(0, dp(10), 0, dp(24));
        sv.addView(content, new ScrollView.LayoutParams(-1, -2));
        return sv;
    }

    /** 原生进度条沿用同一组背景与填充，翻卡或切词书时仅调整占比。 */
    static void setFraction(View fill, float fraction) {
        LayoutParams params = (LayoutParams) fill.getLayoutParams();
        float weight = Math.max(0f, Math.min(1f, fraction));
        if (params.weight != weight) {
            params.weight = weight;
            fill.requestLayout();
        }
    }

    final void reveal(View target) {
        target.animate().cancel();
        if (!Ui.motion(act)) {
            target.setAlpha(1f);
            target.setTranslationY(0f);
            return;
        }
        target.setAlpha(.82f);
        target.setTranslationY(dp(3));
        target.animate().alpha(1f).translationY(0f).setDuration(135)
                .setInterpolator(Ui.EASE).start();
    }

    final LinearLayout group(LinearLayout body) {
        LinearLayout card = column();
        card.setBackground(Ui.glass(20));
        card.setPadding(dp(15), dp(14), dp(15), dp(14));
        LayoutParams params = lp(-1, -2);
        if (body.getChildCount() > 0) params.topMargin = dp(14);
        body.addView(card, params);
        return card;
    }

    final LinearLayout row() {
        LinearLayout row = new LinearLayout(act);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBaselineAligned(false);
        return row;
    }

    final LinearLayout column() {
        LinearLayout col = new LinearLayout(act);
        col.setOrientation(VERTICAL);
        return col;
    }

    final View iconTile(String icon, int color) {
        FrameLayout tile = new FrameLayout(act);
        tile.setBackground(Ui.card(11, 0x16000000 | (color & 0xFFFFFF), 0, 0));
        tile.addView(Ui.icon(act, icon, 20, color), new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        tile.setLayoutParams(lp(dp(36), dp(36)));
        return tile;
    }

    final void divider(LinearLayout group) {
        View rule = new View(act);
        rule.setBackgroundColor(Ui.LINE);
        group.addView(rule, lp(-1, Math.max(1, dp(.5f))));
    }

    final TextView action(String title, boolean primary, Runnable tap) {
        TextView button = Ui.text(act, title, 15, primary ? Ui.WHITE : Ui.BLUE, true);
        button.setMinHeight(dp(48));
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(8), dp(10), dp(8), dp(10));
        button.setBackground(Ui.card(15, primary ? Ui.BLUE : Ui.CARD2, 0, 0));
        Ui.pressable(button);
        button.setOnClickListener(v -> tap.run());
        return button;
    }

    final TextView text(String label, float sp, int color, boolean bold) {
        return Ui.text(act, label, sp, color, bold);
    }

    final TextView centerText(String label, float sp, int color, boolean bold) {
        TextView t = text(label, sp, color, bold);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    final int dp(float value) { return Ui.dp(act, value); }
    final View gap(int height) { return Ui.spacer(act, height); }
    static LayoutParams lp(int width, int height) { return new LayoutParams(width, height); }
    static LayoutParams stretch() { return new LayoutParams(0, -2, 1f); }
    static LayoutParams fill() { return new LayoutParams(-1, 0, 1f); }
}
