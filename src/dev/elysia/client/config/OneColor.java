package dev.elysia.client.config;

import java.io.Serializable;

/**
 * Index 自研颜色值（原 OneConfig {@code OneColor} 的轻量替代）。
 *
 * <p>内部按 HSBA 存储，与 modules.json 的 {@code {"hsba":[h,s,b,a],"dataBit":-1}} 完全兼容。
 * HSB ↔ RGB 用本地数学计算，不依赖 {@code java.awt.Color}（安卓运行环境没有完整 AWT）。
 */
public final class OneColor implements Serializable, Cloneable {

    private transient Integer argb = null;
    public short[] hsba;
    public int dataBit = -1;

    public OneColor(int r, int g, int b, int a) {
        this.argb = ((a & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
        this.hsba = ARGBtoHSBA(this.argb);
    }

    public OneColor(int r, int g, int b) {
        this(r, g, b, 255);
    }

    public OneColor(int argb) {
        this.argb = argb;
        this.hsba = ARGBtoHSBA(argb);
    }

    /** 反序列化用：直接给定 HSBA（h 0-360, s/b 0-100, a 0-255）与 chroma 速度标记。 */
    public OneColor(int hue, int saturation, int brightness, int alpha, int dataBit) {
        this.hsba = new short[]{(short) hue, (short) saturation, (short) brightness, (short) alpha};
        this.dataBit = dataBit;
        if (dataBit == -1) {
            this.argb = HSBAtoARGB(this.hsba[0], this.hsba[1], this.hsba[2], this.hsba[3]);
        }
    }

    public OneColor(float hue, float saturation, float brightness, float alpha) {
        this.hsba = new short[]{(short) hue, (short) saturation, (short) brightness, (short) alpha};
        this.argb = HSBAtoARGB(this.hsba[0], this.hsba[1], this.hsba[2], this.hsba[3]);
    }

    /** HSB → RGB（h 0~1, s/v 0~1），等价于 {@code java.awt.Color.HSBtoRGB} 的 RGB 部分。 */
    private static int hsbToRgb(float hue, float saturation, float brightness) {
        float h = hue - (float) Math.floor(hue);
        float s = Math.max(0f, Math.min(1f, saturation));
        float v = Math.max(0f, Math.min(1f, brightness));
        float r, g, b;
        if (s <= 0f) {
            r = g = b = v;
        } else {
            float hh = h * 6f;
            int sector = (int) Math.floor(hh);
            float f = hh - sector;
            float p = v * (1f - s);
            float q = v * (1f - s * f);
            float t = v * (1f - s * (1f - f));
            switch (sector % 6) {
                case 0:  r = v; g = t; b = p; break;
                case 1:  r = q; g = v; b = p; break;
                case 2:  r = p; g = v; b = t; break;
                case 3:  r = p; g = q; b = v; break;
                case 4:  r = t; g = p; b = v; break;
                default: r = v; g = p; b = q; break;
            }
        }
        return ((int) (r * 255f + 0.5f) << 16)
                | ((int) (g * 255f + 0.5f) << 8)
                | (int) (b * 255f + 0.5f);
    }

    /** RGB → HSB（h/s/v 均为 0~1），等价于 {@code java.awt.Color.RGBtoHSB}。 */
    private static float[] rgbToHsb(int r, int g, int b) {
        float rf = r / 255f, gf = g / 255f, bf = b / 255f;
        float max = Math.max(rf, Math.max(gf, bf));
        float min = Math.min(rf, Math.min(gf, bf));
        float delta = max - min;
        float h = 0f;
        if (delta > 0f) {
            if (max == rf) {
                h = ((gf - bf) / delta) % 6f;
            } else if (max == gf) {
                h = (bf - rf) / delta + 2f;
            } else {
                h = (rf - gf) / delta + 4f;
            }
            h /= 6f;
            if (h < 0f) h += 1f;
        }
        float s = max <= 0f ? 0f : delta / max;
        return new float[]{h, s, max};
    }

    public static int HSBAtoARGB(float hue, float saturation, float brightness, int alpha) {
        int temp = hsbToRgb(hue / 360f, saturation / 100f, brightness / 100f);
        return ((temp & 0x00ffffff) | (alpha << 24));
    }

    public static short[] ARGBtoHSBA(int rgba) {
        short[] hsb = new short[4];
        float[] arr = rgbToHsb((rgba >> 16 & 255), (rgba >> 8 & 255), (rgba & 255));
        hsb[0] = (short) (arr[0] * 360);
        hsb[1] = (short) (arr[1] * 100);
        hsb[2] = (short) (arr[2] * 100);
        hsb[3] = (short) (rgba >> 24 & 255);
        return hsb;
    }

    public int getRed() { return getRGB() >> 16 & 255; }

    public int getGreen() { return getRGB() >> 8 & 255; }

    public int getBlue() { return getRGB() & 255; }

    public int getHue() { return hsba[0]; }

    public int getSaturation() { return hsba[1]; }

    public int getBrightness() { return hsba[2]; }

    public int getAlpha() { return hsba[3]; }

    public void setAlpha(int alpha) {
        hsba[3] = (short) alpha;
        argb = HSBAtoARGB(hsba[0], hsba[1], hsba[2], hsba[3]);
    }

    public void setHSBA(int hue, int saturation, int brightness, int alpha) {
        hsba[0] = (short) hue;
        hsba[1] = (short) saturation;
        hsba[2] = (short) brightness;
        hsba[3] = (short) alpha;
        argb = HSBAtoARGB(hsba[0], hsba[1], hsba[2], hsba[3]);
    }

    public void setHSBA(int index, int val) {
        hsba[index] = (short) val;
        argb = null;
    }

    public short[] getHSBA() { return hsba; }

    public int getRGB() {
        if (dataBit == 0) dataBit = -1;
        if (dataBit == -1) {
            if (argb == null) argb = HSBAtoARGB(hsba[0], hsba[1], hsba[2], hsba[3]);
            return argb;
        } else {
            float h = (System.currentTimeMillis() % dataBit) / (float) dataBit;
            int temp = hsbToRgb(h, hsba[1] / 100f, hsba[2] / 100f);
            hsba[0] = (short) (h * 360);
            return ((temp & 0x00ffffff) | (hsba[3] << 24));
        }
    }

    public OneColor copy() {
        return new OneColor(hsba[0], hsba[1], hsba[2], hsba[3], dataBit);
    }

    @Override
    public String toString() {
        return "OneColor{hsba=" + java.util.Arrays.toString(hsba) + ", dataBit=" + dataBit + "}";
    }
}
