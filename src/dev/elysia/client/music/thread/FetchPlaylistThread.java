package dev.elysia.client.music.thread;

import dev.elysia.client.music.MusicManager;
import dev.elysia.client.music.api.MusicApi;
import dev.elysia.client.music.api.bean.Playlist;
import dev.elysia.client.music.gui.page.Pages;

public class FetchPlaylistThread extends Thread {
    public FetchPlaylistThread() {
        setName("Music-FetchRecommendation");
        setDaemon(true);
    }

    @Override
    public void run() {
        try {
            Pages.recommendPage.addPlaylist(MusicApi.getDailySongs());
            for (Playlist recommendedPlayList : MusicApi.getPersonalized()) {
                Pages.recommendPage.addPlaylist(recommendedPlayList);
            }
            Pages.cloudPage.setPlaylist(MusicApi.getCloudMusic());
            for (Playlist userPlaylist : MusicApi.getUserPlaylists()) {
                Pages.customPage.addLike(userPlaylist);
            }
            for (Playlist radarPlaylist : MusicApi.getRadars()) {
                Pages.customPage.addRadar(radarPlaylist);
            }
            for (Playlist recommendedPlaylist : MusicApi.getRecommended()) {
                Pages.customPage.addRecommend(recommendedPlaylist);
            }
        } catch (Throwable t) {
            MusicManager.LOGGER.warn("[Music] FetchPlaylistThread failed: {}", t.toString());
        }
    }
}
