package dev.elysia.client.gui.hud;

import dev.elysia.client.config.option.WrappedValue;
import dev.elysia.client.gui.clickgui.ClickGui;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import net.minecraft.client.Minecraft;

/**
 * 自研 HUD 基类（替代 OneConfig 的 {@code cc.polyfrost.oneconfig.hud.Hud}）。
 *
 * <p>配置字段与 JSON key 与旧版逐字段一致，旧 hud.json 可直接复用：
 * Locked / HUD Position / Scale / Show in Chat / Show in F3 (Debug) / Show in GUIs。
 * 渲染由 {@link HudManager} 在 {@code NewRender2DEvent} 中驱动。
 */
public abstract class Hud {

    protected static final Minecraft mc = Minecraft.getMinecraft();

    public Switch locked = new Switch("Locked", "If the position is locked", 2, false);
    public WrappedValue<Position> position;
    public Slider scale;
    public Switch showInChat = new Switch("Show in Chat", true);
    public Switch showInDebug = new Switch("Show in F3 (Debug)", false);
    public Switch showInGuis = new Switch("Show in GUIs", true);

    public float deltaTicks;

    protected Position defaultPosition;
    private int defaultAlignment;
    private float defaultScale;

    public Hud(float x, float y, int positionAlignment, float scale) {
        this.scale = new Slider("Scale", scale, 0.2f, 10f, 0f, "The scale of the HUD");
        this.defaultScale = scale;
        this.defaultAlignment = positionAlignment;

        Position p = new Position(this, 0f, 0f, getWidth(scale, true), getHeight(scale, true));
        p.anchor = Position.getAnchor(positionAlignment);
        this.position = new WrappedValue<Position>("HUD Position", p);
        this.defaultPosition = new Position(this, 0f, 0f, getWidth(scale, true), getHeight(scale, true));
        defaultPosition.anchor = p.anchor;

        // 默认从传入的绝对坐标落在对应锚点上
        applyAnchor(defaultPosition, x, y);
        applyAnchor(p, x, y);
    }

    public Hud(float x, float y, float scale) {
        this(x, y, 0, scale);
    }

    public Hud(float x, float y) {
        this(x, y, 1f);
    }

    public Hud() {
        this(0f, 0f, 1f);
    }

    private static void applyAnchor(Position p, float x, float y) {
        float anchorX = p.anchor.x;
        float anchorY = p.anchor.y;
        if (anchorX == 0f) {
            p.setX(x);
        } else if (anchorX == 0.5f) {
            p.setX(p.getCenterX() - p.getWidth() / 2f);
        } else {
            p.setX(p.getRightX() - p.getWidth());
        }
        if (anchorY == 0f) {
            p.setY(y);
        } else if (anchorY == 0.5f) {
            p.setY(p.getCenterY() - p.getHeight() / 2f);
        } else {
            p.setY(p.getBottomY() - p.getHeight());
        }
    }

    protected abstract void draw(float x, float y, float scale, boolean example);

    protected abstract float getWidth(float scale, boolean example);

    protected abstract float getHeight(float scale, boolean example);

    protected void preRender(boolean example) {}

    public void resetPosition() {
        Position pos = defaultPosition;
        Position current = position.getValue();
        if (pos == null || current == null) return;
        float width = current.getWidth();
        float height = current.getHeight();
        scale.setValue(defaultScale);
        current.anchor = pos.anchor;
        float anchorX = current.anchor.x;
        float anchorY = current.anchor.y;
        if (anchorX == 0f) current.setX(pos.getX());
        else if (anchorX == 0.5f) current.setX(pos.getCenterX() - width / 2f);
        else current.setX(pos.getRightX() - width);
        if (anchorY == 0f) current.setY(pos.getY());
        else if (anchorY == 0.5f) current.setY(pos.getCenterY() - height / 2f);
        else current.setY(pos.getBottomY() - height);
    }

    public void drawAll(boolean example) {
        if (!example && !shouldShow()) return;
        preRender(example);
        float s = getScale();
        Position p = position.getValue();
        if (p == null) return;
        p.setSize(getWidth(s, example), getHeight(s, example));
        draw(p.getX(), p.getY(), s, example);
    }

    protected boolean shouldShow() {
        if (!showInGuis.isEnabled() && mc.currentScreen != null
                && !(mc.currentScreen instanceof ClickGui)) return false;
        if (!showInChat.isEnabled() && mc.ingameGUI != null
                && mc.ingameGUI.getChatGUI() != null
                && mc.ingameGUI.getChatGUI().getChatOpen()) return false;
        return showInDebug.isEnabled() || !mc.gameSettings.showDebugInfo;
    }

    public boolean isEnabled() {
        return true;
    }

    public boolean isLocked() {
        return locked.isEnabled();
    }

    public float getScale() {
        Number s = scale.getValue();
        return s == null ? defaultScale : s.floatValue();
    }

    public void setScale(float scale, boolean example) {
        this.scale.setValue(scale);
        Position p = position.getValue();
        if (p != null) p.updateSizePosition(getWidth(scale, example), getHeight(scale, example));
    }

    /** 默认位置：子类可覆写以返回左上角绝对坐标。 */
    protected float getDefaultX() {
        return defaultPosition != null ? defaultPosition.getX() : 0f;
    }

    protected float getDefaultY() {
        return defaultPosition != null ? defaultPosition.getY() : 0f;
    }
}
