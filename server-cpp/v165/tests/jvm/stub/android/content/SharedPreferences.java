package android.content;
import java.util.*;
public class SharedPreferences {
    private final Map<String,Object> m = new HashMap<>();
    public boolean getBoolean(String k, boolean d){ Object v=m.get(k); return v instanceof Boolean?(Boolean)v:d; }
    public int getInt(String k, int d){ Object v=m.get(k); return v instanceof Integer?(Integer)v:d; }
    public Editor edit(){ return new Editor(); }
    public class Editor {
        public Editor putInt(String k,int v){ m.put(k,v); return this; }
        public Editor putBoolean(String k,boolean v){ m.put(k,v); return this; }
        public void apply(){}
    }
}