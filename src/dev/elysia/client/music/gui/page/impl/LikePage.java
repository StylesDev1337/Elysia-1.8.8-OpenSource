package dev.elysia.client.music.gui.page.impl;
import dev.elysia.client.music.MusicManager;


public class LikePage extends PlaylistPage {
    public void load() {
        setPlaylist(MusicManager.INSTANCE.getPlaylistMap().get(MusicManager.INSTANCE.likeId));
    }
}
