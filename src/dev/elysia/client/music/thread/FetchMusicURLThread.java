package dev.elysia.client.music.thread;

import dev.elysia.client.music.MusicManager;
import dev.elysia.client.music.Theme;
import dev.elysia.client.music.api.MusicApi;
import dev.elysia.client.music.api.bean.Cover;
import dev.elysia.client.music.api.bean.Music;
import dev.elysia.client.music.api.bean.lyric.Lyric;
import dev.elysia.client.music.util.data.image.ImageUtil;
import dev.elysia.client.music.util.data.image.RGB;

import java.awt.Color;

/**
 * 切歌线程：拉歌曲直链、歌词、封面，然后交给播放器播放，并根据封面主色更新主题色。
 */
public class FetchMusicURLThread extends Thread {
    private final Music music;

    public FetchMusicURLThread(Music music) {
        this.music = music;
    }

    @Override
    public void run() {
        try {
            String url = MusicApi.getSongUrl(music.getId());
            if (music.getLyric() == null) {
                try {
                    Lyric lyric = MusicApi.getLyric(music);
                    music.setLyric(lyric);
                } catch (Throwable t) {
                    MusicManager.LOGGER.warn("[Music] failed to fetch lyric: {}", t.toString());
                }
            }
            Cover cover = music.getAlbum() != null ? music.getAlbum().getCover() : null;
            if (cover != null && cover.getCoverImage() == null && cover.getCoverUrl() != null) {
                cover.setCoverImage(MusicApi.downloadImage(cover.getCoverUrl()));
            }
            MusicManager.INSTANCE.getPlayer().play(url);
            Color color = Theme.windowTop;
            try {
                if (cover != null && cover.getCoverImage() != null) {
                    RGB mainRgb = ImageUtil.getMainRgb(cover.getCoverImage());
                    color = new Color(mainRgb.getRed(), mainRgb.getGreen(), mainRgb.getBlue());
                }
            } catch (Exception ignored) {
            }
            Theme.windowTopAnim.change(color.darker().darker());
        } catch (Throwable t) {
            MusicManager.LOGGER.warn("[Music] FetchMusicURLThread failed: {}", t.toString());
            MusicManager.INSTANCE.getPlayer().play(null);
        }
    }
}
