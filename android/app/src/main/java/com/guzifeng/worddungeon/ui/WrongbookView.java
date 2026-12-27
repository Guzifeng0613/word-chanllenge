package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.guzifeng.worddungeon.MainActivity;
import com.guzifeng.worddungeon.core.WordBank;
import com.guzifeng.worddungeon.core.WordEntry;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 错词分组、释义和逐词复习。列表与复习共享同一批按错次排序的数据。 */
public class WrongbookView extends LibraryPage {
    private static final String[] GRADES = {"", "生疏", "易错", "顽固"};
    private static final int[] COLORS = {Ui.MUT, Ui.BLUE, Ui.ORANGE, Ui.RED};
    private final TextView counter;
    private final LinearLayout body;
    private List<Entry> words = Collections.emptyList();
    private int index, remembered;
    private boolean reviewing, saving;

    public WrongbookView(Context c) {
        super(c, "错词本");
        counter = text("", 13, Ui.MUT, true);
        header.addView(counter);
        body = column();
        addView(body, fill());
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (act.screen() != MainActivity.Screen.WRONGBOOK) {
            // 主页面保留页面实例。离开时释放本轮数据和列表，避免几百条释义随战斗常驻。
            body.removeAllViews();
            current = null;
            meter = null;
            reviewed = null;
            words = Collections.emptyList();
        }
    }

    public void refresh() {
        reviewing = saving = false;
        counter.setText("");
        body.removeAllViews();
        if (act.router() == null) {
            failed();
            return;
        }
        TextView loading = text("正在整理错词…", 14, Ui.MUT, false);
        loading.setGravity(Gravity.CENTER);
        body.addView(loading, fill());
        String book = act.book;
        load(() -> {
            // SrsEngine 已按组别及错次降序排好。计数、释义与标签在数据队列中只处理一次。
            JSONArray entries = act.router().dispatch("/wrongbook", "GET", null).getJSONArray("words");
            return new Batch(entries, book);
        }, batch -> {
            words = batch.words;
            body.removeAllViews();
            if (words.isEmpty()) empty();
            else list(batch.counts);
        }, this::failed);
    }

    /** 复习期间先返回最新列表。列表自身的来源由主页面路由处理。 */
    public boolean onBack() {
        if (!reviewing) return false;
        refresh();
        return true;
    }

    private void failed() {
        body.removeAllViews();
        LinearLayout state = column();
        state.setGravity(Gravity.CENTER);
        state.addView(centerText("暂时无法读取错词本", 16, Ui.TXT, true));
        state.addView(gap(18));
        state.addView(action("重新加载", false, this::refresh), lp(dp(180), -2));
        body.addView(state, fill());
    }

    private void empty() {
        LinearLayout intro = column();
        intro.setGravity(Gravity.CENTER);
        intro.addView(new Notebook(act), lp(dp(220), dp(164)));
        intro.addView(gap(14));
        intro.addView(centerText("暂时没有错词", 23, Ui.TXT, true));
        TextView help = text("答错的单词会按错误次数分组，方便你集中复习。", 14, Ui.MUT, false);
        help.setGravity(Gravity.CENTER);
        help.setLineSpacing(dp(4), 1f);
        help.setMaxWidth(dp(255));
        intro.addView(gap(9));
        intro.addView(help);
        intro.addView(gap(26));
        intro.addView(action("开始远征", true, () -> {
            act.mode = "campaign";
            act.show(MainActivity.Screen.BATTLE);
        }), lp(dp(204), -2));
        body.addView(scroll(intro), fill());
    }

    private static final class Batch {
        final int[] counts = new int[4];
        final List<Entry> words;

        Batch(JSONArray entries, String book) {
            words = new ArrayList<>(entries.length());
            WordBank cs = "cs".equals(book) ? WordBank.get() : null;
            for (int i = 0; i < entries.length(); i++) {
                JSONObject item = entries.optJSONObject(i);
                if (item == null) continue;
                Entry word = new Entry(item, cs);
                words.add(word);
                counts[word.grade]++;
            }
        }
    }

    private static final class Entry {
        final int grade, errors;
        final String word, meaning, badge, sources;

        Entry(JSONObject row, WordBank cs) {
            grade = Math.max(1, Math.min(3, row.optInt("grade", 1)));
            errors = row.optInt("wrong_count");
            word = row.optString("word");
            badge = errors == 0 ? "学习中" : "错 " + errors + " 次";
            WordEntry entry = cs == null ? null : cs.entry(word);
            String translated = entry == null ? row.optString("mean") : entry.effM("cs");
            if (translated == null || translated.isEmpty()) translated = "暂无释义";
            String pos = row.optString("pos").trim();
            meaning = pos.isEmpty() ? translated : pos + "  " + translated;
            JSONArray tags = row.optJSONArray("wrong_by");
            if (tags == null || tags.length() == 0) {
                sources = "";
            } else {
                StringBuilder text = new StringBuilder();
                for (int i = 0; i < tags.length(); i++) {
                    if (i > 0) text.append("  ·  ");
                    text.append(label(tags.optString(i)));
                }
                sources = text.toString();
            }
        }
    }

    private void list(int[] counts) {
        counter.setText(words.size() + " 词");
        final ListView list = new ListView(act);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setVerticalScrollBarEnabled(false);
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, dp(6));

        LinearLayout overview = row();
        overview.setBackground(Ui.glass(18));
        overview.setPadding(dp(6), dp(9), dp(6), dp(9));
        int offset = 0;
        for (int i = 3; i >= 1; i--) {
            LinearLayout group = column();
            group.setGravity(Gravity.CENTER);
            group.setMinimumHeight(dp(55));
            group.addView(centerText(String.valueOf(counts[i]), 22, counts[i] > 0 ? COLORS[i] : Ui.MUT, true));
            group.addView(centerText(GRADES[i], 13, Ui.MUT, false));
            if (counts[i] > 0) {
                int first = offset;
                group.setContentDescription("跳至" + GRADES[i] + "，" + counts[i] + " 词");
                Ui.pressable(group);
                group.setOnClickListener(v -> {
                    if (Ui.motion(act) && Math.abs(first - list.getFirstVisiblePosition()) < 20) {
                        list.smoothScrollToPositionFromTop(first, 0, 145);
                    } else list.setSelection(first);
                });
            }
            offset += counts[i];
            overview.addView(group, stretch());
        }
        body.addView(gap(7));
        body.addView(overview);
        body.addView(gap(4));

        list.setAdapter(new WordAdapter(counts));
        body.addView(list, fill());
        body.addView(gap(8));
        body.addView(action("开始复习 · 顽固词优先", true, () -> {
            reviewing = true;
            index = remembered = 0;
            review();
        }));
        body.addView(gap(16));
    }

    /** 仅为可见词条创建视图。错题来源作为可换行的文本，避免标签超出窄屏。 */
    private final class WordAdapter extends BaseAdapter {
        private final String[] headings = new String[4];

        WordAdapter(int[] counts) {
            for (int i = 1; i <= 3; i++) headings[i] = GRADES[i] + "  ·  " + counts[i] + " 词";
        }

        @Override public int getCount() { return words.size(); }
        @Override public Entry getItem(int position) { return words.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public View getView(int position, View recycled, ViewGroup parent) {
            WordRow item = recycled instanceof WordRow ? (WordRow) recycled : new WordRow();
            Entry data = getItem(position);
            boolean first = position == 0 || getItem(position - 1).grade != data.grade;
            item.bind(data, first ? headings[data.grade] : null);
            return item;
        }
    }

    private final class WordRow extends LinearLayout {
        private final TextView heading, word, errors, definition, sources;
        private final LinearLayout entry;
        private Entry data;
        WordRow() {
            super(act);
            setOrientation(VERTICAL);
            heading = text("", 15, Ui.TXT, true);
            heading.setPadding(dp(3), dp(14), 0, dp(4));
            addView(heading);
            entry = column();
            entry.setBackground(Ui.glass(17));
            entry.setPadding(dp(15), dp(12), dp(15), dp(13));
            LinearLayout line = row();
            word = text("", 18, Ui.TXT, true);
            line.addView(word, stretch());
            line.addView(gap(8));
            errors = text("", 12, Ui.MUT, true);
            line.addView(errors);
            line.addView(gap(6));
            line.addView(Ui.icon(act, "chevron", 15, Ui.MUT));
            entry.addView(line);
            definition = text("", 14, Ui.MUT, false);
            definition.setPadding(0, dp(3), 0, 0);
            entry.addView(definition);
            sources = text("", 12, Ui.MUT, false);
            sources.setPadding(0, dp(6), 0, 0);
            entry.addView(sources);
            Ui.pressable(entry);
            entry.setOnClickListener(v -> ResultView.showWordDialog(act, data.word, data.meaning));
            addView(gap(7));
            addView(entry);
        }

        void bind(Entry row, String title) {
            if (data == row) return;
            if (data != null) {
                // 快速滑动复用时，旧词条尚未结束的按压动画不能带到新词条。
                entry.animate().cancel();
                entry.setScaleX(1f);
                entry.setScaleY(1f);
                entry.setAlpha(1f);
            }
            data = row;
            heading.setVisibility(title == null ? GONE : VISIBLE);
            if (title != null) heading.setText(title);
            word.setText(row.word);
            errors.setText(row.badge);
            errors.setTextColor(COLORS[row.grade]);
            definition.setText(row.meaning);
            sources.setVisibility(row.sources.isEmpty() ? GONE : VISIBLE);
            if (!row.sources.isEmpty()) sources.setText(row.sources);
        }
    }

    private static String label(String tag) {
        return tag.replace("normal/", "普通").replace("hard/", "困难").replace("hell/", "地狱")
                .replace("judge:", "判断 ×").replace("en2cn:", "选义 ×")
                .replace("cn2en:", "选词 ×").replace("spell:", "拼写 ×");
    }

    private ReviewCard current;
    private View meter;
    private TextView reviewed;

    private void review() {
        if (index == words.size()) {
            body.removeAllViews();
            counter.setText("");
            LinearLayout done = column();
            done.setGravity(Gravity.CENTER);
            done.addView(iconTile("check", Ui.GREEN));
            done.addView(gap(14));
            done.addView(centerText("复习完成", 23, Ui.TXT, true));
            done.addView(gap(8));
            done.addView(centerText("共复习 " + index + " 词，记住了 " + remembered + " 词", 14, Ui.MUT, false));
            done.addView(gap(20));
            done.addView(action("返回错词本", true, this::refresh), lp(dp(204), -2));
            body.addView(scroll(done), fill());
            reveal(done);
            return;
        }
        if (index == 0) {
            body.removeAllViews();
            View[] track = Ui.bar(act, 0, Ui.BLUE, Ui.CYAN, 5);
            meter = track[1];
            body.addView(gap(10));
            body.addView(track[0]);
            LinearLayout study = column();
            study.setGravity(Gravity.CENTER);
            current = new ReviewCard(act);
            current.remember.setOnClickListener(v -> saveReview(true));
            current.again.setOnClickListener(v -> saveReview(false));
            study.addView(current, lp(-1, -2));
            reviewed = text("", 13, Ui.MUT, false);
            reviewed.setGravity(Gravity.CENTER);
            study.addView(gap(14));
            study.addView(reviewed);
            body.addView(scroll(study), fill());
        }
        Entry entry = words.get(index);
        counter.setText((index + 1) + " / " + words.size());
        setFraction(meter, (index + 1f) / words.size());
        current.bind(entry.word, entry.meaning, entry.errors);
        reviewed.setText("已记住 " + remembered + " 词  ·  本轮剩余 " + (words.size() - index) + " 词");
        reveal(current);
    }

    private void saveReview(boolean success) {
        if (saving || !reviewing || index >= words.size()) return;
        saving = true;
        current.setActionsEnabled(false);
        String word = words.get(index).word;
        if (success) Ui.vibrate(act, 22);
        else Ui.vibrate(act, new long[]{0, 30, 20, 40});
        // 不另设反馈停留时间。写入完成即可操作下一张，入场动画不拦截触摸。
        write(() -> act.router().dispatch("/wrongbook/review", "POST",
                new JSONObject().put("word", word).put("remembered", success)), result -> {
            saving = false;
            if (success) remembered++;
            index++;
            review();
        }, () -> {
            saving = false;
            current.setActionsEnabled(true);
            Toast.makeText(act, "未能保存复习进度，请重试", Toast.LENGTH_SHORT).show();
        });
    }

    /** 编辑器直接复用真实的复习卡，保持预览中排版与配色一致。 */
    static final class ReviewCard extends LinearLayout {
        final TextView word, meaning, errors, remember, again;

        ReviewCard(Context c) {
            super(c);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            setBackground(Ui.glass(24));
            setPadding(Ui.dp(c, 20), Ui.dp(c, 26), Ui.dp(c, 20), Ui.dp(c, 20));
            errors = Ui.text(c, "", 13, Ui.MUT, true);
            errors.setGravity(Gravity.CENTER);
            addView(errors);
            addView(Ui.spacer(c, 16));
            word = Ui.text(c, "", 30, Ui.TXT, true);
            word.setGravity(Gravity.CENTER);
            addView(word);
            addView(Ui.spacer(c, 10));
            meaning = Ui.text(c, "", 17, Ui.TXT, false);
            meaning.setGravity(Gravity.CENTER);
            meaning.setLineSpacing(Ui.dp(c, 5), 1f);
            addView(meaning);
            addView(Ui.spacer(c, 28));
            LinearLayout actions = new LinearLayout(c);
            again = Ui.button(c, "再复习", Ui.CARD2, Ui.BLUE, false);
            remember = Ui.button(c, "记住了", Ui.BLUE, Ui.WHITE, false);
            again.setMinHeight(Ui.dp(c, 48));
            remember.setMinHeight(Ui.dp(c, 48));
            actions.addView(again, stretch());
            actions.addView(Ui.spacer(c, 10));
            actions.addView(remember, stretch());
            addView(actions, lp(-1, -2));
        }

        void bind(String title, String definition, int mistakes) {
            word.setText(title);
            word.setTextSize(title.length() > 16 ? 22 : title.length() > 11 ? 25 : 30);
            meaning.setText(definition);
            errors.setText(mistakes > 0 ? "答错 " + mistakes + " 次" : "学习中");
            setActionsEnabled(true);
        }

        void setActionsEnabled(boolean enabled) {
            remember.setEnabled(enabled);
            again.setEnabled(enabled);
        }
    }

    /** 空态插画：两张词卡和一枚完成标记。所有尺寸按设计稿等比缩放。 */
    private static final class Notebook extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Typeface label = Typeface.create("sans-serif-medium", Typeface.NORMAL);

        Notebook(Context c) { super(c); }

        @Override protected void onDraw(Canvas canvas) {
            float s = Math.min(getWidth() / 220f, getHeight() / 164f);
            canvas.save();
            canvas.translate(getWidth() / 2f, getHeight() / 2f);
            canvas.scale(s, s);
            paint.setColor(0x180B6CD3);
            canvas.drawCircle(0, 0, 78, paint);
            canvas.save();
            canvas.rotate(-14);
            paint.setColor(0xFF83BBFA);
            canvas.drawRoundRect(-74, -53, 49, 37, 14, 14, paint);
            canvas.restore();
            canvas.save();
            canvas.rotate(8);
            paint.setColor(0x171E4779);
            canvas.drawRoundRect(-53, -42, 76, 57, 15, 15, paint);
            paint.setColor(Ui.WHITE);
            canvas.drawRoundRect(-54, -47, 75, 51, 15, 15, paint);
            paint.setColor(Ui.BLUE);
            paint.setTypeface(label);
            paint.setTextSize(32f);
            canvas.drawText("Aa", -35, -3, paint);
            paint.setColor(0xFFD2E5FC);
            canvas.drawRoundRect(-34, 11, 43, 16, 3, 3, paint);
            canvas.drawRoundRect(-34, 24, 13, 29, 3, 3, paint);
            canvas.restore();
            paint.setColor(Ui.BLUE);
            canvas.drawCircle(60, 46, 21, paint);
            paint.setColor(Ui.WHITE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(4);
            canvas.drawLine(51, 46, 57, 52, paint);
            canvas.drawLine(57, 52, 69, 40, paint);
            canvas.restore();
        }
    }
}
