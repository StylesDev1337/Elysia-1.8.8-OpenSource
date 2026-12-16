package dev.elysia.client.nvg;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * LWJGL 3 native 引导器（MC 1.8.8 跑在 LWJGL 2 上，NanoVG 跑在 LWJGL 3 上）。
 *
 * <p>问题：LWJGL 3 的 {@code Library.<clinit>} 要加载 {@code lwjgl.dll}，
 * 而 {@code -Djava.library.path=versions\1.8.8\1.8.8-natives} 里那个
 * {@code lwjgl.dll} 是 LWJGL 2 的 32 位版本，在 64 位 JVM 上无法加载，
 * 于是抛出 {@code UnsatisfiedLinkError: Failed to locate library: lwjgl.dll}。
 * LWJGL 3 自带的 SharedLibraryLoader 只在 {@code *-natives-windows.jar}
 * 位于运行时 classpath 时才生效，开发环境下并不总是成立。
 *
 * <p>做法：把四个 LWJGL 3 的 64 位 dll 从 natives jar 里提取到一个独立目录，
 * 然后设置 {@code org.lwjgl.librarypath} 指向它。注意该属性 LWJGL 2 也会读，
 * 所以必须在 LWJGL 2 完成 native 加载之后再设置 —— 调用点在
 * {@code ElysiaClient.init()}（Display 已创建）以及 {@link NanoVGQueue#vg()}
 * （首次触碰 LWJGL 3 之前）。
 *
 * <p>只提取下面列出的四个精确资源，绝不能把整个 {@code *-natives-windows.jar}
 * 目录里的 dll 一锅端：{@code lwjgl-platform-2.9.4-...-natives-windows.jar}
 * 里也有一个 32 位的 {@code lwjgl.dll}，覆盖掉就会变成
 * "Can't load IA 32-bit .dll on a AMD 64-bit platform"。
 */
public final class Lwjgl3Natives {

    private static final String PROPERTY = "org.lwjgl.librarypath";
    private static final String DIR_NAME = "elysia-natives";

    /** { classpath 资源路径, 对应的 natives jar 文件名 } */
    private static final String[][] NATIVES = {
            {"windows/x64/org/lwjgl/lwjgl.dll", "lwjgl-3.2.3-natives-windows.jar"},
            {"windows/x64/org/lwjgl/nanovg/lwjgl_nanovg.dll", "lwjgl-nanovg-3.2.3-natives-windows.jar"},
            {"windows/x64/org/lwjgl/stb/lwjgl_stb.dll", "lwjgl-stb-3.2.3-natives-windows.jar"},
            {"windows/x64/org/lwjgl/tinyfd/lwjgl_tinyfd.dll", "lwjgl-tinyfd-3.2.3-natives-windows.jar"},
    };

    private static boolean bootstrapped = false;

    private Lwjgl3Natives() {}

    /** 幂等；任何异常都只打日志，绝不阻断游戏启动。 */
    public static synchronized void bootstrap() {
        if (bootstrapped) return;
        bootstrapped = true;

        try {
            // 用户显式配置过就尊重它（LWJGL 3 的 Configuration 也读这个属性）
            String existing = System.getProperty(PROPERTY);
            if (existing != null && !existing.isEmpty() && new File(existing).isDirectory()) {
                System.out.println("[Elysia] LWJGL3 librarypath already set: " + existing);
                return;
            }

            File dir = new File(System.getProperty("user.dir", "."), DIR_NAME);
            if (!dir.isDirectory() && !dir.mkdirs()) {
                System.err.println("[Elysia] Cannot create LWJGL3 natives dir: " + dir);
                return;
            }

            int ready = 0;
            for (String[] entry : NATIVES) {
                String resource = entry[0];
                byte[] data = read(resource, entry[1]);
                if (data == null) {
                    System.err.println("[Elysia] Missing LWJGL3 native: " + resource);
                    continue;
                }
                File out = new File(dir, resource.substring(resource.lastIndexOf('/') + 1));
                // 大小一致就认为已提取过；避免覆盖 JVM 已加载的 dll（Windows 会拒绝写入）
                if (!out.isFile() || out.length() != data.length) {
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        fos.write(data);
                    }
                }
                ready++;
            }

            if (ready == 0) {
                System.err.println("[Elysia] No LWJGL3 natives extracted; NanoVG will be unavailable.");
                return;
            }

            System.setProperty(PROPERTY, dir.getAbsolutePath());
            System.out.println("[Elysia] LWJGL3 natives ready: " + dir.getAbsolutePath()
                    + " (" + ready + "/" + NATIVES.length + ")");
        } catch (Throwable t) {
            System.err.println("[Elysia] Failed to bootstrap LWJGL3 natives:");
            t.printStackTrace();
        }
    }

    /** 优先 classpath 资源；找不到时回退到本地 librarins 目录里的 jar。 */
    private static byte[] read(String resource, String jarName) throws IOException {
        ClassLoader cl = Lwjgl3Natives.class.getClassLoader();
        InputStream in = cl.getResourceAsStream(resource);
        if (in != null) {
            try {
                return toBytes(in);
            } finally {
                in.close();
            }
        }

        // IntelliJ 运行配置的工作目录是 <project>/jars，依赖在 <project>/librarins
        File[] candidates = {
                new File("../librarins", jarName),
                new File("librarins", jarName),
                new File(System.getProperty("user.dir", "."), "../librarins/" + jarName),
        };
        for (File jar : candidates) {
            if (!jar.isFile()) continue;
            try (ZipFile zip = new ZipFile(jar)) {
                ZipEntry e = zip.getEntry(resource);
                if (e == null) continue;
                try (InputStream is = zip.getInputStream(e)) {
                    return toBytes(is);
                }
            }
        }
        return null;
    }

    private static byte[] toBytes(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }
}
