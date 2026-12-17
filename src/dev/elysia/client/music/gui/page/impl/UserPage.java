package dev.elysia.client.music.gui.page.impl;

import dev.elysia.client.music.MusicManager;
import dev.elysia.client.music.Theme;
import dev.elysia.client.music.api.MusicApi;
import dev.elysia.client.music.api.bean.User;
import dev.elysia.client.music.api.bean.login.LoginState;
import dev.elysia.client.music.api.bean.login.QRCode;
import dev.elysia.client.music.font.FontManager;
import dev.elysia.client.music.font.UFontRenderer;
import dev.elysia.client.music.gui.page.Page;
import dev.elysia.client.music.thread.FetchPlaylistThread;
import dev.elysia.client.music.util.misc.TimeUtil;
import dev.elysia.client.music.util.render.RenderUtil;
import dev.elysia.client.music.util.render.ShaderUtil;

import java.awt.*;
import java.time.Period;

public class UserPage extends Page {
    private volatile Thread fetchThread = null;
    private volatile QRCode qrCode = null;

    @Override
    public void render() {
        preRender();
        // Launch thread
        User user = MusicManager.INSTANCE.getUser();

        if (user.getCookie().isEmpty() && fetchThread == null) {
            Thread t = new Thread(() -> {
                try {
                    qrCode = MusicApi.generateQRCode();

                    while (qrCode.getResult().getState() != LoginState.SUCCEEDED) {
                        try {
                            Thread.sleep(500);
                        } catch (InterruptedException e) {
                            return;
                        }
                    }

                    user.setCookie(qrCode.getResult().getResponse().get("cookie").getAsString());
                    MusicManager.INSTANCE.saveUser();
                    MusicApi.getUserInfo();
                    new FetchPlaylistThread().start();
                } catch (Throwable ex) {
                    MusicManager.LOGGER.warn("[Music] login failed: {}", ex.toString());
                } finally {
                    qrCode = null;
                }
            });
            t.setName("Music-Login");
            t.setDaemon(true);
            t.start();
            fetchThread = t;
        }

        if (fetchThread != null && !fetchThread.isAlive()) {
            fetchThread = null;
        }

        // Render
        UFontRenderer noto = FontManager.noto(17);
        float centerX = x + width / 2f;
        QRCode code = qrCode;
        if (code != null) {
            LoginState state = code.getResult().getState();
            String text = state == LoginState.WAITING_SCAN ? "请用手机APP扫码登陆" : (state == LoginState.WAITING_CONFIRM ? "请在手机APP上确认登陆" : (state == LoginState.EXPIRED ? "二维码已过期，正在重新获取……" : "登陆成功！"));
            noto.drawCenteredStringH(text, centerX, y + 20f, Color.WHITE.getRGB());
            RenderUtil.drawImage(code.getImage(), centerX - 64f, y + 50f, 128f, 128f);
        } else if (user.getNickname() == null) {
            noto.drawCenteredStringH("请稍候……", centerX, y + 20f, Color.WHITE.getRGB());
        } else {
            RenderUtil.bindTexture(user.getAvatarImage());
            ShaderUtil.drawRoundTextured(centerX - 20f, y + 20f, 40f, 40f, 20f, 1f);
            noto.drawCenteredStringH(user.getNickname(), centerX, y + 70f, Color.WHITE.getRGB());
            FontManager.noto(15).drawCenteredStringH(user.getSignature(), centerX, y + 85f, Theme.layerBackground.getRGB());

            Period timeBetween = TimeUtil.getTimeBetween(user.getCreateTime(), System.currentTimeMillis());
            String age = timeBetween.getYears() + "年" + timeBetween.getMonths() + "月" + timeBetween.getDays() + "天";
            FontManager.noto(15).drawCenteredStringH("lv." + user.getLevel() + "  |  听过 " + user.getListenedSongs() + " 首歌  |  村龄 " + age, centerX, y + 95f, Theme.layerBackground.getRGB());
        }
        postRender();
    }

    public void logout() {
        Thread t = new Thread(() -> {
            fetchThread = null;
            qrCode = null;
            MusicManager.INSTANCE.getUser().logout();
            MusicManager.INSTANCE.saveUser();
            MusicApi.logout();
            MusicManager.INSTANCE.getScreen().changePage(this, false);
        }, "Music-Logout");
        t.setDaemon(true);
        t.start();
    }
}
