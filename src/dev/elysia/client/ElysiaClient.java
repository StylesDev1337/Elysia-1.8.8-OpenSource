package dev.elysia.client;

import cc.polyfrost.oneconfig.utils.Notifications;
import dev.elysia.client.account.MicrosoftLoginManager;
import dev.elysia.client.command.CommandManager;
import dev.elysia.client.command.impl.BindCommand;
import dev.elysia.client.command.impl.HelpCommand;
import dev.elysia.client.command.impl.PrefixCommand;
import dev.elysia.client.command.impl.ToggleCommand;
import dev.elysia.client.config.ConfigManager;
import dev.elysia.client.event.EventManager;
import dev.elysia.client.gui.island.DynamicIslandManager;
import dev.elysia.client.input.KeyInputHandler;
import dev.elysia.client.module.impl.combat.*;
import dev.elysia.client.module.impl.movement.MLG;
import dev.elysia.client.module.impl.movement.Scaffold;
import dev.elysia.client.module.impl.movement.Noslow;
import dev.elysia.client.module.impl.player.ChestStealer;
import dev.elysia.client.module.impl.player.InvCleaner;
import dev.elysia.client.module.impl.render.*;
import dev.elysia.client.nvg.Lwjgl3Natives;
import dev.elysia.client.module.ModuleManager;
import dev.elysia.client.module.impl.movement.Sprint;
import dev.elysia.client.util.rotation.RotationUtil;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.Display;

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
    public static final String VERSION = "0.1.1";
    public static final String BUILD_VERSION = "Development Build";

    private final EventManager eventManager = EventManager.INSTANCE;
    private final ModuleManager moduleManager = ModuleManager.INSTANCE;
    private final CommandManager commandManager = CommandManager.INSTANCE;
    private final ConfigManager configManager = ConfigManager.INSTANCE;

    private final Random random = new Random();

    private boolean initialized = false;

    private ElysiaClient() {}

    /** 供 MC 源码里的事件注入点调用（Elysia 风格的 getEventManager().post(...)）。 */
    public EventManager getEventManager() { return eventManager; }
    public ModuleManager getModuleManager() { return moduleManager; }
    public CommandManager getCommandManager() { return commandManager; }
    public ConfigManager getConfigManager() { return configManager; }

    public boolean isInitialized() { return initialized; }

    /** 启动时调用一次（幂等）。 */
    public void init() {
        if (initialized) return;
        initialized = true;

        // 0) LWJGL 3 natives 引导：此时 LWJGL 2 的 Display 已创建完毕，
        //    设置 org.lwjgl.librarypath 不会影响 MC 自己的 native 加载。
        Lwjgl3Natives.bootstrap();

        // 1) 加载全局配置（前缀等）
        configManager.load();

        // 2) 指令管理器本身作为事件监听器（监听 SendMessageEvent，拦截 .xxx 指令）
        eventManager.register(commandManager);

        // 2.5) 全局按键已交给 OneConfig：右 Shift 打开菜单、模块绑定键切换，
        //      均由 OneConfig 的 Preferences / registerKeyBind + 已注入的 RawKeyEvent 处理。
        //      (原 Elysia KeyInputHandler 不再注册，避免与 OneConfig 双触发)

        // 2.6) 旋转工具：维护 serverRotation / targetRotation。
        //      未注册时 serverRotation 恒为 (0,0)，KillAura 射线检测永远打偏，
        //      静默旋转也永远发不出去（Rotations 模块会把模型锁在 yaw 0）。
        eventManager.register(RotationUtil.INSTANCE);

        eventManager.register(DynamicIslandManager.INSTANCE);

        // 3) 注册内置指令
        commandManager.register(HelpCommand.INSTANCE);
        commandManager.register(ToggleCommand.INSTANCE);
        commandManager.register(BindCommand.INSTANCE);
        commandManager.register(PrefixCommand.INSTANCE);

        // 4) 注册模块（每个模块类 INSTANCE 在构造时已 initialize()，
        //    这里调用 register 只是显式登记；以后新增模块往这里加一行）
        registerModules();

        DynamicIslandManager.loadSettings();

        MicrosoftLoginManager.restoreSession();

        System.out.println("[Elysia] " + NAME + " " + VERSION + " initialized: "
                + moduleManager.all().size() + " modules, "
                + commandManager.all().size() + " commands.");

        Display.setTitle("Elysia" + getTitle());

        Notifications.INSTANCE.sendSuccess("Ready", "Success to init client.", 6000);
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
//        moduleManager.register(Watermark.INSTANCE);
//        moduleManager.register(Arraylist.INSTANCE);
        moduleManager.register(Camera.INSTANCE);
        moduleManager.register(Scaffold.INSTANCE);
        moduleManager.register(KillAura.INSTANCE);
        moduleManager.register(ChestStealer.INSTANCE);
        moduleManager.register(InvCleaner.INSTANCE);
        moduleManager.register(AntiVelocity.INSTANCE);
        moduleManager.register(Crits.INSTANCE);
        moduleManager.register(Rotations.INSTANCE);
        moduleManager.register(HUD.INSTANCE);
        moduleManager.register(ThrowableAura.INSTANCE);
        moduleManager.register(MLG.INSTANCE);
        moduleManager.register(Target.INSTANCE);
        moduleManager.register(TargetHud.INSTANCE);
        moduleManager.register(Animations.INSTANCE);
        moduleManager.register(Noslow.INSTANCE);
    }

    /** 关闭时保存配置。 */
    public void shutdown() {
        if (!initialized) return;
        moduleManager.save();
        configManager.save();
        initialized = false;
    }

    /** 随机获取标题
     *  */
    private String getTitle() {
        return " git - "
    }
}
