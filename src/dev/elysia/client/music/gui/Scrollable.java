package dev.elysia.client.music.gui;

import dev.elysia.client.music.util.animation.composed.CustomAnimation;
import dev.elysia.client.music.util.animation.impl.EaseOutCubic;

public class Scrollable extends Movable {
    /** 滚轮事件序号 / 方向：由 MusicScreen.handleMouseInput 推入，同一次滚动事件可被页面与内部列表同时消费。 */
    private static long scrollSeq;
    private static int scrollDir;
    private long consumedSeq;

    protected final CustomAnimation scrollAnimation = new CustomAnimation(EaseOutCubic.class, 120, 0d, 0d);
    protected float maxScroll;

    public static void pushScroll(int direction) {
        scrollSeq++;
        scrollDir = direction;
    }

    public void handleScroll() {
        if (consumedSeq != scrollSeq) {
            consumedSeq = scrollSeq;
            if (scrollDir > 0) {
                scrollAnimation.setEndPoint(scrollAnimation.getEndPoint() + 30f, true);
            } else if (scrollDir < 0) {
                scrollAnimation.setEndPoint(scrollAnimation.getEndPoint() - 30f, true);
            }
        }

        if (scrollAnimation.getEndPoint() > 0f) {
            scrollAnimation.setEndPoint(0f);
        }
        if (scrollAnimation.getEndPoint() < -maxScroll) {
            scrollAnimation.setEndPoint(-maxScroll);
            reachBottom();
        }
    }

    protected void reachBottom() {
    }
}
