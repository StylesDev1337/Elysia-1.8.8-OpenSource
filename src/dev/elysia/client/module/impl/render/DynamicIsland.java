package dev.elysia.client.module.impl.render;

import dev.elysia.client.config.OneColor;
import dev.elysia.client.config.option.ColorOption;
import dev.elysia.client.gui.island.DynamicIslandManager;
import dev.elysia.client.gui.island.DynamicIslandStatus;
import dev.elysia.client.gui.island.panels.ChestIslandPanel;
import dev.elysia.client.gui.island.panels.TabIslandPanel;
import dev.elysia.client.gui.island.panels.TitleIslandPanel;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.DefaultOpen;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.nvg.render.RenderUtil;

/**
 * 灵动岛模块 —— 屏幕顶部居中信息胶囊的总开关 + 全部组件设置。
 *
 * <p>开启/关闭走模块系统：模块列表开关、绑定键、{@code .toggle DynamicIsland} 均可控制；
 * 本页的设置项（毛玻璃、各面板、通知、状态栏细分、强调色）保存在 modules.json 的
 * {@code DynamicIsland} 节点里，并通过 {@link #syncSettings()} 同步给渲染层。
 */
@DefaultOpen
public class DynamicIsland extends Module {

    public static final DynamicIsland INSTANCE = new DynamicIsland();

    // ---- 外壳 / 面板组件 ----

    /** 毛玻璃背景（关掉后灵动岛为纯色底，省性能）。 */
    public final Switch blur = new Switch("Blur", "Frosted glass background", true)
            .onChange(v -> DynamicIslandManager.islandBlur = v);

    /** 按住 Tab 时把玩家列表接进灵动岛面板（关掉则走原版 Tab 列表）。 */
    public final Switch tabIsland = new Switch("Tab Island", "Show the player list inside the island", true)
            .onChange(v -> TabIslandPanel.tabIslandEnabled = v);

    /** 标题 / 副标题瞬时面板（进服、切换维度时的 Title）。 */
    public final Switch titleIsland = new Switch("Title Island", "Show title / subtitle inside the island", true)
            .onChange(v -> TitleIslandPanel.titleIslandEnabled = v);

    /** ChestStealer 取物进度面板。 */
    public final Switch chestIsland = new Switch("Chest Island", "Show chest stealer panel inside the island", true)
            .onChange(v -> ChestIslandPanel.chestIslandEnabled = v);

    /** 模块开关 / 状态类岛内通知（关掉后不再弹任何通知行）。 */
    public final Switch notifications = new Switch("Notifications", "Show module toggle and status notices", true)
            .onChange(v -> DynamicIslandManager.notificationsEnabled = v);

    // ---- idle 状态栏组件（品牌 Elysia 始终显示）----

    public final Switch statusUser = new Switch("Status User", "Show username in the idle bar", true)
            .onChange(v -> DynamicIslandStatus.statusUser = v);

    public final Switch statusServer = new Switch("Status Server", "Show server address in the idle bar", true)
            .onChange(v -> DynamicIslandStatus.statusServer = v);

    public final Switch statusPing = new Switch("Status Ping", "Show ping in the idle bar", true)
            .onChange(v -> DynamicIslandStatus.statusPing = v);

    public final Switch statusFps = new Switch("Status FPS", "Show FPS in the idle bar", true)
            .onChange(v -> DynamicIslandStatus.statusFps = v);

    // ---- 强调色（灵动岛 + HUD 的 Exhibition 水印共用）----

    public final dev.elysia.client.config.option.ColorOption islandColor =
            new dev.elysia.client.config.option.ColorOption(
                    "Accent Color", true, new OneColor(255, 255, 255, 255));
    public final Switch rainbow = new Switch("Accent Color Rainbow", false);

    private DynamicIsland() {
        super("DynamicIsland", Category.RENDER);
        initialize();
    }

    /** 当前强调色：彩虹开则循环取色，否则取 Accent Color（绘制层与水印共用）。 */
    public int accentColor() {
        try {
            OneColor c = islandColor.getValue();
            if (c != null && !rainbow.isEnabled()) return c.getRGB();
            return RenderUtil.rainbowSoft();
        } catch (Throwable t) {
            return 0xFF4A90D9;
        }
    }

    /** 把当前设置项同步给灵动岛渲染层。 */
    public void syncSettings() {
        DynamicIslandManager.islandBlur = blur.isEnabled();
        TabIslandPanel.tabIslandEnabled = tabIsland.isEnabled();
        TitleIslandPanel.titleIslandEnabled = titleIsland.isEnabled();
        ChestIslandPanel.chestIslandEnabled = chestIsland.isEnabled();
        DynamicIslandManager.notificationsEnabled = notifications.isEnabled();
        DynamicIslandStatus.statusUser = statusUser.isEnabled();
        DynamicIslandStatus.statusServer = statusServer.isEnabled();
        DynamicIslandStatus.statusPing = statusPing.isEnabled();
        DynamicIslandStatus.statusFps = statusFps.isEnabled();
    }

    @Override
    protected void onEnable() {
        syncSettings();
    }

    @Override
    protected void onDisable() {
        syncSettings();
        // 清空动画状态，下次开启从干净状态开始
        DynamicIslandManager.resetState();
    }
}
