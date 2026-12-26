package dev.elysia.client.gui.hud;

import com.google.gson.annotations.SerializedName;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;

import org.jetbrains.annotations.Nullable;

/**
 * HUD 锚点位置（自研，JSON 格式与 OneConfig 版本逐字段一致）。
 *
 * <p>序列化为 {@code {"anchor":"0".."8","x":..,"y":..}}，
 * 旧 hud.json 可直接复用。
 */
public class Position {

    public AnchorPosition anchor;
    public float x;
    public float y;
    private float width;
    private float height;
    @Nullable
    private Hud hud;

    public Position(Hud hud, float x, float y, float width, float height,
                    float screenWidth, float screenHeight) {
        this.hud = hud;
        setSize(width, height);
        setPosition(x, y, screenWidth, screenHeight);
    }

    public Position(Hud hud, float x, float y, float width, float height) {
        this(hud, x, y, width, height, 1920, 1080);
    }

    public void setPosition(float x, float y, float screenWidth, float screenHeight) {
        float rightX = x + width;
        float bottomY = y + height;

        if (x <= screenWidth / 3f && y <= screenHeight / 3f)
            this.anchor = AnchorPosition.TOP_LEFT;
        else if (rightX >= screenWidth / 3f * 2f && y <= screenHeight / 3f)
            this.anchor = AnchorPosition.TOP_RIGHT;
        else if (x <= screenWidth / 3f && bottomY >= screenHeight / 3f * 2f)
            this.anchor = AnchorPosition.BOTTOM_LEFT;
        else if (rightX >= screenWidth / 3f * 2f && bottomY >= screenHeight / 3f * 2f)
            this.anchor = AnchorPosition.BOTTOM_RIGHT;
        else if (y <= screenHeight / 3f)
            this.anchor = AnchorPosition.TOP_CENTER;
        else if (x <= screenWidth / 3f)
            this.anchor = AnchorPosition.MIDDLE_LEFT;
        else if (rightX >= screenWidth / 3f * 2f)
            this.anchor = AnchorPosition.MIDDLE_RIGHT;
        else if (bottomY >= screenHeight / 3f * 2f)
            this.anchor = AnchorPosition.BOTTOM_CENTER;
        else
            this.anchor = AnchorPosition.MIDDLE_CENTER;

        this.x = x - getAnchorX(screenWidth) + getAnchorX(width);
        this.y = y - getAnchorY(screenHeight) + getAnchorY(height);
    }

    public void setPosition(float x, float y) {
        setPosition(x, y, scaledWidth(), scaledHeight());
    }

    public void setSize(float width, float height) {
        this.width = width;
        this.height = height;
    }

    public void setHud(Hud hud) {
        this.hud = hud;
    }

    public void updateSizePosition(float width, float height) {
        float px = getX();
        float py = getY();
        setSize(width, height);
        setPosition(px, py);
    }

    public float getX(float screenWidth) {
        return x + getAnchorX(screenWidth) - getAnchorX(width);
    }

    public float getX() {
        return getX(scaledWidth());
    }

    public void setX(float x) {
        this.x = x - getAnchorX(scaledWidth()) + getAnchorX(width);
    }

    public float getY(float screenHeight) {
        return y + getAnchorY(screenHeight) - getAnchorY(height);
    }

    public float getY() {
        return getY(scaledHeight());
    }

    public void setY(float y) {
        this.y = y - getAnchorY(scaledHeight()) + getAnchorY(height);
    }

    public float getRightX(float screenWidth) {
        return getX(screenWidth) + width;
    }

    public float getRightX() {
        return getRightX(scaledWidth());
    }

    public float getBottomY(float screenHeight) {
        return getY(screenHeight) + height;
    }

    public float getBottomY() {
        return getBottomY(scaledHeight());
    }

    public float getCenterX(float screenWidth) {
        return getX(screenWidth) + width / 2f;
    }

    public float getCenterX() {
        return getCenterX(scaledWidth());
    }

    public float getCenterY(float screenHeight) {
        return getY(screenHeight) + height / 2f;
    }

    public float getCenterY() {
        return getCenterY(scaledHeight());
    }

    public float getWidth() {
        return width;
    }

    public float getHeight() {
        return height;
    }

    public AnchorPosition getAnchor() {
        return anchor;
    }

    public Hud getHud() {
        return hud;
    }

    private float getAnchorX(float value) {
        return value * anchor.x;
    }

    private float getAnchorY(float value) {
        return value * anchor.y;
    }

    public static AnchorPosition getAnchor(int ordinal) {
        switch (ordinal) {
            case 1: return AnchorPosition.TOP_CENTER;
            case 2: return AnchorPosition.TOP_RIGHT;
            case 3: return AnchorPosition.MIDDLE_LEFT;
            case 4: return AnchorPosition.MIDDLE_CENTER;
            case 5: return AnchorPosition.MIDDLE_RIGHT;
            case 6: return AnchorPosition.BOTTOM_LEFT;
            case 7: return AnchorPosition.BOTTOM_CENTER;
            case 8: return AnchorPosition.BOTTOM_RIGHT;
            default: return AnchorPosition.TOP_LEFT;
        }
    }

    private static float scaledWidth() {
        return new ScaledResolution(Minecraft.getMinecraft()).getScaledWidth();
    }

    private static float scaledHeight() {
        return new ScaledResolution(Minecraft.getMinecraft()).getScaledHeight();
    }

    public enum AnchorPosition {
        @SerializedName("0") TOP_LEFT(0f, 0f),
        @SerializedName("1") TOP_CENTER(0.5f, 0f),
        @SerializedName("2") TOP_RIGHT(1f, 0f),
        @SerializedName("3") MIDDLE_LEFT(0f, 0.5f),
        @SerializedName("4") MIDDLE_CENTER(0.5f, 0.5f),
        @SerializedName("5") MIDDLE_RIGHT(1f, 0.5f),
        @SerializedName("6") BOTTOM_LEFT(0f, 1f),
        @SerializedName("7") BOTTOM_CENTER(0.5f, 1f),
        @SerializedName("8") BOTTOM_RIGHT(1f, 1f);

        public final float x;
        public final float y;

        AnchorPosition(float x, float y) {
            this.x = x;
            this.y = y;
        }
    }
}
