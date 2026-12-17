package dev.elysia.launcher.update;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysia.launcher.core.Version;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 更新检测。支持两种更新源：
 * <ul>
 *   <li>GitHub 仓库 {@code owner/repo}（或仓库链接）：读取 Releases，取最新带 jar 资产的正式版本；</li>
 *   <li>manifest.json 的 HTTP(S) URL / 本地路径：字段 version、url、sha256、size、notes。</li>
 * </ul>
 */
public final class UpdateChecker {

    private static final Pattern REPO_SLUG = Pattern.compile("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$");
    private static final String UA = "ElysiaLauncher/1.0";

    public static class UpdateException extends Exception {
        public UpdateException(String message) {
            super(message);
        }
    }

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public ReleaseInfo check(String rawSource) throws UpdateException {
        if (rawSource == null || rawSource.trim().isEmpty()) {
            throw new UpdateException("未配置更新源");
        }
        String source = rawSource.trim();
        String repo = githubRepo(source);
        if (repo != null) return checkGitHub(repo);
        return checkManifest(source);
    }

    // ------------------------------------------------------------------
    // GitHub Releases
    // ------------------------------------------------------------------

    /** 把 owner/repo 或 https://github.com/owner/repo/... 转成 owner/repo；不是 GitHub 时返回 null。 */
    static String githubRepo(String source) {
        if (REPO_SLUG.matcher(source).matches()) return source;
        try {
            URI uri = URI.create(source);
            String host = uri.getHost();
            if (host == null || !host.equalsIgnoreCase("github.com")) return null;
            String path = uri.getPath();
            if (path == null) return null;
            String[] parts = path.split("/");
            if (parts.length >= 3 && !parts[1].isEmpty() && !parts[2].isEmpty()) {
                String owner = parts[1];
                String repo = parts[2];
                if (repo.endsWith(".git")) repo = repo.substring(0, repo.length() - 4);
                return owner + "/" + repo;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private ReleaseInfo checkGitHub(String repo) throws UpdateException {
        String url = "https://api.github.com/repos/" + repo + "/releases?per_page=15";
        HttpResponse<String> resp;
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(30))
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", UA)
                    .GET().build();
            resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new UpdateException("无法连接 GitHub：" + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new UpdateException("检查更新被中断");
        }

        if (resp.statusCode() == 403 || resp.statusCode() == 429) {
            throw new UpdateException("GitHub API 访问受限（请稍后重试）");
        }
        if (resp.statusCode() == 404) {
            throw new UpdateException("找不到更新仓库：" + repo);
        }
        if (resp.statusCode() != 200) {
            throw new UpdateException("GitHub 返回 HTTP " + resp.statusCode());
        }

        JsonElement root;
        try {
            root = JsonParser.parseString(resp.body());
        } catch (Exception e) {
            throw new UpdateException("GitHub 返回了无法解析的内容");
        }
        if (root == null || !root.isJsonArray()) throw new UpdateException("GitHub 返回了意外的内容");
        JsonArray releases = root.getAsJsonArray();
        for (JsonElement el : releases) {
            if (!el.isJsonObject()) continue;
            JsonObject rel = el.getAsJsonObject();
            if (bool(rel, "draft") || bool(rel, "prerelease")) continue;
            String tag = str(rel, "tag_name");
            if (tag == null || !Version.isNumeric(tag)) continue;

            JsonObject asset = pickAsset(rel);
            if (asset == null) continue;

            ReleaseInfo info = new ReleaseInfo();
            info.version = Version.normalize(tag);
            info.title = str(rel, "name") != null ? str(rel, "name") : ("v" + info.version);
            info.downloadUrl = str(asset, "browser_download_url");
            String digest = str(asset, "digest");
            if (digest != null && digest.toLowerCase(Locale.ROOT).startsWith("sha256:")) {
                info.sha256 = digest.substring("sha256:".length()).trim();
            }
            try {
                info.size = asset.has("size") ? asset.get("size").getAsLong() : 0L;
            } catch (Exception ignored) {
            }
            info.notes = str(rel, "body") != null ? str(rel, "body") : "";
            if (info.notes.length() > 4000) info.notes = info.notes.substring(0, 4000) + "…";
            info.source = "github:" + repo;
            if (info.downloadUrl == null || info.downloadUrl.isEmpty()) continue;
            return info;
        }
        throw new UpdateException("该仓库没有找到带 JAR 的正式版本");
    }

    private static JsonObject pickAsset(JsonObject rel) {
        if (!rel.has("assets") || !rel.get("assets").isJsonArray()) return null;
        JsonObject fallback = null;
        for (JsonElement e : rel.getAsJsonArray("assets")) {
            if (!e.isJsonObject()) continue;
            JsonObject a = e.getAsJsonObject();
            String name = str(a, "name");
            String url = str(a, "browser_download_url");
            if (name == null || url == null) continue;
            if (name.equalsIgnoreCase("Elysia.jar")) return a;
            if (fallback == null && name.toLowerCase(Locale.ROOT).endsWith(".jar")
                    && !name.toLowerCase(Locale.ROOT).contains("sources")) {
                fallback = a;
            }
        }
        return fallback;
    }

    // ------------------------------------------------------------------
    // manifest.json
    // ------------------------------------------------------------------

    private ReleaseInfo checkManifest(String source) throws UpdateException {
        String body;
        URI manifestUri = null;
        boolean local = false;
        try {
            URI uri;
            Path localPath = null;
            if (source.startsWith("file:")) {
                uri = URI.create(source);
                localPath = Paths.get(uri);
            } else if (source.startsWith("http://") || source.startsWith("https://")) {
                uri = URI.create(source);
            } else {
                localPath = Paths.get(source).toAbsolutePath().normalize();
                uri = null;
            }

            if (uri != null) {
                HttpRequest req = HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofSeconds(30))
                        .header("Accept", "application/json")
                        .header("User-Agent", UA)
                        .GET().build();
                HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() != 200) {
                    throw new UpdateException("更新清单返回 HTTP " + resp.statusCode());
                }
                body = resp.body();
                manifestUri = uri;
            } else {
                if (!Files.isRegularFile(localPath)) throw new UpdateException("找不到本地更新清单：" + localPath);
                body = new String(Files.readAllBytes(localPath), StandardCharsets.UTF_8);
                local = true;
            }
        } catch (IOException e) {
            throw new UpdateException("读取更新清单失败：" + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new UpdateException("检查更新被中断");
        }

        JsonObject o;
        try {
            JsonElement el = JsonParser.parseString(body);
            if (el == null || !el.isJsonObject()) throw new UpdateException("更新清单不是 JSON 对象");
            o = el.getAsJsonObject();
        } catch (UpdateException e) {
            throw e;
        } catch (Exception e) {
            throw new UpdateException("更新清单不是合法 JSON");
        }

        String version = str(o, "version");
        String dl = str(o, "url");
        if (dl == null || dl.isEmpty()) dl = str(o, "downloadUrl");
        if (version == null || version.isEmpty()) throw new UpdateException("更新清单缺少 version");
        if (dl == null || dl.isEmpty()) throw new UpdateException("更新清单缺少 url");

        ReleaseInfo info = new ReleaseInfo();
        info.version = Version.normalize(version);
        info.notes = str(o, "notes") != null ? str(o, "notes") : "";
        info.title = str(o, "name") != null ? str(o, "name") : ("v" + info.version);
        String sha = str(o, "sha256");
        if (sha != null && sha.toLowerCase(Locale.ROOT).startsWith("sha256:")) sha = sha.substring(7);
        if (sha != null) info.sha256 = sha.trim();
        try {
            info.size = o.has("size") ? o.get("size").getAsLong() : 0L;
        } catch (Exception ignored) {
        }
        info.source = "manifest:" + source;

        // 解析相对下载地址
        try {
            if (dl.startsWith("http://") || dl.startsWith("https://") || dl.startsWith("file:")) {
                info.downloadUrl = URI.create(dl).toString();
            } else if (local) {
                Path manifestPath = source.startsWith("file:") ? Paths.get(URI.create(source)) : Paths.get(source);
                Path base = manifestPath.toAbsolutePath().getParent();
                info.downloadUrl = (base == null ? Paths.get(dl) : base.resolve(dl)).normalize().toUri().toString();
            } else if (manifestUri != null) {
                info.downloadUrl = manifestUri.resolve(dl).toString();
            } else {
                info.downloadUrl = dl;
            }
        } catch (Exception e) {
            throw new UpdateException("更新清单里的 url 无效：" + dl);
        }
        return info;
    }

    private static boolean bool(JsonObject o, String key) {
        try {
            return o.has(key) && o.get(key).getAsBoolean();
        } catch (Exception e) {
            return false;
        }
    }

    private static String str(JsonObject o, String key) {
        if (o == null || !o.has(key)) return null;
        JsonElement e = o.get(key);
        if (e == null || e.isJsonNull() || !e.isJsonPrimitive()) return null;
        return e.getAsString();
    }

    @SuppressWarnings("unused")
    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
