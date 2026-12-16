package dev.elysia.client.util.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.util.ResourceLocation;

import java.lang.reflect.Constructor;

/**
 * 音效工具。基于 Minecraft SoundManager，无额外音频资源。
 */
public final class SoundUtil {

    private SoundUtil() {}

    // ============================================================
    //  音效资源
    // ============================================================

    public static final ResourceLocation TOGGLE_ON  = new ResourceLocation("random.click");
    public static final ResourceLocation TOGGLE_OFF = new ResourceLocation("random.click");
    public static final ResourceLocation UI_CLICK   = new ResourceLocation("gui.button.press");
    public static final ResourceLocation UI_HOVER   = new ResourceLocation("gui.button.press");

    // ============================================================
    //  配置
    // ============================================================

    private static boolean enabled = true;
    private static float volume = 1.0f;
    private static float pitch  = 1.0f;

    private static long lastPlayTime = 0L;
    private static final long MIN_INTERVAL_MS = 25L;

    public static void setEnabled(boolean en) { enabled = en; }
    public static boolean isEnabled()        { return enabled; }
    public static void setVolume(float v)    { volume = Math.max(0f, Math.min(1f, v)); }
    public static void setPitch(float p)     { pitch  = Math.max(0.5f, Math.min(2f, p)); }
    public static float  getVolume()         { return volume; }
    public static float  getPitch()          { return pitch; }

    // ============================================================
    //  反射构造器缓存
    // ============================================================

    /**
     * PositionedSoundRecord 的 9 参数私有构造器：
     * (ResourceLocation, float volume, float pitch,
     *  boolean repeat, int repeatDelay, ISound.AttenuationType,
     *  float x, float y, float z)
     */
    private static Constructor<PositionedSoundRecord> CTOR;
    private static boolean ctorFailed = false;

    private static Constructor<PositionedSoundRecord> ctor() {
        if (CTOR != null || ctorFailed) return CTOR;
        try {
            Class<PositionedSoundRecord> clazz = PositionedSoundRecord.class;
            @SuppressWarnings("unchecked")
            Constructor<PositionedSoundRecord> c = (Constructor<PositionedSoundRecord>)
                    clazz.getDeclaredConstructor(
                            ResourceLocation.class,
                            float.class, float.class,
                            boolean.class, int.class,
                            ISound.AttenuationType.class,
                            float.class, float.class, float.class
                    );
            c.setAccessible(true);
            CTOR = c;
        } catch (Throwable t) {
            ctorFailed = true;
            System.err.println("[SoundUtil] Failed to find PositionedSoundRecord ctor: " + t);
        }
        return CTOR;
    }

    // ============================================================
    //  快捷入口
    // ============================================================

    public static void toggleOn()  { play(TOGGLE_ON,  0.3f, 0.5f); }
    public static void toggleOff() { play(TOGGLE_OFF, 0.3f, 0.6f); }
    public static void click()     { play(UI_CLICK,   volume,        1.0f); }
    public static void hover()     { play(UI_HOVER,   volume * 0.4f, 1.4f); }

    // ============================================================
    //  核心
    // ============================================================

    public static void play(ResourceLocation sound, float volume) {
        play(sound, volume, pitch);
    }

    public static void play(ResourceLocation sound, float volume, float pitch) {
        if (!enabled || sound == null) return;

        long now = System.currentTimeMillis();
        if (now - lastPlayTime < MIN_INTERVAL_MS) return;
        lastPlayTime = now;

        Minecraft mc = Minecraft.getMinecraft();
        if (mc.getSoundHandler() == null) return;

        try {
            // 玩家坐标（距离 0 衰减）
            float px = mc.thePlayer != null ? (float) mc.thePlayer.posX : 0f;
            float py = mc.thePlayer != null ? (float) mc.thePlayer.posY : 0f;
            float pz = mc.thePlayer != null ? (float) mc.thePlayer.posZ : 0f;

            PositionedSoundRecord record;

            Constructor<PositionedSoundRecord> c = ctor();
            if (c != null) {
                // 走自定义构造器：完全控制 volume / pitch
                record = c.newInstance(
                        sound, volume, pitch,
                        false, 0,
                        ISound.AttenuationType.NONE,
                        px, py, pz
                );
            } else {
                // 回退：用原版静态工厂（音量固定 0.25）
                record = PositionedSoundRecord.create(sound, pitch);
            }

            mc.getSoundHandler().playSound(record);
        } catch (Throwable t) {
            // 静默失败：音效不是关键路径
        }
    }
}
