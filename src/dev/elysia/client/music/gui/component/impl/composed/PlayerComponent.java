package dev.elysia.client.music.gui.component.impl.composed;

import dev.elysia.client.music.MusicManager;
import dev.elysia.client.music.Theme;
import dev.elysia.client.music.api.player.MusicPlayer;
import dev.elysia.client.music.font.FontManager;
import dev.elysia.client.music.gui.component.Component;
import dev.elysia.client.music.gui.component.impl.button.IconButton;
import dev.elysia.client.music.gui.component.impl.button.SwitchButton;
import dev.elysia.client.music.gui.component.impl.slider.Slider;
import dev.elysia.client.music.gui.component.impl.slider.impl.ProgressSlider;
import dev.elysia.client.music.gui.component.impl.slider.impl.VolumeSlider;
import dev.elysia.client.music.util.data.ResourceType;
import dev.elysia.client.music.util.data.ResourceUtil;
import dev.elysia.client.music.util.render.ColorUtil;
import dev.elysia.client.music.util.render.RenderUtil;
import dev.elysia.client.music.util.render.ShaderUtil;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;

public class PlayerComponent extends Component {
    private final List<IconButton> iconButtons = new ArrayList<>();
    private final ProgressSlider progressSlider;
    private final Slider volumeSlider;

    public PlayerComponent() {
        iconButtons.add(new IconButton(ResourceUtil.getResource("previous.png", ResourceType.ICON), () -> MusicManager.INSTANCE.getPlayer().previous()));
        iconButtons.add(new SwitchButton(integer -> {
            if (integer == 1) {
                MusicManager.INSTANCE.getPlayer().play();
            } else MusicManager.INSTANCE.getPlayer().pause();
        }, ResourceUtil.getResource("pause.png", ResourceType.ICON), ResourceUtil.getResource("play.png", ResourceType.ICON), ResourceUtil.getResource("pause.png", ResourceType.ICON)));
        iconButtons.add(new IconButton(ResourceUtil.getResource("next.png", ResourceType.ICON), () -> MusicManager.INSTANCE.getPlayer().next()));
        progressSlider = new ProgressSlider();
        volumeSlider = new VolumeSlider();
    }

    @Override
    public void update(float x, float y, float width, float height, int mouseX, int mouseY) {
        super.update(x, y, width, height, mouseX, mouseY);
        float buttonSize = 13f;
        float gap = 20f;
        float buttonX = x + width / 2f - buttonSize / 2f - gap - buttonSize;
        final float buttonY = y + height / 2f - buttonSize / 2f;
        for (IconButton iconButton : iconButtons) {
            iconButton.update(buttonX, buttonY, buttonSize, buttonSize, mouseX, mouseY);
            buttonX += buttonSize + gap;
        }
        progressSlider.update(x, y, width, 2f, mouseX, mouseY);
        volumeSlider.update(x + width - 70f, y + height / 2f - 1f, 50f, 2f, mouseX, mouseY);
    }

    @Override
    public void render() {
        ShaderUtil.drawBlurRound(x, y, width, height, 3f, Theme.layerBackground);
        ShaderUtil.drawVaryingRound(x, y, width, 2f, 1f, 1f, 0f, 0f, Theme.shade);
        MusicPlayer player = MusicManager.INSTANCE.getPlayer();

        if (player.available()) {
            if (player.getMusic().getAlbum().getCover() != null && player.getMusic().getAlbum().getCover().getCoverImage() != null) {
                RenderUtil.bindTexture(player.getMusic().getAlbum().getCover().getCoverImage());
                ShaderUtil.drawRoundTextured(x + 5f, y + 5f, height - 10f, height - 10f, 3f, 1f);
            } else {
                ShaderUtil.drawGradientCornerLR(x + 5f, y + 5f, height - 10f, height - 10f, 3f, ColorUtil.fade(10, 1, new Color(40, 40, 40), 1f), ColorUtil.fade(10, 5, new Color(40, 40, 40), 1f));
            }
            FontManager.notoBold(15).drawString(player.getMusic().getTitle(), x + (height - 10f) + 8f, y + 8f, Color.WHITE.getRGB());
            FontManager.noto(15).drawString(player.getMusic().getArtist(), x + (height - 10f) + 8f, y + 17f, Color.WHITE.getRGB());
            progressSlider.render();
            volumeSlider.render();
        }

        iconButtons.forEach(IconButton::render);
    }

    @Override
    public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        iconButtons.forEach(it -> it.mouseClicked(mouseX, mouseY, mouseButton));
        progressSlider.mouseClicked(mouseX, mouseY, mouseButton);
        volumeSlider.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    public void mouseReleased(int mouseX, int mouseY, int state) {
        progressSlider.mouseReleased(mouseX, mouseY, state);
        volumeSlider.mouseReleased(mouseX, mouseY, state);
    }
}
