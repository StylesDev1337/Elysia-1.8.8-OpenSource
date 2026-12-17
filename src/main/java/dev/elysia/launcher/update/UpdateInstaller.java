package dev.elysia.launcher.update;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Locale;

/** 下载更新到临时文件 → 校验大小/SHA-256 → 原子替换目标 jar。 */
public final class UpdateInstaller {

    public interface ProgressListener {
        void onProgress(long downloaded, long total);
    }

    private UpdateInstaller() {
    }

    /**
     * @return 实际下载文件的 SHA-256（小写十六进制）
     */
    public static String install(ReleaseInfo release, Path targetJar, ProgressListener listener) throws Exception {
        Path dir = targetJar.toAbsolutePath().getParent();
        if (dir != null) Files.createDirectories(dir);
        Path tmp = Files.createTempFile(dir, "elysia-update-", ".part");
        try {
            String sha = download(release, tmp, listener);
            if (release.hasHash()) {
                String expected = release.sha256.trim().toLowerCase(Locale.ROOT);
                if (!expected.equals(sha)) {
                    throw new IOException("SHA-256 校验失败（文件可能损坏或被篡改）");
                }
            }
            try {
                Files.move(tmp, targetJar, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                Files.move(tmp, targetJar, StandardCopyOption.REPLACE_EXISTING);
            }
            return sha;
        } finally {
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
            }
        }
    }

    private static String download(ReleaseInfo release, Path target, ProgressListener listener) throws Exception {
        String url = release.downloadUrl;
        if (url == null || url.trim().isEmpty()) throw new IOException("下载地址为空");

        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = open(url, release.size); OutputStream out = Files.newOutputStream(target)) {
            long total = release.size > 0 ? release.size : -1L;
            long done = 0L;
            byte[] buf = new byte[64 * 1024];
            long lastReport = 0L;
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
                digest.update(buf, 0, n);
                done += n;
                long now = System.currentTimeMillis();
                if (listener != null && (now - lastReport > 120 || done == total)) {
                    lastReport = now;
                    listener.onProgress(done, total);
                }
            }
            if (listener != null) listener.onProgress(done, total);
            if (release.size > 0 && done != release.size) {
                throw new IOException("下载大小不一致（期望 " + release.size + " 字节，实际 " + done + " 字节）");
            }
        }
        return toHex(digest.digest());
    }

    private static InputStream open(String url, long expectedSize) throws Exception {
        if (url.startsWith("http://") || url.startsWith("https://")) {
            HttpClient http = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(20))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofMinutes(30))
                    .header("User-Agent", "ElysiaLauncher/1.0")
                    .GET().build();
            HttpResponse<InputStream> resp = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
            if (resp.statusCode() != 200) {
                try {
                    resp.body().close();
                } catch (IOException ignored) {
                }
                throw new IOException("下载失败：HTTP " + resp.statusCode());
            }
            return resp.body();
        }
        if (url.startsWith("file:")) {
            return Files.newInputStream(Paths.get(URI.create(url)));
        }
        return Files.newInputStream(Paths.get(url));
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    public static String humanBytes(long bytes) {
        if (bytes < 0) return "0 B";
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.ROOT, "%.0f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(Locale.ROOT, "%.1f MB", mb);
        return String.format(Locale.ROOT, "%.2f GB", mb / 1024.0);
    }
}
