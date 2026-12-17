package dev.elysia.client.module;

import cc.polyfrost.oneconfig.config.Config;
import cc.polyfrost.oneconfig.config.core.OneKeyBind;
import cc.polyfrost.oneconfig.config.data.Mod;
import cc.polyfrost.oneconfig.config.data.ModCategory;
import cc.polyfrost.oneconfig.config.options.impl.KeyBind;
import cc.polyfrost.oneconfig.utils.Notifications;
import dev.elysia.client.config.ModuleConfigStore;
import dev.elysia.client.event.EventManager;
import dev.elysia.client.gui.island.DynamicIslandManager;
import dev.elysia.client.util.client.NullPointerHelper;
import dev.elysia.client.util.client.SoundUtil;
import net.minecraft.client.Minecraft;

import java.util.Locale;

/**
 * 模块基类 —— 模块即 OneConfig.Config。
 *
 * <p>每个模块继承本类，设置项声明为 {@code dev.elysia.client.module.setting.*} 字段
 * （它们继承自 OneConfig 的 impl 控件，因此会被 OneConfig 自动渲染进设置页），
 * 构造器最后一行调用 {@link #initialize()}。
 *
 * <p>启用 = 注册到 Elysia 事件总线并回调 onEnable，禁用反之；右 Shift 由 OneConfig 统一打开菜单。
 */
public abstract class Module extends Config {

    protected static final Minecraft mc = Minecraft.getMinecraft();

    /** 按键绑定选项（显示在模块设置页顶部，按下切换模块）。 */
    public final KeyBind bind;

    private final Category category;
    private transient boolean eventRegistered = false;
    private transient boolean initialized = false;

    protected Module(String name, Category category) {
        this(name, category, false, 0);
    }

    protected Module(String name, Category category, boolean defaultEnabled) {
        this(name, category, defaultEnabled, 0);
    }

    protected Module(String name, Category category, boolean defaultEnabled, int defaultBind) {
        super(new Mod(name, toModCategory(category)),
                name.toLowerCase(Locale.ROOT).replace(' ', '-') + ".json",
                false, true);
        this.category = category;
        this.bind = new KeyBind("Bind", "", 1,
                new OneKeyBind(defaultBind > 0 ? defaultBind : 0));
        if (defaultEnabled || getClass().isAnnotationPresent(DefaultOpen.class)) {
            this.enabled.setValue(true);
        }
    }

    /** Elysia Category → OneConfig ModCategory（ModCategory 没有 Movement，映射到 Misc）。 */
    private static ModCategory toModCategory(Category c) {
        switch (c) {
            case COMBAT:  return ModCategory.Combat;
            case PLAYER:  return ModCategory.Player;
            case RENDER:  return ModCategory.Render;
            default:      return ModCategory.Misc;
        }
    }

    /**
     * 完成初始化。必须是模块构造器的最后一行。
     * 加载 OneConfig 配置、生成设置页、注册按键与开关监听，并登记到 ModuleManager。
     */
    @Override
    public void initialize() {
        if (initialized) return;
        initialized = true;

        // 先用统一 modules.json 覆盖本模块的 Option 值，再生成 option list。
        // 必须在 super.initialize() 之前：OneConfig 在 super 里按旧的逐模块文件判断
        // 是否存在并可能 save()，我们要确保那时内存值已是磁盘上的最新值。
        ModuleConfigStore.INSTANCE.loadModule(this);

        super.initialize();

        registerKeyBind(bind.getValue(), () -> {
            if (Minecraft.getMinecraft().currentScreen == null) {
                toggle();
            }
        });

        registerToggleListener(state -> {
            if (state) {
                registerEvents();
                onEnable();
                SoundUtil.toggleOn();
                Notifications.INSTANCE.sendSuccess("Module", this.getName() + " toggles on.", 2000);
            } else {
                unregisterEvents();
                onDisable();
                SoundUtil.toggleOff();
                Notifications.INSTANCE.sendDisable("Module", this.getName() + " toggles off.", 2000);
            }
            DynamicIslandManager.onModuleToggled(this);
        });

        // 首次加载即开启时补注册（监听器刚装上还没触发过）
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

    /** 切换开关（GUI 顶部开关 / 按键绑定 / .toggle 指令都走这里）。 */
    public final void toggle() {
        setEnabled(!isEnabled());
    }

    public void setEnabled(boolean e) {
        setEnable(e); // OneConfig enabled.setValue 会触发 toggleListener
    }

    /** 兼容旧代码。 */
    public void setEnable(boolean e) {
        super.setEnable(e);
    }

    // ---- 配置持久化：全部落到统一 modules.json，而不是每模块一个文件 ----

    /** OneConfig 在 initialize()/ConfigCore 定时保存里都会调用，改道统一仓库。 */
    @Override
    public void save() {
        ModuleConfigStore.INSTANCE.saveModule(this);
    }

    /** OneConfig 在逐模块文件存在时调用，改道统一仓库（幂等）。 */
    @Override
    public void load() {
        ModuleConfigStore.INSTANCE.loadModule(this);
    }

    /** 切换 profile 时 OneConfig 重新加载，改道统一仓库。 */
    @Override
    public void reInitialize() {
        ModuleConfigStore.INSTANCE.loadModule(this);
    }

    public String getName() { return mod.name; }
    public Category getCategory() { return category; }

    /** 首个绑定键（0 = 未绑定）。 */
    public int getKey() {
        return bind.getValue().getKeyBinds().isEmpty() ? 0 : bind.getValue().getKeyBinds().get(0);
    }

    public void setKey(int key) {
        bind.getValue().clearKeys();
        if (key > 0) bind.getValue().addKey(key);
        save();
    }

    protected void onEnable() {}
    protected void onDisable() {}

    protected boolean canBegin() {
        return NullPointerHelper.isPlayerInWorld() && isEnabled();
    }

    @Override
    public String toString() { return mod.name; }
}
