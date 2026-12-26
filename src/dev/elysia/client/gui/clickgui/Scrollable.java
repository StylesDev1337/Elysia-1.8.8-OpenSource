package dev.elysia.client.gui.clickgui;

import dev.elysia.client.gui.clickgui.anim.CustomAnimation;
import org.lwjgl.input.Mouse;

/**
 * 可滚动组件基类（移植自 Aluminium 的 {@code ui.Scrollable}）。
 */
public class Scrollable extends Movable {

    protected final CustomAnimation scrollAnimation = new CustomAnimation(120, 0, 0);
    protected float maxScroll;

    /** 轮询式滚动（独立使用时可用；ClickGui 里改用 {@link #handleScroll(int)} 由事件驱动）。 */
    public void handleScroll() {
        handleScroll(Mouse.getDWheel());
    }

    /** 传入滚轮增量（>0 上滚，<0 下滚），每次滚动 30px，范围 [-maxScroll, 0]。 */
    public void handleScroll(int wheel) {
        if (wheel > 0) {
            scrollAnimation.setEndPoint(scrollAnimation.getEndPoint() + 30f, true);
        } else if (wheel < 0) {
            scrollAnimation.setEndPoint(scrollAnimation.getEndPoint() - 30f, true);
        }
        clampScroll();
    }

    protected void clampScroll() {
        if (scrollAnimation.getEndPoint() > 0f) {
            scrollAnimation.setEndPoint(0f);
        }
        if (scrollAnimation.getEndPoint() < -maxScroll) {
            scrollAnimation.setEndPoint(-maxScroll);
            reachBottom();
        }
    }

    protected void reachBottom() {}

    public float getScroll() {
        return (float) scrollAnimation.getOutput();
    }

    public float getMaxScroll() {
        return maxScroll;
    }
}
