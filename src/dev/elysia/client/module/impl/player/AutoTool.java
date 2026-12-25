package dev.elysia.client.module.impl.player;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.UpdateEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.util.player.InventoryUtil;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemTool;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MovingObjectPosition;

/**
 * AutoTool —— 挖掘时自动切换到对目标方块最快的工具。
 *
 * <p>判断依据（与 Minecraft 1.8.8 的 {@code PlayerControllerMP} 一致）：
 * <ul>
 *   <li>工具对该方块的破坏速度 {@code getStrVsBlock(stack, block)}（考虑效率附魔、材料等级、是否适合该方块）；</li>
 *   <li>手持无工具 / 空手速度视为 1；</li>
 *   <li>方块 {@code Block.getBlockHardness} 为 -1（基岩等）不切（挖不动，切了也没用）。</li>
 * </ul>
 *
 * <p>只在「真的在挖」（鼠标左键按住且射线命中方块）时切，停挖后**切回原槽**，
 * 避免影响战斗 / 放方块。切槽用 {@code inventory.currentItem} 直接改（客户端 + 服务端同步），
 * 不走 C09 静默——AutoTool 要的是「真换手」。
 */
public class AutoTool extends Module {

    public static final AutoTool INSTANCE = new AutoTool();

    /** 不挖时是否切回原槽。 */
    public final Switch switchBack = new Switch("Switch Back", "Switch back to previous slot after mining", true);
    /** 只在潜行时生效（可选，防止误切）。 */
    public final Switch sneakOnly = new Switch("Sneak Only", "Only auto-switch while sneaking", false);
    /** 只对需要工具才挖得动的方块生效（硬度 >= 1，比如石头/矿；泥土/沙子这种手挖也快的不管）。 */
    public final Switch smart = new Switch("Smart", "Only switch for blocks that actually need a tool", true);

    private int lastSlot = -1;
    private boolean switched = false;

    private AutoTool() {
        super("AutoTool", Category.PLAYER);
        initialize();
    }

    @Override
    protected void onEnable() {
        lastSlot = -1;
        switched = false;
    }

    @Override
    protected void onDisable() {
        if (switched && switchBack.isEnabled() && lastSlot >= 0 && mc.thePlayer != null) {
            mc.thePlayer.inventory.currentItem = lastSlot;
        }
        switched = false;
        lastSlot = -1;
    }

    @Event
    public void onUpdate(UpdateEvent e) {
        if (mc.thePlayer == null || mc.theWorld == null) return;
        if (mc.currentScreen != null) return;
        if (sneakOnly.isEnabled() && !mc.thePlayer.isSneaking()) return;

        // 只在「按住左键 + 射线命中方块 + 方块可挖」时切
        boolean mining = mc.gameSettings.keyBindAttack.isKeyDown();
        MovingObjectPosition mop = mc.objectMouseOver;
        boolean hitBlock = mining && mop != null && mop.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK;
        if (!hitBlock) {
            restore();
            return;
        }

        BlockPos pos = mop.getBlockPos();
        IBlockState state = mc.theWorld.getBlockState(pos);
        Block block = state.getBlock();

        // 硬度 -1（基岩 / 屏障等）挖不动，不切
        if (block.getBlockHardness(mc.theWorld, pos) < 0f) {
            restore();
            return;
        }
        // Smart：只对需要工具（硬度 >= 1）的方块切
        if (smart.isEnabled() && block.getBlockHardness(mc.theWorld, pos) < 1f) {
            restore();
            return;
        }

        // 找背包里对该方块最快的工具（9..44，包括快捷栏和背包）
        int bestSlot = findBestSlotFor(block);
        if (bestSlot < 0) {
            restore();
            return;
        }

        // 已经在最佳槽位：不切
        if (bestSlot == mc.thePlayer.inventory.currentItem) {
            // 已经切过就保留状态，没切过也要记 lastSlot 吗？
            // 如果之前已经切过，lastSlot 是原槽；这里不重复记录
            return;
        }

        // 首次切换：记下原槽
        if (!switched) {
            lastSlot = mc.thePlayer.inventory.currentItem;
            switched = true;
        }
        mc.thePlayer.inventory.currentItem = bestSlot;
    }

    /** 停挖 / 不命中 / 不需要切时，切回原槽。 */
    private void restore() {
        if (switched && switchBack.isEnabled() && lastSlot >= 0) {
            if (mc.thePlayer.inventory.currentItem != lastSlot) {
                mc.thePlayer.inventory.currentItem = lastSlot;
            }
        }
        switched = false;
        lastSlot = -1;
    }

    // ============================================================
    //  工具选择
    // ============================================================

    /**
     * 返回对指定方块破坏速度最快的槽位（0..8 快捷栏 / 9..44 背包，实际会换算到快捷栏 0..8 的 currentItem）。
     * 没有工具返回 -1。
     *
     * <p>注意：这里返回的是**快捷栏槽位（0..8）**——因为只有快捷栏能通过 {@code currentItem} 切换。
     * 如果最佳工具在背包里（9..44），AutoTool 无法「切到背包」，只能忽略，返回 -1。
     */
    private int findBestSlotFor(Block block) {
        int bestSlot = -1;
        float bestSpeed = 1f;   // 空手速度基线

        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.thePlayer.inventory.getStackInSlot(i);
            if (stack == null) continue;

            float speed = getDestroySpeed(stack, block);
            if (speed > bestSpeed) {
                bestSpeed = speed;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    /** 工具对指定方块的破坏速度（含效率附魔、材料等级、方块是否适合工具）。 */
    private static float getDestroySpeed(ItemStack stack, Block block) {
        if (stack == null) return 1f;

        float speed = 1f;
        if (stack.getItem() instanceof ItemTool) {
            speed = stack.getItem().getStrVsBlock(stack, block);
            // 效率附魔：1.8.8 里 getStrVsBlock 已包含效率加成（ItemTool.getStrVsBlock 会调 EnchantmentHelper.getEfficiencyModifier）
        } else if (stack.getItem() != null) {
            // 非工具（剑/斧?）1.8.8 里只有 ItemTool 有 getStrVsBlock 加成
            speed = stack.getItem().getStrVsBlock(stack, block);
        }
        return Math.max(speed, 1f);
    }
}