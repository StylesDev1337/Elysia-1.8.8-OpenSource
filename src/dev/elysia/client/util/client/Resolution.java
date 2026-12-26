package dev.elysia.client.util.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;

/** 缩放后屏幕尺寸（替代 OneConfig 的 UResolution）。 */
public final class Resolution {

    private Resolution() {}

    public static int getScaledWidth() {
        return new ScaledResolution(Minecraft.getMinecraft()).getScaledWidth();
    }

    public static int getScaledHeight() {
        return new ScaledResolution(Minecraft.getMinecraft()).getScaledHeight();
    }

    public static float getScaleFactor() {
        return new ScaledResolution(Minecraft.getMinecraft()).getScaleFactor();
    }
}
