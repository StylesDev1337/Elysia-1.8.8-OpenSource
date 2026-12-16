package dev.elysia.client.input;

import dev.elysia.client.ElysiaClient;
import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.KeyEvent;
import dev.elysia.client.event.events.MouseEvent;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.ModuleManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/**
 * 全局按键处理：右 Shift 开关 ClickGui + 模块绑定键开关模块。
 *
 * <p>依赖两个 {@link KeyEvent} 注入点（事件只会被其中一个消费，不会重复）：
 * <ul>
 *   <li>{@code Minecraft.runTick} 的 {@code while (Keyboard.next())} —— 无 GUI 时；</li>
 *   <li>{@code GuiScreen.handleInput} 的 {@code while (Keyboard.next())} —— GUI 打开时。</li>
 * </ul>
 */
public final class KeyInputHandler {

    public static final KeyInputHandler INSTANCE = new KeyInputHandler();

    /** 保留给 ClickGui 的开关，不允许作为模块绑定键生效。 */
    private static final int GUI_KEY = Keyboard.KEY_RSHIFT;

    private KeyInputHandler() {}

    /**
     * 右 Shift 打开配置菜单已交由 OneConfig 的 Preferences.oneConfigKeyBind 处理
     * （通过注入的 RawKeyEvent/KeyInputEvent 触发），此类不再注册到事件总线，
     * 方法保留为空实现以避免旧引用编译失败。
     */
    @Event
    public void onGuiKey(KeyEvent e) {
        // no-op: OneConfig owns the GUI key now
    }

    /** 模块绑定键：只在无 GUI 的游戏中响应，按下沿触发一次。 */
    @Event
    public void onModuleKey(KeyEvent e) {
        if (!e.isPressed()) return;
        if (e.getKey() <= 0 || e.getKey() == GUI_KEY) return;
        toggleByKey(e.getKey());
    }

    /**
     * 鼠标绑定键：{@link dev.elysia.client.command.KeyParser} 约定为 {@code -100 - button}，
     * 与 {@code Minecraft.runTick} 里 {@code MouseEvent} 的 button 编号对应。
     */
    @Event
    public void onModuleMouse(MouseEvent e) {
        if (e.getState() != 1) return; // 只响应按下
        toggleByKey(-100 - e.getButton());
    }

    private void toggleByKey(int key) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.currentScreen != null || key == 0) return;

        // 同一个键可以绑定多个模块：全部切换，不再遇到第一个就 return。
        for (Module m : ModuleManager.INSTANCE.all()) {
            if (m.getKey() != key) continue;
            m.toggle();
//            if (m.isEnabled()) NotificationManager.success("Module enabled", m.getName());
//            else NotificationManager.info("Module disabled", m.getName());
        }
    }
}
