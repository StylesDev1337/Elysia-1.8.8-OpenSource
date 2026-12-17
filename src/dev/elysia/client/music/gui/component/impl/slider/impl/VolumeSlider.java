package dev.elysia.client.music.gui.component.impl.slider.impl;
import dev.elysia.client.music.MusicManager;

import dev.elysia.client.music.api.player.MusicPlayer;
import dev.elysia.client.music.gui.component.impl.slider.Slider;
import dev.elysia.client.music.util.render.ShaderUtil;

import java.awt.*;

public class VolumeSlider extends Slider {
    @Override
    public void render() {
        MusicPlayer player = MusicManager.INSTANCE.getPlayer();

        if (player.available()) {
            progressWidth = width * player.getVolume();
        }

        ShaderUtil.drawRound(x, y, width, height, 1f, new Color(200, 200, 200, 200));
        ShaderUtil.drawRound(x, y, progressWidth, height, 1f, Color.WHITE);

        if (hovering) {
            ShaderUtil.drawCircle(x + progressWidth, y + height / 2f, height, Color.WHITE);
        }

        if (dragging) {
            dragDelta = mouseX - x;
            dragDelta = Math.min(dragDelta, width);
            dragDelta = Math.max(dragDelta, 0f);
            player.setVolume(dragDelta / width);
        }

    }
}
