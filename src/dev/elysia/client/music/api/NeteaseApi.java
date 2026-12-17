package dev.elysia.client.music.api;

import dev.elysia.client.music.MusicManager;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * 直接访问网易云音乐 Web / eapi 接口的底层客户端。
 * 原 Aluminium 依赖第三方代理 music.skidder.top，该域名已经失效（现在指向别的服务），
 * 因此这里改为直连 music.163.com：普通查询走公开 GET 接口，需要签名的接口走 eapi（AES-ECB + MD5 摘要）。
 */
final class NeteaseApi {

    static final String HOST = "https://music.163.com";
    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36";
    private static final String EAPI_KEY = "e82ckenh8dichen8";

    private NeteaseApi() {
    }

    static final class Response {
        public final int status;
        public final String body;
        public final String cookie;

        Response(int status, String body, String cookie) {
            this.status = status;
            this.body = body;
            this.cookie = cookie;
        }
    }

    static String cookieHeader() {
        String user = MusicManager.INSTANCE.getUser().getCookie();
        String base = "os=pc; appver=2.9.7";
        if (user == null || user.trim().isEmpty()) return base;
        return base + "; " + user.trim();
    }

    private static String hex(byte[] data) {
        StringBuilder sb = new StringBuilder(data.length * 2);
        for (byte b : data) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static String eapiParams(String path, String json) throws IOException {
        try {
            String message = "nobody" + path + "use" + json + "md5forencrypt";
            String digest = hex(MessageDigest.getInstance("MD5").digest(message.getBytes(StandardCharsets.UTF_8)));
            String data = path + "-36cd479b6b5-" + json + "-36cd479b6b5-" + digest;
            Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(EAPI_KEY.getBytes(StandardCharsets.UTF_8), "AES"));
            return "params=" + hex(cipher.doFinal(data.getBytes(StandardCharsets.UTF_8))).toUpperCase();
        } catch (Exception e) {
            throw new IOException("eapi encrypt failed: " + e, e);
        }
    }

    private static Response execute(HttpURLConnection conn, String method, String form) throws IOException {
        try {
            conn.setRequestMethod(method);
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("Referer", "https://music.163.com/");
            conn.setRequestProperty("Origin", "https://music.163.com");
            conn.setRequestProperty("Cookie", cookieHeader());
            if (form != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                byte[] bytes = form.getBytes(StandardCharsets.UTF_8);
                conn.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(bytes);
                }
            }
            int status = conn.getResponseCode();
            InputStream is = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String body = "";
            if (is != null) {
                if ("gzip".equalsIgnoreCase(conn.getContentEncoding())) is = new GZIPInputStream(is);
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                try {
                    while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
                } finally {
                    is.close();
                }
                body = new String(bos.toByteArray(), StandardCharsets.UTF_8);
            }

            // 同名 Cookie 只保留最后一次下发的值，避免反复轮询把 Set-Cookie 累积成一长串
            Map<String, String> cookieMap = new java.util.LinkedHashMap<>();
            for (Map.Entry<String, List<String>> entry : conn.getHeaderFields().entrySet()) {
                if (entry.getKey() == null || !"Set-Cookie".equalsIgnoreCase(entry.getKey())) continue;
                for (String value : entry.getValue()) {
                    int semi = value.indexOf(';');
                    String pair = semi > 0 ? value.substring(0, semi) : value;
                    pair = pair.trim();
                    if (pair.isEmpty()) continue;
                    int eq = pair.indexOf('=');
                    if (eq > 0) cookieMap.put(pair.substring(0, eq).trim(), pair);
                }
            }
            StringBuilder cookies = new StringBuilder();
            for (String pair : cookieMap.values()) {
                if (cookies.length() > 0) cookies.append("; ");
                cookies.append(pair);
            }
            if (status >= 400) throw new IOException("HTTP " + status + ": " + body);
            return new Response(status, body, cookies.toString());
        } finally {
            conn.disconnect();
        }
    }

    /** 普通 GET（公开接口，无需签名）。 */
    static String get(String pathAndQuery) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(HOST + pathAndQuery).openConnection();
        return execute(conn, "GET", null).body;
    }

    /** 表单 POST（登录二维码检测等）。 */
    static Response postForm(String pathAndQuery, String form) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(HOST + pathAndQuery).openConnection();
        return execute(conn, "POST", form == null ? "" : form);
    }

    /** eapi 签名 POST。path 形如 /api/song/enhance/player/url/v1，json 为紧凑 JSON 字符串。 */
    static String eapi(String path, String json) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(HOST + "/eapi" + path).openConnection();
        return execute(conn, "POST", eapiParams(path, json)).body;
    }
}
