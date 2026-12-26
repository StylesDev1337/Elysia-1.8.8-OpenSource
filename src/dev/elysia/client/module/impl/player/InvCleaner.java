package dev.elysia.client.module.impl.player;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.EventState;
import dev.elysia.client.event.PacketType;
import dev.elysia.client.event.events.MotionEvent;
import dev.elysia.client.event.events.PacketEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.impl.combat.KillAura;
import dev.elysia.client.module.impl.movement.Scaffold;
import dev.elysia.client.module.setting.Dropdown;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.util.client.TimerUtil;
import dev.elysia.client.util.player.ChatUtil;
import dev.elysia.client.util.player.InventoryUtil;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.Slot;
import net.minecraft.item.*;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C0DPacketCloseWindow;
import net.minecraft.network.play.client.C0EPacketClickWindow;
import net.minecraft.network.play.client.C16PacketClientStatus;
import net.minecraft.network.play.server.S2DPacketOpenWindow;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import static dev.elysia.client.util.player.InventoryUtil.*;

/**
 * InvManager（背包整理，移植自 OpenXylitol InvCleaner）。
 */
public class InvCleaner extends Module {

    public static final InvCleaner INSTANCE = new InvCleaner();

    public final Dropdown mode = new Dropdown("Mode", "Spoof", "Spoof", "OpenInv", "Silent");

    public final Slider delay      = new Slider("Delay",       0f, 300f, 10f, "", 5f);
    public final Slider armorDelay = new Slider("Armor Delay",  0f, 300f, 10f, "", 20f);

    public final Slider slotWeapon = new Slider("Weapon Slot", 1f, 9f, 1f, "", 1f);
    public final Slider slotPick   = new Slider("Pickaxe Slot", 1f, 9f, 1f, "", 2f);
    public final Slider slotAxe    = new Slider("Axe Slot",    1f, 9f, 1f, "", 3f);
    public final Slider slotGapple = new Slider("Gapple Slot",  1f, 9f, 1f, "", 4f);
    public final Slider slotShovel = new Slider("Shovel Slot",  1f, 9f, 1f, "", 5f);
    public final Slider slotBow    = new Slider("Bow Slot",    1f, 9f, 1f, "", 6f);
    public final Slider slotBlock  = new Slider("Block Slot",  1f, 9f, 1f, "", 7f);
    public final Slider slotPearl  = new Slider("Pearl Slot",  1f, 9f, 1f, "", 8f);

    /** 服务器小道具（菜单/商城物品等）不能扔。 */
    public final String[] serverItems = {
            "选择游戏", "加入游戏", "职业选择菜单", "离开对局", "再来一局",
            "selector", "tracking compass", "(right click)", "tienda ", "perfil",
            "salir", "shop", "collectibles", "game", "profil", "lobby", "show all",
            "hub", "friends only", "cofre", "(click", "teleport", "play", "exit",
            "hide all", "jeux", "gadget", " (activ", "emote", "amis", "bountique",
            "choisir", "choose ", "kit", "职业"};

    private final int[] bestArmorPieces = new int[4];
    private final List<Integer> trash = new ArrayList<>();
    private final int[] bestToolSlots = new int[3];
    private int bestSwordSlot;
    private int bestPearlSlot;
    private int bestBowSlot;
    private int bestGappleSlot;
    private int bestGappleCount;

    /** 投掷物（鸡蛋/雪球）固定第 9 格（槽位 44）。 */
    private int bestThrowableSlot = -1;
    private static final int THROWABLE_SLOT = 44;

    // 排序类别（也决定槽位冲突时的优先级）
    private static final int CAT_THROWABLE = 0;
    private static final int CAT_SWORD = 1;
    private static final int CAT_BOW = 2;
    private static final int CAT_GAPPLE = 3;
    private static final int CAT_PICK = 4;
    private static final int CAT_AXE = 5;
    private static final int CAT_SHOVEL = 6;
    private static final int CAT_BLOCK = 7;
    private static final int CAT_PEARL = 8;
    private static final int CAT_COUNT = 9;
    /** 每 tick 解析后的目标快捷栏槽位（36..44），-1 表示该类别本次不排序（无物品或槽位冲突）。 */
    private final int[] targetSlots = new int[CAT_COUNT];

    /** 防止满包提示每 tick 刷屏。 */
    private boolean fullNotified;

    private boolean serverOpen;
    private int ticksSinceLastClick;
    private boolean nextTickCloseInventory;
    private final TimerUtil timer = new TimerUtil();

    private InvCleaner() {
        super("InvManager", Category.PLAYER);
        initialize();
    }

    @Event
    public void onPacket(PacketEvent event) {
        final Packet<?> packet = event.getPacket();

        if (event.getType() == PacketType.RECEIVE) {
            if (packet instanceof S2DPacketOpenWindow) {
                this.serverOpen = false;
            }
            return;
        }

        if (packet instanceof C16PacketClientStatus) {
            final C16PacketClientStatus clientStatus = (C16PacketClientStatus) packet;
            if (clientStatus.getStatus() == C16PacketClientStatus.EnumState.OPEN_INVENTORY_ACHIEVEMENT) {
                this.serverOpen = true;
            }
        } else if (packet instanceof C0DPacketCloseWindow) {
            final C0DPacketCloseWindow packetCloseWindow = (C0DPacketCloseWindow) packet;
            if (packetCloseWindow.getWindowId() == mc.thePlayer.inventoryContainer.windowId) {
                this.serverOpen = false;
            }
        } else if (packet instanceof C0EPacketClickWindow && !mc.thePlayer.isUsingItem()) {
            this.ticksSinceLastClick = 0;
        }
    }

    private boolean dropItem(final List<Integer> listOfSlots) {
        if (!listOfSlots.isEmpty()) {
            int slot = listOfSlots.remove(0);
            windowClick(mc, slot, 1, InventoryUtil.ClickType.DROP_ITEM);
            return true;
        }
        return false;
    }

    @Event
    public void onMotion(MotionEvent event) {
        if (event.getState() != EventState.PRE) return;

        if (!mc.thePlayer.isOnLadder() && !mc.thePlayer.isUsingItem()
                && !isWaitingMatch()
                && (mc.currentScreen == null || mc.currentScreen instanceof GuiChat
                || mc.currentScreen instanceof GuiInventory || mc.currentScreen instanceof GuiIngameMenu)
                && mc.thePlayer.openContainer == mc.thePlayer.inventoryContainer
                && KillAura.INSTANCE.target == null && !Scaffold.INSTANCE.isEnabled()) {

            this.ticksSinceLastClick++;

            if (this.ticksSinceLastClick < Math.floor(this.delay.getValue().floatValue() / 50)) return;

            final String modeName = this.mode.getMode();
            final boolean spoofMode = "Spoof".equals(modeName);
            final boolean openInvMode = "OpenInv".equals(modeName);

            if (openInvMode != (mc.currentScreen instanceof GuiInventory)) {
                return;
            }

            this.clear();

            // 每个分类先算出「唯一」的最佳槽位：并列同分时只保留一个（优先身上穿的 / 快捷栏 / 最小槽位），
            // 其余同分副本一律当垃圾清掉——旧实现把所有并列最高分都判为「最好」，
            // 多出来的同阶盔甲和剑既不会被选中也不会进 trash，永远堆在背包里。
            final int bestSword = InventoryUtil.findBestSwordSlot(mc.thePlayer);
            final int bestBow = InventoryUtil.findBestBowSlot(mc.thePlayer);
            final int[] bestArmor = new int[4];
            for (int t = 0; t < bestArmor.length; t++) {
                bestArmor[t] = InventoryUtil.findBestArmorSlot(mc.thePlayer, t);
            }
            final int[] bestTool = new int[3];
            for (int t = 0; t < bestTool.length; t++) {
                bestTool[t] = InventoryUtil.findBestToolSlot(mc.thePlayer, t);
            }

            for (int slot = INCLUDE_ARMOR_BEGIN; slot < END; slot++) {
                final ItemStack stack = mc.thePlayer.inventoryContainer.getSlot(slot).getStack();
                if (stack == null) continue;

                // ★ 床不参与整理（不移动、不丢弃）
                if (stack.getItem() instanceof ItemBed) {
                    continue;
                }

                if (isThrowable(stack)) {
                    // ★ 投掷物统一排到第 9 格；固定取最小槽位保证每次扫描结果稳定
                    if (this.bestThrowableSlot == -1) this.bestThrowableSlot = slot;
                } else if (stack.getItem() instanceof ItemSword) {
                    if (slot == bestSword) {
                        this.bestSwordSlot = slot;
                    } else if (!isProtected(stack)) {
                        this.trash.add(slot);   // 重复 / 更差的剑
                    }
                } else if (stack.getItem() instanceof ItemArmor) {
                    final ItemArmor armor = (ItemArmor) stack.getItem();
                    if (armor.armorType >= 0 && armor.armorType < bestArmor.length
                            && slot == bestArmor[armor.armorType]) {
                        this.bestArmorPieces[armor.armorType] = slot;
                    } else if (!isProtected(stack)) {
                        this.trash.add(slot);   // 重复 / 更差的盔甲
                    }
                } else if (stack.getItem() instanceof ItemTool) {
                    final int toolType = InventoryUtil.getToolType(stack);
                    if (toolType >= 0 && toolType < bestTool.length && slot == bestTool[toolType]) {
                        this.bestToolSlots[toolType] = slot;
                    } else if (!isProtected(stack)) {
                        this.trash.add(slot);   // 重复 / 更差的工具（含镐/斧/锹）
                    }
                } else if (stack.getItem() instanceof ItemBow) {
                    if (slot == bestBow) {
                        this.bestBowSlot = slot;
                    } else if (!isProtected(stack)) {
                        this.trash.add(slot);   // 重复 / 更差的弓
                    }
                } else if (stack.getItem() instanceof ItemAppleGold) {
                    // 选数量最多的一叠；数量相同时取最小槽位，避免等量金苹果每 tick 被来回交换
                    if (this.bestGappleSlot == -1 || stack.stackSize > this.bestGappleCount) {
                        this.bestGappleSlot = slot;
                        this.bestGappleCount = stack.stackSize;
                    }
                } else if (stack.getItem() instanceof ItemEnderPearl) {
                    // 固定取最小槽位，避免多叠珍珠时目标槽位来回换
                    if (this.bestPearlSlot == -1) this.bestPearlSlot = slot;
                } else if (!this.trash.contains(slot) && !isValidStack(stack)) {
                    if (isProtected(stack)) continue;
                    this.trash.add(slot);
                }
            }

            this.resolveTargets();

            final boolean busy = !this.trash.isEmpty() || this.equipArmor(false) || this.sortItems(false);

            if (!busy) {
                // ★ 背包满且已无可整理项：关 spoof/容器并提示一次（有垃圾时先丢完再判断）。
                //   handleInventoryFull 内部会 closeAndReset，重复调用也只提示一次。
                if (isInventoryFull()) {
                    this.handleInventoryFull();
                    return;
                }
                this.fullNotified = false;
                if (this.nextTickCloseInventory) {
                    if (spoofMode) this.close();
                    this.nextTickCloseInventory = false;
                } else {
                    this.nextTickCloseInventory = true;
                }
                return;
            }

            final boolean justOpened = spoofMode && !this.serverOpen;
            if (spoofMode) this.open();

            if (this.nextTickCloseInventory)
                this.nextTickCloseInventory = false;

            if (justOpened) return;

            if (this.timer.hasTimeElapsed((double) this.armorDelay.getValue().floatValue()) && this.equipArmor(true))
                return;
            if (this.dropItem(this.trash)) return;
            this.sortItems(true);
        }
    }

    /** 服务器小道具（菜单/商城物品，按名字匹配）与玩家头颅：永远不当垃圾丢弃。 */
    private boolean isProtected(ItemStack stack) {
        if (stack == null) return true;
        if (stack.getItem() instanceof ItemSkull) return true;
        final String name = stack.getDisplayName();
        return name != null && Arrays.stream(serverItems).anyMatch(name::contains);
    }

    /** 是否是投掷物（鸡蛋 / 雪球）。 */
    private static boolean isThrowable(ItemStack stack) {
        return stack != null && (stack.getItem() instanceof ItemEgg || stack.getItem() instanceof ItemSnowball);
    }

    private static int hotbarTarget(Slider slider) {
        int idx = slider.getValue().intValue();
        if (idx < 1) idx = 1;
        if (idx > 9) idx = 9;
        return idx + 35;
    }

    private boolean categoryActive(int cat) {
        switch (cat) {
            case CAT_THROWABLE: return bestThrowableSlot != -1;
            case CAT_SWORD:     return bestSwordSlot != -1;
            case CAT_BOW:       return bestBowSlot != -1;
            case CAT_GAPPLE:    return bestGappleSlot != -1;
            case CAT_PICK:
            case CAT_AXE:
            case CAT_SHOVEL:    return bestToolSlots[cat - CAT_PICK] != -1;
            case CAT_BLOCK:     return getMostBlocks() != -1;
            case CAT_PEARL:     return bestPearlSlot != -1;
            default:            return false;
        }
    }

    /**
     * 解析每个类别的目标槽位。
     * 多个类别被配置成同一个快捷栏槽位时按固定优先级只让优先级高的占用，
     * 其余类别本次直接跳过——否则两个物品会互相把对方挤出目标槽，每 tick 无限对调。
     */
    private void resolveTargets() {
        Arrays.fill(targetSlots, -1);
        final int[] desired = {
                THROWABLE_SLOT,
                hotbarTarget(slotWeapon),
                hotbarTarget(slotBow),
                hotbarTarget(slotGapple),
                hotbarTarget(slotPick),
                hotbarTarget(slotAxe),
                hotbarTarget(slotShovel),
                hotbarTarget(slotBlock),
                hotbarTarget(slotPearl)
        };
        final boolean[] claimed = new boolean[END];
        for (int cat = 0; cat < CAT_COUNT; cat++) {
            if (!categoryActive(cat)) continue;
            int target = desired[cat];
            if (target < ONLY_HOT_BAR_BEGIN || target >= END || claimed[target]) continue;
            claimed[target] = true;
            targetSlots[cat] = target;
        }
    }

    private ItemStack getStackAt(int slot) {
        return mc.thePlayer.inventoryContainer.getSlot(slot).getStack();
    }

    /**
     * 真正的排序动作。每个分支在动手前先检查目标槽位：
     * 只要目标槽里已经是同类别且品质不低于候选的物品就直接算完成，
     * 避免两个等值物品（同数量金苹果、同等级工具、多叠珍珠等）每 tick 来回交换导致卡住。
     */
    private boolean sortItems(final boolean moveItems) {
        // ★ 投掷物 → 第 9 格（槽位 44）
        int target = targetSlots[CAT_THROWABLE];
        if (this.bestThrowableSlot != -1 && target != -1 && this.bestThrowableSlot != target) {
            ItemStack targetStack = getStackAt(target);
            if (!isThrowable(targetStack)) {
                if (moveItems) {
                    windowClick(mc, this.bestThrowableSlot, target - 36, ClickType.SWAP_WITH_HOT_BAR_SLOT);
                    this.bestThrowableSlot = target;
                }
                return true;
            }
        }

        target = targetSlots[CAT_SWORD];
        if (this.bestSwordSlot != -1 && target != -1 && this.bestSwordSlot != target) {
            ItemStack src = getStackAt(this.bestSwordSlot);
            ItemStack targetStack = getStackAt(target);
            boolean satisfied = src != null && targetStack != null
                    && targetStack.getItem() instanceof ItemSword
                    && InventoryUtil.getSwordScore(targetStack) >= InventoryUtil.getSwordScore(src);
            if (!satisfied) {
                if (moveItems) {
                    this.putItemInSlot(target, this.bestSwordSlot);
                    this.bestSwordSlot = target;
                }
                return true;
            }
        }

        target = targetSlots[CAT_BOW];
        if (this.bestBowSlot != -1 && target != -1 && this.bestBowSlot != target) {
            ItemStack src = getStackAt(this.bestBowSlot);
            ItemStack targetStack = getStackAt(target);
            boolean satisfied = src != null && targetStack != null
                    && targetStack.getItem() instanceof ItemBow
                    && InventoryUtil.getBowDamage(targetStack) >= InventoryUtil.getBowDamage(src);
            if (!satisfied) {
                if (moveItems) {
                    this.putItemInSlot(target, this.bestBowSlot);
                    this.bestBowSlot = target;
                }
                return true;
            }
        }

        target = targetSlots[CAT_GAPPLE];
        if (this.bestGappleSlot != -1 && target != -1 && this.bestGappleSlot != target) {
            ItemStack src = getStackAt(this.bestGappleSlot);
            ItemStack targetStack = getStackAt(target);
            boolean satisfied = src != null && targetStack != null
                    && targetStack.getItem() instanceof ItemAppleGold
                    && targetStack.stackSize >= src.stackSize;
            if (!satisfied) {
                if (moveItems) {
                    this.putItemInSlot(target, this.bestGappleSlot);
                    this.bestGappleSlot = target;
                }
                return true;
            }
        }

        for (int type = 0; type < bestToolSlots.length; type++) {
            int toolSlot = this.bestToolSlots[type];
            target = targetSlots[CAT_PICK + type];
            if (toolSlot == -1 || target == -1 || toolSlot == target) continue;
            ItemStack src = getStackAt(toolSlot);
            if (src == null || !(src.getItem() instanceof ItemTool)) continue;
            if (InventoryUtil.getToolType(src) != type) continue;
            ItemStack targetStack = getStackAt(target);
            boolean satisfied = targetStack != null && targetStack.getItem() instanceof ItemTool
                    && InventoryUtil.getToolType(targetStack) == type
                    && InventoryUtil.getToolEfficiency(targetStack) >= InventoryUtil.getToolEfficiency(src);
            if (!satisfied) {
                if (moveItems) {
                    windowClick(mc, toolSlot, target - 36, ClickType.SWAP_WITH_HOT_BAR_SLOT);
                    this.bestToolSlots[type] = target;
                }
                return true;
            }
        }

        target = targetSlots[CAT_BLOCK];
        int mostBlocksSlot = getMostBlocks();
        if (target != -1 && mostBlocksSlot != -1 && mostBlocksSlot != target) {
            ItemStack src = getStackAt(mostBlocksSlot);
            ItemStack targetStack = getStackAt(target);
            boolean satisfied = src != null && targetStack != null
                    && targetStack.getItem() instanceof ItemBlock
                    && targetStack.stackSize >= src.stackSize
                    && Arrays.stream(serverItems).noneMatch(targetStack.getDisplayName().toLowerCase()::contains);
            if (!satisfied) {
                if (moveItems) {
                    this.putItemInSlot(target, mostBlocksSlot);
                }
                return true;
            }
        }

        target = targetSlots[CAT_PEARL];
        if (this.bestPearlSlot != -1 && target != -1 && this.bestPearlSlot != target) {
            ItemStack targetStack = getStackAt(target);
            if (!(targetStack != null && targetStack.getItem() instanceof ItemEnderPearl)) {
                if (moveItems) {
                    this.putItemInSlot(target, this.bestPearlSlot);
                    this.bestPearlSlot = target;
                }
                return true;
            }
        }
        return false;
    }

    /** 关闭当前容器 + 复位状态。 */
    private void closeAndReset() {
        this.close();
        this.clear();
        this.nextTickCloseInventory = false;
        if (mc.thePlayer != null && mc.thePlayer.openContainer != null
                && mc.thePlayer.openContainer != mc.thePlayer.inventoryContainer) {
            mc.thePlayer.closeScreen();
        }
    }

    public int getMostBlocks() {
        int stack = 0;
        int biggestSlot = -1;
        for (int i = 9; i < 45; i++) {
            Slot slot = mc.thePlayer.inventoryContainer.getSlot(i);
            ItemStack is = slot.getStack();
            if (is != null && is.getItem() instanceof ItemBlock && is.stackSize > stack
                    && Arrays.stream(serverItems).noneMatch(is.getDisplayName().toLowerCase()::contains)) {
                stack = is.stackSize;
                biggestSlot = i;
            }
        }
        return biggestSlot;
    }

    private boolean equipArmor(boolean moveItems) {
        for (int i = 0; i < this.bestArmorPieces.length; i++) {
            final int piece = this.bestArmorPieces[i];
            if (piece != -1) {
                int armorPieceSlot = i + 5;
                final ItemStack stack = mc.thePlayer.inventoryContainer.getSlot(armorPieceSlot).getStack();
                if (stack != null)
                    continue;

                if (moveItems) {
                    windowClick(mc, piece, 0, ClickType.SHIFT_CLICK);
                }
                timer.reset();
                return true;
            }
        }
        return false;
    }

    private void putItemInSlot(final int slot, final int slotIn) {
        windowClick(mc, slotIn, slot - 36, ClickType.SWAP_WITH_HOT_BAR_SLOT);
    }

    private void putToolsInSlot(final int tool, final int[] toolSlots) {
        final int toolSlot = toolSlots[tool];
        windowClick(mc, this.bestToolSlots[tool], toolSlot - 36, ClickType.SWAP_WITH_HOT_BAR_SLOT);
        this.bestToolSlots[tool] = toolSlot;
    }

    private static boolean isValidStack(final ItemStack stack) {
        // ★ 投掷物保留，不被当垃圾
        if (stack.getItem() instanceof ItemEgg || stack.getItem() instanceof ItemSnowball) {
            return true;
        }
        // ★ 床不参与整理
        if (stack.getItem() instanceof ItemBed) {
            return true;
        }

        // ★ 岩浆桶是垃圾，直接扔
        if (stack.getItem() == Items.lava_bucket) {
            return false;
        }

        if (stack.getItem() == Items.bucket) {
            return true;
        }

        if (stack.getItem() instanceof ItemBlock && InventoryUtil.isStackValidToPlace(stack)) {
            return true;
        } else if (stack.getItem() instanceof ItemPotion && InventoryUtil.isBuffPotion(stack)) {
            return true;
        } else if (stack.getItem() instanceof ItemFood && InventoryUtil.isGoodFood(stack)) {
            return true;
        } else {
            return InventoryUtil.isGoodItem(stack);
        }
    }

    @Override
    protected void onEnable() {
        this.ticksSinceLastClick = 0;
        this.serverOpen = false;
        this.fullNotified = false;
    }

    @Override
    protected void onDisable() {
        this.close();
        this.clear();
    }

    private void open() {
        if (!this.serverOpen) {
            mc.thePlayer.sendQueue.addToSendQueue(
                    new C16PacketClientStatus(C16PacketClientStatus.EnumState.OPEN_INVENTORY_ACHIEVEMENT));
            this.serverOpen = true;
        }
    }

    private void close() {
        if (this.serverOpen) {
            mc.thePlayer.sendQueue.addToSendQueue(
                    new C0DPacketCloseWindow(mc.thePlayer.inventoryContainer.windowId));
            this.serverOpen = false;
        }
    }

    private void clear() {
        this.trash.clear();
        this.bestBowSlot = -1;
        this.bestSwordSlot = -1;
        this.bestPearlSlot = -1;
        this.bestThrowableSlot = -1;
        this.bestGappleSlot = -1;
        this.bestGappleCount = 0;
        Arrays.fill(this.bestArmorPieces, -1);
        Arrays.fill(this.bestToolSlots, -1);
        Arrays.fill(this.targetSlots, -1);
    }

    // ============================================================
    //  背包满检测（ChestStealer 可调用）
    // ============================================================

    /** 玩家背包是否已满（主背包 + 快捷栏无空槽）。 */
    public static boolean isInventoryFull() {
        if (mc.thePlayer == null) return false;
        for (int i = 9; i < 45; i++) {
            Slot slot = mc.thePlayer.inventoryContainer.getSlot(i);
            if (!slot.getHasStack()) return false;
        }
        return true;
    }

    /**
     * 背包满时统一处理：关容器 + 提示（只提示一次，防刷屏）。
     * <p>无论是否已提示过都会尝试关闭——ChestStealer 与 InvManager 可能先后调用，
     * 只关第一次的话后调用方那边的 spoof/容器会一直开着。
     */
    public void handleInventoryFull() {
        final boolean first = !this.fullNotified;
        this.fullNotified = true;
        this.closeAndReset();
        if (first) {
            ChatUtil.chat("§cYour inventory is full...");
        }
    }

    /**
     * 检测计分板是否处于“等待/匹配中”状态：
     * 含“开始” 且 含“玩家” 且 不含“下一事件” → 返回 true，此时不整理。
     */
    private static boolean isWaitingMatch() {
        if (mc.theWorld == null || mc.thePlayer == null) return false;
        net.minecraft.scoreboard.Scoreboard sb = mc.theWorld.getScoreboard();
        if (sb == null) return false;
        net.minecraft.scoreboard.ScoreObjective obj = sb.getObjectiveInDisplaySlot(1);
        if (obj == null) return false;

        boolean hasStart = false;
        boolean hasPlayer = false;
        boolean hasNextEvent = false;

        java.util.Collection<net.minecraft.scoreboard.Score> scores = sb.getSortedScores(obj);
        for (net.minecraft.scoreboard.Score score : scores) {
            String playerName = score.getPlayerName();
            if (playerName == null) continue;

            // 1.8.8 里计分板行显示文本要从 Team 取 prefix + name + suffix（如果有）
            String line = getScoreboardLine(sb, score);

            if (line.contains("开始")) hasStart = true;
            if (line.contains("玩家")) hasPlayer = true;
            if (line.contains("下一事件")) hasNextEvent = true;
        }
        return hasStart && hasPlayer && !hasNextEvent;
    }

    private static String getScoreboardLine(net.minecraft.scoreboard.Scoreboard sb, net.minecraft.scoreboard.Score score) {
        StringBuilder sbLine = new StringBuilder();
        net.minecraft.scoreboard.Team team = sb.getPlayersTeam(score.getPlayerName());
        if (team != null) {
            sbLine.append(team.formatString(score.getPlayerName()));
        } else {
            sbLine.append(score.getPlayerName());
        }
        return sbLine.toString();
    }
}