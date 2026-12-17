package dev.elysia.client.music;

import dev.elysia.client.music.api.MusicApi;
import dev.elysia.client.music.api.bean.Album;
import dev.elysia.client.music.api.bean.Music;
import dev.elysia.client.music.api.bean.Playlist;
import dev.elysia.client.music.api.bean.User;
import dev.elysia.client.music.api.player.MusicPlayer;
import dev.elysia.client.music.gui.MusicScreen;
import dev.elysia.client.music.gui.page.Pages;
import dev.elysia.client.music.thread.FetchPlaylistThread;
import dev.elysia.client.music.util.data.DataUtil;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 音乐播放器总管理器（Aluminium MusicManager 的 Elysia 移植版）。
 *
 * <p>目录：{@code <gameDir>/Elysia/music/{cache,cover,music}}，登录信息存
 * {@code <gameDir>/Elysia/music/Music.json}（原版走 Aluminium 的 MusicConfig）。
 */
public class MusicManager {

    public static final Logger LOGGER = LogManager.getLogger("Elysia/Music");
    public static final MusicManager INSTANCE = new MusicManager();

    public volatile long likeId;

    private final Map<Long, Music> musicMap = new ConcurrentHashMap<>();
    private final Map<Long, Album> albumMap = new ConcurrentHashMap<>();
    private final Map<Long, Playlist> playlistMap = new ConcurrentHashMap<>();

    private MusicScreen screen;
    private MusicPlayer player;
    private volatile User user = new User();

    private File rootDir;
    private File cacheDir;
    private File coverDir;
    private File musicDir;
    private boolean initialized;

    private MusicManager() {}

    public void init() {
        if (initialized) return;
        initialized = true;

        Minecraft mc = Minecraft.getMinecraft();
        File gameDir = mc.mcDataDir != null ? mc.mcDataDir : new File(".");
        rootDir = new File(gameDir, "Elysia" + File.separator + "music");
        cacheDir = new File(rootDir, "cache");
        coverDir = new File(rootDir, "cover");
        musicDir = new File(rootDir, "music");
        rootDir.mkdirs();
        cacheDir.mkdirs();
        coverDir.mkdirs();
        musicDir.mkdirs();

        screen = new MusicScreen();
        player = new MusicPlayer();

        loadUser();
        // 恢复上次保存的音量
        try {
            player.setVolume(user.getVolume());
        } catch (Throwable ignored) {
        }

        Thread initThread = new Thread(() -> {
            boolean restored = false;
            User u = user;
            if (u != null && u.getCookie() != null && !u.getCookie().trim().isEmpty()) {
                try {
                    // 先通过 account/get 拿 uid（cookie 有效时才有 profile），再用 uid 拉详细资料。
                    // 不能只调 updateUserInfo()：它依赖本地保存的 uid，首次登录/旧存档里往往是 0。
                    MusicApi.getUserInfo();
                    if (u.getNickname() != null && !u.getNickname().isEmpty()) {
                        restored = true;
                        saveUser();
                        new FetchPlaylistThread().start();
                    }
                } catch (Throwable t) {
                    LOGGER.warn("[Music] login restore failed: {}", t.toString());
                }
            }
            if (!restored) {
                // cookie 失效 / 没存档：清掉无效登录信息，显示扫码页，免得卡在“请稍候……”
                if (u != null) {
                    u.logout();
                    saveUser();
                }
                mc.addScheduledTask(() -> getScreen().changePage(Pages.userPage, false));
            }
        }, "Music-Init");
        initThread.setDaemon(true);
        initThread.start();
    }

    public void shutdown() {
        try {
            saveUser();
        } catch (Throwable ignored) {
        }
        try {
            if (player != null) player.stop();
        } catch (Throwable ignored) {
        }
    }

    public boolean isInitialized() {
        return initialized;
    }

    private File userFile() {
        return new File(rootDir, "Music.json");
    }

    private void loadUser() {
        File file = userFile();
        if (!file.exists()) return;
        try (Reader reader = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            User loaded = DataUtil.gson.fromJson(reader, User.class);
            if (loaded != null) {
                if (loaded.getCookie() == null) loaded.setCookie("");
                user = loaded;
            }
        } catch (Throwable t) {
            LOGGER.warn("[Music] failed to load Music.json: {}", t.toString());
        }
    }

    public synchronized void saveUser() {
        if (rootDir == null) return;
        try {
            if (!rootDir.exists()) rootDir.mkdirs();
            try (Writer writer = new OutputStreamWriter(new FileOutputStream(userFile()), StandardCharsets.UTF_8)) {
                DataUtil.gson.toJson(user, writer);
            }
        } catch (Throwable t) {
            LOGGER.warn("[Music] failed to save Music.json: {}", t.toString());
        }
    }

    public MusicPlayer getPlayer() {
        return player;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user == null ? new User() : user;
    }

    public Map<Long, Music> getMusicMap() {
        return musicMap;
    }

    public Map<Long, Album> getAlbumMap() {
        return albumMap;
    }

    public Map<Long, Playlist> getPlaylistMap() {
        return playlistMap;
    }

    public MusicScreen getScreen() {
        return screen;
    }

    public void setScreen(MusicScreen screen) {
        this.screen = screen;
    }

    public File getRootDir() {
        return rootDir;
    }

    public File getCacheDir() {
        return cacheDir;
    }

    public File getCoverDir() {
        return coverDir;
    }

    public File getMusicDir() {
        return musicDir;
    }
}
