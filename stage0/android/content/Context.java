package android.content;
import java.io.File;
public class Context {
    public File getFilesDir() { return new File("."); }
    public File getCacheDir() { return new File(System.getProperty("java.io.tmpdir", ".")); }
    public ClassLoader getClassLoader() { return Context.class.getClassLoader(); }
}
