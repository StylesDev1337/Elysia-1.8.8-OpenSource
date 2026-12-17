package dev.elysia.client.music.gui.page.impl;

import dev.elysia.client.music.font.FontManager;
import dev.elysia.client.music.font.UFontRenderer;
import dev.elysia.client.music.api.bean.Playlist;
import dev.elysia.client.music.gui.component.impl.composed.PlaylistComponent;
import dev.elysia.client.music.gui.page.Page;
import dev.elysia.client.music.thread.PlaylistType;

import java.awt.*;

public class CloudPage extends Page {
    private final PlaylistComponent component;

    public CloudPage() {
        component = new PlaylistComponent();
        component.setType(PlaylistType.CLOUD);
    }

    public void setPlaylist(Playlist playlist) {
        component.setPlaylist(playlist);
    }

    @Override
    public void update(float x, float y, float width, float height, int mouseX, int mouseY) {
        super.update(x, y, width, height, mouseX, mouseY);
        component.update(x, y + 45f, width, height - 50f, mouseX, mouseY);
    }

    @Override
    public void render() {
        preRender();
        FontManager.notoBold(35).drawString("我的音乐云盘", x + 5f, y + 5f, Color.WHITE.getRGB());
        component.render();
        postRender();
    }

    @Override
    public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        component.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    public void disableHovering() {
        super.disableHovering();
        component.disableHovering();
    }
}
