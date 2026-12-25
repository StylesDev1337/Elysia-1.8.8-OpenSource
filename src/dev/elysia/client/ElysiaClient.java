package dev.elysia.client;

import dev.elysia.client.account.MicrosoftLoginManager;
import dev.elysia.client.command.CommandManager;
import dev.elysia.client.command.impl.BindCommand;
import dev.elysia.client.command.impl.ConfigCommand;
import dev.elysia.client.command.impl.HelpCommand;
import dev.elysia.client.command.impl.PrefixCommand;
import dev.elysia.client.command.impl.ToggleCommand;
import dev.elysia.client.config.ModuleConfigStore;
import dev.elysia.client.event.EventManager;
import dev.elysia.client.gui.island.DynamicIslandManager;
import dev.elysia.client.gui.island.panels.TitleIslandPanel;
import dev.elysia.client.module.impl.combat.*;
import dev.elysia.client.module.impl.movement.*;
import dev.elysia.client.module.impl.player.*;
import dev.elysia.client.module.impl.render.*;
import dev.elysia.client.nvg.Lwjgl3Natives;
import dev.elysia.client.module.ModuleManager;
import dev.elysia.client.util.render.WallpaperEngine;
import dev.elysia.client.util.rotation.RotationUtil;
import lombok.Getter;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.Display;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Random;

/**
 * Elysia 客户端入口（单例）。
 *
 * <p>由 {@code Minecraft.startGame()}（VSync 初始化之后）调用 {@link #init()}，
 * 由 {@code Minecraft.shutdown()} 调用 {@link #shutdown()}。
 *
 * <p>职责：加载全局配置、把指令管理器注册进事件总线、注册内置指令、集中注册模块。
 * 事件本身由注入到 MC 源码里的 {@code EventManager.INSTANCE.post(...)} 分发。
 */
public final class ElysiaClient {

    public static final ElysiaClient INSTANCE = new ElysiaClient();

    public static final String NAME = "Elysia";
    public static final String VERSION = "b1.4";
    public static final String BUILD_VERSION = "Release";

    /**
     * -- GETTER --
     * 供 MC 源码里的事件注入点调用（Elysia 风格的 getEventManager().post(...)）。
     */
    @Getter
    private final EventManager eventManager = EventManager.INSTANCE;
    @Getter
    private final ModuleManager moduleManager = ModuleManager.INSTANCE;
    @Getter
    private final CommandManager commandManager = CommandManager.INSTANCE;

    public WallpaperEngine wallpaperEngine = new WallpaperEngine();

    private final Random random = new Random();

    @Getter
    private boolean initialized = false;

    private ElysiaClient() {}

    /** 启动时调用一次（幂等）。 */
    public void init() {
        if (initialized) return;
        initialized = true;

        // 0) LWJGL 3 natives 引导：此时 LWJGL 2 的 Display 已创建完毕，
        //    设置 org.lwjgl.librarypath 不会影响 MC 自己的 native 加载。
        Lwjgl3Natives.bootstrap();

        // 1) 加载统一配置（modules.json / hud.json，含全局杂项：命令前缀等）
        ModuleConfigStore.INSTANCE.reload();

        // 2) 指令管理器本身作为事件监听器（监听 SendMessageEvent，拦截 .xxx 指令）
        eventManager.register(commandManager);

        // 2.5) 全局按键已交给 OneConfig：右 Shift 打开菜单、模块绑定键切换，
        //      均由 OneConfig 的 Preferences / registerKeyBind + 已注入的 RawKeyEvent 处理。
        //      (原 Elysia KeyInputHandler 不再注册，避免与 OneConfig 双触发)

        // 2.6) 旋转工具：维护 serverRotation / targetRotation。
        //      未注册时 serverRotation 恒为 (0,0)，KillAura 射线检测永远打偏，
        //      静默旋转也永远发不出去（Rotations 模块会把模型锁在 yaw 0）。
        eventManager.register(RotationUtil.INSTANCE);

        // 自研通知系统：注册后才能收到 Render2DEvent 并绘制 toast
        eventManager.register(dev.elysia.client.util.notification.NotificationManager.INSTANCE);

        eventManager.register(DynamicIslandManager.INSTANCE);
        // Scaffold / TellyBridge 独立 BPS 面板的常驻渲染器：模块禁用后仍驱动收起动画
        eventManager.register(dev.elysia.client.module.impl.movement.ScaffoldBpsOverlay.INSTANCE);
        // Title/Subtitle 接入灵动岛：注册后才能收到并拦截 S45PacketTitle
        eventManager.register(TitleIslandPanel.instance());

        // 3) 注册内置指令
        commandManager.register(HelpCommand.INSTANCE);
        commandManager.register(ToggleCommand.INSTANCE);
        commandManager.register(BindCommand.INSTANCE);
        commandManager.register(PrefixCommand.INSTANCE);
        commandManager.register(ConfigCommand.INSTANCE);

        // 4) 注册模块（每个模块类 INSTANCE 在构造时已 initialize()，
        //    这里调用 register 只是显式登记；以后新增模块往这里加一行）
        registerModules();

        String gameDirPath = Minecraft.getMinecraft().mcDataDir.getAbsolutePath();
        String videoFilePath = gameDirPath + File.separator + "bg.mp4";
        try {
            InputStream inputStream = ElysiaClient.class.getResourceAsStream("/client/videos/bg.mp4");
            if (inputStream != null) {
                Files.copy(inputStream, Paths.get(videoFilePath), StandardCopyOption.REPLACE_EXISTING);
            } else {
                System.err.println("[Elysia] bg.mp4 not found in resources, video background disabled");
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
        this.wallpaperEngine.shuffle();

        DynamicIslandManager.loadSettings();

        // 4.5) 音乐播放器（Aluminium MusicPlayer 移植）：初始化管理器 + 注册右 Ctrl 快捷键
        dev.elysia.client.music.MusicManager.INSTANCE.init();
        dev.elysia.client.music.MusicKeybind.INSTANCE.hashCode();

        MicrosoftLoginManager.restoreSession();

        System.out.println("[Elysia] " + NAME + " " + VERSION + " initialized: "
                + moduleManager.all().size() + " modules, "
                + commandManager.all().size() + " commands.");

        Display.setTitle("Elysia - Minecraft 1.8.8");
    }

    /**
     * 集中注册模块。当前没有任何具体模块实现；以后写了模块后按如下方式添加：
     * <pre>{@code
     * moduleManager.register(MyModule.INSTANCE);
     * }</pre>
     * 模块构造器的最后一行会调用 initialize()，内部已自动 register 一次，
     * 这里重复 register 是幂等的。
     */
    private void registerModules() {
        // moduleManager.register(ExampleModule.INSTANCE);
        moduleManager.register(Sprint.INSTANCE);
        moduleManager.register(Speed.INSTANCE);
        moduleManager.register(Fly.INSTANCE);
        moduleManager.register(TargetStrafe.INSTANCE);
        moduleManager.register(Watermark.INSTANCE);
//        moduleManager.register(Arraylist.INSTANCE);
        moduleManager.register(Camera.INSTANCE);
        moduleManager.register(Scaffold.INSTANCE);
        moduleManager.register(MCF.INSTANCE);
        moduleManager.register(TellyBridge.INSTANCE);
        moduleManager.register(KillAura.INSTANCE);
        moduleManager.register(TPAura.INSTANCE);
        moduleManager.register(ChestStealer.INSTANCE);
        moduleManager.register(KillResult.INSTANCE);
        moduleManager.register(InvCleaner.INSTANCE);
        moduleManager.register(NotificationsModule.INSTANCE);
        moduleManager.register(AntiVelocity.INSTANCE);
        moduleManager.register(Arraylist.INSTANCE);
        moduleManager.register(Crits.INSTANCE);
        moduleManager.register(NameTag.INSTANCE);
        moduleManager.register(Equipment.INSTANCE);
        moduleManager.register(FullBright.INSTANCE);
        moduleManager.register(InventoryMove.INSTANCE);
        moduleManager.register(FastPlace.INSTANCE);
        moduleManager.register(Scoreboard.INSTANCE);
        moduleManager.register(Rotations.INSTANCE);
        moduleManager.register(HUD.INSTANCE);
        moduleManager.register(dev.elysia.client.module.impl.render.PotionEffect.INSTANCE);
        moduleManager.register(ThrowableAura.INSTANCE);
        moduleManager.register(MLG.INSTANCE);
        moduleManager.register(Clutch.INSTANCE);
        moduleManager.register(Target.INSTANCE);
        moduleManager.register(TargetHud.INSTANCE);
        moduleManager.register(Animations.INSTANCE);
        moduleManager.register(AutoTool.INSTANCE);
        moduleManager.register(Noslow.INSTANCE);
        moduleManager.register(NoFall.INSTANCE);
        moduleManager.register(ChestESP.INSTANCE);
        moduleManager.register(ESP.INSTANCE);
        moduleManager.register(AutoGapple.INSTANCE);
        moduleManager.register(Regen.INSTANCE);
        moduleManager.register(DynamicIsland.INSTANCE);
        moduleManager.register(HealthBar.INSTANCE);
        moduleManager.register(AntiVoid.INSTANCE);
    }

    /** 关闭时保存配置。 */
    public void shutdown() {
        if (!initialized) return;
        dev.elysia.client.music.MusicManager.INSTANCE.shutdown();
        moduleManager.save();
        initialized = false;
    }
}
