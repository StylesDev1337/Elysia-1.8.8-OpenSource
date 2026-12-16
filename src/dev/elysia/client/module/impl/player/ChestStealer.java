package dev.elysia.client.module.impl.player;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.EventState;
import dev.elysia.client.event.Priority;
import dev.elysia.client.event.events.MotionEvent;
import dev.elysia.client.event.events.Render2DEvent;
import dev.elysia.client.event.events.ScreenEvent;
import dev.elysia.client.gui.island.ChestIslandPanel;
import dev.elysia.client.gui.island.DynamicIslandManager;
import dev.elysia.client.gui.island.DynamicIslandState;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.client.TimerUtil;
import dev.elysia.client.util.player.ItemUtils;
import net.minecraft.client.gui.inventory.GuiBrewingStand;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.gui.inventory.GuiFurnace;
import net.minecraft.init.Items;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ContainerBrewingStand;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.inventory.ContainerFurnace;
import net.minecraft.item.*;
import net.minecraft.util.MathHelper;

/**
 * ChestStealer（箱子小偷，移植自 OpenXylitol）。
 *
 * <p>打开箱子/熔炉/酿造台后按随机化延迟快速搬空：
 * <ul>
 *   <li>箱子只拿"有用的东西"（好剑/好甲/食物/弓箭/药水/方块/珍珠），PickTrash 开着就全拿；</li>
 *   <li>熔炉/酿造台直接搬空；</li>
 *   <li>搬空后自动关界面（统一由 {@link #updateProgress()} 的 remaining==0 触发，不再依赖各分支空检测）；</li>
 *   <li>Island UI（默认开）：箱子不弹原版 GUI，箱内物品网格画进灵动岛面板，搬运格有反馈动画（移植自 Samsara）；</li>
 *   <li>Silent 开着时不弹 GUI（ScreenEvent 拦掉），屏幕顶部画进度条（熔炉 / 酿造台仍走此模式）。</li>
 * </ul>
 */
public class ChestStealer extends Module {

    public static final ChestStealer INSTANCE = new ChestStealer();

    public final Switch postValue     = new Switch("Post", "", false);
    public final Switch chest         = new Switch("Chest", "", true);
    public final Switch furnace       = new Switch("Furnace", "", true);
    public final Switch brewingStand  = new Switch("BrewingStand", "", true);
    public final Switch trash         = new Switch("PickTrash", "", true);
    /** 静默模式：不弹容器 GUI，直接在后台搬，屏幕顶部显示进度条。 */
    public final Switch silent        = new Switch("Silent", "", false);
    /** 岛屿界面：不弹原版箱子 GUI，把箱内物品网格画进灵动岛面板（移植自 Samsara）。 */
    public final Switch island        = new Switch("Island UI", "", true);

    /** 基础拿取延迟 ms，实际按 0.75~1.25 随机浮动。参数：label, default, min, max, increment */
    public final Slider delay = new Slider("StealDelay", 10f, 0f, 1000f, 1f);

    public static final TimerUtil timer = new TimerUtil();

    private static final java.util.Random RNG = new java.util.Random();

    private int nextDelay = 100;

    // ---- 进度条状态（每次开新容器快照一次总数，随后按剩余量刷新）----
    private int stealWindowId = -1;
    private int stealTotal;
    private int stealRemaining;
    private boolean stealing;

    private ChestStealer() {
        super("ChestStealer", Category.PLAYER);
        initialize();
    }

    // ============================================================
    //  Silent：服务端开容器 GUI 时直接拦掉
    // ============================================================

    @Event
    public void onScreen(ScreenEvent event) {
        // 岛屿模式只接管箱子：把 GuiChest 拦掉，箱内物品改画进灵动岛面板。
        if (island.getValue() && chest.getValue() && event.getGuiScreen() instanceof GuiChest) {
            event.setCancelled(true);
            return;
        }
        // 静默模式仍接管全部受管容器（熔炉 / 酿造台走进度条面板）。
        if (!silent.getValue()) return;
        if (event.getGuiScreen() instanceof GuiChest && chest.getValue()
                || event.getGuiScreen() instanceof GuiFurnace && furnace.getValue()
                || event.getGuiScreen() instanceof GuiBrewingStand && brewingStand.getValue()) {
            event.setCancelled(true);
        }
    }

    // ============================================================
    //  主逻辑
    // ============================================================

    @Event
    public void onMotion(MotionEvent event) {
        boolean phase = event.getState() == EventState.POST;
        if (phase != postValue.getValue()) return;

        if (mc.thePlayer == null) return;
        if (mc.thePlayer.openContainer == null) return;

        // ★ 先刷新进度：剩余为 0 时在这里关箱并复位 stealing。
        //   关箱后 openContainer 变成 inventoryContainer，下面 instanceof 全部不匹配，
        //   同一 tick 不会误 click。
        updateProgress();

        if (InvCleaner.isInventoryFull()) {
            InvCleaner.INSTANCE.handleInventoryFull();
            return;
        }

        if (mc.thePlayer.openContainer instanceof ContainerFurnace && furnace.getValue()) {
            ContainerFurnace container = (ContainerFurnace) mc.thePlayer.openContainer;
            // 熔炉自身槽位 0=输入 1=燃料 2=输出
            for (int i = 0; i < 3; ++i) {
                if (container.getSlot(i).getStack() != null && timer.delay(nextDelay)) {
                    mc.playerController.windowClick(container.windowId, i, 0, 1, mc.thePlayer);
                    nextDelay = (int) (delay.getValue() * MathHelper.getRandomDoubleInRange(RNG, 0.75, 1.25));
                    timer.reset();
                }
            }
        }

        if (mc.thePlayer.openContainer instanceof ContainerBrewingStand && brewingStand.getValue()) {
            ContainerBrewingStand container = (ContainerBrewingStand) mc.thePlayer.openContainer;
            // 酿造台自身槽位 0..2=药水瓶 3=原料
            for (int i = 0; i < 4; ++i) {
                if (container.getSlot(i).getStack() != null && timer.delay(nextDelay)) {
                    mc.playerController.windowClick(container.windowId, i, 0, 1, mc.thePlayer);
                    nextDelay = (int) (delay.getValue() * MathHelper.getRandomDoubleInRange(RNG, 0.75, 1.25));
                    timer.reset();
                }
            }
        }

        if (mc.thePlayer.openContainer instanceof ContainerChest && chest.getValue()) {
            ContainerChest container = (ContainerChest) mc.thePlayer.openContainer;
            for (int i = 0; i < container.getLowerChestInventory().getSizeInventory(); ++i) {
                ItemStack before = container.getLowerChestInventory().getStackInSlot(i);
                if (before != null
                        && timer.delay(nextDelay)
                        && (isItemUseful(container, i) || trash.getValue())) {
                    int beforeCount = before.stackSize;
                    mc.playerController.windowClick(container.windowId, i, 0, 1, mc.thePlayer);
                    ItemStack after = container.getLowerChestInventory().getStackInSlot(i);
                    int afterCount = after == null ? 0 : after.stackSize;
                    // 岛屿反馈：只有真正搬走（数量减少）才闪烁，失败不闪。
                    if (islandEnabled()) {
                        ChestIslandPanel.instance().animation().transferred(
                                i, beforeCount, afterCount, nowMs());
                    }
                    nextDelay = (int) (delay.getValue() * MathHelper.getRandomDoubleInRange(RNG, 0.75, 1.25));
                    timer.reset();
                }
            }
        }
    }

    private static long nowMs() {
        return System.nanoTime() / 1_000_000L;
    }

    /** 岛屿界面是否处于激活状态：模块开着 + Island 开关 + 箱子开关。 */
    private boolean islandEnabled() {
        return island.getValue() && chest.getValue();
    }

    // ============================================================
    //  进度 / 自动关箱
    // ============================================================

    /**
     * 刷新进度：开新窗口时快照总数，之后每 tick 用剩余量校正（总数只增不减）。
     * 剩余为 0 且当前是受管容器 → 立即关箱并复位。
     */
    private void updateProgress() {
        int remaining = remainingStealable();
        if (remaining < 0) {
            // 不是受管容器（或对应开关关闭），清状态，不关箱
            if (stealing) DynamicIslandManager.remove(DynamicIslandState.STEALER_KEY);
            stealing = false;
            stealWindowId = -1;
            stealTotal = 0;
            stealRemaining = 0;
            ChestIslandPanel.setActiveView(null);
            ChestIslandPanel.instance().animation().clear();
            return;
        }

        int windowId = mc.thePlayer.openContainer.windowId;
        if (!stealing || windowId != stealWindowId) {
            stealWindowId = windowId;
            stealTotal = Math.max(1, remaining);
            stealing = true;
        } else if (remaining > stealTotal) {
            stealTotal = remaining;
        }
        stealRemaining = remaining;

        // ★ 搬完：立即关箱并复位
        if (remaining == 0 && stealing) {
            closeAndReset();
        }
    }

    private void closeAndReset() {
        stealing = false;
        stealWindowId = -1;
        stealTotal = 0;
        stealRemaining = 0;
        DynamicIslandManager.remove(DynamicIslandState.STEALER_KEY);
        ChestIslandPanel.setActiveView(null);
        ChestIslandPanel.instance().animation().clear();
        if (mc.thePlayer != null && mc.thePlayer.openContainer != null
                && mc.thePlayer.openContainer != mc.thePlayer.inventoryContainer) {
            mc.thePlayer.closeScreen();
        }
    }

    /** 当前容器里还剩多少个要拿的格子；没有正在处理的容器返回 -1。 */
    private int remainingStealable() {
        Container open = mc.thePlayer.openContainer;
        if (open instanceof ContainerChest && chest.getValue()) {
            ContainerChest c = (ContainerChest) open;
            int n = 0;
            for (int i = 0; i < c.getLowerChestInventory().getSizeInventory(); ++i) {
                if (c.getLowerChestInventory().getStackInSlot(i) != null
                        && (isItemUseful(c, i) || trash.getValue())) {
                    n++;
                }
            }
            return n;
        }
        if (open instanceof ContainerFurnace && furnace.getValue()) {
            ContainerFurnace c = (ContainerFurnace) open;
            int n = 0;
            for (int i = 0; i < 3; ++i) {
                if (c.getSlot(i).getStack() != null) n++;
            }
            return n;
        }
        if (open instanceof ContainerBrewingStand && brewingStand.getValue()) {
            ContainerBrewingStand c = (ContainerBrewingStand) open;
            int n = 0;
            for (int i = 0; i < 4; ++i) {
                if (c.getSlot(i).getStack() != null) n++;
            }
            return n;
        }
        return -1;
    }

    // ============================================================
    //  HUD 进度条
    // ============================================================

    /**
     * 每帧采样：岛屿模式下把箱内物品网格写进 activeView（Manager 在 LOWEST 优先级读取绘制）；
     * 否则退回旧的百分比进度条面板。
     */
    @Event(Priority.HIGH)
    public void onRender(Render2DEvent e) {
        if (!stealing || stealTotal <= 0) {
            ChestIslandPanel.setActiveView(null);
            return;
        }

        // Samsara 风格岛屿界面：只对箱子生效。
        if (islandEnabled() && mc.thePlayer != null
                && mc.thePlayer.openContainer instanceof ContainerChest) {
            net.minecraft.inventory.IInventory inv = ChestIslandPanel.chestInventory(mc.thePlayer.openContainer);
            ChestIslandPanel.IslandView view = ChestIslandPanel.instance().sample(inv, false, nowMs());
            ChestIslandPanel.setActiveView(view);
            return;
        }

        // 非岛屿（或熔炉/酿造台）：旧的百分比进度条。
        ChestIslandPanel.setActiveView(null);
        float progress = 1f - (stealRemaining / (float) stealTotal);
        if (progress < 0f) progress = 0f;
        if (progress > 1f) progress = 1f;

        String detail = (int) (progress * 100f) + "% looted";
        DynamicIslandManager.postStealer(detail, progress);
    }

    // ============================================================
    //  生命周期
    // ============================================================

    @Override
    protected void onDisable() {
        // 静默模式下容器是"看不见"开着的，关模块时必须把它关掉
        closeAndReset();
    }

    // ============================================================
    //  物品判定
    // ============================================================

    /** 箱内第 i 格是否值得拿（好剑/好甲/食物/弓箭/好药水/方块/珍珠）。 */
    private boolean isItemUseful(ContainerChest c, int i) {
        ItemStack itemStack = c.getLowerChestInventory().getStackInSlot(i);
        Item item = itemStack.getItem();

        if (item instanceof ItemAxe || item instanceof ItemPickaxe) return true;
        if (item instanceof ItemFood) return true;
        if (item instanceof ItemBow || item == Items.arrow) return true;
        if (item instanceof ItemPotion && !ItemUtils.isPotionNegative(itemStack)) return true;
        if (item instanceof ItemSword && ItemUtils.isBestSword(c, itemStack)) return true;
        if (item instanceof ItemArmor && ItemUtils.isBestArmor(c, itemStack)) return true;
        if (item instanceof ItemBlock) return true;

        return item instanceof ItemEnderPearl;
    }
}