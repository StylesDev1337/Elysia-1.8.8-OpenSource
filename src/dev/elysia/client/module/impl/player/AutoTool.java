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
import net.minecraft.util.BlockPos;
import net.minecraft.util.MovingObjectPosition;

/**
 * AutoTool —— 挖掘时自动切换到对目标方块最快的工具。
 *
 * <p>判断依据（与 Minecraft 1.8.8 的 {@code PlayerControllerMP} 一致）：
 * <ul>
 *   <li>工具对该方块的破坏速度 {@code getStrVsBlock(stack, block)}（考虑材料等级、是否适合该方块，
 *       例如剪刀对树叶/蛛网 15、对羊毛 5，剑对树叶 1.5）；</li>
 *   <li>手持无工具 / 空手速度视为 1；</li>
 *   <li>方块 {@code Block.getBlockHardness} 为 -1（基岩等）挖不动、为 0（草丛/火把等瞬间破坏）没必要切，
 *       两种情况都不切。</li>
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
    /**
     * 智能模式：只在工具能明显加速（对目标方块的破坏速度 >= 1.5 倍空手）时才切。
     *
     * <p>老版本这里用「硬度 >= 1」做门槛，把树叶(0.2)、羊毛(0.8) 这些硬度低、
     * 但剪刀能大幅加速的方块全挡掉了，所以剪刀永远切不出来；现在改按速度差判断：
     * 剪刀对树叶 15 倍、羊毛 5 倍、蛛网 15 倍，都能正常切；剑对树叶只有 1.5 倍（不满足严格大于 1.5），
     * 没剪刀时也不会为了这点蚊子腿去切剑。
     */
    public final Switch smart = new Switch("Smart", "Only switch when the tool is much faster than hand (>= 1.5x)", true);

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

        // 硬度 -1（基岩 / 屏障等）挖不动；硬度 0（草丛 / 火把等）瞬间破坏，都没必要切
        float hardness = block.getBlockHardness(mc.theWorld, pos);
        if (hardness <= 0f) {
            restore();
            return;
        }

        // 找快捷栏里对该方块最快的工具；门槛 = 空手速度 1（Smart 时要求至少 1.5 倍才切）
        int bestSlot = findBestSlotFor(block, smart.isEnabled() ? 1.5f : 1f);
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
     * 返回快捷栏（0..8）里对指定方块破坏速度最快的槽位，且速度必须严格大于 {@code baseline}；
     * 没有符合条件的返回 -1。
     *
     * <p>注意：只有快捷栏能通过 {@code currentItem} 切换，背包（9..44）里的工具切不过去，会被忽略。
     *
     * @param baseline 速度门槛：空手基线 1；Smart 时传 1.5（要求至少 1.5 倍空手速度）
     */
    private int findBestSlotFor(Block block, float baseline) {
        int bestSlot = -1;
        float bestSpeed = Math.max(1f, baseline);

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

    /**
     * 工具对指定方块的破坏速度（{@code Item.getStrVsBlock}：含材料等级、方块是否适合该工具；
     * 剪刀对树叶/蛛网 15、羊毛 5，剑对树叶 1.5）。不含效率附魔加成（那部分在玩家侧计算）。
     */
    private static float getDestroySpeed(ItemStack stack, Block block) {
        if (stack == null || stack.getItem() == null) return 1f;
        float speed = stack.getItem().getStrVsBlock(stack, block);
        return Math.max(speed, 1f);
    }
}
