package dev.elysia.client.module.impl.player;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.EventState;
import dev.elysia.client.event.Priority;
import dev.elysia.client.event.PacketType;
import dev.elysia.client.event.events.MotionEvent;
import dev.elysia.client.event.events.PacketEvent;
import dev.elysia.client.event.events.Render2DEvent;
import dev.elysia.client.gui.island.DynamicIslandManager;
import dev.elysia.client.gui.island.DynamicIslandState;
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
    private final List<Integer> gappleStackSlots = new ArrayList<>();
    private int bestSwordSlot;
    private int bestPearlSlot;
    private int bestBowSlot;

    /** 投掷物（鸡蛋/雪球）固定第 9 格（槽位 44）。 */
    private int bestThrowableSlot = -1;
    private static final int THROWABLE_SLOT = 44;

    /** 防止满包提示每 tick 刷屏。 */
    private boolean fullNotified;

    private boolean serverOpen;
    private int ticksSinceLastClick;
    private boolean nextTickCloseInventory;
    private final TimerUtil timer = new TimerUtil();

    private boolean cleaning;
    private int workTotal;
    private int workRemaining;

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
                if (this.cleaning) DynamicIslandManager.remove(DynamicIslandState.CLEANER_KEY);
                this.cleaning = false;
                return;
            }

            this.clear();

            for (int slot = INCLUDE_ARMOR_BEGIN; slot < END; slot++) {
                final ItemStack stack = mc.thePlayer.inventoryContainer.getSlot(slot).getStack();

                if (stack != null) {
                    // ★ 床不参与整理（不移动、不丢弃）
                    if (stack.getItem() instanceof ItemBed) {
                        continue;
                    }

                    if (isThrowable(stack)) {
                        // ★ 投掷物记录最佳槽位（优先已有/数量多的），统一排到第 9 格
                        this.bestThrowableSlot = slot;
                    } else if (stack.getItem() instanceof ItemSword && InventoryUtil.isBestSword(mc.thePlayer, stack)) {
                        this.bestSwordSlot = slot;
                    } else if (stack.getItem() instanceof ItemTool && InventoryUtil.isBestTool(mc.thePlayer, stack)) {
                        final int toolType = InventoryUtil.getToolType(stack);
                        if (toolType != -1 && slot != this.bestToolSlots[toolType])
                            this.bestToolSlots[toolType] = slot;
                    } else if (stack.getItem() instanceof ItemArmor && InventoryUtil.isBestArmor(mc.thePlayer, stack)) {
                        final ItemArmor armor = (ItemArmor) stack.getItem();
                        final int pieceSlot = this.bestArmorPieces[armor.armorType];
                        if (pieceSlot == -1 || slot != pieceSlot)
                            this.bestArmorPieces[armor.armorType] = slot;
                    } else if (stack.getItem() instanceof ItemBow && InventoryUtil.isBestBow(mc.thePlayer, stack)) {
                        if (slot != this.bestBowSlot)
                            this.bestBowSlot = slot;
                    } else if (stack.getItem() instanceof ItemAppleGold) {
                        this.gappleStackSlots.add(slot);
                    } else if (stack.getItem() instanceof ItemEnderPearl) {
                        this.bestPearlSlot = slot;
                    } else if (!this.trash.contains(slot) && !isValidStack(stack)) {
                        if (Arrays.stream(serverItems).anyMatch(stack.getDisplayName()::contains)) continue;
                        if (stack.getItem() instanceof ItemSkull) continue;
                        this.trash.add(slot);
                    }
                }
            }

            final boolean busy = !this.trash.isEmpty() || this.equipArmor(false) || this.sortItems(false);

            if (!busy) {
                this.fullNotified = false;
                if (this.cleaning) DynamicIslandManager.remove(DynamicIslandState.CLEANER_KEY);
                this.cleaning = false;
                if (this.nextTickCloseInventory) {
                    if (spoofMode) this.close();
                    this.nextTickCloseInventory = false;
                } else {
                    this.nextTickCloseInventory = true;
                }
                return;
            }

            final int remaining = this.trash.size() + this.armorNeededCount() + this.sortStepsEstimate();
            if (!this.cleaning) {
                this.cleaning = true;
                this.workTotal = Math.max(1, remaining);
            } else if (remaining > this.workTotal) {
                this.workTotal = remaining;
            }
            this.workRemaining = remaining;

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

    /** 是否是投掷物（鸡蛋 / 雪球）。 */
    private static boolean isThrowable(ItemStack stack) {
        return stack != null && (stack.getItem() instanceof ItemEgg || stack.getItem() instanceof ItemSnowball);
    }

    private int armorNeededCount() {
        int n = 0;
        for (int i = 0; i < this.bestArmorPieces.length; i++) {
            if (this.bestArmorPieces[i] != -1
                    && mc.thePlayer.inventoryContainer.getSlot(i + 5).getStack() == null) {
                n++;
            }
        }
        return n;
    }

    private int sortStepsEstimate() {
        int n = 0;

        int goodSword = (int) this.slotWeapon.getValue().floatValue() + 35;
        if (this.bestSwordSlot != -1 && this.bestSwordSlot != goodSword) n++;

        int goodBow = (int) this.slotBow.getValue().floatValue() + 35;
        if (this.bestBowSlot != -1 && this.bestBowSlot != goodBow) n++;

        int goodGapple = (int) this.slotGapple.getValue().floatValue() + 35;
        if (!this.gappleStackSlots.isEmpty() && this.gappleStackSlots.get(0) != goodGapple) n++;

        final int[] toolTargets = {
                (int) this.slotPick.getValue().floatValue() + 35,
                (int) this.slotAxe.getValue().floatValue() + 35,
                (int) this.slotShovel.getValue().floatValue() + 35};
        for (int type = 0; type < this.bestToolSlots.length; type++) {
            if (this.bestToolSlots[type] != -1 && this.bestToolSlots[type] != toolTargets[type]) n++;
        }

        int goodBlock = (int) this.slotBlock.getValue().floatValue() + 35;
        int mostBlocks = getMostBlocks();
        if (mostBlocks != -1 && mostBlocks != goodBlock) n++;

        int goodPearl = (int) this.slotPearl.getValue().floatValue() + 35;
        if (this.bestPearlSlot != -1 && this.bestPearlSlot != goodPearl) n++;

        if (this.bestThrowableSlot != -1 && this.bestThrowableSlot != THROWABLE_SLOT) n++;

        return n;
    }

    @Event(Priority.HIGH)
    public void onRender(Render2DEvent e) {
        if (!this.cleaning || this.workTotal <= 0) {
            return;
        }

        float progress = 1f - (this.workRemaining / (float) this.workTotal);
        if (progress < 0f) progress = 0f;
        if (progress > 1f) progress = 1f;

        String text = (int) (progress * 100f) + "% sorted";
        DynamicIslandManager.postCleaner(text, progress);
    }

    private boolean sortItems(final boolean moveItems) {
        // ★ 投掷物 → 第 9 格（槽位 44）
        if (this.bestThrowableSlot != -1 && this.bestThrowableSlot != THROWABLE_SLOT) {
            if (moveItems) {
                if (!tryMoveToSlot(this.bestThrowableSlot, THROWABLE_SLOT)) {
                    this.bestThrowableSlot = -1;
                    return true;
                }
                this.bestThrowableSlot = THROWABLE_SLOT;
            }
            return true;
        }

        int goodSwordSlot = (int) this.slotWeapon.getValue().floatValue() + 35;
        if (this.bestSwordSlot != -1 && this.bestSwordSlot != goodSwordSlot) {
            if (moveItems) {
                this.putItemInSlot(goodSwordSlot, this.bestSwordSlot);
                this.bestSwordSlot = goodSwordSlot;
            }
            return true;
        }

        int goodBowSlot = (int) this.slotBow.getValue().floatValue() + 35;
        if (this.bestBowSlot != -1 && this.bestBowSlot != goodBowSlot) {
            if (moveItems) {
                this.putItemInSlot(goodBowSlot, this.bestBowSlot);
                this.bestBowSlot = goodBowSlot;
            }
            return true;
        }

        int goodGappleSlot = (int) this.slotGapple.getValue().floatValue() + 35;
        if (!this.gappleStackSlots.isEmpty()) {
            this.gappleStackSlots.sort(Comparator.comparingInt(
                    slot -> mc.thePlayer.inventoryContainer.getSlot(slot).getStack().stackSize));
            final int bestGappleSlot = this.gappleStackSlots.get(0);
            if (bestGappleSlot != goodGappleSlot) {
                if (moveItems) {
                    this.putItemInSlot(goodGappleSlot, bestGappleSlot);
                    this.gappleStackSlots.set(0, goodGappleSlot);
                }
                return true;
            }
        }

        final int[] toolSlots = {
                slotPick.getValue().intValue() + 35,
                slotAxe.getValue().intValue() + 35,
                slotShovel.getValue().intValue() + 35};

        for (final int toolSlot : this.bestToolSlots) {
            if (toolSlot != -1) {
                final int type = InventoryUtil.getToolType(mc.thePlayer.inventoryContainer.getSlot(toolSlot).getStack());
                if (type != -1 && toolSlot != toolSlots[type]) {
                    if (moveItems) {
                        this.putToolsInSlot(type, toolSlots);
                    }
                    return true;
                }
            }
        }

        int goodBlockSlot = (int) this.slotBlock.getValue().floatValue() + 35;
        int mostBlocksSlot = getMostBlocks();
        if (mostBlocksSlot != -1 && mostBlocksSlot != goodBlockSlot) {
            Slot dss = mc.thePlayer.inventoryContainer.getSlot(goodBlockSlot);
            ItemStack dsis = dss.getStack();
            if (!(dsis != null && dsis.getItem() instanceof ItemBlock
                    && dsis.stackSize >= mc.thePlayer.inventoryContainer.getSlot(mostBlocksSlot).getStack().stackSize
                    && Arrays.stream(serverItems).noneMatch(dsis.getDisplayName().toLowerCase()::contains))) {
                if (moveItems) {
                    this.putItemInSlot(goodBlockSlot, mostBlocksSlot);
                }
                return true;
            }
        }

        int goodPearlSlot = (int) this.slotPearl.getValue().floatValue() + 35;
        if (this.bestPearlSlot != -1 && this.bestPearlSlot != goodPearlSlot) {
            if (moveItems) {
                this.putItemInSlot(goodPearlSlot, this.bestPearlSlot);
                this.bestPearlSlot = goodPearlSlot;
            }
            return true;
        }
        return false;
    }

    /**
     * 尝试把 from 槽的物品换到 to 槽（快捷栏 36..44 之间用 SWAP_WITH_HOT_BAR_SLOT）。
     * 返回 false 表示目标槽也是投掷物且无法合并，视为已满足。
     */
    private boolean tryMoveToSlot(int from, int to) {
        if (from == to) return true;
        ItemStack target = mc.thePlayer.inventoryContainer.getSlot(to).getStack();
        if (target != null && isThrowable(target)) {
            // 目标本来就是投掷物，不用再动
            return true;
        }
        windowClick(mc, from, to - 36, ClickType.SWAP_WITH_HOT_BAR_SLOT);
        return true;
    }

    /** 关闭当前容器 + 复位状态。 */
    private void closeAndReset() {
        this.close();
        this.clear();
        this.cleaning = false;
        this.nextTickCloseInventory = false;
        DynamicIslandManager.remove(DynamicIslandState.CLEANER_KEY);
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
        this.cleaning = false;
        this.fullNotified = false;
    }

    @Override
    protected void onDisable() {
        this.close();
        this.clear();
        this.cleaning = false;
        DynamicIslandManager.remove(DynamicIslandState.CLEANER_KEY);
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
        this.gappleStackSlots.clear();
        Arrays.fill(this.bestArmorPieces, -1);
        Arrays.fill(this.bestToolSlots, -1);
    }

    // ============================================================
    //  背包满检测（ChestStealer 可调用）
    // ============================================================

    /** 玩家背包是否已满（无空槽且没有可堆叠的相同物品）。 */
    public static boolean isInventoryFull() {
        if (mc.thePlayer == null) return false;
        for (int i = 9; i < 45; i++) {
            Slot slot = mc.thePlayer.inventoryContainer.getSlot(i);
            if (!slot.getHasStack()) return false;
        }
        return true;
    }

    /** 背包满时统一处理：关容器 + 提示（只提示一次，防刷屏）。 */
    public void handleInventoryFull() {
        if (this.fullNotified) return;
        this.fullNotified = true;
        this.closeAndReset();
        ChatUtil.chat("§cYour inventory is full...");
    }
}