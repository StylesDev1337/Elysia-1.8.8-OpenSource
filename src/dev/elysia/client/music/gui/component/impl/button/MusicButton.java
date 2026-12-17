package dev.elysia.client.music.gui.component.impl.button;

import dev.elysia.client.music.MusicManager;
import dev.elysia.client.music.font.FontManager;
import dev.elysia.client.music.font.UFontRenderer;
import dev.elysia.client.music.gui.component.Component;
import dev.elysia.client.music.gui.component.impl.Ripple;
import dev.elysia.client.music.api.bean.Music;
import dev.elysia.client.music.api.bean.Playlist;
import dev.elysia.client.music.nanovg.NanoUtil;
import dev.elysia.client.music.util.data.ResourceType;
import dev.elysia.client.music.util.data.ResourceUtil;
import dev.elysia.client.music.util.misc.TimeUtil;
import dev.elysia.client.music.util.misc.TimerUtil;
import dev.elysia.client.music.util.render.RenderUtil;
import dev.elysia.client.music.util.render.ShaderUtil;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;

public class MusicButton extends Component {
    private final Music music;
    private final Playlist parent;
    private final List<Ripple> rippleList = new ArrayList<>();

    private final TimerUtil timer = new TimerUtil();

    public MusicButton(Music music, Playlist parent) {
        this.music = music;
        this.parent = parent;
    }

    @Override
    public void render() {
        UFontRenderer poppins = FontManager.poppinsBold(14);
        UFontRenderer notoBold = FontManager.pingfangBold(14);
        UFontRenderer noto = FontManager.pingfang(14);
        float textY = y + height / 2f;

        // Background
        if (hovering || MusicManager.INSTANCE.getPlayer().getMusic() == music) {
            ShaderUtil.drawRound(x, y, width, height, 3f, new Color(200, 200, 200, 20));
        }

        // Ripple（裁剪到按钮矩形内，替代原版 GL 模板缓冲）
        if (!rippleList.isEmpty()) {
            NanoUtil.scissorStart(x, y, width, height);
            for (Ripple ripple : new ArrayList<>(rippleList)) {
                ripple.render();
            }
            NanoUtil.scissorEnd();
            rippleList.removeIf(Ripple::isFinished);
        }

        // Info
        if (MusicManager.INSTANCE.getPlayer().getMusic() == music && MusicManager.INSTANCE.getPlayer().getPlaylist() == parent) {
            RenderUtil.drawImage(ResourceUtil.getResource("equalizer.png", ResourceType.ICON), x + 5f, textY - 4f, 8f, 8f);
        } else {
            poppins.drawCenteredStringV((parent.getMusicList().indexOf(music) + 1) + "", x + 5f, textY + 1f, new Color(170, 170, 170, 170).getRGB());
        }
        notoBold.drawCenteredStringV(notoBold.trimString(music.getTitle(), 75f, true, false), x + 20f, textY, Color.WHITE.getRGB());
        noto.drawCenteredStringV(noto.trimString(music.getArtist(), 125f, true, false), x + 100f, textY, new Color(200, 200, 200, 200).getRGB());
        noto.drawCenteredStringV(noto.trimString(music.getAlbum().getTitle(), 115f, true, false), x + 230f, textY, new Color(200, 200, 200, 200).getRGB());
        poppins.drawCenteredStringV(TimeUtil.millisToMMSS(music.getDuration()), x + 350f, textY, new Color(200, 200, 200, 100).getRGB());
    }

    @Override
    public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        if (hovering && mouseButton == 0) {
            if (!timer.hasTimeElapsed(1000)) {
                MusicManager.INSTANCE.getPlayer().setMusic(music);
                MusicManager.INSTANCE.getPlayer().setMusicList(parent.getMusicList());
                MusicManager.INSTANCE.getPlayer().setPlaylist(parent);
            }
            timer.reset();
            rippleList.add(new Ripple(System.currentTimeMillis(), mouseX, mouseY, width));
        }
    }
}
