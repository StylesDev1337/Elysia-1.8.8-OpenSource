package dev.elysia.client.music.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import dev.elysia.client.music.MusicManager;
import dev.elysia.client.music.api.bean.Album;
import dev.elysia.client.music.api.bean.Cover;
import dev.elysia.client.music.api.bean.Music;
import dev.elysia.client.music.api.bean.Playlist;
import dev.elysia.client.music.api.bean.User;
import dev.elysia.client.music.api.bean.login.LoginResult;
import dev.elysia.client.music.api.bean.login.LoginState;
import dev.elysia.client.music.api.bean.login.QRCode;
import dev.elysia.client.music.api.bean.lyric.Lyric;
import dev.elysia.client.music.api.bean.lyric.LyricLine;
import dev.elysia.client.music.gui.page.Pages;
import dev.elysia.client.music.util.data.DataUtil;
import dev.elysia.client.music.util.data.HttpUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 网易云音乐接口客户端（直连 music.163.com）。
 * <p>
 * 原版 Aluminium 的所有请求都发往第三方代理 music.skidder.top，但该域名现在已经被
 * 其他服务占用（/login/qr/key 返回 404 NOT_FOUND），所以这里改成直连网易官方接口：
 * 公开查询走普通 GET，歌曲直链、歌词、云盘等走 eapi 签名接口。
 */
public class MusicApi {

    private static final int PAGE_SIZE = 200;

    // ------------------------------------------------------------------
    // 底层请求（带重试）
    // ------------------------------------------------------------------

    private static JsonObject parseObject(String json) {
        return DataUtil.gson.fromJson(json, JsonObject.class);
    }

    private static String getWithRetry(String path) {
        RuntimeException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                return NeteaseApi.get(path);
            } catch (Exception e) {
                last = new RuntimeException(e);
                MusicManager.LOGGER.warn("[Music] GET {} failed (attempt {}): {}", path, attempt + 1, e.toString());
                sleepQuietly(300L);
            }
        }
        throw last != null ? last : new RuntimeException("GET failed: " + path);
    }

    private static String eapiWithRetry(String path, String json) {
        RuntimeException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                return NeteaseApi.eapi(path, json);
            } catch (Exception e) {
                last = new RuntimeException(e);
                MusicManager.LOGGER.warn("[Music] EAPI {} failed (attempt {}): {}", path, attempt + 1, e.toString());
                sleepQuietly(300L);
            }
        }
        throw last != null ? last : new RuntimeException("EAPI failed: " + path);
    }

    private static String postWithRetry(String path, String form) {
        RuntimeException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                return NeteaseApi.postForm(path, form).body;
            } catch (Exception e) {
                last = new RuntimeException(e);
                MusicManager.LOGGER.warn("[Music] POST {} failed (attempt {}): {}", path, attempt + 1, e.toString());
                sleepQuietly(300L);
            }
        }
        throw last != null ? last : new RuntimeException("POST failed: " + path);
    }

    private static void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private static JsonObject getObject(String path) {
        return parseObject(getWithRetry(path));
    }

    private static JsonObject eapiObject(String path, String json) {
        return parseObject(eapiWithRetry(path, json));
    }

    private static JsonArray getArrayField(JsonObject object, String field) {
        if (object == null || !object.has(field)) return null;
        JsonElement element = object.get(field);
        return element != null && element.isJsonArray() ? element.getAsJsonArray() : null;
    }

    private static String optString(JsonObject object, String field, String fallback) {
        if (object == null || !object.has(field)) return fallback;
        JsonElement element = object.get(field);
        if (element == null || element.isJsonNull()) return fallback;
        try {
            return element.getAsString();
        } catch (Exception e) {
            return fallback;
        }
    }

    private static long optLong(JsonObject object, String field, long fallback) {
        if (object == null || !object.has(field)) return fallback;
        JsonElement element = object.get(field);
        if (element == null || element.isJsonNull()) return fallback;
        try {
            return element.getAsLong();
        } catch (Exception e) {
            return fallback;
        }
    }

    // ------------------------------------------------------------------
    // 数据解析
    // ------------------------------------------------------------------

    private static Music parseMusic(JsonObject musicObj, boolean formatted) {
        String name = optString(musicObj, "name", "未知歌曲");
        long id = optLong(musicObj, "id", 0);
        if (MusicManager.INSTANCE.getMusicMap().containsKey(id))
            return MusicManager.INSTANCE.getMusicMap().get(id);

        StringBuilder artist = new StringBuilder();
        JsonArray artistArray = getArrayField(musicObj, formatted ? "artists" : "ar");
        if (artistArray != null) {
            for (JsonElement e : artistArray) {
                JsonObject artistObj = e.getAsJsonObject();
                artist.append(optString(artistObj, "name", "")).append(",");
            }
        }
        if (artist.length() == 0) {
            artist.append("未知音乐家");
        } else artist.deleteCharAt(artist.length() - 1);

        int duration = (int) optLong(musicObj, formatted ? "duration" : "dt", 0);
        JsonElement albumElement = musicObj.get(formatted ? "album" : "al");
        Album album = albumElement != null && albumElement.isJsonObject()
                ? parseAlbum(albumElement.getAsJsonObject(), !formatted)
                : new Album(id, name);
        Music music = new Music(
                id,
                name,
                artist.toString(),
                album,
                duration
        );
        MusicManager.INSTANCE.getMusicMap().put(id, music);

        return music;
    }

    private static Album parseAlbum(JsonObject albumObj, boolean hasCover) {
        long id = optLong(albumObj, "id", 0);
        if (MusicManager.INSTANCE.getAlbumMap().containsKey(id))
            return MusicManager.INSTANCE.getAlbumMap().get(id);
        String name = optString(albumObj, "name", "");
        String coverUrl = null;
        if (hasCover) {
            coverUrl = optString(albumObj, "picUrl", null);
        }
        Album album = hasCover && coverUrl != null ? new Album(id, name, new Cover(coverUrl)) : new Album(id, name);
        MusicManager.INSTANCE.getAlbumMap().put(id, album);
        return album;
    }

    // ------------------------------------------------------------------
    // 歌单
    // ------------------------------------------------------------------

    /** 从歌单详情中取出全部歌曲 id（保持顺序）。 */
    private static List<Long> fetchPlaylistTrackIds(long playlistId) {
        JsonObject detail = getObject("/api/v6/playlist/detail?id=" + playlistId + "&n=0&s=0");
        JsonObject playlist = detail.has("playlist") && detail.get("playlist").isJsonObject()
                ? detail.getAsJsonObject("playlist") : null;
        List<Long> ids = new ArrayList<>();
        if (playlist == null) return ids;

        JsonArray trackIds = getArrayField(playlist, "trackIds");
        if (trackIds != null) {
            for (JsonElement e : trackIds) {
                if (!e.isJsonObject()) continue;
                ids.add(optLong(e.getAsJsonObject(), "id", 0));
            }
        }
        if (ids.isEmpty()) {
            JsonArray tracks = getArrayField(playlist, "tracks");
            if (tracks != null) {
                for (JsonElement e : tracks) {
                    if (!e.isJsonObject()) continue;
                    ids.add(optLong(e.getAsJsonObject(), "id", 0));
                }
            }
        }
        return ids;
    }

    private static List<Music> fetchSongsByIds(List<Long> ids) {
        if (ids.isEmpty()) return new ArrayList<>();
        StringBuilder c = new StringBuilder("[");
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) c.append(',');
            c.append("{\"id\":").append(ids.get(i)).append('}');
        }
        c.append(']');
        String body;
        try {
            body = NeteaseApi.postForm("/api/v3/song/detail", "c=" + URLEncoder.encode(c.toString(), "UTF-8")).body;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        JsonArray songs = getArrayField(parseObject(body), "songs");
        List<Music> result = new ArrayList<>();
        if (songs == null) return result;
        for (JsonElement e : songs) {
            if (e.isJsonObject()) result.add(parseMusic(e.getAsJsonObject(), false));
        }
        return result;
    }

    public static List<Music> loadPlaylist(Playlist playList) throws IOException {
        int offset = playList.getMusicList().size();
        List<Long> ids = fetchPlaylistTrackIds(playList.getId());
        if (offset >= ids.size()) {
            playList.setCompletelyDownloaded(true);
            return new ArrayList<>();
        }

        int end = Math.min(offset + PAGE_SIZE, ids.size());
        List<Music> musics = fetchSongsByIds(new ArrayList<>(ids.subList(offset, end)));
        if (end >= ids.size()) playList.setCompletelyDownloaded(true);
        return musics;
    }

    public static Playlist getCloudMusic() {
        List<Music> musics = new ArrayList<>();
        try {
            JsonArray data = fetchCloudPage(0);
            if (data != null) {
                for (JsonElement e : data) {
                    if (!e.isJsonObject()) continue;
                    JsonObject obj = e.getAsJsonObject();
                    if (!obj.has("simpleSong") || !obj.get("simpleSong").isJsonObject()) continue;
                    musics.add(parseMusic(obj.getAsJsonObject("simpleSong"), false));
                }
            }
        } catch (Throwable t) {
            MusicManager.LOGGER.warn("[Music] getCloudMusic failed: {}", t.toString());
        }
        Cover cover = musics.isEmpty() ? new Cover(null) : musics.get(0).getAlbum().getCover();
        return new Playlist(-1, "我的音乐云盘", "你的网易云云盘", MusicManager.INSTANCE.getUser().getNickname(), cover, musics);
    }

    public static List<Music> loadCloudMusic(Playlist playlist) {
        List<Music> musics = new ArrayList<>();
        try {
            JsonArray data = fetchCloudPage(playlist.getMusicList().size());
            if (data == null || data.size() == 0) {
                playlist.setCompletelyDownloaded(true);
                return musics;
            }
            for (JsonElement e : data) {
                if (!e.isJsonObject()) continue;
                JsonObject obj = e.getAsJsonObject();
                if (!obj.has("simpleSong") || !obj.get("simpleSong").isJsonObject()) continue;
                musics.add(parseMusic(obj.getAsJsonObject("simpleSong"), false));
            }
            if (musics.isEmpty()) playlist.setCompletelyDownloaded(true);
        } catch (Throwable t) {
            MusicManager.LOGGER.warn("[Music] loadCloudMusic failed: {}", t.toString());
            playlist.setCompletelyDownloaded(true);
        }
        return musics;
    }

    private static JsonArray fetchCloudPage(int offset) {
        // 云盘接口需要登录，未登录会返回 code 301
        JsonObject obj = eapiObject("/api/v1/cloud/get", "{\"limit\":" + PAGE_SIZE + ",\"offset\":" + offset + "}");
        if (optLong(obj, "code", 0) != 200) return null;
        return getArrayField(obj, "data");
    }

    public static BufferedImage downloadImage(String url) {
        return HttpUtil.downloadImage(wrapImage(url));
    }

    // ------------------------------------------------------------------
    // 推荐 / 搜索
    // ------------------------------------------------------------------

    public static Playlist getDailySongs() {
        List<Music> musicList = new ArrayList<>();
        try {
            JsonObject obj = getObject("/api/v3/discovery/recommend/songs");
            JsonObject data = obj.has("data") && obj.get("data").isJsonObject() ? obj.getAsJsonObject("data") : null;
            JsonArray songs = data != null ? getArrayField(data, "dailySongs") : null;
            if (songs != null) {
                for (JsonElement e : songs) {
                    if (!e.isJsonObject()) continue;
                    musicList.add(parseMusic(e.getAsJsonObject(), false));
                }
            }
        } catch (Throwable t) {
            MusicManager.LOGGER.warn("[Music] getDailySongs failed: {}", t.toString());
        }
        Playlist playlist;
        if (musicList.isEmpty()) {
            playlist = new Playlist(-1, "每日歌曲推荐", "根据你的音乐口味生成，每天6:00更新", "云音乐官方", new Cover(null));
        } else {
            Music first = musicList.get(0);
            playlist = new Playlist(-1, "每日歌曲推荐", "根据你的音乐口味生成，每天6:00更新", "云音乐官方", first.getAlbum().getCover(), musicList);
        }
        playlist.setCompletelyDownloaded(true);
        MusicManager.INSTANCE.getPlaylistMap().put(playlist.getId(), playlist);
        return playlist;
    }

    public static List<Playlist> getRadars() {
        List<Playlist> result = new ArrayList<>();
        try {
            JsonObject obj = eapiObject("/api/homepage/block/page", "{\"refresh\":false,\"cursor\":null}");
            JsonObject data = obj.has("data") && obj.get("data").isJsonObject() ? obj.getAsJsonObject("data") : null;
            JsonArray blocks = data != null ? getArrayField(data, "blocks") : null;
            if (blocks == null) return result;
            for (JsonElement e : blocks) {
                if (!e.isJsonObject()) continue;
                JsonObject block = e.getAsJsonObject();
                if (!"HOMEPAGE_BLOCK_MGC_PLAYLIST".equals(optString(block, "blockCode", ""))) continue;

                JsonArray creatives = getArrayField(block, "creatives");
                if (creatives == null) continue;
                for (JsonElement ee : creatives) {
                    if (!ee.isJsonObject()) continue;
                    JsonArray resources = getArrayField(ee.getAsJsonObject(), "resources");
                    if (resources == null) continue;
                    for (JsonElement eee : resources) {
                        if (!eee.isJsonObject()) continue;
                        JsonObject resourceObj = eee.getAsJsonObject();
                        if (!"list".equals(optString(resourceObj, "resourceType", ""))) continue;
                        try {
                            JsonObject uiElement = resourceObj.getAsJsonObject("uiElement");
                            long id = Long.parseLong(resourceObj.get("resourceId").getAsString());
                            String title = uiElement.getAsJsonObject("mainTitle").get("title").getAsString();
                            String imageUrl = uiElement.getAsJsonObject("image").get("imageUrl").getAsString();
                            result.add(new Playlist(id, title, new Cover(imageUrl, downloadImage(imageUrl))));
                        } catch (Exception ignored) {
                        }
                    }
                }
                break;
            }
        } catch (Throwable t) {
            MusicManager.LOGGER.warn("[Music] getRadars failed: {}", t.toString());
        }
        for (Playlist playlist : result) {
            MusicManager.INSTANCE.getPlaylistMap().put(playlist.getId(), playlist);
        }
        return result;
    }

    public static Playlist search(String keywords) {
        List<Music> musicList = new ArrayList<>();
        String query = keywords == null ? "" : keywords;
        try {
            JsonObject obj = getObject("/api/search/get/web?s=" + URLEncoder.encode(query, "UTF-8") + "&type=1&limit=30&offset=0");
            JsonObject resultObj = obj.has("result") && obj.get("result").isJsonObject() ? obj.getAsJsonObject("result") : null;
            JsonArray songs = resultObj != null ? getArrayField(resultObj, "songs") : null;
            if (songs != null) {
                for (JsonElement song : songs) {
                    if (!song.isJsonObject()) continue;
                    musicList.add(parseMusic(song.getAsJsonObject(), true));
                }
            }
        } catch (Throwable t) {
            MusicManager.LOGGER.warn("[Music] search failed: {}", t.toString());
        }

        StringBuilder ids = new StringBuilder();
        for (Music music : musicList) {
            ids.append(ids.length() == 0 ? music.getId() : "," + music.getId());
        }

        Map<Long, Cover> map = getSongCovers(ids.toString());
        for (Music music : musicList) {
            if (map.containsKey(music.getId())) {
                if (music.getAlbum().getCover() == null) {
                    music.getAlbum().setCover(map.get(music.getId()));
                }
            }
        }

        Cover cover = musicList.isEmpty() ? new Cover(null) : musicList.get(0).getAlbum().getCover();
        Playlist playlist = new Playlist(-1, "搜索结果：" + query, cover);
        playlist.getMusicList().addAll(musicList);
        playlist.setCompletelyDownloaded(true);
        MusicManager.INSTANCE.getPlaylistMap().put(playlist.getId(), playlist);
        return playlist;
    }

    public static Map<Long, Cover> getSongCovers(String ids) {
        Map<Long, Cover> result = new HashMap<>();
        if (ids == null || ids.isEmpty()) return result;
        try {
            StringBuilder c = new StringBuilder("[");
            for (String id : ids.split(",")) {
                if (id.isEmpty()) continue;
                if (c.length() > 1) c.append(',');
                c.append("{\"id\":").append(id).append('}');
            }
            c.append(']');
            String body = NeteaseApi.postForm("/api/v3/song/detail", "c=" + URLEncoder.encode(c.toString(), "UTF-8")).body;
            JsonArray songs = getArrayField(parseObject(body), "songs");
            if (songs == null) return result;
            for (JsonElement song : songs) {
                if (!song.isJsonObject()) continue;
                JsonObject obj = song.getAsJsonObject();
                if (!obj.has("al") || !obj.get("al").isJsonObject()) continue;
                String url = optString(obj.getAsJsonObject("al"), "picUrl", null);
                if (url == null) continue;
                result.put(optLong(obj, "id", 0), new Cover(url));
            }
        } catch (Throwable t) {
            MusicManager.LOGGER.warn("[Music] getSongCovers failed: {}", t.toString());
        }
        return result;
    }

    public static List<Playlist> getPersonalized() {
        List<Playlist> result = new ArrayList<>();
        try {
            JsonArray array = getArrayField(getObject("/api/personalized/playlist?limit=10"), "result");
            if (array != null) {
                for (JsonElement e : array) {
                    if (!e.isJsonObject()) continue;
                    JsonObject obj = e.getAsJsonObject();
                    String picUrl = optString(obj, "picUrl", null);
                    if (picUrl == null) continue;
                    result.add(new Playlist(
                            optLong(obj, "id", 0),
                            optString(obj, "name", ""),
                            new Cover(picUrl, downloadImage(picUrl))
                    ));
                }
            }
        } catch (Throwable t) {
            MusicManager.LOGGER.warn("[Music] getPersonalized failed: {}", t.toString());
        }
        for (Playlist playlist : result) {
            MusicManager.INSTANCE.getPlaylistMap().put(playlist.getId(), playlist);
        }
        return result;
    }

    public static List<Playlist> getUserPlaylists() {
        List<Playlist> result = new ArrayList<>();
        try {
            JsonObject obj = getObject("/api/user/playlist?uid=" + MusicManager.INSTANCE.getUser().getId() + "&limit=1000&offset=0");
            JsonArray array = getArrayField(obj, "playlist");
            if (array != null) {
                for (JsonElement e : array) {
                    if (!e.isJsonObject()) continue;
                    JsonObject list = e.getAsJsonObject();
                    String coverImgUrl = optString(list, "coverImgUrl", null);
                    String name = optString(list, "name", "");
                    long id = optLong(list, "id", 0);
                    String author = "";
                    if (list.has("creator") && list.get("creator").isJsonObject()) {
                        author = optString(list.getAsJsonObject("creator"), "nickname", "");
                    }
                    result.add(new Playlist(id, name, null, author, new Cover(coverImgUrl, coverImgUrl != null && !coverImgUrl.isEmpty() ? downloadImage(coverImgUrl) : null)));
                    if (name.contains("喜欢的音乐")) {
                        MusicManager.INSTANCE.likeId = id;
                    }
                }
            }
            if (!result.isEmpty()) Pages.likePage.load();
        } catch (Throwable t) {
            MusicManager.LOGGER.warn("[Music] getUserPlaylists failed: {}", t.toString());
        }
        for (Playlist playlist : result) {
            MusicManager.INSTANCE.getPlaylistMap().put(playlist.getId(), playlist);
        }
        return result;
    }

    // ------------------------------------------------------------------
    // 歌词 / 播放地址
    // ------------------------------------------------------------------

    public static Lyric getLyric(Music music) {
        JsonObject obj = eapiObject("/api/song/lyric/v1", "{\"id\":" + music.getId() + ",\"cp\":false,\"lv\":0,\"kv\":0,\"tv\":0,\"yv\":0,\"ytv\":0,\"yrv\":0}");

        JsonObject yrc = obj.has("yrc") && obj.get("yrc").isJsonObject() ? obj.getAsJsonObject("yrc") : null;
        JsonObject lrc = obj.has("lrc") && obj.get("lrc").isJsonObject() ? obj.getAsJsonObject("lrc") : null;
        String yrcString = yrc != null ? optString(yrc, "lyric", "") : "";
        String lrcString = lrc != null ? optString(lrc, "lyric", "") : "";
        boolean verbatim = !yrcString.isEmpty();
        String lyricString = verbatim ? yrcString : lrcString;

        Lyric lyric = new Lyric(music, verbatim);
        if (!lyricString.isEmpty()) {
            for (String line : lyricString.split("\n")) {
                if (line.isEmpty()) continue;

                if (line.startsWith("[")) {
                    if (verbatim) {
                        LyricLine parsed = LyricLine.parseYrc(line);
                        if (parsed != null) lyric.getLyricLines().add(parsed);
                    } else {
                        LyricLine parsed = LyricLine.parseLrc(line);
                        if (parsed != null) lyric.getLyricLines().add(parsed);
                    }
                } else if (!verbatim && line.startsWith("{")) {
                    // 新版歌词里夹带的逐行富文本格式 {"t":1000,"c":[{"tx":"..."}]}
                    try {
                        JsonObject lineObj = parseObject(line);
                        int start = (int) optLong(lineObj, "t", 0);
                        JsonArray chunks = getArrayField(lineObj, "c");
                        if (chunks == null) continue;
                        StringBuilder text = new StringBuilder();
                        for (JsonElement chunk : chunks) {
                            if (chunk.isJsonObject()) text.append(optString(chunk.getAsJsonObject(), "tx", ""));
                        }
                        if (text.length() > 0) {
                            lyric.getLyricLines().add(new LyricLine(text.toString(), start, -1));
                        }
                    } catch (Exception ignored) {
                    }
                }
            }
        }

        lyric.init();
        return lyric;
    }

    public static String getSongUrl(long id) {
        try {
            String json = "{\"ids\":\"[" + id + "]\",\"level\":\"exhigh\",\"encodeType\":\"mp3\"}";
            String url = extractSongUrl(eapiObject("/api/song/enhance/player/url/v1", json));
            if (url != null) return url;
        } catch (Throwable t) {
            MusicManager.LOGGER.warn("[Music] getSongUrl(exhigh) failed: {}", t.toString());
        }
        try {
            String json = "{\"ids\":\"[" + id + "]\",\"level\":\"standard\",\"encodeType\":\"mp3\"}";
            return extractSongUrl(eapiObject("/api/song/enhance/player/url/v1", json));
        } catch (Throwable t) {
            MusicManager.LOGGER.warn("[Music] getSongUrl(standard) failed: {}", t.toString());
            return null;
        }
    }

    private static String extractSongUrl(JsonObject obj) {
        JsonArray array = getArrayField(obj, "data");
        if (array == null) return null;
        for (JsonElement e : array) {
            if (!e.isJsonObject()) continue;
            JsonObject song = e.getAsJsonObject();
            String url = optString(song, "url", null);
            if (url != null && !url.isEmpty()) return url;
        }
        return null;
    }

    public static List<Playlist> getRecommended() throws IOException {
        List<Playlist> result = new ArrayList<>();
        try {
            JsonObject obj = eapiObject("/api/v1/discovery/recommend/resource", "{}");
            JsonArray playlistArray = getArrayField(obj, "recommend");
            if (playlistArray == null) return result;

            for (JsonElement element : playlistArray) {
                if (!element.isJsonObject()) continue;
                JsonObject item = element.getAsJsonObject();
                String description = (item.get("description") instanceof JsonNull || item.get("description") == null) ? "没有描述，你自己进去看看" : optString(item, "description", "");
                String picUrl = optString(item, "picUrl", null);
                if (picUrl == null) continue;
                File file = new File(MusicManager.INSTANCE.getCoverDir(), "playlist_" + optLong(item, "id", 0) + ".jpg");

                HttpUtil.downloadImage(wrapImage(picUrl), file, true);

                BufferedImage coverImage = null;
                try {
                    if (file.exists()) coverImage = ImageIO.read(file);
                } catch (IOException ignored) {
                }

                result.add(new Playlist(
                        optLong(item, "id", 0),
                        optString(item, "name", ""),
                        description,
                        "我懒得找谁整的这个歌单了",
                        new Cover(picUrl, coverImage)
                ));
            }
        } catch (Throwable t) {
            MusicManager.LOGGER.warn("[Music] getRecommended failed: {}", t.toString());
        }

        for (Playlist playlist : result) {
            MusicManager.INSTANCE.getPlaylistMap().put(playlist.getId(), playlist);
        }
        return result;
    }

    private static String wrapImage(String url) {
        if (url == null) return null;
        return url.contains("?param=") ? url : url + "?param=300y300";
    }

    // ------------------------------------------------------------------
    // 用户 / 登录
    // ------------------------------------------------------------------

    public static void getUserInfo() {
        JsonObject response = getObject("/api/w/nuser/account/get");
        JsonObject data = response.has("data") && response.get("data").isJsonObject() ? response.getAsJsonObject("data") : null;
        JsonObject profile = data != null && data.has("profile") && data.get("profile").isJsonObject()
                ? data.getAsJsonObject("profile") : null;
        User user = MusicManager.INSTANCE.getUser();
        if (profile == null) {
            MusicManager.LOGGER.warn("[Music] getUserInfo: profile missing (cookie expired?)");
            user.logout();
            return;
        }
        user.setId(optLong(profile, "userId", 0));
        // 先用 account/get 的 profile 兜底，避免用户详情接口失败时昵称/头像一直为空
        user.setNickname(optString(profile, "nickname", ""));
        String avatar = optString(profile, "avatarUrl", "");
        user.setAvatarUrl(avatar);
        user.setCreateTime(optLong(profile, "createTime", System.currentTimeMillis()));
        if (!avatar.isEmpty()) user.setAvatarImage(downloadImage(avatar));
        try {
            updateUserInfo();
        } catch (Throwable t) {
            MusicManager.LOGGER.warn("[Music] updateUserInfo failed, using account profile: {}", t.toString());
        }
        MusicManager.INSTANCE.saveUser();
    }

    public static void updateUserInfo() {
        User user = MusicManager.INSTANCE.getUser();
        JsonObject detail = getObject("/api/v1/user/detail/" + user.getId());
        user.setLevel((int) optLong(detail, "level", 0));
        user.setListenedSongs((int) optLong(detail, "listenSongs", 0));

        JsonObject profile = detail.has("profile") && detail.get("profile").isJsonObject()
                ? detail.getAsJsonObject("profile") : detail;
        user.setNickname(optString(profile, "nickname", ""));
        user.setAvatarUrl(optString(profile, "avatarUrl", ""));
        user.setSignature(optString(profile, "signature", ""));
        user.setCreateTime(optLong(profile, "createTime", System.currentTimeMillis()));
        if (user.getAvatarUrl() != null && !user.getAvatarUrl().isEmpty()) {
            user.setAvatarImage(downloadImage(user.getAvatarUrl()));
        }
    }

    public static void logout() {
        try {
            eapiWithRetry("/api/logout", "{}");
        } catch (Throwable ignored) {
        }
    }

    public static QRCode generateQRCode() {
        try {
            JsonObject keyData = getObject("/api/login/qrcode/unikey?type=1");
            String key = optString(keyData, "unikey", null);
            if (key == null || key.isEmpty()) throw new IOException("unikey missing: " + keyData);

            // 二维码内容与官方 APP 扫码登录一致，用 zxing 在本地画出图片
            String content = "https://music.163.com/login?codekey=" + key;
            Map<EncodeHintType, Object> hints = new HashMap<>();
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            hints.put(EncodeHintType.MARGIN, 1);
            int size = 256;
            BitMatrix matrix = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints);
            BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
            for (int x = 0; x < size; x++) {
                for (int y = 0; y < size; y++) {
                    image.setRGB(x, y, matrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF);
                }
            }
            return new QRCode(key, image);
        } catch (Exception e) {
            MusicManager.LOGGER.error("[Music] Failed to generate qr code.", e);
            throw new RuntimeException(e);
        }
    }

    public static LoginResult getLoginResult(String key) {
        JsonObject object;
        try {
            NeteaseApi.Response response = NeteaseApi.postForm("/api/login/qrcode/client/login?type=1&key=" + URLEncoder.encode(key, "UTF-8"), "");
            object = response.body == null || response.body.trim().isEmpty() ? new JsonObject() : parseObject(response.body);
            int code = (int) optLong(object, "code", 800);

            if (code == 803) {
                // 登录成功后服务端会通过 Set-Cookie 下发 MUSIC_U 等凭据，部分情况下也直接在 body 里返回 cookie 字段
                String cookie = optString(object, "cookie", "");
                if (cookie.isEmpty()) cookie = response.cookie;
                if (!cookie.isEmpty()) object.addProperty("cookie", cookie);
            }

            switch (code) {
                case 801:
                    return new LoginResult(LoginState.WAITING_SCAN, object);
                case 802:
                    return new LoginResult(LoginState.WAITING_CONFIRM, object);
                case 803:
                    return new LoginResult(LoginState.SUCCEEDED, object);
                default:
                    return new LoginResult(LoginState.EXPIRED, object);
            }
        } catch (Throwable t) {
            MusicManager.LOGGER.warn("[Music] getLoginResult failed: {}", t.toString());
            return new LoginResult(LoginState.WAITING_SCAN, new JsonObject());
        }
    }
}
