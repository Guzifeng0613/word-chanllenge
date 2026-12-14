import org.json.JSONArray;
import org.json.JSONObject;
import com.guzifeng.worddungeon.core.*;
import android.content.Context;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;

/**
 * 模块B JVM 参考程序：固定 seed 跑真实 Java 引擎 + 复刻 BackendRouter 胶水，
 * dump 各场景响应 JSON，供 C++ test_game.cpp 逐字段差分。
 * 用法: java GameRef <assetsDir> > game_ref.json
 */
public class GameRef {
    static final long SEED = 20260714L;
    static JSONObject meta;

    public static void main(String[] args) throws Exception {
        String assetsDir = args[0];
        WordBank.init(new Context(assetsDir));

        JSONObject out = new JSONObject();
        out.put("seed", SEED);

        // ── enemy/spawn ──
        JSONArray enemy = new JSONArray();
        for (String lv : new String[]{"normal", "hard", "hell"}) {
            JSONObject b = body("mode", "quick", "quick_level", lv);
            enemy.put(record("quick-" + lv, b, freshMeta(), () -> enemySpawn(b)));
        }
        for (int layer = 1; layer <= GameConfig.LAYER_COUNT; layer++) {
            int minions = GameConfig.CAMPAIGN_MINIONS[layer - 1];
            String climber = GameConfig.CAMPAIGN_CLIMBER[layer - 1];
            int total = minions + ("none".equals(climber) ? 0 : 1);
            for (int enc = -1; enc <= total; enc++) {
                JSONObject b = body("mode", "campaign", "layer", layer, "enc", enc);
                enemy.put(record("campaign-L" + layer + "-enc" + enc, b, freshMeta(), () -> enemySpawn(b)));
            }
        }
        for (String kind : new String[]{"normal", "elite", "boss"}) {
            for (int depth : new int[]{1, 5, 6, 10}) {
                JSONObject b = body("mode", "endless", "kind", kind, "layer", depth);
                enemy.put(record("endless-" + kind + "-d" + depth, b, freshMeta(), () -> enemySpawn(b)));
            }
        }
        out.put("enemy", enemy);

        // goal 序列（60 次 campaign 抽取，校验 RNG 消费与目标分布）
        JSONArray goalSeq = new JSONArray();
        resetRnd();
        for (int i = 0; i < 60; i++) {
            JSONObject b = body("mode", "campaign", "layer", 1, "enc", 0);
            goalSeq.put(enemySpawn(b).getString("goal"));
        }
        out.put("goalSeq", goalSeq);

        // ── card/draw ──
        JSONArray card = new JSONArray();
        card.put(record("normal-L1", body("kind", "normal", "layer", 1, "mode", "campaign"), freshMeta(), () -> cardDraw(body("kind", "normal", "layer", 1, "mode", "campaign"))));
        card.put(record("elite-L3", body("kind", "elite", "layer", 3, "mode", "campaign"), freshMeta(), () -> cardDraw(body("kind", "elite", "layer", 3, "mode", "campaign"))));
        card.put(record("boss-L5", body("kind", "boss", "layer", 5, "mode", "campaign"), freshMeta(), () -> cardDraw(body("kind", "boss", "layer", 5, "mode", "campaign"))));
        card.put(record("champion-L5", body("kind", "champion", "layer", 5, "mode", "campaign"), freshMeta(), () -> cardDraw(body("kind", "champion", "layer", 5, "mode", "campaign"))));
        card.put(record("endless-normal-d3", body("kind", "normal", "layer", 3, "mode", "endless"), freshMeta(), () -> cardDraw(body("kind", "normal", "layer", 3, "mode", "endless"))));
        card.put(record("endless-boss-d8", body("kind", "boss", "layer", 8, "mode", "endless"), freshMeta(), () -> cardDraw(body("kind", "boss", "layer", 8, "mode", "endless"))));
        card.put(record("pity3", body("kind", "normal", "layer", 1, "mode", "campaign", "pity", 3, "epic_pity", 0), freshMeta(), () -> cardDraw(body("kind", "normal", "layer", 1, "mode", "campaign", "pity", 3, "epic_pity", 0))));
        card.put(record("epicPity6", body("kind", "normal", "layer", 1, "mode", "campaign", "pity", 0, "epic_pity", 6), freshMeta(), () -> cardDraw(body("kind", "normal", "layer", 1, "mode", "campaign", "pity", 0, "epic_pity", 6))));
        JSONArray owned = new JSONArray("[\"speednote\",\"flash\",\"deadly\"]");
        card.put(record("owned", body("kind", "normal", "layer", 1, "mode", "campaign", "cards", owned), freshMeta(), () -> cardDraw(body("kind", "normal", "layer", 1, "mode", "campaign", "cards", owned))));
        for (int seer : new int[]{1, 2, 3}) {
            JSONObject m = freshMeta();
            JSONObject altar = new JSONObject(); altar.put("seer", seer); m.put("altar", altar);
            JSONObject b = body("kind", "normal", "layer", 1, "mode", "campaign");
            card.put(record("seer" + seer, b, m, () -> cardDraw(b)));
        }
        out.put("card", card);

        // ── shop/buy + shop/souls ──
        JSONArray shop = new JSONArray();
        shop.put(record("souls", body(), metaWith(200, 0, null), () -> shopSouls()));
        shop.put(record("potion", body("item", "potion", "souls", 100), metaWith(100, 0, null), () -> shopBuy(body("item", "potion", "souls", 100))));
        shop.put(record("bless", body("item", "bless", "souls", 100), metaWith(100, 0, null), () -> shopBuy(body("item", "bless", "souls", 100))));
        shop.put(record("sacrifice", body("item", "sacrifice", "souls", 100), metaWith(100, 0, null), () -> shopBuy(body("item", "sacrifice", "souls", 100))));
        shop.put(record("reroll", body("item", "reroll", "souls", 100), metaWith(100, 0, null), () -> shopBuy(body("item", "reroll", "souls", 100))));
        shop.put(record("price-override", body("item", "potion", "price", 37, "souls", 100), metaWith(100, 0, null), () -> shopBuy(body("item", "potion", "price", 37, "souls", 100))));
        shop.put(record("poor-potion", body("item", "potion", "souls", 20), metaWith(20, 0, null), () -> shopBuy(body("item", "potion", "souls", 20))));
        shop.put(record("poor-card", body("item", "card", "rarity", 2, "souls", 50), metaWith(50, 0, null), () -> shopBuy(body("item", "card", "rarity", 2, "souls", 50))));
        for (int rarity : new int[]{0, 1, 2}) {
            shop.put(record("card-r" + rarity, body("item", "card", "rarity", rarity, "souls", 500), metaWith(500, 0, null), () -> shopBuy(body("item", "card", "rarity", rarity, "souls", 500))));
        }
        out.put("shop", shop);

        // card 直购随机序列（同 seed 连抽 12 张普通卡，校验 nextInt 消费顺序）
        JSONArray cardSeq = new JSONArray();
        resetRnd();
        for (int i = 0; i < 12; i++) {
            JSONObject o = shopBuy(body("item", "card", "rarity", 0, "souls", 5000));
            cardSeq.put(o.optJSONObject("card") == null ? JSONObject.NULL : o.getJSONObject("card").getString("id"));
        }
        out.put("cardSeq", cardSeq);

        // ── altar/upgrade ──
        JSONArray altar = new JSONArray();
        for (String id : new String[]{"edge", "vigor", "magnet", "seer", "revive", "greed"}) {
            JSONObject m = metaWith(0, 10000, null);
            JSONObject b = body("id", id);
            altar.put(record("up-" + id, b, m, () -> altarUpgrade(b)));
        }
        // edge 连升至满级 + 再升一次 maxed
        JSONObject chain = metaWith(0, 10000, null);
        for (int i = 0; i < 6; i++) {
            JSONObject b = body("id", "edge");
            JSONObject rec = record("edge-chain-" + i, b, snapshot(chain), () -> altarUpgrade(b));
            chain = snapshot(meta);
            altar.put(rec);
        }
        // 精华不足
        altar.put(record("essence-poor", body("id", "seer"), metaWith(0, 50, null), () -> altarUpgrade(body("id", "seer"))));
        // 未知祝福 → maxed
        altar.put(record("unknown", body("id", "ghost"), freshMeta(), () -> altarUpgrade(body("id", "ghost"))));
        // 已有等级：vigor 从 2 级升
        altar.put(record("vigor-cur2", body("id", "vigor"), metaWith(0, 10000, obj("vigor", 2)), () -> altarUpgrade(body("id", "vigor"))));
        out.put("altar", altar);

        // ── reward/xp ──
        JSONArray xp = new JSONArray();
        xp.put(record("amount-0", body("amount", 0), metaWith(10, 1, null), () -> rewardXp(body("amount", 0))));
        xp.put(record("small", body("amount", 20), metaWith(10, 1, null), () -> rewardXp(body("amount", 20))));
        xp.put(record("level-up", body("amount", 150), metaWith(10, 1, null), () -> rewardXp(body("amount", 150))));
        xp.put(record("big", body("amount", 1000), metaWith(30, 2, null), () -> rewardXp(body("amount", 1000))));
        out.put("xp", xp);

        // ── 大样本统计对齐：300 次 normal 抽卡稀有度计数 + 200 goal 计数 ──
        resetRnd();
        int[] counts = new int[3];
        for (int i = 0; i < 300; i++) {
            JSONObject d = CardCatalog.draw("normal", 1, false, 0, 0, new ArrayList<String>(), 0, WordBank.get().rnd);
            JSONArray slots = d.getJSONArray("slots");
            for (int j = 0; j < slots.length(); j++) counts[slots.getJSONObject(j).getInt("rare")]++;
        }
        JSONObject sample = new JSONObject();
        sample.put("cardRarity", new JSONArray().put(counts[0]).put(counts[1]).put(counts[2]));
        resetRnd();
        int[] gc = new int[3];
        for (int i = 0; i < 200; i++) gc[WordBank.get().rnd.nextInt(3)]++;
        sample.put("goalCounts", new JSONArray().put(gc[0]).put(gc[1]).put(gc[2]));
        out.put("sample", sample);

        System.out.println(out.toString());
    }

    // ── 路由胶水（复刻 BackendRouter 模块B）──

    static JSONObject enemySpawn(JSONObject b) {
        String mode = b.optString("mode", "campaign");
        int layer = b.optInt("layer", 1);
        String quickLevel = b.isNull("quick_level") ? null : b.optString("quick_level", null);
        EnemyModel enemy = new EnemyModel();
        JSONObject o;
        if ("quick".equals(mode) && quickLevel != null) {
            o = enemy.spawnQuick(quickLevel);
        } else if ("campaign".equals(mode)) {
            int enc = b.optInt("enc", 0);
            int lc = Math.max(1, Math.min(layer, GameConfig.LAYER_COUNT));
            int li = lc - 1;
            int minions = GameConfig.CAMPAIGN_MINIONS[li];
            String climber = GameConfig.CAMPAIGN_CLIMBER[li];
            int total = minions + ("none".equals(climber) ? 0 : 1);
            int encIdx = Math.max(0, Math.min(enc, total - 1));
            String kind = encIdx < minions ? "normal" : climber;
            o = enemy.spawn("campaign", kind, lc);
            o.put("enc_index", encIdx);
            o.put("layer_enc_total", total);
            o.put("is_layer_final", encIdx == total - 1);
            o.put("layer_name", GameConfig.CAMPAIGN_LAYER_NAME[li]);
        } else {
            String kind = b.optString("kind", "normal");
            o = enemy.spawn("endless", kind, layer);
        }
        String[] goals = {"streak4", "hit5", "flawless"};
        o.put("goal", goals[WordBank.get().rnd.nextInt(goals.length)]);
        return o;
    }

    static JSONObject cardDraw(JSONObject b) {
        String kind = b.optString("kind", "normal");
        int layer = b.optInt("layer", 1);
        boolean endless = "endless".equals(b.optString("mode", ""));
        int pity = b.optInt("pity", 0);
        int epicPity = b.optInt("epic_pity", 0);
        JSONArray owned = b.optJSONArray("cards");
        List<String> ownedIds = new ArrayList<>();
        if (owned != null) for (int i = 0; i < owned.length(); i++) ownedIds.add(owned.optString(i));
        JSONObject altarNow = meta.optJSONObject("altar");
        int seerNow = altarNow == null ? 0 : altarNow.optInt("seer", 0);
        JSONObject out = CardCatalog.draw(kind, layer, endless, pity, epicPity, ownedIds, seerNow, WordBank.get().rnd);
        out.put("catalog", CardCatalog.catalog());
        return out;
    }

    static JSONObject shopSouls() {
        JSONObject o = new JSONObject();
        o.put("souls", meta.optInt("souls", 0));
        return o;
    }

    static JSONObject shopBuy(JSONObject b) {
        String item = b.optString("item", "");
        int rarity = b.optInt("rarity", 0);
        int price;
        switch (item) {
            case "potion": price = CardCatalog.PRICE_POTION; break;
            case "bless": price = CardCatalog.PRICE_BLESS; break;
            case "sacrifice": price = CardCatalog.PRICE_SACRIFICE; break;
            case "card":
                price = rarity == 2 ? CardCatalog.PRICE_CARD_EPIC
                        : rarity == 1 ? CardCatalog.PRICE_CARD_RARE : CardCatalog.PRICE_CARD_COMMON;
                break;
            case "reroll": price = CardCatalog.REROLL_COST; break;
            default: throw new RuntimeException("未知商品: " + item);
        }
        if (b.has("price")) price = b.optInt("price", price);
        int souls = b.optInt("souls", 0);
        if (souls < price) {
            JSONObject o = new JSONObject();
            o.put("ok", false);
            o.put("reason", "souls_not_enough");
            o.put("souls", souls);
            return o;
        }
        souls -= price;
        JSONObject o = new JSONObject();
        o.put("ok", true);
        o.put("item", item);
        o.put("price", price);
        o.put("souls", souls);
        if ("sacrifice".equals(item)) o.put("damage", CardCatalog.SACRIFICE_DAMAGE);
        if ("card".equals(item)) {
            CardCatalog.Card c = CardCatalog.byId(randomCardId(rarity));
            if (c != null) o.put("card", c.toJson());
        }
        return o;
    }

    static String randomCardId(int rarity) {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < CardCatalog.catalog().length(); i++) {
            JSONObject co = CardCatalog.catalog().optJSONObject(i);
            if (co != null && co.optInt("rarity") == rarity) ids.add(co.optString("id"));
        }
        return ids.isEmpty() ? "" : ids.get(WordBank.get().rnd.nextInt(ids.size()));
    }

    static JSONObject altarUpgrade(JSONObject b) {
        return altarUpgradeInto(b, meta);
    }

    static JSONObject altarUpgradeInto(JSONObject b, JSONObject working) {
        String id = b.optString("id", "");
        JSONObject altar = working.optJSONObject("altar");
        if (altar == null) altar = new JSONObject();
        int cur = altar.optInt(id, 0);
        int max = CardCatalog.altarMax(id);
        int cost = CardCatalog.altarCost(id, cur);
        JSONObject out = new JSONObject();
        if (max <= 0 || cost < 0) {
            out.put("ok", false);
            out.put("reason", "maxed");
            return out;
        }
        int essence = working.optInt("essence", 0);
        if (essence < cost) {
            out.put("ok", false);
            out.put("reason", "essence_not_enough");
            out.put("essence", essence);
            return out;
        }
        essence -= cost;
        altar.put(id, cur + 1);
        working.put("essence", essence);
        working.put("altar", altar);
        out.put("ok", true);
        out.put("id", id);
        out.put("level", cur + 1);
        out.put("essence", essence);
        out.put("altar", altar);
        return out;
    }

    static JSONObject rewardXp(JSONObject b) {
        int amount = b.optInt("amount", 0);
        if (amount > 0) addXp(meta, amount);
        JSONObject o = new JSONObject();
        o.put("xp", meta.optInt("xp", 0));
        o.put("level", meta.optInt("level", 1));
        return o;
    }

    static void addXp(JSONObject m, int n) {
        int xp = m.optInt("xp", 0) + n;
        int level = m.optInt("level", 1);
        while (xp >= 120 * level) { xp -= 120 * level; level++; }
        m.put("xp", xp);
        m.put("level", level);
    }

    // ── 工具 ──

    static void resetRnd() {
        try {
            Random r = new Random(SEED);
            Field f = WordBank.class.getDeclaredField("rnd");
            f.setAccessible(true);
            f.set(WordBank.get(), r);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static JSONObject body(Object... kv) {
        JSONObject o = new JSONObject();
        for (int i = 0; i < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]);
        return o;
    }

    static JSONObject freshMeta() {
        return new JSONObject("{\"level\":1,\"xp\":0,\"streak\":0,\"souls\":0,\"essence\":0,\"altar\":{}}");
    }

    static JSONObject metaWith(int souls, int essence, JSONObject altar) {
        JSONObject m = freshMeta();
        m.put("souls", souls);
        m.put("essence", essence);
        if (altar != null) m.put("altar", altar);
        return m;
    }

    static JSONObject obj(Object... kv) {
        JSONObject o = new JSONObject();
        for (int i = 0; i < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]);
        return o;
    }

    static JSONObject snapshot(JSONObject src) {
        return new JSONObject(src.toString());
    }

    static JSONObject record(String name, JSONObject b, JSONObject m, Supplier<JSONObject> fn) {
        meta = snapshot(m);
        resetRnd();  // 每个确定性场景从同一构造种子开始（与 C++ 每 dispatch 独立 Ctx 对齐）
        JSONObject resp = fn.get();
        JSONObject r = new JSONObject();
        r.put("name", name);
        r.put("body", b);
        r.put("meta", snapshot(m));
        r.put("resp", new JSONObject(resp.toString()));
        r.put("meta_after", snapshot(meta));
        return r;
    }
}
