package dev.elysia.client.module;

import dev.elysia.client.config.ModuleConfigStore;
import dev.elysia.client.config.OneKeyBind;
import dev.elysia.client.config.option.KeyBindOption;
import dev.elysia.client.config.option.WrappedValue;
import dev.elysia.client.event.EventManager;
import dev.elysia.client.gui.island.DynamicIslandManager;
import dev.elysia.client.util.client.NullPointerHelper;
import dev.elysia.client.util.client.SoundUtil;
import dev.elysia.client.util.notification.NotificationManager;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 模块基类 —— 自研 Option 体系，不再继承 OneConfig.Config。
 *
 * <p>每个模块继承本类，设置项声明为 {@code dev.elysia.client.module.setting.*} 或
 * {@code dev.elysia.client.config.option.*} 字段，由 {@link dev.elysia.client.config.ConfigCodec}
 * 统一序列化到 {@code Elysia/modules.json} 与 {@code Elysia/hud.json}（与旧格式逐字段兼容）。
 * 构造器最后一行调用 {@link #initialize()}。
 *
 * <p>启用 = 注册到 Elysia 事件总线并回调 onEnable；右 Shift 打开自研 ClickGui。
 */
public abstract class Module {

    protected static final Minecraft mc = Minecraft.getMinecraft();

    /** 模块开关（JSON key 为 "Enabled"，与旧 OneConfig 配置兼容）。 */
    public final WrappedValue<Boolean> enabled = new WrappedValue<Boolean>("Enabled", false);

    /** 按键绑定选项（ClickGui 设置页顶部，按下切换模块）。 */
    public final KeyBindOption bind;

    private final String name;
    private final Category category;
    private transient boolean eventRegistered = false;
    private transient boolean initialized = false;
    private transient final List<Consumer<Boolean>> toggleListeners = new ArrayList<Consumer<Boolean>>();

    protected Module(String name, Category category) {
        this(name, category, false, 0);
    }

    protected Module(String name, Category category, boolean defaultEnabled) {
        this(name, category, defaultEnabled, 0);
    }

    protected Module(String name, Category category, boolean defaultEnabled, int defaultBind) {
        this.name = name;
        this.category = category;
        this.bind = new KeyBindOption("Bind", "", 1,
                new OneKeyBind(defaultBind > 0 ? defaultBind : 0));
        if (defaultEnabled || getClass().isAnnotationPresent(DefaultOpen.class)) {
            this.enabled.setValue(true);
        }
    }

    /** 完成初始化。必须是模块构造器的最后一行。 */
    public void initialize() {
        if (initialized) return;
        initialized = true;

        // 先从统一 modules.json 覆盖本模块的 Option 值，再注册事件与模块管理器。
        ModuleConfigStore.INSTANCE.loadModule(this);

        // 首次加载即开启时补注册（监听器在 load 阶段不会触发）
        if (isEnabled()) {
            registerEvents();
            onEnable();
        }

        ModuleManager.INSTANCE.register(this);
    }

    public boolean isInitialized() { return initialized; }

    private void registerEvents() {
        if (!eventRegistered) {
            eventRegistered = true;
            EventManager.INSTANCE.register(this);
        }
    }

    private void unregisterEvents() {
        if (eventRegistered) {
            eventRegistered = false;
            EventManager.INSTANCE.unregister(this);
        }
    }

    /** 开关状态变化监听（NotificationsModule 等模块用）。 */
    public void registerToggleListener(Consumer<Boolean> listener) {
        if (listener != null) toggleListeners.add(listener);
    }

    /** 切换开关（ClickGui / 按键绑定 / .toggle 指令都走这里）。 */
    public final void toggle() {
        setEnabled(!isEnabled());
        save();
    }

    public void setEnabled(boolean e) {
        if (enabled.getValue() != null && enabled.getValue() == e) return;
        enabled.setValue(e);
        applyToggleState(e);
    }

    /** 兼容旧代码。 */
    public void setEnable(boolean e) {
        setEnabled(e);
    }

    private void applyToggleState(boolean state) {
        if (state) {
            registerEvents();
            onEnable();
            NotificationManager.INSTANCE.success(this.getName() + " was enabled.");
            SoundUtil.toggleOn();
        } else {
            unregisterEvents();
            onDisable();
            SoundUtil.toggleOff();
            NotificationManager.INSTANCE.error(this.getName() + " was disabled.");
        }
        DynamicIslandManager.onModuleToggled(this);
        for (Consumer<Boolean> listener : toggleListeners) {
            listener.accept(state);
        }
    }

    public boolean isEnabled() {
        return enabled.getValue() != null && enabled.getValue();
    }

    // ---- 配置持久化：全部落到统一 modules.json，而不是每模块一个文件 ----

    public void save() {
        ModuleConfigStore.INSTANCE.saveModule(this);
    }

    public void load() {
        ModuleConfigStore.INSTANCE.loadModule(this);
    }

    public void reInitialize() {
        ModuleConfigStore.INSTANCE.loadModule(this);
    }

    public String getName() { return name; }
    public Category getCategory() { return category; }

    /** 首个绑定键（0 = 未绑定）。 */
    public int getKey() {
        OneKeyBind kb = bind.getValue();
        return kb == null || kb.getKeyBinds().isEmpty() ? 0 : kb.getKeyBinds().get(0);
    }

    public void setKey(int key) {
        OneKeyBind kb = bind.getValue();
        if (kb == null) {
            kb = new OneKeyBind();
            bind.setValue(kb);
        }
        kb.clearKeys();
        if (key > 0) kb.addKey(key);
        save();
    }

    protected void onEnable() {}
    protected void onDisable() {}

    protected boolean canBegin() {
        return NullPointerHelper.isPlayerInWorld() && isEnabled();
    }

    public String getSuffix() {
        return "";
    }

    @Override
    public String toString() { return name; }
}
