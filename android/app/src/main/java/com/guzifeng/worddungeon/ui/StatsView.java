package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.guzifeng.worddungeon.store.ProgressStore;
import com.guzifeng.worddungeon.store.ProgressStore.RunOverview;
import com.guzifeng.worddungeon.store.ProgressStore.RunRow;
import com.guzifeng.worddungeon.store.ProgressStore.RunSeries;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 成绩总览、可点选的区间图表、模式占比和最近八局。 */
public class StatsView extends LibraryPage {
    private static final String[] MODES = {"远征", "无尽", "快刷"};
    private static final int[] TINTS = {Ui.BLUE, Ui.GREEN, Ui.ORANGE};
    private final RunSeries[] periods = new RunSeries[3];
    private final TextView[] totals = new TextView[6];
    private final TextView[] breakdown = new TextView[3];
    private final TextView error, answerCaption, runCaption;
    private final LinearLayout latest;
    private final Chart answers, victories;
    private final Donut donut;
    private int period;
    private boolean overviewLoaded;

    public StatsView(Context c) {
        super(c, "回顾看板");
        LinearLayout body = column();
        error = action("数据加载失败，点此重试", false, this::refresh);
        error.setVisibility(GONE);
        body.addView(error);
        LinearLayout overview = group(body);
        // 隐藏的错误提示不应在首张卡上方留下额外空隙。
        ((LayoutParams) overview.getLayoutParams()).topMargin = 0;
        String[] names = {"总对局", "总答题", "正确率", "最深层数", "最高连击", "总词魂"};
        for (int r = 0; r < 2; r++) {
            LinearLayout row = row();
            for (int j = 0; j < 3; j++) {
                int i = r * 3 + j;
                LinearLayout metric = column();
                metric.setGravity(Gravity.CENTER);
                totals[i] = text("—", r == 0 ? 22 : 18, i == 2 ? Ui.BLUE : Ui.TXT, true);
                totals[i].setGravity(Gravity.CENTER);
                metric.addView(totals[i], lp(-1, -2));
                metric.addView(centerText(names[i], 12, Ui.MUT, false));
                row.addView(metric, stretch());
            }
            overview.addView(row);
            if (r == 0) {
                overview.addView(gap(12));
                divider(overview);
                overview.addView(gap(12));
            }
        }
        body.addView(gap(18));
        body.addView(new SegmentStrip(c, new String[]{"近 7 天", "近 4 周", "今年"}, 0, i -> {
            period = i;
            fetch();
        }));

        LinearLayout trend = group(body);
        answerCaption = title(trend, "答题趋势");
        trend.addView(key("答题数", Ui.BLUE, "正确率", Ui.ORANGE));
        answers = new Chart(c, true, answerCaption);
        trend.addView(answers, lp(-1, dp(164)));

        LinearLayout comparison = group(body);
        runCaption = title(comparison, "闯关对比");
        comparison.addView(key("胜利", Ui.GREEN, "未通关", Ui.BLUE));
        victories = new Chart(c, false, runCaption);
        comparison.addView(victories, lp(-1, dp(148)));

        LinearLayout modes = group(body);
        title(modes, "模式占比").setText("全部对局");
        LinearLayout pie = row();
        donut = new Donut(c);
        pie.addView(donut, lp(dp(106), dp(106)));
        pie.addView(gap(15));
        LinearLayout legend = column();
        for (int i = 0; i < 3; i++) {
            LinearLayout part = row();
            part.setMinimumHeight(dp(32));
            part.addView(dot(TINTS[i]));
            part.addView(gap(6));
            part.addView(text(MODES[i], 13, Ui.MUT, false));
            breakdown[i] = text("—", 12.5f, Ui.TXT, true);
            breakdown[i].setGravity(Gravity.END);
            part.addView(breakdown[i], stretch());
            legend.addView(part);
        }
        pie.addView(legend, stretch());
        modes.addView(gap(10));
        modes.addView(pie);
        latest = group(body);
        addView(scroll(body), fill());
    }

    private TextView title(LinearLayout card, String label) {
        LinearLayout line = row();
        line.addView(text(label, 16, Ui.TXT, true));
        line.addView(gap(8));
        TextView info = text("", 12, Ui.MUT, false);
        info.setGravity(Gravity.END);
        line.addView(info, stretch());
        card.addView(line);
        return info;
    }

    private View dot(int tint) {
        View view = new View(act);
        view.setBackground(Ui.pill(tint, 0));
        view.setLayoutParams(lp(dp(8), dp(8)));
        return view;
    }

    private LinearLayout key(String name, int color, String other, int otherColor) {
        LinearLayout keys = row();
        keys.setPadding(0, dp(9), 0, dp(3));
        keys.addView(dot(color));
        keys.addView(gap(6));
        keys.addView(text(name, 12, Ui.MUT, false));
        keys.addView(gap(18));
        keys.addView(dot(otherColor));
        keys.addView(gap(6));
        keys.addView(text(other, 12, Ui.MUT, false));
        return keys;
    }

    public void refresh() {
        Arrays.fill(periods, null);
        overviewLoaded = false;
        fetch();
    }

    private void fetch() {
        error.setVisibility(GONE);
        int range = period;
        boolean full = !overviewLoaded;
        int goal = act.getSharedPreferences("wd_ui", Context.MODE_PRIVATE).getInt("daily_q", 40);
        // 同一次回顾中只有三个时间范围。来回切换已看过的图表无需再次访问数据库。
        if (periods[range] != null) {
            showCharts(periods[range], range, goal, true);
            return;
        }
        load(() -> {
            ProgressStore store = ProgressStore.get(act);
            Snapshot data = new Snapshot();
            data.series = store.runSeries(range);
            if (full) {
                data.totals = store.runOverview();
                data.shares = store.modeShare();
                data.recent = store.recentRuns(8);
            }
            return data;
        }, data -> {
            periods[range] = data.series;
            if (full) {
                overview(data.totals, data.shares);
                recent(data.recent);
                overviewLoaded = true;
            }
            if (range == period) showCharts(data.series, range, goal, !full);
        }, () -> {
            if (range == period) error.setVisibility(VISIBLE);
        });
    }

    private void showCharts(RunSeries series, int range, int goal, boolean animate) {
        answers.update(series, range, goal);
        victories.update(series, range, goal);
        if (animate) {
            reveal(answers);
            reveal(victories);
        }
    }

    private static final class Snapshot {
        RunSeries series;
        RunOverview totals;
        int[] shares;
        List<RunRow> recent;
    }

    private void overview(RunOverview ov, int[] shares) {
        totals[0].setText(number(ov.totalRuns));
        totals[1].setText(number(ov.totalQuestions));
        totals[2].setText(accuracy(ov.totalCorrect, ov.totalQuestions));
        totals[3].setText(ov.totalRuns == 0 ? "—" : number(ov.deepestLayer));
        totals[4].setText(number(ov.maxCombo));
        totals[5].setText(number(ov.totalSouls));
        for (int i = 0; i < totals.length; i++) {
            int count = totals[i].length();
            totals[i].setTextSize(count > 7 ? 13 : count > 5 ? 16 : i < 3 ? 22 : 18);
        }
        donut.update(shares);
        int total = shares[0] + shares[1] + shares[2];
        for (int i = 0; i < shares.length; i++) {
            breakdown[i].setText(shares[i] + " 局  " + (total > 0 ? accuracy(shares[i], total) : "—"));
        }
    }

    private void recent(List<RunRow> entries) {
        latest.removeAllViews();
        title(latest, "最近战绩").setText("近 8 局");
        if (entries.isEmpty()) {
            TextView empty = text("完成一局后，这里会显示你的战绩。", 13, Ui.MUT, false);
            empty.setPadding(0, dp(16), 0, dp(9));
            latest.addView(empty);
            return;
        }
        SimpleDateFormat date = new SimpleDateFormat("MM/dd", Locale.US);
        latest.addView(gap(5));
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) divider(latest);
            RunRow run = entries.get(i);
            int mode = "endless".equals(run.mode) ? 1 : "quick".equals(run.mode) ? 2 : 0;
            LinearLayout item = row();
            item.setPadding(0, dp(11), 0, dp(11));
            item.addView(iconTile(mode == 0 ? "sword" : mode == 1 ? "infinity" : "bolt", TINTS[mode]));
            item.addView(gap(10));
            LinearLayout details = column();
            String title = MODES[mode] + (mode == 2 ? "" : "  ·  第 " + run.layer + " 层");
            details.addView(text(title, 14, Ui.TXT, true));
            details.addView(text((run.win ? "通关" : "未通关") + "  ·  " + run.questions + " 题", 12, Ui.MUT, false));
            item.addView(details, stretch());
            LinearLayout score = column();
            score.setGravity(Gravity.END);
            score.addView(text(accuracy(run.correct, run.questions), 15, Ui.TXT, true), lp(-2, -2));
            score.addView(text(date.format(new Date(run.ts * 1000L)), 12, Ui.MUT, false), lp(-2, -2));
            item.addView(score);
            latest.addView(item);
        }
    }

    private static String number(int n) { return n < 1000 ? String.valueOf(n) : String.format(Locale.US, "%,d", n); }
    private static String accuracy(int right, int total) {
        return total > 0 ? Math.round(right * 100f / total) + "%" : "—";
    }

    /** 点击数据点查看精确值。标题随选中值变化，不在曲线或窄屏坐标上叠加文字。 */
    private static final class Chart extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path curve = new Path(), area = new Path(), rate = new Path();
        private final DashPathEffect dash;
        private final boolean trend;
        private final TextView info;
        private final float scale;
        private RunSeries series;
        private int n, active, selected = -1, tapped = -1;
        private int max, goal, sum;
        private float left, right, top, bottom, slot, average;
        private String caption, peak;
        private String[] descriptions, amounts;
        private LinearGradient shade;

        Chart(Context c, boolean trend, TextView info) {
            super(c);
            this.trend = trend;
            this.info = info;
            scale = getResources().getDisplayMetrics().density;
            dash = new DashPathEffect(new float[]{4 * scale, 4 * scale}, 0);
        }

        void update(RunSeries s, int range, int dailyGoal) {
            series = s;
            n = s.labels.length;
            active = range == 2 ? Math.min(n, java.util.Calendar.getInstance().get(java.util.Calendar.MONTH) + 1) : n;
            amounts = new String[n];
            descriptions = new String[n];
            tapped = selected = -1;
            // 每日答题目标只用于按天统计的答题数轴，绝不拿对局数与题数比较。
            goal = trend && range == 0 ? dailyGoal : 0;
            max = sum = 0;
            int won = 0;
            for (int i = 0; i < n; i++) {
                int value = trend ? s.questions[i] : s.runs[i];
                amounts[i] = number(value);
                descriptions[i] = s.labels[i] + "  ·  " + (trend
                        ? amounts[i] + " 题  ·  " + accuracy(s.correct[i], value)
                        : amounts[i] + " 局  ·  " + s.wins[i] + " 胜");
                if (i >= active) continue;
                max = Math.max(max, value);
                sum += value;
                won += s.wins[i];
            }
            max = Math.max(1, Math.max(max, goal));
            peak = number(max);
            average = sum / (float) Math.max(1, active);
            String unit = range == 0 ? "日均" : range == 1 ? "周均" : "月均";
            caption = trend ? unit + " " + Math.round(average) + " 题" + (goal > 0 ? "  ·  目标 " + goal : "")
                    : sum + " 局  ·  " + won + " 胜";
            if (sum == 0) caption = goal > 0 ? "每日目标 " + goal + " 题" : "暂无记录";
            setClickable(sum > 0);
            setFocusable(sum > 0);
            displayCaption();
            geometry();
            invalidate();
        }

        private void displayCaption() {
            String value = selected >= 0 ? descriptions[selected] : caption;
            info.setText(value);
            setContentDescription((trend ? "答题趋势，" : "闯关对比，") + value
                    + (sum > 0 ? "，点按查看数据" : ""));
        }

        @Override public boolean performClick() {
            if (!isClickable() || active == 0 || sum == 0) return false;
            int index = tapped >= 0 ? tapped : (selected + 1) % active;
            selected = index == selected ? -1 : index;
            tapped = -1;
            displayCaption();
            invalidate();
            super.performClick();
            return true;
        }

        // Only record which data point was tapped. View handles click vs. scroll,
        // cancellation and keyboard / accessibility activation through performClick.
        @Override public boolean dispatchTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) tapped = -1;
            if (event.getActionMasked() == MotionEvent.ACTION_UP && slot > 0 && active > 0) {
                int index = Math.round((event.getX() - left) / slot);
                tapped = Math.min(active - 1, Math.max(0, index));
            }
            return super.dispatchTouchEvent(event);
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            shade = new LinearGradient(0, 0, 0, Math.max(1, h), 0x330066D6, 0x010066D6, Shader.TileMode.CLAMP);
            geometry();
        }

        /** 只在数据或尺寸变化时计算路径。没有答题的日期不画虚假的 0% 正确率。 */
        private void geometry() {
            if (series == null || n == 0 || getWidth() == 0) return;
            paint.setTextSize(10 * scale);
            left = trend ? Math.max(26 * scale, paint.measureText(peak) + 5 * scale)
                    : Math.max(17 * scale, getWidth() / (2f * n));
            right = getWidth() - (trend ? 35 * scale : left);
            top = (trend ? 15 : 19) * scale;
            bottom = getHeight() - 24 * scale;
            slot = Math.max(1, right - left) / Math.max(1, n - 1);
            curve.rewind();
            area.rewind();
            rate.rewind();
            if (!trend) return;
            for (int i = 0; i < active; i++) {
                float x = left + slot * i;
                float y = y(series.questions[i]);
                if (i == 0) curve.moveTo(x, y);
                else curve.lineTo(x, y);
                if (series.questions[i] == 0) continue;
                if (i == 0 || series.questions[i - 1] == 0) rate.moveTo(x, percentY(i));
                else rate.lineTo(x, percentY(i));
            }
            area.set(curve);
            area.lineTo(left + (active - 1) * slot, bottom);
            area.lineTo(left, bottom);
            area.close();
        }

        private float y(float value) { return bottom - (bottom - top) * value / max; }

        private float percentY(int i) {
            return bottom - (bottom - top) * series.correct[i] / (float) series.questions[i];
        }

        @Override protected void onDraw(Canvas c) {
            if (series == null || n == 0 || right <= left) return;
            paint.setTextSize(10.5f * scale);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setStyle(Paint.Style.FILL);
            paint.setStrokeWidth(Math.max(1f, .6f * scale));
            for (int g = 0; g <= 2; g++) {
                float y = bottom - g * (bottom - top) / 2f;
                paint.setColor(Ui.LINE);
                c.drawLine(trend ? left : 0, y, trend ? right : getWidth(), y, paint);
            }
            paint.setColor(Ui.MUT);
            for (int i = 0; i < n; i++) {
                // 12 个月时窄屏隔月标注，同时保留最后一月。
                if (slot < paint.measureText(series.labels[i]) + 4 * scale && i % 2 == 0) continue;
                c.drawText(series.labels[i], left + i * slot, bottom + 18 * scale, paint);
            }
            if (sum == 0) {
                paint.setTextSize(13 * scale);
                paint.setColor(Ui.MUT);
                c.drawText(trend ? "这段时间还没有答题记录" : "这段时间还没有对局",
                        getWidth() / 2f, top + (bottom - top) * .32f, paint);
                return;
            }
            if (selected >= 0) {
                float x = left + selected * slot;
                float half = Math.min(slot * .47f, scale * 17);
                paint.setColor(0x130066D6);
                c.drawRoundRect(x - half, top - 5 * scale, x + half, bottom, 6 * scale, 6 * scale, paint);
            }
            if (trend) trend(c);
            else bars(c);
        }

        private void trend(Canvas c) {
            paint.setColor(Ui.MUT);
            paint.setTextAlign(Paint.Align.RIGHT);
            c.drawText(peak, left - 5 * scale, top + 3 * scale, paint);
            c.drawText("0", left - 5 * scale, bottom + 3 * scale, paint);
            paint.setTextAlign(Paint.Align.LEFT);
            c.drawText("100%", right + 5 * scale, top + 3 * scale, paint);
            c.drawText("50%", right + 5 * scale, (top + bottom) * .5f + 3 * scale, paint);
            c.drawText("0%", right + 5 * scale, bottom + 3 * scale, paint);
            paint.setShader(shade);
            c.drawPath(area, paint);
            paint.setShader(null);
            paint.setPathEffect(dash);
            paint.setStrokeWidth(scale);
            paint.setColor(0x9053657D);
            c.drawLine(left, y(average), right, y(average), paint);
            if (goal > 0) {
                paint.setColor(0x990066D6);
                c.drawLine(left, y(goal), right, y(goal), paint);
            }
            paint.setPathEffect(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(2.2f * scale);
            paint.setColor(Ui.BLUE);
            c.drawPath(curve, paint);
            paint.setStrokeWidth(1.8f * scale);
            paint.setColor(Ui.ORANGE);
            c.drawPath(rate, paint);
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < active; i++) {
                float x = left + i * slot;
                float dot = (selected == i ? 4f : 2.6f) * scale;
                paint.setColor(Ui.BLUE);
                c.drawCircle(x, y(series.questions[i]), dot, paint);
                if (series.questions[i] > 0) {
                    paint.setColor(Ui.ORANGE);
                    c.drawCircle(x, percentY(i), dot * .86f, paint);
                }
            }
        }

        private void bars(Canvas c) {
            float half = Math.min(14f * scale, slot * .3f);
            float radius = Math.min(half, 4f * scale);
            for (int i = 0; i < active; i++) {
                int total = series.runs[i], wins = series.wins[i];
                if (total == 0) continue;
                float x = left + i * slot;
                paint.setColor(Ui.BLUE);
                c.drawRoundRect(x - half, y(total), x + half, bottom, radius, radius, paint);
                if (wins > 0) {
                    paint.setColor(Ui.GREEN);
                    c.drawRoundRect(x - half, y(wins), x + half, bottom, radius, radius, paint);
                }
                paint.setColor(Ui.MUT);
                if (paint.measureText(amounts[i]) + 2 * scale < slot) {
                    c.drawText(amounts[i], x, y(total) - 5 * scale, paint);
                }
            }
        }
    }

    private static final class Donut extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        private final float density;
        private int[] shares;
        private int sum;
        private String center = "—";

        Donut(Context c) {
            super(c);
            density = getResources().getDisplayMetrics().density;
        }

        void update(int[] values) {
            shares = values;
            sum = shares[0] + shares[1] + shares[2];
            center = number(sum);
            setContentDescription("总对局 " + sum);
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float width = 11 * density;
            float radius = Math.min(cx, cy) - width / 2 - density;
            oval.set(cx - radius, cy - radius, cx + radius, cy + radius);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(width);
            paint.setColor(Ui.BG_PILL);
            canvas.drawOval(oval, paint);
            if (sum > 0) {
                float angle = -90f;
                for (int i = 0; i < shares.length; i++) {
                    if (shares[i] <= 0) continue;
                    float span = 360f * shares[i] / sum;
                    float gap = shares[i] == sum ? 0 : Math.min(3f, span * .12f);
                    paint.setColor(TINTS[i]);
                    canvas.drawArc(oval, angle + gap / 2f, span - gap, false, paint);
                    angle += span;
                }
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(Ui.TXT);
            paint.setTextSize((center.length() > 6 ? 13 : 19) * density);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            canvas.drawText(center, cx, cy, paint);
            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextSize(11 * density);
            paint.setColor(Ui.MUT);
            canvas.drawText("总对局", cx, cy + 16 * density, paint);
        }
    }
}
