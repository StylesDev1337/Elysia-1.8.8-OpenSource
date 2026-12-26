package dev.elysia.client.gui.island.panels;

import dev.elysia.client.gui.island.DynamicIslandPainter;
import dev.elysia.client.gui.island.DynamicIslandState;
import dev.elysia.client.nvg.NanoVGQueue;
import dev.elysia.client.nvg.render.BlurRenderer;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.render.ItemUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.tileentity.TileEntityEnderChest;
import net.minecraft.util.BlockPos;
import net.minecraft.util.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * ChestStealer 的「岛屿界面」——移植自 Samsara 1.21 的 ChestStealer.IslandView /
 * IslandGeometry / LootAnimation（Jon_awa, MIT），适配 MC 1.8.8。
 *
 * <p>打开箱子时不再显示原版 GUI，而是把箱内物品网格画进屏幕顶部、由灵动岛 morph
 * 出来的圆角面板里。搬运成功的格子会播放「圆点长成方块再淡出」的反馈动画。
 *
 * <p>Samsara 靠 mixin + GuiGraphicsExtractor 把物品提取进独立的渲染层；1.8.8 没有
 * 这套 API，所以用 Elysia 现有的 NanoVG 队列分层：外壳/阴影/反馈走 NanoVG，
 * 真实物品图标走 {@link NanoVGQueue#glAfter(Runnable)}（nvg 帧之后），保证物品浮在外壳之上。
 */
public final class ChestIslandPanel {

    private static final Minecraft mc = Minecraft.getMinecraft();

    /** 面板固定宽度（逻辑像素）——与 Samsara 的 190 一致，9 格 * 20 + 边距。 */
    public static final float PANEL_WIDTH = 190f;
    /** 单个格子的边长（含间距），Samsara 用 20。 */
    public static final int SLOT_STRIDE = 20;
    /** 物品图标 16x16 在格子内的偏移。 */
    public static final int SLOT_INSET = 2;

    /** 搬运反馈存活时间 ms（Samsara 用 380）。 */
    private static final long FEEDBACK_MS = 380;

    private final LootAnimation animation = new LootAnimation();

    /** 本帧活跃视图，由 ChestStealer.onRender(HIGH) 写入、Manager.onRender2D(LOWEST) 读取。 */
    private static volatile IslandView activeView;

    /** 是否启用「箱子面板接入灵动岛」（DynamicIsland 模块的 Chest Island 开关）。 */
    public static boolean chestIslandEnabled = true;

    public static void setActiveView(IslandView view) { activeView = view; }

    public static IslandView activeView() { return activeView; }

    private ChestIslandPanel() { }

    public static ChestIslandPanel instance() {
        return Holder.INSTANCE;
    }

    private static final class Holder {
        private static final ChestIslandPanel INSTANCE = new ChestIslandPanel();
    }

    // ============================================================
    //  数据采集
    // ============================================================

    /** 当前箱子界面快照。rows = 箱子行数，items 为逐格拷贝（含空格 null）。 */
    public static final class IslandView {
        public final int rows;
        public final List<ItemStack> items;
        public final List<Feedback> feedback;

        IslandView(int rows, List<ItemStack> items, List<Feedback> feedback) {
            this.rows = rows;
            this.items = items;
            this.feedback = feedback;
        }

        /** 面板高度随行数变化，交由 DynamicIslandState 的弹簧 morph。 */
        public DynamicIslandState.Panel panel() {
            return new DynamicIslandState.Panel(PANEL_WIDTH, rows * SLOT_STRIDE + 8,
                    DynamicIslandState.IDLE_TOP, 8.5f);
        }
    }

    /**
     * 采样当前打开的箱子。若不是受管的 ContainerChest 返回 null，同时清空动画，
     * 避免关箱后反馈残留。
     */
    public IslandView sample(IInventory chest, boolean reducedMotion, long now) {
        if (chest == null) {
            animation.clear();
            return null;
        }
        int size = chest.getSizeInventory();
        int rows = Math.max(1, (size + 8) / 9);
        animation.attach(chest, size);

        List<ItemStack> items = new ArrayList<ItemStack>(size);
        for (int slot = 0; slot < size; slot++) {
            ItemStack stack = chest.getStackInSlot(slot);
            items.add(stack == null ? null : stack.copy());
        }
        List<Feedback> feedback = reducedMotion ? Collections.<Feedback>emptyList() : animation.feedback(now);
        return new IslandView(rows, Collections.unmodifiableList(items), feedback);
    }

    /** 当前容器是否是可绘制的箱子（Island 面板只对箱子生效，熔炉/酿造台走进度条）。 */
    public static IInventory chestInventory(Container container) {
        if (container instanceof ContainerChest) {
            return ((ContainerChest) container).getLowerChestInventory();
        }
        return null;
    }

    // ============================================================
    //  无灵动岛时的独立面板（白色半透明底 + 顶部白色进度条）
    // ============================================================

    /** 独立面板底色：黑10%。 */
    private static final int STANDALONE_BG = 0x1A000000;
    /** 顶部进度条轨道（暗色半透明）与填充（纯白）。 */
    private static final int STANDALONE_BAR_TRACK = 0x4D000000;
    private static final int STANDALONE_BAR_FILL = 0xFFFFFFFF;

    private static float clampf(float v, float lo, float hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    /**
     * 找出当前打开的箱子对应的方块坐标：单箱 / 末影箱直接命中 TileEntity，
     * 大箱子（InventoryLargeChest）没有坐标，退化为玩家附近最近的箱子。
     */
    public static BlockPos locateChestPos(IInventory inventory) {
        if (mc.theWorld == null || mc.thePlayer == null) return null;
        BlockPos direct = null;
        BlockPos nearest = null;
        double bestDist = 64.0D;   // 8 格以内
        double px = mc.thePlayer.posX, py = mc.thePlayer.posY, pz = mc.thePlayer.posZ;
        for (TileEntity te : mc.theWorld.loadedTileEntityList) {
            if (!(te instanceof TileEntityChest) && !(te instanceof TileEntityEnderChest)) continue;
            BlockPos pos = te.getPos();
            if (te == inventory) {
                direct = pos;
                break;
            }
            double dx = pos.getX() + 0.5D - px;
            double dy = pos.getY() + 0.5D - py;
            double dz = pos.getZ() + 0.5D - pz;
            double dist = dx * dx + dy * dy + dz * dz;
            if (dist < bestDist) {
                bestDist = dist;
                nearest = pos;
            }
        }
        return direct != null ? direct : nearest;
    }

    /**
     * 灵动岛关闭时使用：在正在拿取的箱子正上方画一个白色半透明圆角矩形，
     * 里面按 9 列网格渲染箱内物品，面板上沿再画一条白色进度条（搬运进度）。
     * 找不到箱子坐标时兜底画在屏幕顶部居中。
     */
    public static void paintStandalone(IslandView view, float progress, BlockPos chestPos,
                                       float viewportWidth, float viewportHeight) {
        if (view == null || mc.thePlayer == null) return;
        final float panelW = PANEL_WIDTH;
        final float panelH = view.rows * SLOT_STRIDE + 8f;
        final float radius = 5f;
        float progress01 = clampf(progress, 0f, 1f);

        // 锚点：箱子上方 1.35 格处投影到屏幕；看不到就兜底屏幕顶部居中
        float centerX = viewportWidth / 2f;
        float top = 24f;
        if (chestPos != null && mc.getRenderManager() != null) {
            double rx = chestPos.getX() + 0.5D - mc.getRenderManager().viewerPosX;
            double ry = chestPos.getY() + 1.35D - mc.getRenderManager().viewerPosY;
            double rz = chestPos.getZ() + 0.5D - mc.getRenderManager().viewerPosZ;
            Vec3 projected = RenderUtil.project(RenderUtil.getGuiScale(), rx, ry, rz);
            if (projected != null && projected.zCoord >= -1.0D && projected.zCoord <= 1.0D) {
                centerX = (float) projected.xCoord;
                top = (float) projected.yCoord - panelH - 14f;
            }
        }
        float x = clampf(centerX - panelW / 2f, 4f, Math.max(4f, viewportWidth - panelW - 4f));
        float y = clampf(top, 14f, Math.max(14f, viewportHeight - panelH - 4f));

        // 阴影
        if (BlurRenderer.isAvailable()) {
            NanoVGQueue.gl(() -> BlurRenderer.render(x, y, panelW, panelH, radius));
        }
        RenderUtil.drawDropShadow(x, y, panelW, panelH, 2f, 1.5f, radius, 0x40000000);
        RenderUtil.drawRoundedRect(x, y, panelW, panelH, radius, STANDALONE_BG);

//        // 顶部白色进度条（贴在面板上沿上方）
//        float barH = 3f;
//        float barY = y - barH - 3.5f;
//        RenderUtil.drawRoundedRect(x, barY, panelW, barH, barH / 2f, STANDALONE_BAR_TRACK);
//        float filled = panelW * progress01;
//        if (filled > 0.01f) {
//            RenderUtil.drawRoundedRect(x, barY, Math.max(barH, filled), barH,
//                    Math.min(barH / 2f, filled / 2f), STANDALONE_BAR_FILL);
//        }

        // 物品图标走 NanoVG 帧之后的 GL 层，浮在面板之上
        final IslandView v = view;
        final float left = x;
        final float topY = y;
        NanoVGQueue.glAfter(new Runnable() {
            @Override
            public void run() {
                drawStandaloneItems(v, left, topY);
            }
        });
    }

    private static void drawStandaloneItems(IslandView view, float left, float top) {
        for (int slot = 0; slot < view.items.size(); slot++) {
            ItemStack stack = view.items.get(slot);
            if (stack == null || stack.getItem() == null) continue;
            float ix = left + 7f + slot % 9 * SLOT_STRIDE;
            float iy = top + 6f + slot / 9 * SLOT_STRIDE;
            ItemUtil.draw(stack, ix, iy, 16f);
        }
    }

    // ============================================================
    //  几何
    // ============================================================

    /** 把 frame（弹簧动画中的尺寸）+ 视口宽度换算成物品格子的屏幕坐标。 */
    public static final class Geometry {
        public final DynamicIslandState.Frame frame;
        public final float viewportWidth;

        public Geometry(DynamicIslandState.Frame frame, float viewportWidth) {
            this.frame = frame;
            this.viewportWidth = viewportWidth;
        }

        /** 外壳左边缘（居中）。 */
        public float left() { return (viewportWidth - frame.width()) / 2f; }

        /**
         * 内容左边缘：始终按「最终宽度」居中，而非弹簧的中间宽度。
         * 这样 morph 过程中物品格子不会跟着外壳左右抖动（Samsara 同款设计）。
         */
        public float contentLeft() { return (viewportWidth - PANEL_WIDTH) / 2f; }

        public static float slotX(int slot) { return 7f + slot % 9 * SLOT_STRIDE; }
        public static float slotY(int slot) { return 6f + slot / 9 * SLOT_STRIDE; }
    }

    // ============================================================
    //  渲染
    // ============================================================

    /**
     * 把物品图标排进 NanoVGQueue 的「外壳之上」通道。
     * 必须每帧调用（队列每帧清空）；模型坐标基于逻辑像素，由 RenderItem 负责缩放。
     */
    public void enqueueItems(final IslandView view, final Geometry geometry) {
        NanoVGQueue.glAfter(new Runnable() {
            @Override
            public void run() {
                drawItems(view, geometry);
            }
        });
    }

    private static void drawItems(IslandView view, Geometry geometry) {
        RenderItem itemRender = mc.getRenderItem();
        FontRenderer font = mc.fontRendererObj;
        if (itemRender == null) return;

        float left = geometry.contentLeft();
        float top = geometry.frame.top();
        itemRender.zLevel = 0f;
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.enableRescaleNormal();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);

        for (int slot = 0; slot < view.items.size(); slot++) {
            ItemStack stack = view.items.get(slot);
            if (stack == null || stack.getItem() == null) continue;
            int x = Math.round(left + Geometry.slotX(slot));
            int y = Math.round(top + Geometry.slotY(slot));
            itemRender.renderItemAndEffectIntoGUI(stack, x, y);
            itemRender.renderItemOverlayIntoGUI(font, stack, x, y, null);
        }

        GlStateManager.disableRescaleNormal();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    /** 反馈高亮（半透明白色圆角），交给 NanoVG 在外壳帧内绘制。 */
    public static void paintFeedback(DynamicIslandPainter.Surface surface, IslandView view, Geometry geometry) {
        float x = geometry.contentLeft();
        float y = geometry.frame.top();
        surface.clip(geometry.left() + 1f, y + 1f,
                Math.max(0f, geometry.frame.width() - 2f), Math.max(0f, geometry.frame.height() - 2f),
                new Runnable() {
                    @Override
                    public void run() {
                        for (Feedback fb : view.feedback) {
                            float cx = x + Geometry.slotX(fb.slot) + SLOT_INSET + 8f;
                            float cy = y + Geometry.slotY(fb.slot) + SLOT_INSET + 8f;
                            int color = (Math.round(fb.opacity * 255f) << 24) | 0xDCDCDC;
                            surface.rounded(cx - fb.size / 2f, cy - fb.size / 2f,
                                    fb.size, fb.size, fb.radius, color);
                        }
                    }
                });
    }

    // ============================================================
    //  反馈动画
    // ============================================================

    /** 单个格子的搬运反馈：圆点长大成方块并淡出。 */
    public static final class Feedback {
        public final int slot;
        public final float size, radius, opacity;

        Feedback(int slot, float size, float radius, float opacity) {
            this.slot = slot;
            this.size = size;
            this.radius = radius;
            this.opacity = opacity;
        }
    }

    /**
     * 记录每个格子的搬运时刻。只有「数量减少」的真实成功搬运才记反馈，
     * 失败/放空不闪（Samsara 的 failedTransfersNeverFlash 语义）。
     */
    public static final class LootAnimation {
        private Object attached;
        private long[] transferredAt = new long[0];

        public void attach(Object inventory, int size) {
            if (this.attached == inventory && this.transferredAt.length == size) return;
            this.attached = inventory;
            this.transferredAt = new long[size];
            Arrays.fill(this.transferredAt, -1L);
        }

        /** before > after 才算成功搬走（或数量减少）。 */
        public void transferred(int slot, int before, int after, long now) {
            if (slot >= 0 && slot < this.transferredAt.length && before > after) {
                this.transferredAt[slot] = now;
            }
        }

        public List<Feedback> feedback(long now) {
            List<Feedback> result = new ArrayList<Feedback>();
            for (int slot = 0; slot < this.transferredAt.length; slot++) {
                long at = this.transferredAt[slot];
                if (at < 0) continue;
                long age = now - at;
                if (age < 0 || age >= FEEDBACK_MS) continue;

                float growth = clamp(age / 120f, 0f, 1f);
                float size = 16f * growth;
                float corners = clamp((growth - .75f) / .25f, 0f, 1f);
                float radius = size / 2f + (3f - size / 2f) * corners;
                float opacity = .34f * (float) Math.exp(-Math.max(0, age - 75) / 80.0);
                result.add(new Feedback(slot, size, radius, opacity));
            }
            return result;
        }

        public void clear() {
            this.attached = null;
            this.transferredAt = new long[0];
        }

        private static float clamp(float v, float lo, float hi) {
            return v < lo ? lo : v > hi ? hi : v;
        }
    }

    public LootAnimation animation() {
        return animation;
    }
}
