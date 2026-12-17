package dev.elysia.launcher.auth;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysia.launcher.core.Tls;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * 纯 HTTP 的 Microsoft → Xbox Live → XSTS → Minecraft 登录链。
 *
 * <p>设备码走 login.live.com 的 legacy OAuth 端点（client id 00000000402b5328），
 * 这是 Minecraft 官方启动器使用的公开客户端，不需要 client secret。登录成功后只保存
 * refresh token 与 Minecraft access token。</p>
 */
public final class MicrosoftAuth {

    private static final String CLIENT_ID = "00000000402b5328";
    private static final String SCOPE = "service::user.auth.xboxlive.com::MBI_SSL";
    private static final String DEVICE_CODE_URL = "https://login.live.com/oauth20_connect.srf";
    private static final String TOKEN_URL = "https://login.live.com/oauth20_token.srf";
    private static final String XBL_URL = "https://user.auth.xboxlive.com/user/authenticate";
    private static final String XSTS_URL = "https://xsts.auth.xboxlive.com/xsts/authorize";
    private static final String MC_LOGIN_URL = "https://api.minecraftservices.com/authentication/login_with_xbox";
    private static final String MC_ENTITLEMENTS_URL = "https://api.minecraftservices.com/entitlements/mcstore";
    private static final String MC_PROFILE_URL = "https://api.minecraftservices.com/minecraft/profile";
    private static final String UA = "ElysiaLauncher/1.0";

    private final HttpClient http;

    public MicrosoftAuth() {
        // 必须在创建 HttpClient 之前安装：让经过 Steam++ 等本地加速器的 GitHub/微软请求也能校验证书
        Tls.installSystemTrust();
        http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public record DeviceCode(String userCode, String verificationUri, String deviceCode, int intervalSec, int expiresInSec) {
    }

    public record Session(String name, String uuid, String accessToken, long expiresAt, String refreshToken, String skinUrl) {
    }

    public static class AuthException extends Exception {
        public AuthException(String message) {
            super(message);
        }
    }

    // ------------------------------------------------------------------
    // 设备码登录
    // ------------------------------------------------------------------

    /**
     * 阻塞执行完整的设备码登录；应在后台线程调用。
     *
     * @param onCode    拿到 user_code 后回调（发生在调用线程）
     * @param cancelled 用户取消检查
     */
    public Session login(Consumer<DeviceCode> onCode, BooleanSupplier cancelled) throws AuthException {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("client_id", CLIENT_ID);
        form.put("scope", SCOPE);
        form.put("response_type", "device_code");
        HttpResponse<String> resp = postForm(DEVICE_CODE_URL, form);
        JsonObject dc = parse(resp.body());
        if (dc == null || !dc.has("user_code")) {
            throw new AuthException("无法获取 Microsoft 设备码：" + describeError(resp.body()));
        }

        DeviceCode code = new DeviceCode(
                str(dc, "user_code"),
                str(dc, "verification_uri"),
                str(dc, "device_code"),
                intValue(dc, "interval", 5),
                intValue(dc, "expires_in", 900));
        if (onCode != null) onCode.accept(code);

        long deadline = System.currentTimeMillis() + code.expiresInSec() * 1000L;
        int interval = Math.max(1, code.intervalSec());
        while (System.currentTimeMillis() < deadline) {
            if (cancelled != null && cancelled.getAsBoolean()) throw new AuthException("已取消登录");
            sleepInterruptible(interval * 1000L, cancelled);
            if (cancelled != null && cancelled.getAsBoolean()) throw new AuthException("已取消登录");

            Map<String, String> poll = new LinkedHashMap<>();
            poll.put("client_id", CLIENT_ID);
            poll.put("device_code", code.deviceCode());
            poll.put("grant_type", "urn:ietf:params:oauth:grant-type:device_code");
            JsonObject r = parse(postForm(TOKEN_URL, poll).body());
            if (r == null) throw new AuthException("登录轮询返回了无法解析的内容");
            if (r.has("access_token")) {
                return completeMsa(str(r, "access_token"), str(r, "refresh_token"));
            }
            String err = str(r, "error");
            if ("authorization_pending".equals(err)) continue;
            if ("slow_down".equals(err)) {
                interval += 5;
                continue;
            }
            if ("expired_token".equals(err)) throw new AuthException("设备码已过期，请重新开始登录");
            if ("authorization_declined".equals(err) || "access_denied".equals(err)) {
                throw new AuthException("已拒绝 Microsoft 授权");
            }
            if ("bad_verification_code".equals(err)) throw new AuthException("设备码无效，请重新开始登录");
            throw new AuthException("Microsoft 登录失败：" + describeError(r));
        }
        throw new AuthException("登录超时，请重新开始");
    }

    private void sleepInterruptible(long millis, BooleanSupplier cancelled) throws AuthException {
        long end = System.currentTimeMillis() + millis;
        while (System.currentTimeMillis() < end) {
            if (cancelled != null && cancelled.getAsBoolean()) throw new AuthException("已取消登录");
            if (Thread.currentThread().isInterrupted()) throw new AuthException("已取消登录");
            try {
                Thread.sleep(Math.min(120L, Math.max(1L, end - System.currentTimeMillis())));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AuthException("已取消登录");
            }
        }
    }

    // ------------------------------------------------------------------
    // Refresh token 换新会话
    // ------------------------------------------------------------------

    /** 用保存的 refresh token 刷新，返回新的 Minecraft token 与（可能轮换过的）refresh token。 */
    public Session refresh(String refreshToken) throws AuthException {
        if (refreshToken == null || refreshToken.trim().isEmpty()) {
            throw new AuthException("没有可用的刷新令牌，请重新添加账号");
        }
        Map<String, String> form = new LinkedHashMap<>();
        form.put("client_id", CLIENT_ID);
        form.put("refresh_token", refreshToken);
        form.put("grant_type", "refresh_token");
        form.put("scope", SCOPE);
        JsonObject r = parse(postForm(TOKEN_URL, form).body());
        if (r == null) throw new AuthException("刷新令牌返回了无法解析的内容");
        if (r.has("error")) {
            String err = str(r, "error");
            if ("invalid_grant".equals(err) || "invalid_request".equals(err)) {
                throw new AuthException("登录已过期，请重新添加该账号");
            }
            throw new AuthException("刷新登录失败：" + describeError(r));
        }
        String access = str(r, "access_token");
        String newRefresh = str(r, "refresh_token");
        return completeMsa(access, newRefresh != null && !newRefresh.isEmpty() ? newRefresh : refreshToken);
    }

    // ------------------------------------------------------------------
    // MSA -> XBL -> XSTS -> Minecraft
    // ------------------------------------------------------------------

    private Session completeMsa(String msaAccessToken, String refreshToken) throws AuthException {
        if (msaAccessToken == null || msaAccessToken.isEmpty()) {
            throw new AuthException("Microsoft 未返回 access_token");
        }

        // 1) Xbox Live
        JsonObject xblProps = new JsonObject();
        xblProps.addProperty("AuthMethod", "RPS");
        xblProps.addProperty("SiteName", "user.auth.xboxlive.com");
        // 使用 Minecraft 官方客户端 ID（title client）登录时，RPS 票据前缀是 "t="。
        xblProps.addProperty("RpsTicket", "t=" + msaAccessToken);
        JsonObject xblBody = new JsonObject();
        xblBody.add("Properties", xblProps);
        xblBody.addProperty("RelyingParty", "http://auth.xboxlive.com");
        xblBody.addProperty("TokenType", "JWT");

        JsonObject xbl = parse(postXblJson(XBL_URL, xblBody.toString()).body());
        String xblToken = xbl == null ? null : str(xbl, "Token");
        String uhs = firstUhs(xbl);
        if (xblToken == null) {
            throw new AuthException("Xbox Live 认证失败：" + describeError(xbl));
        }

        // 2) XSTS
        JsonObject xstsProps = new JsonObject();
        xstsProps.addProperty("SandboxId", "RETAIL");
        JsonArray tokens = new JsonArray();
        tokens.add(xblToken);
        xstsProps.add("UserTokens", tokens);
        JsonObject xstsBody = new JsonObject();
        xstsBody.add("Properties", xstsProps);
        xstsBody.addProperty("RelyingParty", "rp://api.minecraftservices.com/");
        xstsBody.addProperty("TokenType", "JWT");

        JsonObject xsts = parse(postXblJson(XSTS_URL, xstsBody.toString()).body());
        if (xsts != null && xsts.has("XErr")) {
            throw new AuthException(xstsErrorMessage(xsts.get("XErr").getAsLong()));
        }
        String xstsToken = xsts == null ? null : str(xsts, "Token");
        if (xstsToken == null) {
            throw new AuthException("Xbox XSTS 认证失败：" + describeError(xsts));
        }
        String xstsUhs = firstUhs(xsts);
        if (xstsUhs != null && !xstsUhs.isEmpty()) uhs = xstsUhs;

        // 3) Minecraft services
        JsonObject loginBody = new JsonObject();
        loginBody.addProperty("identityToken", "XBL3.0 x=" + uhs + ";" + xstsToken);
        HttpResponse<String> loginResp = postJson(MC_LOGIN_URL, loginBody.toString());
        JsonObject mc = parse(loginResp.body());
        String mcToken = mc == null ? null : str(mc, "access_token");
        if (mcToken == null) {
            throw new AuthException("Minecraft 登录失败：" + describeError(loginResp.body()));
        }
        long expiresAt = System.currentTimeMillis() + intValue(mc, "expires_in", 86400) * 1000L;

        // 4) 游戏所有权
        HttpResponse<String> entResp = get(MC_ENTITLEMENTS_URL, mcToken);
        JsonObject ent = parse(entResp.body());
        boolean owns = false;
        if (ent != null && ent.has("items") && ent.get("items").isJsonArray()) {
            for (JsonElement e : ent.getAsJsonArray("items")) {
                if (!e.isJsonObject()) continue;
                String n = str(e.getAsJsonObject(), "name");
                if ("game_minecraft".equals(n) || "product_minecraft".equals(n)) {
                    owns = true;
                    break;
                }
            }
        }
        if (!owns) {
            String err = entResp.statusCode() == 200 && ent != null && !ent.has("items")
                    ? "账号下没有游戏所有权记录"
                    : describeError(entResp.body());
            throw new AuthException("该 Microsoft 账号未拥有 Minecraft: Java Edition（" + err + "）");
        }

        // 5) 游戏档案（用户名 / UUID / 皮肤）
        HttpResponse<String> profResp = get(MC_PROFILE_URL, mcToken);
        JsonObject profile = parse(profResp.body());
        if (profResp.statusCode() != 200 || profile == null || !profile.has("id")) {
            throw new AuthException("获取 Minecraft 档案失败（可能未设置游戏 ID）：" + describeError(profResp.body()));
        }
        String id = str(profile, "id");
        String name = str(profile, "name");
        if (id == null || name == null) throw new AuthException("Minecraft 档案数据不完整");
        String uuid = dashedUuid(id);
        String skin = null;
        if (profile.has("skins") && profile.get("skins").isJsonArray()) {
            for (JsonElement e : profile.getAsJsonArray("skins")) {
                if (!e.isJsonObject()) continue;
                JsonObject s = e.getAsJsonObject();
                String state = str(s, "state");
                if (skin == null || "ACTIVE".equalsIgnoreCase(state)) {
                    skin = str(s, "url");
                    if ("ACTIVE".equalsIgnoreCase(state)) break;
                }
            }
        }
        return new Session(name, uuid, mcToken, expiresAt, refreshToken, skin);
    }

    private static String firstUhs(JsonObject o) {
        if (o == null || !o.has("DisplayClaims")) return null;
        JsonElement dc = o.get("DisplayClaims");
        if (dc == null || !dc.isJsonObject()) return null;
        JsonElement xui = dc.getAsJsonObject().get("xui");
        if (xui == null || !xui.isJsonArray() || xui.getAsJsonArray().size() == 0) return null;
        JsonElement first = xui.getAsJsonArray().get(0);
        if (first == null || !first.isJsonObject()) return null;
        return str(first.getAsJsonObject(), "uhs");
    }

    private static String xstsErrorMessage(long code) {
        if (code == 2148916233L) return "该 Microsoft 账号没有 Xbox 档案，请先登录 xbox.com 创建档案";
        if (code == 2148916235L) return "当前账号所在地区不支持 Xbox Live";
        if (code == 2148916236L || code == 2148916237L) return "该账号需要完成成人验证（Xbox Live 年龄验证）";
        if (code == 2148916238L) return "未成年账号需要加入 Microsoft 家庭组后才能登录";
        if (code == 2148916227L) return "该 Xbox 账号已被封禁";
        return "Xbox XSTS 认证失败（XErr " + code + "）";
    }

    private static String dashedUuid(String raw) {
        String s = raw.toLowerCase().replace("-", "");
        if (s.length() != 32) return raw;
        return s.substring(0, 8) + "-" + s.substring(8, 12) + "-" + s.substring(12, 16) + "-"
                + s.substring(16, 20) + "-" + s.substring(20);
    }

    // ------------------------------------------------------------------
    // HTTP / JSON helpers
    // ------------------------------------------------------------------

    private HttpResponse<String> postForm(String url, Map<String, String> params) throws AuthException {
        StringBuilder body = new StringBuilder();
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (body.length() > 0) body.append('&');
            body.append(URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8));
            body.append('=');
            body.append(URLEncoder.encode(e.getValue() == null ? "" : e.getValue(), StandardCharsets.UTF_8));
        }
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(40))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json")
                .header("User-Agent", UA)
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();
        return send(req);
    }

    private HttpResponse<String> postJson(String url, String json) throws AuthException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(40))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("User-Agent", UA)
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        return send(req);
    }

    /** Xbox Live / XSTS 的 JSON POST，需要带 x-xbl-contract-version 头。 */
    private HttpResponse<String> postXblJson(String url, String json) throws AuthException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(40))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("User-Agent", UA)
                .header("x-xbl-contract-version", "1")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        return send(req);
    }

    private HttpResponse<String> get(String url, String bearer) throws AuthException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(40))
                .header("Accept", "application/json")
                .header("User-Agent", UA)
                .header("Authorization", "Bearer " + bearer)
                .GET()
                .build();
        return send(req);
    }

    private HttpResponse<String> send(HttpRequest req) throws AuthException {
        try {
            return http.send(req, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new AuthException("网络请求失败：" + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AuthException("请求被中断");
        }
    }

    private static JsonObject parse(String body) {
        if (body == null || body.isEmpty()) return null;
        try {
            JsonElement el = JsonParser.parseString(body);
            return el != null && el.isJsonObject() ? el.getAsJsonObject() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static String str(JsonObject o, String key) {
        if (o == null || !o.has(key)) return null;
        JsonElement e = o.get(key);
        if (e == null || e.isJsonNull() || !e.isJsonPrimitive()) return null;
        return e.getAsString();
    }

    private static int intValue(JsonObject o, String key, int def) {
        try {
            return o != null && o.has(key) ? o.get(key).getAsInt() : def;
        } catch (Exception e) {
            return def;
        }
    }

    private static String describeError(JsonObject o) {
        if (o == null) return "未知错误";
        String err = str(o, "error");
        String desc = str(o, "error_description");
        if (err != null) {
            if ("invalid_grant".equals(err)) return "授权已过期或无效";
            if ("invalid_client".equals(err)) return "客户端标识无效";
            if (desc != null && !desc.isEmpty()) return err + "：" + desc;
            return err;
        }
        if (desc != null && !desc.isEmpty()) return desc;
        if (o.has("message")) return o.get("message").getAsString();
        return "未知错误";
    }

    private static String describeError(String body) {
        JsonObject o = parse(body);
        if (o != null) return describeError(o);
        if (body == null || body.trim().isEmpty()) return "服务器没有返回内容";
        return body.length() > 160 ? body.substring(0, 160) + "…" : body;
    }
}
