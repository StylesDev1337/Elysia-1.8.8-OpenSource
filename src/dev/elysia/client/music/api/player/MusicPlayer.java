package dev.elysia.client.music.api.player;

import dev.elysia.client.music.MusicManager;
import dev.elysia.client.music.api.bean.Music;
import dev.elysia.client.music.api.bean.Playlist;
import dev.elysia.client.music.thread.FetchMusicURLThread;
import net.minecraft.client.Minecraft;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.LineEvent;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;

/**
 * 音乐播放器：Aluminium 原版用 JavaFX MediaPlayer，这里改成
 * FFmpeg(javacv) 解码成 WAV + javax.sound.sampled.Clip 播放，
 * 既不需要 JavaFX 原生库、也不依赖 jflac，纯 Java 8 可运行。
 */
public class MusicPlayer {

    private volatile Music music;
    private volatile Playlist playlist;
    private volatile List<Music> musicList;

    private volatile Clip clip;
    private volatile boolean loading;
    private volatile boolean paused;
    private volatile float pausedPositionMs = -1f;
    private volatile float volume = 1f;
    private volatile int loadGeneration = 0;
    private volatile float[] magnitudes = new float[0];

    public boolean available() {
        if (music == null) return false;
        if (loading) return true;
        Clip c = clip;
        return c != null && c.isOpen();
    }

    public Music getMusic() {
        return music;
    }

    public void setMusic(Music music) {
        if (music == null) return;
        this.music = music;
        this.loading = true;
        this.paused = false;
        this.pausedPositionMs = -1f;
        Thread t = new FetchMusicURLThread(music);
        t.setDaemon(true);
        t.setName("Music-FetchURL");
        t.start();
    }

    public List<Music> getMusicList() {
        return musicList;
    }

    public void setMusicList(List<Music> musicList) {
        this.musicList = musicList;
    }

    public Playlist getPlaylist() {
        return playlist;
    }

    public void setPlaylist(Playlist playlist) {
        this.playlist = playlist;
    }

    /** 由 FetchMusicURLThread 在拿到歌曲直链后调用（后台线程）。 */
    public void play(String songURL) {
        if (songURL == null || songURL.isEmpty()) {
            loading = false;
            MusicManager.LOGGER.warn("[Music] empty song url, skip playback");
            return;
        }
        final int gen = ++loadGeneration;
        stopClipInternal();
        loading = true;
        paused = false;
        pausedPositionMs = -1f;

        Thread loader = new Thread(() -> {
            File wav = new File(MusicManager.INSTANCE.getMusicDir(), "playing.wav");
            File part = new File(MusicManager.INSTANCE.getMusicDir(), "playing.part");
            try {
                if (part.exists() && !part.delete()) {
                    // 若上一轮临时文件仍被占用，换个名字
                    part = new File(MusicManager.INSTANCE.getMusicDir(), "playing_" + gen + ".part");
                }
                MusicUtil.convert(songURL, part);
                if (gen != loadGeneration) {
                    part.delete();
                    return;
                }
                if (wav.exists() && !wav.delete()) {
                    Files.copy(part.toPath(), wav.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    part.delete();
                } else if (!part.renameTo(wav)) {
                    Files.copy(part.toPath(), wav.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    part.delete();
                }
                startClip(wav, gen);
            } catch (Throwable t) {
                MusicManager.LOGGER.warn("[Music] decode failed: {}", t.toString());
                if (gen == loadGeneration) loading = false;
            }
        }, "Music-Decode");
        loader.setDaemon(true);
        loader.start();
    }

    private void startClip(File wav, int gen) {
        Clip c = null;
        try {
            c = AudioSystem.getClip();
            try (AudioInputStream in = AudioSystem.getAudioInputStream(wav)) {
                c.open(in);
            }
            if (gen != loadGeneration) {
                c.close();
                return;
            }
            final Clip fc = c;
            c.addLineListener(event -> {
                if (event.getType() != LineEvent.Type.STOP) return;
                if (gen != loadGeneration) return;
                if (clip != fc) return;
                if (paused) return;
                // 自然播放到结尾
                paused = true;
                pausedPositionMs = fc.getMicrosecondLength() / 1000f;
                try {
                    Minecraft mc = Minecraft.getMinecraft();
                    if (mc != null) {
                        mc.addScheduledTask(this::next);
                    } else {
                        next();
                    }
                } catch (Throwable ignored) {
                    next();
                }
            });
            synchronized (this) {
                if (gen != loadGeneration) {
                    c.close();
                    return;
                }
                clip = c;
                loading = false;
                paused = false;
                pausedPositionMs = -1f;
                applyVolume(c);
                c.start();
            }
        } catch (Throwable t) {
            MusicManager.LOGGER.warn("[Music] clip playback failed: {}", t.toString());
            if (c != null) {
                try {
                    c.close();
                } catch (Throwable ignored) {
                }
            }
            if (gen == loadGeneration) loading = false;
        }
    }

    /** 停止并关闭当前 Clip，同时让旧的加载/解码任务作废。 */
    private void stopClipInternal() {
        Clip c = clip;
        clip = null;
        if (c != null) {
            try {
                paused = true;
                c.stop();
                c.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private void applyVolume(Clip c) {
        if (c == null) return;
        try {
            if (c.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                FloatControl gain = (FloatControl) c.getControl(FloatControl.Type.MASTER_GAIN);
                float v = volume;
                float db = v <= 0.0001f ? gain.getMinimum() : (float) (20.0 * Math.log10(v));
                db = Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), db));
                gain.setValue(db);
            }
        } catch (Throwable ignored) {
        }
    }

    public float[] getMagnitudes() {
        return magnitudes;
    }

    public void play() {
        Clip c = clip;
        if (c == null || !c.isOpen()) return;
        try {
            if (paused) {
                if (pausedPositionMs > 0f) {
                    c.setMicrosecondPosition((long) (pausedPositionMs * 1000f));
                }
                paused = false;
                c.start();
            } else if (!c.isRunning()) {
                c.start();
            }
        } catch (Throwable ignored) {
        }
    }

    public void pause() {
        Clip c = clip;
        if (c == null || !c.isOpen()) return;
        try {
            if (!paused) {
                pausedPositionMs = c.getMicrosecondPosition() / 1000f;
                paused = true;
                c.stop();
            }
        } catch (Throwable ignored) {
        }
    }

    public void stop() {
        loadGeneration++;
        loading = false;
        paused = true;
        pausedPositionMs = 0f;
        Clip c = clip;
        if (c != null) {
            try {
                c.stop();
                c.setMicrosecondPosition(0L);
            } catch (Throwable ignored) {
            }
        }
    }

    public float getVolume() {
        return volume;
    }

    public void setVolume(double volume) {
        this.volume = (float) Math.max(0d, Math.min(1d, volume));
        applyVolume(clip);
        try {
            dev.elysia.client.music.MusicManager.INSTANCE.getUser().setVolume(this.volume);
        } catch (Throwable ignored) {
        }
    }

    public void previous() {
        List<Music> list = musicList;
        Music cur = music;
        if (list == null || list.isEmpty()) return;
        int idx = cur == null ? -1 : list.indexOf(cur);
        if (idx < 0) idx = 0;
        int newIndex = (idx - 1 + list.size()) % list.size();
        setMusic(list.get(newIndex));
    }

    public void next() {
        List<Music> list = musicList;
        Music cur = music;
        if (list == null || list.isEmpty()) return;
        int idx = cur == null ? -1 : list.indexOf(cur);
        int newIndex = idx + 1;
        if (newIndex > list.size() - 1) newIndex = 0;
        if (newIndex < 0) newIndex = 0;
        setMusic(list.get(newIndex));
    }

    public float getCurrentTime() {
        Clip c = clip;
        if (c == null || !c.isOpen()) return 0f;
        try {
            if (paused) return Math.max(0f, pausedPositionMs);
            return c.getMicrosecondPosition() / 1000f;
        } catch (Throwable t) {
            return 0f;
        }
    }

    public float getCurrentPercent() {
        Clip c = clip;
        if (c == null || !c.isOpen()) return 0f;
        try {
            long len = c.getMicrosecondLength();
            if (len <= 0) return 0f;
            long pos;
            if (paused) {
                pos = (long) (Math.max(0f, pausedPositionMs) * 1000f);
            } else {
                pos = c.getMicrosecondPosition();
            }
            return Math.max(0f, Math.min(1f, (float) pos / (float) len));
        } catch (Throwable t) {
            return 0f;
        }
    }

    public void seek(float newTimeMs) {
        Clip c = clip;
        if (c == null || !c.isOpen()) return;
        try {
            float maxMs = c.getMicrosecondLength() / 1000f;
            float target = Math.max(0f, Math.min(newTimeMs, maxMs));
            if (paused) {
                pausedPositionMs = target;
            } else {
                c.setMicrosecondPosition((long) (target * 1000f));
            }
        } catch (Throwable ignored) {
        }
    }
}
