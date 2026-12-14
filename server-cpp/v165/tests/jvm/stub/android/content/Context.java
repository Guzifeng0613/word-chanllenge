package android.content;
import android.content.res.AssetManager;
/** JVM 差分用最小 stub：让真实 WordBank.init(ctx) 从文件目录加载 assets。 */
public class Context {
    private final String baseDir;
    public Context(String baseDir){ this.baseDir = baseDir; }
    public AssetManager getAssets(){ return new AssetManager(baseDir); }
    public Context getApplicationContext(){ return this; }
    public SharedPreferences getSharedPreferences(String name, int mode){ return new SharedPreferences(); }
    public static final int MODE_PRIVATE = 0;
}