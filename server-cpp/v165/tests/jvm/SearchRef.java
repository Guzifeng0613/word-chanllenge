import android.content.Context;
import com.guzifeng.worddungeon.core.WordBank;
import com.guzifeng.worddungeon.server.SearchKmp;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.file.*;

/**
 * search JVM 差分参考：直接调用真实 Java 回退引擎 SearchKmp.query（真实 WordBank 词条），
 * 按 search_scenarios.json 逐个调用，dump {name, response} 信封，供 C++ test_search 逐字段对拍。
 *
 * 用法: java -cp org.json.jar:stub:ref-classes SearchRef <scenarios.json> <assetsDir>
 */
public class SearchRef {

    public static void main(String[] args) throws Exception {
        String scenariosPath = args[0];
        String assetsDir = args[1];
        WordBank bank = WordBank.init(new Context(assetsDir));

        JSONObject sc = new JSONObject(new String(Files.readAllBytes(Paths.get(scenariosPath))));
        JSONArray cases = sc.getJSONArray("cases");
        JSONArray results = new JSONArray();

        for (int i = 0; i < cases.length(); i++) {
            JSONObject c = cases.getJSONObject(i);
            String query = c.optString("query", "");
            String book = c.isNull("book") ? "" : c.optString("book", "");
            int limit = c.optInt("limit", 50);

            JSONObject envelope = new JSONObject();
            envelope.put("name", c.optString("name"));
            try {
                envelope.put("response", SearchKmp.query(bank, query, book, limit));
            } catch (Exception e) {
                envelope.put("error", e.getMessage());
            }
            results.put(envelope);
        }

        JSONObject all = new JSONObject();
        all.put("results", results);
        System.out.println(all.toString());
    }
}
