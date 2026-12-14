import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** 生成 java.util.Random 参考向量，供 C++ JavaRandom 逐位对拍。 */
public class RandomDump {
    public static void main(String[] args) throws Exception {
        long[] seeds = {42L, 12345L, -7L, 1700000000000L, 999983L};
        JSONArray out = new JSONArray();
        for (long seed : seeds) {
            Random r = new Random(seed);
            JSONObject o = new JSONObject();
            o.put("ctorSeed", seed);
            JSONArray ni = new JSONArray(); for (int i=0;i<8;i++) ni.put(r.nextInt()); o.put("nextInt", ni);
            JSONObject nb = new JSONObject();
            for (int bound : new int[]{1,2,3,10,16,100,8920}) {
                Random r2 = new Random(seed);
                JSONArray a = new JSONArray(); for (int i=0;i<8;i++) a.put(r2.nextInt(bound));
                nb.put(String.valueOf(bound), a);
            }
            o.put("nextIntBound", nb);
            JSONArray nd = new JSONArray(); for (int i=0;i<8;i++) nd.put(r.nextDouble()); o.put("nextDouble", nd);
            JSONArray nl = new JSONArray(); for (int i=0;i<4;i++) nl.put(r.nextLong()); o.put("nextLong", nl);
            JSONArray nbool = new JSONArray(); for (int i=0;i<8;i++) nbool.put(r.nextBoolean()); o.put("nextBoolean", nbool);
            JSONArray ng = new JSONArray(); for (int i=0;i<4;i++) ng.put(r.nextGaussian()); o.put("nextGaussian", ng);
            // shuffle [0..14]
            Random r3 = new Random(seed);
            List<Integer> list = new ArrayList<>(); for (int i=0;i<15;i++) list.add(i);
            Collections.shuffle(list, r3);
            JSONArray sh = new JSONArray(); for (int x : list) sh.put(x); o.put("shuffle15", sh);
            out.put(o);
        }
        System.out.println(out.toString());
    }
}