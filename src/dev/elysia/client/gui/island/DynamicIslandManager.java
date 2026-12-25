package dev.elysia.client.gui.island;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.Render2DEvent;
import dev.elysia.client.gui.island.panels.ChestIslandPanel;
import dev.elysia.client.gui.island.panels.TabIslandPanel;
import dev.elysia.client.gui.island.panels.TitleIslandPanel;
import dev.elysia.client.module.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

import java.nio.IntBuffer;

/**
 * 灵动岛编排（移植自 Samsara DynamicIslandManager，适配 Elysia / MC 1.8.8）。
 *
 * 职责：
 * - 监听 {@link Render2DEvent}，每帧在屏幕顶部居中绘制灵动岛
 * - idle 状态显示 品牌 · 用户名 · 服务器 · ping · fps
 * - 模块开关时弹出通知（带开关滑块动画），支持 success / warning / info
 * - 顶部胶囊宽度 / 高度 / 位置由阻尼弹簧驱动，形态平滑变化
 *
 * 原版的 ChestStealer 岛屿面板 / Scaffold 进度 / BedAura 挖掘进度依赖
 * Samsara 特有模块与 Mixin，未随本次移植（State 里的进度面板能力保留，
 * 可通过 postProgress 供后续模块使用）。
 */
public final class DynamicIslandManager {

    private static final Minecraft mc = Minecraft.getMinecraft();
    private static final DynamicIslandState STATE = new DynamicIslandState();
    private static final DynamicIslandSurface SURFACE = new DynamicIslandSurface();

    /** 由 Elysia.init() 注册到事件总线。 */
    public static final DynamicIslandManager INSTANCE = new DynamicIslandManager();

    private DynamicIslandManager() { }

    // ============================================================
    //  事件
    // ============================================================

    /** 诊断总开关：JVM 加 -DElysia.island.disabled=true 可完全跳过灵动岛渲染，用于二分定位黑屏。 */
    private static final boolean DISABLED = Boolean.getBoolean("elysia.island.disabled");

    /**
     * 毛玻璃背景开关（运行时镜像）：真正的设置在 DynamicIsland 模块的 Blur 开关里，
     * 由模块的 onChange（GUI 修改）和 {@code DynamicIsland.syncSettings()}（加载配置）同步过来。
     */
    public static boolean islandBlur = true;

    /**
     * 岛内通知开关（模块开关弹窗 / notify*）：真正的设置在 DynamicIsland 模块的
     * Notifications 开关里，由模块的 onChange 和 {@code syncSettings()} 同步过来。
     */
    public static boolean notificationsEnabled = true;

    /** 最低优先级：让各模块的进度 post（HIGH）先执行，避免进度慢一帧。 */
    @Event(dev.elysia.client.event.Priority.LOWEST)
    public void onRender2D(Render2DEvent event) {
        // 总开关由 DynamicIsland 模块的启用状态决定（模块列表 / 绑定键 / .toggle）
        if (DISABLED || !dev.elysia.client.module.impl.render.DynamicIsland.INSTANCE.isEnabled()) return;

        // 进入前先清掉历史错误：把「本帧其它阶段遗留的错误」和「灵动岛自己产生的」分开
        boolean preExisting = false;
        while (GL11.glGetError() != 0) preExisting = true;
        if (preExisting) {
            watchdogLog("GL error existed BEFORE island render (not island-generated)", null);
        }

        // 灵动岛画在 renderGameOverlay 的最开头，后面还有整个 HUD、以及下一帧的 3D 世界。
        // 任何没还原的 GL 状态（FBO 绑定 / shader program / 投影矩阵 / scissor / viewport）
        // 都会残留下去，典型症状就是「3D 世界全黑、HUD 幸存」且不报错。
        // 这里在绘制前后做一次完整快照与强制还原，把灵动岛彻底关进沙箱。
        int prevFbo = 0, prevProgram = 0, prevMatrixMode = GL11.GL_MODELVIEW;
        boolean prevScissor = false;
        final int[] prevBox = new int[4];
        final int[] prevViewport = new int[4];
        boolean snapped = false;

        try {
            prevFbo = GL11.glGetInteger(0x8CA6);            // GL_FRAMEBUFFER_BINDING
            prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
            prevMatrixMode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
            prevScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
            IntBuffer buf = BufferUtils.createIntBuffer(16);
            GL11.glGetInteger(GL11.GL_SCISSOR_BOX, buf);
            for (int i = 0; i < 4; i++) prevBox[i] = buf.get(i);
            buf.clear();
            GL11.glGetInteger(GL11.GL_VIEWPORT, buf);
            for (int i = 0; i < 4; i++) prevViewport[i] = buf.get(i);
            snapped = true;
        } catch (Throwable ignored) {
            // GL 上下文异常时放弃快照，仍照常渲染
        }

        try {
            render(event.getSr().getScaledWidth());
        } catch (Throwable t) {
            // 绝不让灵动岛异常打断整帧渲染（打断 = 帧不完整）
            watchdogLog("island render failed", t);
        } finally {
            if (snapped) {
                try {
                    // 检测并报告泄漏，便于下次取证
                    int curFbo = GL11.glGetInteger(0x8CA6);
                    int curProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
                    if (curFbo != prevFbo || curProgram != prevProgram) {
                        watchdogLog("GL state leak: framebuffer " + curFbo + "->" + prevFbo
                                + ", program " + curProgram + "->" + prevProgram, null);
                    }

                    // 1) shader program（GlStateManager 不管这个，必须手动还原）
                    GL20.glUseProgram(prevProgram);

                    // 2) 帧缓冲：确保后续 HUD / 下一帧世界渲染到正确目标
                    if (OpenGlHelper.framebufferSupported) {
                        OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, prevFbo);
                    }

                    // 3) viewport
                    GL11.glViewport(prevViewport[0], prevViewport[1], prevViewport[2], prevViewport[3]);

                    // 4) scissor
                    if (prevScissor) {
                        GL11.glEnable(GL11.GL_SCISSOR_TEST);
                        GL11.glScissor(prevBox[0], prevBox[1], prevBox[2], prevBox[3]);
                    } else {
                        GL11.glDisable(GL11.GL_SCISSOR_TEST);
                    }

                    // 5) 重建 2D 正交投影（等价 setupOverlayRendering，但不清深度缓冲）。
                    //    不用 push/pop 矩阵栈：GL_PROJECTION 栈深只有 2，和 MC 自己的 push
                    //    撞上会溢出。直接重建更稳，且与 BlurRenderer 里的既有写法一致。
                    net.minecraft.client.gui.ScaledResolution srx = event.getSr();
                    GlStateManager.matrixMode(GL11.GL_PROJECTION);
                    GlStateManager.loadIdentity();
                    GlStateManager.ortho(0.0D, srx.getScaledWidth_double(),
                            srx.getScaledHeight_double(), 0.0D, 1000.0D, 3000.0D);
                    GlStateManager.matrixMode(GL11.GL_MODELVIEW);
                    GlStateManager.loadIdentity();
                    GlStateManager.translate(0.0F, 0.0F, -2000.0F);
                    GlStateManager.matrixMode(prevMatrixMode);

                    // 6) 固定管线常用状态复位到 renderGameOverlay 期望值
                    GL11.glLineWidth(1f);
                    GlStateManager.color(1f, 1f, 1f, 1f);
                    GlStateManager.enableTexture2D();
                    GlStateManager.enableBlend();
                    GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
                } catch (Throwable ignored) { }
            }
            watchdog();
        }
    }

    // ============================================================
    //  设置持久化（并入 modules.json 的 _global 节点）
    // ============================================================

    private static final dev.elysia.client.config.ModuleConfigStore CFG_STORE =
            dev.elysia.client.config.ModuleConfigStore.INSTANCE;
    private static final String K_ENABLED = "island.enabled";
    private static final String K_BLUR = "island.blur";
    private static final String K_TAB = "island.tabIsland";
    private static final java.nio.file.Path LEGACY_CFG =
            java.nio.file.Paths.get("Elysia", "island.json");

    public static void saveSettings() {
        try {
            dev.elysia.client.module.impl.render.DynamicIsland island =
                    dev.elysia.client.module.impl.render.DynamicIsland.INSTANCE;
            island.syncSettings();
            island.save();
        } catch (Exception e) {
            System.err.println("[Elysia] Failed to save island settings: " + e.getMessage());
        }
    }

    public static void loadSettings() {
        // 首次运行：把旧版 island.json 迁移进 modules.json 后删除
        migrateLegacy();

        dev.elysia.client.module.impl.render.DynamicIsland island =
                dev.elysia.client.module.impl.render.DynamicIsland.INSTANCE;

        // 旧版灵动岛开关存在 modules.json 的 _global（island.enabled / island.blur / island.tabIsland /）。
        // 首次升级为「灵动岛模块」时（modules.json 里还没有 DynamicIsland 节点）把这些旧值搬进模块设置，
        // 之后一切以模块节点（modules.json → DynamicIsland）为准。
        if (!CFG_STORE.hasModule(island.getName())) {
            boolean legacyEnabled = CFG_STORE.getGlobalBoolean(K_ENABLED, true);
            boolean legacyBlur = CFG_STORE.getGlobalBoolean(K_BLUR, true);
            boolean legacyTab = CFG_STORE.getGlobalBoolean(K_TAB, true);
            island.blur.setValue(legacyBlur);
            island.tabIsland.setValue(legacyTab);
            if (island.isEnabled() != legacyEnabled) {
                island.setEnabled(legacyEnabled);
            }
            island.syncSettings();
            island.save();
        }
        island.syncSettings();
    }

    /** 模块关闭时清空灵动岛内部状态，避免下次开启沿用旧动画/旧面板。 */
    public static synchronized void resetState() {
        STATE.clear();
    }

    @SuppressWarnings("unchecked")
    private static void migrateLegacy() {
        if (!java.nio.file.Files.exists(LEGACY_CFG)) return;
        try {
            String json = new String(java.nio.file.Files.readAllBytes(LEGACY_CFG),
                    java.nio.charset.StandardCharsets.UTF_8);
            com.google.gson.JsonElement parsed = new com.google.gson.JsonParser().parse(json);
            if (parsed != null && parsed.isJsonObject()) {
                com.google.gson.JsonObject o = parsed.getAsJsonObject();
                if (o.has("enabled")) CFG_STORE.setGlobalBoolean(K_ENABLED, o.get("enabled").getAsBoolean());
                if (o.has("blur")) CFG_STORE.setGlobalBoolean(K_BLUR, o.get("blur").getAsBoolean());
                if (o.has("tabIsland")) CFG_STORE.setGlobalBoolean(K_TAB, o.get("tabIsland").getAsBoolean());
            }
            java.nio.file.Files.deleteIfExists(LEGACY_CFG);
            System.out.println("[Elysia] migrated legacy island.json into modules.json");
        } catch (Exception e) {
            System.err.println("[Elysia] Failed to migrate island.json: " + e.getMessage());
        }
    }

    // ============================================================
    //  GL 状态看门狗：若某条绘制路径把 GL 状态/帧缓冲搞坏，游戏不会
    //  抛异常而是整屏黑掉。这里每帧轮询 GL 错误并节流打印，便于取证。
    // ============================================================

    private static final org.apache.logging.log4j.Logger LOG =
            org.apache.logging.log4j.LogManager.getLogger("Elysia");

    private static long lastLog;
    private static int lastGlErr = -1;

    private static void watchdog() {
        try {
            int err;
            boolean found = false;
            while ((err = GL11.glGetError()) != 0) {
                found = true;
                lastGlErr = err;
            }
            if (!found) return;

            long now = System.currentTimeMillis();
            if (now - lastLog < 2000) return;
            lastLog = now;

            IntBuffer b = BufferUtils.createIntBuffer(16);
            GL11.glGetInteger(GL11.GL_SCISSOR_BOX, b);
            LOG.warn("[island] GL error 0x{} after render | scissor {} {} {}x{}",
                    Integer.toHexString(lastGlErr),
                    GL11.glGetBoolean(GL11.GL_SCISSOR_TEST),
                    b.get(0), b.get(1), b.get(2), b.get(3));
        } catch (Throwable ignored) { }
    }

    private static void watchdogLog(String msg, Throwable t) {
        long now = System.currentTimeMillis();
        if (now - lastLog < 2000) return;
        lastLog = now;
        LOG.warn("[island] " + msg, t);
    }

    // ============================================================
    //  渲染
    // ============================================================

    private static boolean shouldRender() {
        if (mc.thePlayer == null || mc.theWorld == null) {
            STATE.clear();
            return false;
        }
//        // 打开本客户端 GUI 时不画，避免和面板重叠
//        if (mc.currentScreen instanceof ClickGui) {
//            return false;
//        }
        // Tab 列表：接入灵动岛时由本类接管绘制，按住 Tab 仍继续渲染；
        // 只有玩家关闭了 Tab 岛功能时，才让位给原版 Tab 屏。
        if (mc.gameSettings.keyBindPlayerList.isKeyDown() && !TabIslandPanel.tabIslandEnabled) {
            return false;
        }
        return true;
    }

    private static void render(float viewportWidth) {
        if (!shouldRender()) return;

        long now = now();
        DynamicIslandStatus status = defaultStatus();

        // 面板优先级：Tab（按住主动查看）> Title（瞬时标题）> Chest（箱子进度）。
        TabIslandPanel.IslandView tab = TabIslandPanel.instance().sample(viewportWidth);
        TitleIslandPanel.IslandView title = tab == null && TitleIslandPanel.titleIslandEnabled
                ? TitleIslandPanel.instance().sample(viewportWidth) : null;
        ChestIslandPanel.IslandView chest = (tab == null && title == null
                && ChestIslandPanel.chestIslandEnabled)
                ? ChestIslandPanel.activeView() : null;

        // 传给 STATE 的 Panel 决定外壳 morph 成什么形状：Tab 宽面板 / Title 宽面板 / 箱子网格 / 无（胶囊）。
        DynamicIslandState.Panel panel = tab != null ? tab.panel()
                : title != null ? title.panel()
                : chest != null ? chest.panel() : null;
        DynamicIslandState.Frame frame = STATE.frame(now, viewportWidth, status, SURFACE, false, panel);
        DynamicIslandPainter.paint(SURFACE, frame, viewportWidth);

        if (tab != null) {
            // 文字 / 行底色 / ping 在 NanoVG 帧内；真实头像排进外壳之上的 GL 层。
            TabIslandPanel.instance().paint(SURFACE, tab, frame, viewportWidth);
            TabIslandPanel.instance().enqueueFaces(tab, frame, viewportWidth);
        } else if (title != null) {
            // Title / Subtitle 纯 NanoVG 绘制，无需 GL 层。
            TitleIslandPanel.instance().paint(SURFACE, title, frame, viewportWidth);
        } else if (chest != null) {
            ChestIslandPanel.Geometry geometry = new ChestIslandPanel.Geometry(frame, viewportWidth);
            // 反馈高亮画在 NanoVG 外壳帧内（被物品覆盖的位置本就空了，可见）。
            ChestIslandPanel.paintFeedback(SURFACE, chest, geometry);
            // 真实物品图标排进外壳之上的 GL 层（nvg 帧结束后执行）。
            ChestIslandPanel.instance().enqueueItems(chest, geometry);
        }
    }

    // ============================================================
    //  通知 API
    // ============================================================

    /** 模块开关通知（由 Module.setEnabled 自动调用）。 */
    public static synchronized void onModuleToggled(Module module) {
        if (!notificationsEnabled || module == null || mc.thePlayer == null) return;
        String label = module.getName().replaceAll("(?<=[a-z])(?=[A-Z])", " ");
        STATE.post("module:" + module.getName(), "Module Toggled", label + " has been ",
                module.isEnabled() ? "Enabled" : "Disabled",
                DynamicIslandState.Icon.TOGGLE, module.isEnabled(), now(), DynamicIslandState.TOGGLE_MS);
    }

    public static synchronized void notifySuccess(String title, String description) {
        notify(title, description, DynamicIslandState.Icon.SUCCESS, 2600);
    }

    public static synchronized void notifyWarning(String title, String description) {
        notify(title, description, DynamicIslandState.Icon.WARNING, 3000);
    }

    public static synchronized void notifyInfo(String title, String description) {
        notify(title, description, DynamicIslandState.Icon.INFO, 2600);
    }

    private static void notify(String title, String description, DynamicIslandState.Icon icon, long duration) {
        if (!notificationsEnabled || mc.thePlayer == null) return;
        STATE.post(icon + ":" + title + ":" + description, title, description, "", icon,
                false, now(), duration);
    }

    /** Scaffold BPS 进度面板（兼容旧签名，candles 已弃用传 null）。 */
    public static synchronized void postScaffold(String detail, float progress, float[] candles) {
        if (mc.thePlayer == null) return;
        STATE.postScaffold(detail, progress, candles, now());
    }

    /** Scaffold BPS 波浪面板：extras = [剩余方块数, "X.X BPS", "NN% remaining"]。 */
    public static synchronized void postScaffold(String detail, float progress, float[] candles,
                                                 String[] extras) {
        if (mc.thePlayer == null) return;
        STATE.postScaffold(detail, progress, candles, extras, now());
    }

    /** 进度面板（预留：挖掘类模块可用）。 */
    public static synchronized void postProgress(String detail, float progress) {
        if (mc.thePlayer == null) return;
        STATE.postScaffold(detail, progress, null, now());
    }

    /** ChestStealer 专属进度面板（独立 key，不与 Scaffold 互相覆盖）。 */
    public static synchronized void postStealer(String detail, float progress) {
        if (mc.thePlayer == null) return;
        STATE.postStealer(detail, progress, now());
    }

    /** 移除指定 key 的常驻通知（如模块关闭时）。 */
    public static synchronized void remove(String key) {
        STATE.remove(key);
    }

    // ============================================================
    //  数据采集（1.8.8 原生 API）
    // ============================================================

    private static DynamicIslandStatus defaultStatus() {
        String username = mc.getSession() != null ? mc.getSession().getUsername() : "Player";

        int ping = -1;
        if (mc.thePlayer != null && mc.getNetHandler() != null) {
            NetworkPlayerInfo info = mc.getNetHandler()
                    .getPlayerInfo(mc.thePlayer.getUniqueID());
            if (info != null) {
                ping = Math.max(0, info.getResponseTime());
            }
        }

        ServerData server = mc.getCurrentServerData();
        String address = server == null
                ? (mc.isSingleplayer() ? null : "server")
                : server.serverIP;

        return new DynamicIslandStatus(username, address, ping, Minecraft.getDebugFPS());
    }

    private static long now() {
        return System.nanoTime() / 1_000_000L;
    }
}
