package dev.elysia.client.gui.clickgui;

/**
 * 可交互的矩形 UI 组件基类（移植自 Aluminium 的 {@code ui.Movable}）。
 */
public class Movable {

    protected float x, y, width, height;
    protected int mouseX, mouseY;
    protected boolean hovering;

    public void update(float x, float y, float width, float height, int mouseX, int mouseY) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.hovering = hovering(mouseX, mouseY, x, y, width, height);
    }

    public static boolean hovering(float mouseX, float mouseY, float x, float y, float width, float height) {
        return mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + height;
    }

    public void mouseClicked(int mouseX, int mouseY, int mouseButton) {}

    public void mouseClickMove(int mouseX, int mouseY, int clickedMouseButton) {}

    public void mouseReleased(int mouseX, int mouseY, int state) {}

    public boolean keyTyped(char c, int keyCode) {
        return false;
    }

    public float getX() { return x; }
    public float getY() { return y; }
    public float getWidth() { return width; }
    public float getHeight() { return height; }
    public boolean isHovering() { return hovering; }
}
