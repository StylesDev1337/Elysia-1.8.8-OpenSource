package dev.elysia.client.music.thread;

import dev.elysia.client.music.MusicManager;
import dev.elysia.client.music.api.MusicApi;
import dev.elysia.client.music.api.bean.Cover;

public class FetchCoverThread extends Thread {
    private final Cover cover;

    public FetchCoverThread(Cover cover) {
        setDaemon(true);
        setName("Music-Cover");
        this.cover = cover;
    }

    @Override
    public void run() {
        if (cover.getCoverImage() != null) return;
        try {
            cover.setCoverImage(MusicApi.downloadImage(cover.getCoverUrl()));
        } catch (Throwable t) {
            MusicManager.LOGGER.warn("[Music] FetchCoverThread failed: {}", t.toString());
        }
    }
}
