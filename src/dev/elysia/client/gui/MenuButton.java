package dev.elysia.client.gui;

import dev.elysia.client.nvg.font.Font;
import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.client.SmoothFloat;

/**
 * 主菜单按钮：圆角底 + 居中文字 + 显示/悬停动画。
 */
public class MenuButton {

    public final String text;
    public Runnable clickAction;

    public float x, y, width, height;

    private final SmoothFloat display = new SmoothFloat(0f, 10f);   // 0→1 显示
    private final SmoothFloat hover = new SmoothFloat(0f, 14f);     // 0→1 悬停
    private boolean enabled = true;

    private static final float RADIUS = 4f;
    private static final float FONT_SIZE = 10f;
    private static final Font FONT = Fonts.SPACE_GROTESK_MEDIUM;

    public MenuButton(String text, Runnable clickAction) {
        this.text = text;
        this.clickAction = clickAction;
    }

    public MenuButton(String text) {
        this.text = text;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public void setBounds(float x, float y, float width, float height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    /** 每帧更新动画（hover 判定由调用方传入）。 */
    public void update(int mouseX, int mouseY, boolean open) {
        display.update(open ? 1f : 0f);
        boolean hovered = open && isHovering(mouseX, mouseY);
        hover.update(hovered ? 1f : 0f);
    }

    public boolean isHovering(int mouseX, int mouseY) {
        return mouseX >= x && mouseX <= x + width
                && mouseY >= y && mouseY <= y + height;
    }

    public void draw(int mouseX, int mouseY) {
        float show = display.get();
        if (show <= 0.01f) return;
        float hov = hover.get();

        // 底：0x202020，alpha = show * (0.35 + 0.15 * hover)  → 更透
        int baseA = (int) (show * (0.35f + 0.15f * hov) * 255f);
        baseA = Math.max(0, Math.min(255, baseA));
        RenderUtil.drawRoundedRect(x, y, width, height, RADIUS,
                (baseA << 24) | 0x202020);

        // 悬停白雾：0.08 起步
        if (hov > 0.01f) {
            int hi = (int) (hov * 0.08f * show * 255f);
            RenderUtil.drawRoundedRect(x, y, width, height, RADIUS,
                    (Math.min(255, hi) << 24) | 0xFFFFFF);
        }

        // 文字居中
        int textAlpha = Math.max(0, Math.min(255, (int) (show * 255f)));
        float tw = RenderUtil.getStringWidth(text, FONT_SIZE, FONT);
        float th = RenderUtil.getTextHeight(FONT_SIZE, FONT);
        float tx = x + (width - tw) / 2f;
        float ty = y + (height - th) / 2f;
        RenderUtil.drawString(text, tx, ty,
                (textAlpha << 24) | 0xFFFFFF, FONT_SIZE, FONT, false);
    }

    public void mouseClicked(int mouseX, int mouseY, int button) {
        if (button != 0 || !enabled) return;
        if (display.get() <= 0.5f) return;      // 还没显示完不响应
        if (isHovering(mouseX, mouseY) && clickAction != null) {
            clickAction.run();
        }
    }

    public void onClose() {
        display.update(0f);   // 立刻开始收起
    }
}