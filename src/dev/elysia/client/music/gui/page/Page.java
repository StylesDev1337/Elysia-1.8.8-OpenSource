package dev.elysia.client.music.gui.page;

import dev.elysia.client.music.gui.Scrollable;
import dev.elysia.client.music.nanovg.NanoUtil;
import dev.elysia.client.music.util.animation.composed.CustomAnimation;
import dev.elysia.client.music.util.animation.impl.EaseOutCubic;

public abstract class Page extends Scrollable {
    protected float scrolledY;
    protected final CustomAnimation switchAnim = new CustomAnimation(EaseOutCubic.class, 250, 0, 0);
    protected Page parent;
    protected Page child;

    public Page getChild() {
        return child;
    }

    public void setChild(Page child) {
        this.child = child;
    }

    public Page getParent() {
        return parent;
    }

    public void setParent(Page parent) {
        this.parent = parent;
    }

    public void onClose(boolean reverse) {
        switchAnim.setEndPoint(reverse ? -width : width, true);
    }

    public void onOpen(boolean reverse) {
        switchAnim.setStartPoint(reverse ? width : -width);
        switchAnim.setEndPoint(0, true);
    }

    /** 页面滑动切换：原版用 GL11 矩阵平移，这里用 NanoVG 变换实现（对队列里的绘制同样生效）。 */
    protected void preRender() {
        if (parent != null && switchAnim.getEndPoint() == 0d) {
            if (switchAnim.getOutput() < 0d) parent.render();
        }
        if (child != null && switchAnim.getEndPoint() == 0d) {
            if (switchAnim.getOutput() > 0d) child.render();
        }
        NanoUtil.translateStart(switchAnim.getOutput().floatValue(), 0f);
    }

    protected void postRender() {
        NanoUtil.translateEnd();
    }

    @Override
    public void update(float x, float y, float width, float height, int mouseX, int mouseY) {
        super.update(x, y, width, height, mouseX, mouseY);
        scrolledY = y + scrollAnimation.getOutput().floatValue();
    }

    public void disableHovering() {
        hovering = false;
    }

    public abstract void render();
}
