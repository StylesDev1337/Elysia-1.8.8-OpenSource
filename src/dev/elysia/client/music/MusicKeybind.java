package dev.elysia.client.music;

import cc.polyfrost.oneconfig.config.Config;
import cc.polyfrost.oneconfig.config.core.OneKeyBind;
import cc.polyfrost.oneconfig.config.data.Mod;
import cc.polyfrost.oneconfig.config.data.ModCategory;
import net.minecraft.client.Minecraft;
import org.lwjgl.input.Keyboard;

/**
 * 音乐播放器快捷键：默认右 Ctrl，在任意无界面状态下打开音乐窗口。
 * 走 OneConfig 的 KeyBindHandler，即使之后改键也会保存到 HazelNG/configs/default/music-keybind.json。
 */
public class MusicKeybind extends Config {

    public static final MusicKeybind INSTANCE = new MusicKeybind();

    private MusicKeybind() {
        super(new Mod("Music Player", ModCategory.Misc), "music-keybind.json", false, true);
        initialize();
    }

    @Override
    public void initialize() {
        super.initialize();
        registerKeyBind(new OneKeyBind(Keyboard.KEY_RCONTROL), () -> {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.currentScreen == null && MusicManager.INSTANCE.isInitialized()) {
                mc.displayGuiScreen(MusicManager.INSTANCE.getScreen());
            }
        });
    }

    // 本类没有可配置项，不落盘；覆写 save/load 避免 OneConfig 写出空的
    // Elysia/configs/default/music-keybind.json（配置统一收敛到 modules.json / hud.json）
    @Override
    public void save() { }

    @Override
    public void load() { }

    @Override
    public void reInitialize() { }
}
