package dev.elysia.client.music.thread;

import dev.elysia.client.music.MusicManager;
import dev.elysia.client.music.api.MusicApi;
import dev.elysia.client.music.api.bean.Playlist;
import dev.elysia.client.music.gui.page.impl.PlaylistPage;

public class SearchMusicThread extends Thread {
    private final String keyword;

    public SearchMusicThread(String keyword) {
        this.keyword = keyword;
        setDaemon(true);
        setName("Music-Search");
    }

    @Override
    public void run() {
        try {
            Playlist search = MusicApi.search(keyword);
            MusicManager.INSTANCE.getScreen().changePage(new PlaylistPage(search), false);
        } catch (Throwable t) {
            MusicManager.LOGGER.warn("[Music] search failed: {}", t.toString());
        }
    }
}
