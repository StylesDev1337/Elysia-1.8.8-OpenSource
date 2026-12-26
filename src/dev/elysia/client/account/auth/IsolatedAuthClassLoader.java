package dev.elysia.client.account.auth;

import java.io.File;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * 打破双亲委派的隔离类加载器，用于加载 MinecraftAuth + 新版 Gson。
 *
 * <p>问题：MinecraftAuth 需要 Gson ≥ 2.8.6 的 {@code JsonParser.parseString}，
 * 而 MCP 1.8.8 自带的 Gson 2.2.4 在系统 classpath 上抢先被父加载器加载，
 * 导致运行时 {@link NoSuchMethodError}。且不能全局升级 Gson（MC 自身依赖旧版），
 * 只重定位 Gson 也不行（MinecraftAuth 字节码写死 com.google.gson.*）。
 *
 * <p>方案：独立 URLClassLoader + 对以下前缀<b>子优先</b>加载，
 * 让隔离世界里看到的是新版 Gson，主程序继续用旧版 Gson：
 * <ul>
 *   <li>{@code net.raphimc.}        — MinecraftAuth</li>
 *   <li>{@code net.lenni0451.}      — commons-httpclient / commons-gson（GsonParser 也在里面）</li>
 *   <li>{@code com.google.gson.}    — 新版 Gson 2.10.1</li>
 * </ul>
 *
 * <p>注意：主程序代码<b>绝不能 import</b> 以上包（否则系统加载器会先把它们加载进来，
 * 隔离失效）。所有跨加载器调用走 {@link AuthBridge} 的反射层。
 */
public final class IsolatedAuthClassLoader extends URLClassLoader {

    /** 这些前缀强制先从隔离 URL 加载，抢在父加载器的旧版 Gson 之前。 */
    static final String[] CHILD_FIRST_PREFIXES = {
            "net.raphimc.",
            "net.lenni0451.",
            "com.google.gson."
    };

    public IsolatedAuthClassLoader(URL[] urls, ClassLoader parent) {
        super(urls, parent);
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        for (String prefix : CHILD_FIRST_PREFIXES) {
            if (name.startsWith(prefix)) {
                synchronized (getClassLoadingLock(name)) {
                    Class<?> c = findLoadedClass(name);
                    if (c == null) {
                        try {
                            c = findClass(name);
                        } catch (ClassNotFoundException ignored) {
                            // 隔离 URL 里没有就交给父加载器兜底（理论上不该发生）
                        }
                    }
                    if (c != null) {
                        if (resolve) resolveClass(c);
                        return c;
                    }
                }
                break;
            }
        }
        return super.loadClass(name, resolve);
    }

    // ============================================================
    //  jar 定位与组装
    // ============================================================

    /**
     * 从系统 classpath 与 Elysia/libs/ 里定位隔离世界需要的 4 类 jar 并组装加载器：
     * <ol>
     *   <li>MinecraftAuth（net.raphimc.minecraftauth）</li>
     *   <li>lenni commons-httpclient（net.lenni0451.commons.httpclient）</li>
     *   <li>lenni commons-gson（net.lenni0451.commons.gson，注意它在 gson-1.9.2.jar 里，名字有迷惑性）</li>
     *   <li>Gson ≥ 2.8.6（通过字节码里是否有 "parseString" 判断，排除旧版 gson-1.9.2/2.2.4）</li>
     * </ol>
     */
    public static IsolatedAuthClassLoader create() throws Exception {
        List<File> candidates = new ArrayList<>();
        String cp = System.getProperty("java.class.path", "");
        for (String p : cp.split(File.pathSeparator)) {
            File f = new File(p);
            if (f.isFile() && f.getName().toLowerCase().endsWith(".jar")) {
                candidates.add(f);
            }
        }
        // 兜底：Elysia/libs/ 目录（即使没在 classpath 上也能找到）
        File dir = new File("Elysia", "libs");
        File[] extra = dir.listFiles((d, n) -> n.toLowerCase().endsWith(".jar"));
        if (extra != null) {
            for (File f : extra) candidates.add(f);
        }

        List<URL> urls = new ArrayList<>();
        List<String> picked = new ArrayList<>();
        boolean haveAuth = false, haveHttpClient = false, haveLenniGson = false, haveGson = false;

        for (File f : candidates) {
            try (JarFile jar = new JarFile(f)) {
                if (!haveAuth && jarContains(jar, "net/raphimc/minecraftauth/MinecraftAuth.class")) {
                    urls.add(f.toURI().toURL());
                    picked.add(f.getName() + " (MinecraftAuth)");
                    haveAuth = true;
                    continue;
                }
                if (!haveHttpClient && jarContains(jar, "net/lenni0451/commons/httpclient/HttpClient.class")) {
                    urls.add(f.toURI().toURL());
                    picked.add(f.getName() + " (lenni httpclient)");
                    haveHttpClient = true;
                    continue;
                }
                if (!haveLenniGson && jarContains(jar, "net/lenni0451/commons/gson/GsonParser.class")) {
                    urls.add(f.toURI().toURL());
                    picked.add(f.getName() + " (lenni commons-gson)");
                    haveLenniGson = true;
                    continue;
                }
                if (!haveGson
                        && jarContains(jar, "com/google/gson/JsonParser.class")
                        && hasParseString(jar)) {
                    urls.add(f.toURI().toURL());
                    picked.add(f.getName() + " (Gson new)");
                    haveGson = true;
                }
            } catch (Exception ignored) {
                // 读不动的 jar 直接跳过
            }
        }

        if (!haveAuth || !haveHttpClient || !haveLenniGson || !haveGson) {
            throw new IllegalStateException("Isolated auth jars missing: MinecraftAuth=" + haveAuth
                    + ", httpclient=" + haveHttpClient + ", lenni-gson=" + haveLenniGson
                    + ", gson>=2.8.6=" + haveGson);
        }

        System.out.println("[Elysia] isolated auth classloader jars: " + picked);
        return new IsolatedAuthClassLoader(urls.toArray(new URL[0]), AuthBridge.class.getClassLoader());
    }

    private static boolean jarContains(JarFile jar, String entry) {
        JarEntry e = jar.getJarEntry(entry);
        return e != null;
    }

    /**
     * 判断 jar 里的 JsonParser 是否有静态方法 {@code parseString(String)}（Gson ≥ 2.8.6）。
     * 直接在 class 字节码常量池里找 "parseString" 字符串，简单可靠。
     */
    private static boolean hasParseString(JarFile jar) throws Exception {
        JarEntry e = jar.getJarEntry("com/google/gson/JsonParser.class");
        if (e == null) return false;
        try (InputStream in = jar.getInputStream(e)) {
            byte[] buf = new byte[(int) e.getSize()];
            int off = 0;
            while (off < buf.length) {
                int n = in.read(buf, off, buf.length - off);
                if (n < 0) break;
                off += n;
            }
            String content = new String(buf, 0, off, StandardCharsets.ISO_8859_1);
            return content.contains("parseString");
        }
    }
}
