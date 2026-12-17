package dev.elysia.client.music.gui.page.impl;
import dev.elysia.client.music.MusicManager;

import dev.elysia.client.music.font.FontManager;
import dev.elysia.client.music.api.bean.Playlist;
import dev.elysia.client.music.gui.component.impl.button.PlaylistCard;
import dev.elysia.client.music.gui.page.Page;
import dev.elysia.client.music.util.data.StringUtil;
import dev.elysia.client.music.util.render.RenderUtil;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;

public class RecommendPage extends Page {
    private final List<PlaylistCard> cards = new ArrayList<>();

    public void addPlaylist(Playlist playlist) {
        cards.add(new PlaylistCard(playlist));
    }

    @Override
    public void update(float x, float y, float width, float height, int mouseX, int mouseY) {
        super.update(x, y, width, height, mouseX, mouseY);

        int size = cards.size();
        if (size == 0) return;

        final float cardSize = 100f;
        final float gap = 8f;
        float cardY = scrolledY + 25f;
        for (int i = 0; i < size; i++) {
            float cardX = i % 4 == 0 ? x : i % 4 == 1 ? x + cardSize + gap : i % 4 == 2 ? x + cardSize * 2 + gap * 2 : x + cardSize * 3 + gap * 3;
            if (i % 4 == 0 && i != 0) {
                cardY += cards.get(i).getHeight() + gap;
            }
            cards.get(i).update(cardX, cardY, cardSize, cardSize, mouseX, mouseY);
        }

        maxScroll = Math.max(cardY + cards.get(cards.size() - 1).getHeight() - scrolledY - height, 0) + 70f;
    }

    @Override
    public void render() {
        preRender();
        RenderUtil.scissorStart(x, y, width, height);
        if (!cards.isEmpty()) {
            FontManager.notoBold(20).drawString(StringUtil.getGreeting() + "，" + MusicManager.INSTANCE.getUser().getNickname(), x + 3f, scrolledY + 3f, Color.WHITE.getRGB());
            List<PlaylistCard> cardList = new ArrayList<>(cards);
            for (PlaylistCard playlistCard : cardList) {
                playlistCard.render();
            }
        }
        RenderUtil.scissorEnd();
        postRender();
    }

    @Override
    public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        if (cards.isEmpty()) return;
        for (PlaylistCard card : cards) {
            card.mouseClicked(mouseX, mouseY, mouseButton);
        }
    }

    @Override
    public void disableHovering() {
        super.disableHovering();
        if (cards.isEmpty()) return;
        cards.forEach(it -> it.setHovering(false));
    }
}
