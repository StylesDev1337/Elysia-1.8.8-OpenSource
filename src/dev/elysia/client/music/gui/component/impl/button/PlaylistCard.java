package dev.elysia.client.music.gui.component.impl.button;
import dev.elysia.client.music.MusicManager;

import dev.elysia.client.music.font.FontManager;
import dev.elysia.client.music.Theme;
import dev.elysia.client.music.api.bean.Playlist;
import dev.elysia.client.music.gui.component.Component;
import dev.elysia.client.music.gui.page.impl.PlaylistPage;
import dev.elysia.client.music.thread.FetchCoverThread;
import dev.elysia.client.music.util.animation.Animation;
import dev.elysia.client.music.util.animation.Direction;
import dev.elysia.client.music.util.animation.impl.DecelerateAnimation;
import dev.elysia.client.music.util.data.ResourceType;
import dev.elysia.client.music.util.data.ResourceUtil;
import dev.elysia.client.music.util.render.ColorUtil;
import dev.elysia.client.music.util.render.RenderUtil;
import dev.elysia.client.music.util.render.ShaderUtil;

import java.awt.*;

public class PlaylistCard extends Component {
    private Playlist playlist;
    private final Animation iconAlpha = new DecelerateAnimation(200, 1.0, Direction.BACKWARDS);

    public PlaylistCard(Playlist playlist) {
        this.playlist = playlist;
    }

    public void setPlaylist(Playlist playlist) {
        this.playlist = playlist;
    }

    @Override
    public void render() {
        if (playlist != null) {
            if (playlist.getCover().getCoverImage() == null) {
                ShaderUtil.drawGradientCornerLR(x, y, width, height, 3f, ColorUtil.fade(10, 1, new Color(40, 40, 40), 1f), ColorUtil.fade(10, 5, new Color(40, 40, 40), 1f));
                playlist.getCover().load();
            } else {
                RenderUtil.bindTexture(playlist.getCover().getCoverImage());
                ShaderUtil.drawRoundTextured(x, y, width, height, 3f, 1f);
            }
            if (hovering) {
                if (iconAlpha.getDirection().backwards()) iconAlpha.changeDirection();
            } else if (iconAlpha.getDirection().forwards()) iconAlpha.changeDirection();
            RenderUtil.drawImage(ResourceUtil.getResource("play_circle.png", ResourceType.ICON),x + width - 20f, y + height - 20f, 15f, 15f, new Color(1f, 1f, 1f, iconAlpha.getOutput().floatValue()));
            height = FontManager.pingfang(15).drawTrimString(playlist.getTitle(), x, y + height + 3f, width, 2, 1f, (hovering? Color.WHITE : Color.WHITE.darker()).getRGB()) - y;
        } else {
            ShaderUtil.drawGradientCornerLR(x, y, width, height, 3f, ColorUtil.fade(5, 1, Theme.layerBackground, 0.7f), ColorUtil.fade(5, 3, Theme.layerBackground, 0.7f));
        }
    }

    @Override
    public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        if (hovering) {
            MusicManager.INSTANCE.getScreen().changePage(new PlaylistPage(playlist), false);
            hovering = false;
        }
    }
}
