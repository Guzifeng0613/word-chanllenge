package android.content.res;
import java.io.*;
public class AssetManager {
    private final String baseDir;
    public AssetManager(String baseDir){ this.baseDir = baseDir; }
    public InputStream open(String path) throws IOException { return new FileInputStream(baseDir + "/" + path); }
}