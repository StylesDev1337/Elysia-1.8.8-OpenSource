package dev.elysia.launcher;

import dev.elysia.launcher.auth.Account;
import dev.elysia.launcher.core.GameLauncher;
import dev.elysia.launcher.core.LauncherConfig;
import dev.elysia.launcher.core.Version;
import dev.elysia.launcher.update.ReleaseInfo;
import dev.elysia.launcher.update.UpdateChecker;
import dev.elysia.launcher.update.UpdateInstaller;
import org.junit.jupiter.api.Test;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreTest {

    @Test
    void versionComparison() {
        assertTrue(Version.compare("0.1.2", "0.1.1") > 0);
        assertTrue(Version.compare("0.2", "0.1.9") > 0);
        assertTrue(Version.compare("v1.0.0", "1.0.0") == 0);
        assertTrue(Version.isNewer("0.1.10", "0.1.9"));
        assertFalse(Version.isNewer("0.1.1", "0.1.1"));
        assertEquals("0.1.1", Version.fromJarName("Elysia0.1.1.jar"));
        assertEquals("", Version.fromJarName("elysia.jar"));
    }

    @Test
    void splitArgsHandlesQuotes() {
        List<String> args = GameLauncher.splitArgs("-Xmx2G -Dfoo=\"hello world\" 'a b' --flag");
        assertEquals(Arrays.asList("-Xmx2G", "-Dfoo=hello world", "a b", "--flag"), args);
    }

    @Test
    void manifestUpdateInstallAndHashMismatch() throws Exception {
        Path tmp = Files.createTempDirectory("elysia-update-test");
        byte[] payload = new byte[300_000];
        new java.util.Random(7).nextBytes(payload);
        Files.write(tmp.resolve("payload.jar"), payload);
        String sha = sha256(payload);

        Path manifest = tmp.resolve("manifest.json");
        String json = "{\"version\":\"0.2.0\",\"url\":\"payload.jar\",\"sha256\":\"" + sha
                + "\",\"size\":" + payload.length + ",\"notes\":\"demo\"}";
        Files.write(manifest, json.getBytes(StandardCharsets.UTF_8));

        ReleaseInfo info = new UpdateChecker().check(manifest.toString());
        assertEquals("0.2.0", info.version);
        assertEquals(sha, info.sha256);
        assertEquals(payload.length, info.size);
        assertTrue(info.downloadUrl.startsWith("file:"));

        Path target = tmp.resolve("game/Elysia.jar");
        String actual = UpdateInstaller.install(info, target, (d, t) -> {
        });
        assertEquals(sha, actual);
        assertArrayEquals(payload, Files.readAllBytes(target));

        // 错误的哈希必须被拒绝，且不能覆盖已有目标
        byte[] tampered = payload.clone();
        tampered[0] ^= 0x5A;
        Files.write(tmp.resolve("payload.jar"), tampered);
        Exception ex = assertThrows(Exception.class, () -> UpdateInstaller.install(info, target, null));
        assertTrue(ex.getMessage() != null && ex.getMessage().contains("SHA-256"));
        assertArrayEquals(payload, Files.readAllBytes(target));
    }

    @Test
    void launchFakeGameWithAccountArgs() throws Exception {
        Path root = Files.createTempDirectory("elysia-launch-test");
        System.setProperty("elysia.launcher.home", root.resolve("home").toString());

        Path srcDir = root.resolve("src");
        Path classesDir = root.resolve("classes");
        Path gameDir = root.resolve("game");
        Files.createDirectories(srcDir);
        Files.createDirectories(classesDir);
        Files.createDirectories(gameDir);
        Path src = srcDir.resolve("Start.java");
        Files.write(src, ("import java.nio.file.*;\n"
                + "public class Start {\n"
                + "  public static void main(String[] a) throws Exception {\n"
                + "    Files.writeString(Paths.get(\"args.txt\"), String.join(\"\\n\", a));\n"
                + "    System.out.println(\"fake game ok\");\n"
                + "  }\n"
                + "}\n").getBytes(StandardCharsets.UTF_8));

        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler);
        assertEquals(0, compiler.run(null, null, null, "-d", classesDir.toString(), src.toString()));

        Path jar = root.resolve("FakeGame.jar");
        Manifest mf = new Manifest();
        mf.getMainAttributes().putValue("Manifest-Version", "1.0");
        mf.getMainAttributes().putValue("Main-Class", "Start");
        try (JarOutputStream jos = new JarOutputStream(new FileOutputStream(jar.toFile()), mf);
             InputStream in = Files.newInputStream(classesDir.resolve("Start.class"))) {
            jos.putNextEntry(new JarEntry("Start.class"));
            in.transferTo(jos);
            jos.closeEntry();
        }

        LauncherConfig cfg = new LauncherConfig();
        cfg.gameDir = gameDir.toString();
        cfg.gameJar = jar.toString();
        cfg.javaPath = Paths.get(System.getProperty("java.home"), "bin",
                System.getProperty("os.name").toLowerCase().contains("win") ? "java.exe" : "java").toString();
        cfg.memoryMb = 512;
        cfg.jvmArgs = "";
        cfg.gameArgs = "--demo";

        Account acc = new Account();
        acc.uuid = "11111111-2222-3333-4444-555555555555";
        acc.name = "Tester";
        acc.accessToken = "token-123";

        GameLauncher.LaunchResult result = GameLauncher.launch(cfg, acc);
        assertTrue(result.process().waitFor(30, TimeUnit.SECONDS), "fake game did not exit");
        assertEquals(0, result.process().exitValue());
        String args = Files.readString(gameDir.resolve("args.txt"));
        assertTrue(args.contains("--username\nTester"), args);
        assertTrue(args.contains("--uuid\n" + acc.uuid), args);
        assertTrue(args.contains("--accessToken\ntoken-123"), args);
        assertTrue(args.contains("--userType\nmojang"), args);
        assertTrue(args.contains("--demo"), args);
        assertTrue(Files.isRegularFile(result.logFile()));
    }

    private static String sha256(byte[] data) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] d = md.digest(data);
        StringBuilder sb = new StringBuilder();
        for (byte b : d) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
