package dev.elysia.client.module.impl.movement;

import dev.elysia.client.nvg.NanoVGQueue;
import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.nvg.font.Font;
import dev.elysia.client.event.Event;
import dev.elysia.client.event.EventState;
import dev.elysia.client.event.PacketType;
import dev.elysia.client.event.Priority;
import dev.elysia.client.event.events.*;
import dev.elysia.client.gui.island.DynamicIslandManager;
import dev.elysia.client.gui.island.DynamicIslandPainter;
import dev.elysia.client.gui.island.DynamicIslandState;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.impl.render.DynamicIsland;
import dev.elysia.client.module.setting.Dropdown;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.nvg.render.BlurRenderer;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.client.SmoothFloat;
import dev.elysia.client.util.client.TimerUtil;
import dev.elysia.client.util.player.ChatUtil;
import dev.elysia.client.util.player.InventoryUtil;
import dev.elysia.client.util.rotation.Rotation;
import dev.elysia.client.util.rotation.RotationUtil;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.network.play.client.C0APacketAnimation;
import net.minecraft.network.play.client.C0BPacketEntityAction;
import net.minecraft.potion.Potion;
import net.minecraft.util.*;

import java.awt.*;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Scaffold —— 直接移植自 Index 的 Scaffold。
 *
 */
public class Scaffold extends Module {
    public static final Scaffold INSTANCE = new Scaffold();

    // ---------------- 设置项 ----------------
    public final Switch swapper = new Switch("Swapper", "Auto swap the best block stack into the hotbar", true);
    public final Switch silent = new Switch("Silent", "Switch held slot silently via C09 (client slot stays)", true);
    public final Switch swingItem = new Switch("Swing Item", "Swing arm instead of sending animation packet", false);
    public final Switch tower = new Switch("Tower", "Tower up while standing still and holding jump", false);
    public final Switch towerMove = new Switch("Tower Move", "Allow moving while towering", false);
    public final Switch keepY = new Switch("KeepY", "Keep the same scaffold Y level while airborne", false);
    public final Dropdown keepYMode = new Dropdown("KeepY Mode", "Always", "Always", "Speed Only");
    public final Slider swapSlot = new Slider("Swap Slot", 1F, 9F, 1F, "Hotbar slot (1-9) used for block swapping", 6F);
    public final Switch blockCount = new Switch("Block Count", "Show remaining blocks on the island", true);

    // ---------------- 常量表 ----------------
    /** 不能作为放置依附面的方块（Novoline 的 invalid 列表）。 */
    private static final java.util.List<Block> UNSUPPORTABLE = Arrays.asList(
            Blocks.anvil, Blocks.air, Blocks.water, Blocks.fire, Blocks.flowing_water,
            Blocks.lava, Blocks.skull, Blocks.trapped_chest, Blocks.flowing_lava,
            Blocks.chest, Blocks.enchanting_table, Blocks.ender_chest, Blocks.crafting_table);

    /** 不会拿来当桥搭的方块（Novoline 的 blacklistedBlocks 列表）。 */
    private static final List<Block> BLACKLISTED = Arrays.asList(
            Blocks.air, Blocks.water, Blocks.flowing_water, Blocks.lava, Blocks.flowing_lava,
            Blocks.wooden_slab, Blocks.double_wooden_slab, Blocks.chest, Blocks.enchanting_table,
            Blocks.carpet, Blocks.glass_pane, Blocks.skull, Blocks.stained_glass_pane, Blocks.iron_bars,
            Blocks.snow_layer, Blocks.ice, Blocks.packed_ice, Blocks.coal_ore, Blocks.diamond_ore,
            Blocks.emerald_ore, Blocks.trapped_chest, Blocks.tnt, Blocks.torch, Blocks.anvil,
            Blocks.noteblock, Blocks.jukebox, Blocks.gold_ore, Blocks.iron_ore, Blocks.lapis_ore,
            Blocks.lit_redstone_ore, Blocks.quartz_ore, Blocks.redstone_ore, Blocks.wooden_pressure_plate,
            Blocks.stone_pressure_plate, Blocks.light_weighted_pressure_plate,
            Blocks.heavy_weighted_pressure_plate, Blocks.stone_button, Blocks.wooden_button, Blocks.lever,
            Blocks.tallgrass, Blocks.tripwire, Blocks.tripwire_hook, Blocks.rail, Blocks.waterlily,
            Blocks.red_flower, Blocks.red_mushroom, Blocks.brown_mushroom, Blocks.vine, Blocks.trapdoor,
            Blocks.yellow_flower, Blocks.ladder, Blocks.furnace, Blocks.sand, Blocks.cactus,
            Blocks.dispenser, Blocks.dropper, Blocks.crafting_table, Blocks.pumpkin, Blocks.sapling,
            Blocks.cobblestone_wall, Blocks.oak_fence, Blocks.activator_rail, Blocks.detector_rail,
            Blocks.golden_rail, Blocks.redstone_torch, Blocks.acacia_stairs, Blocks.birch_stairs,
            Blocks.brick_stairs, Blocks.dark_oak_stairs, Blocks.jungle_stairs, Blocks.nether_brick_stairs,
            Blocks.oak_stairs, Blocks.quartz_stairs, Blocks.red_sandstone_stairs, Blocks.sandstone_stairs,
            Blocks.spruce_stairs, Blocks.stone_brick_stairs, Blocks.stone_stairs, Blocks.stone_slab,
            Blocks.double_stone_slab, Blocks.stone_slab2, Blocks.double_stone_slab2, Blocks.web, Blocks.gravel,
            Blocks.daylight_detector_inverted, Blocks.daylight_detector, Blocks.soul_sand, Blocks.piston,
            Blocks.piston_extension, Blocks.piston_head, Blocks.sticky_piston, Blocks.iron_trapdoor,
            Blocks.ender_chest, Blocks.end_portal, Blocks.end_portal_frame, Blocks.standing_banner,
            Blocks.wall_banner, Blocks.deadbush, Blocks.slime_block, Blocks.acacia_fence_gate,
            Blocks.birch_fence_gate, Blocks.dark_oak_fence_gate, Blocks.jungle_fence_gate,
            Blocks.spruce_fence_gate, Blocks.oak_fence_gate);

    // ---------------- BPS 统计 ----------------
    private static final long RATE_WINDOW_MS = 1000L;
    /** 放块时间戳（ms），用于计算近 1s 内的瞬时 BPS。 */
    private final java.util.ArrayDeque<Long> placeTimes = new java.util.ArrayDeque<>();
    /** 本次启用时的方块基数（用于计算 remaining 百分比 / 波浪进度）。 */
    private int maxBlockCount;

    /** 外层搜索偏移：目标格自身、四邻、正下方与四个斜下方（对应 Novoline getBlockData 的全部段落）。 */
    private static final int[][] SEARCH_OFFSETS = {
            {0, 0, 0}, {-1, 0, 0}, {1, 0, 0}, {0, 0, 1}, {0, 0, -1},
            {0, -1, 0}, {1, -1, 0}, {-1, -1, 0}, {0, -1, 1}, {0, -1, -1}
    };
    /** 依附方块相对目标的偏移，与 SUPPORT_FACES 一一对应。 */
    private static final int[][] SUPPORT_OFFSETS = {
            {0, -1, 0}, {-1, 0, 0}, {1, 0, 0}, {0, 0, 1}, {0, 0, -1}
    };
    /** 点击依附方块的面（点击后新方块会落在目标格上）。 */
    private static final EnumFacing[] SUPPORT_FACES = {
            EnumFacing.UP, EnumFacing.EAST, EnumFacing.WEST, EnumFacing.NORTH, EnumFacing.SOUTH
    };

    // ---------------- 运行状态 ----------------
    private final TimerUtil timer = new TimerUtil();
    private BlockData blockData;
    private BlockPos blockBelow;
    private int floorY;
    private int oldSlot;
    private boolean canDisable;
    private boolean canPlace = true;
    private boolean warnedNoBlocks;
    private float aimYaw, aimPitch;

    /** 卡片出现动画：0=收起，1=完全展开（由常驻 ScaffoldBpsOverlay 驱动，禁用后也能播完收起）。 */
    final SmoothFloat appearAnim = new SmoothFloat(0f, 16f);
    /** 进度填充动画：平滑逼近 remaining。 */
    final SmoothFloat progressAnim = new SmoothFloat(0f, 5f);
    /** 收起期间冻结的最后一帧显示数据。 */
    final ScaffoldBpsOverlay.PanelData hudData = new ScaffoldBpsOverlay.PanelData();
    /** 上一帧是否显示（用于判断出现/消失）。 */
    private boolean hudVisible = false;

    public Scaffold() {
        super("Scaffold", Category.MOVEMENT);
        initialize();
    }

    @Override
    protected void onEnable() {
        blockData = null;
        blockBelow = null;
        canPlace = true;
        warnedNoBlocks = false;
        resetBps();                       // ★ 清空 placeTimes
        // ★ 出现动画交给常驻 ScaffoldBpsOverlay：禁用时从当前值平滑收起，快速重开也能无缝接回
        progressAnim.reset(0f);
        hudVisible = false;
        if (mc.thePlayer == null || mc.theWorld == null) return;
        maxBlockCount = getBlockCount();
        if (getBlockCount() == 0) {
            canDisable = false;
            return;
        }
        canDisable = true;
        oldSlot = mc.thePlayer.inventory.currentItem;
        floorY = MathHelper.floor_double(mc.thePlayer.posY);
        timer.reset();
    }

    @Override
    protected void onDisable() {
        DynamicIslandManager.remove(DynamicIslandState.SCAFFOLD_KEY);
        // 不重置 appearAnim：由 ScaffoldBpsOverlay 接管，播完收起动画
        hudVisible = false;
        blockData = null;
        blockBelow = null;
        resetBps();
        if (mc.thePlayer == null) return;
        if (canDisable) {
            if (silent.isEnabled()) {
                // 静默模式下客户端 currentItem 没变过，给服务端发一次同步包复位
                sendPacket(new C09PacketHeldItemChange(mc.thePlayer.inventory.currentItem));
            } else if (mc.thePlayer.inventory.currentItem != oldSlot) {
                mc.thePlayer.inventory.currentItem = oldSlot;
            }
            if (!mc.thePlayer.movementInput.sneak) {
                sendPacket(new C0BPacketEntityAction(mc.thePlayer, C0BPacketEntityAction.Action.STOP_SNEAKING));
            }
            canDisable = false;
        }
    }

    // ================================================================
    //  Motion 主循环
    // ================================================================

    @Event
    public void onMotion(MotionEvent event) {
        if (!isEnabled() || mc.thePlayer == null || mc.theWorld == null) return;
        if (mc.thePlayer.isSpectator()) {
            setEnabled(false);
            return;
        }
        if (mc.currentScreen != null) {
            blockData = null;
            return;
        }

        if (event.getState() == EventState.PRE) {
            onPre();
        } else if (event.getState() == EventState.POST) {
            onPost();
        }
    }

    private void onPre() {
        if (getBlockCount() == 0) {
            if (!warnedNoBlocks) {
                warnedNoBlocks = true;
                ChatUtil.info("Scaffold: No blocks in inventory");
            }
            setEnabled(false);
            return;
        }
        warnedNoBlocks = false;

        if (towering()) {
            tower();
        } else if (towerMoving()) {
            towerMove();
        }

        handleSwapper();

        // 层高：KeepY 关闭或落地时跟随玩家当前 Y；否则沿用旧层高
        if (!isKeepingY() || mc.thePlayer.onGround) {
            floorY = MathHelper.floor_double(mc.thePlayer.posY);
        }

        double yPos = floorY - 1;
        blockBelow = new BlockPos(mc.thePlayer.posX, yPos, mc.thePlayer.posZ);
        Block belowBlock = mc.theWorld.getBlockState(blockBelow).getBlock();
        boolean replaceable = belowBlock.getMaterial().isReplaceable() || belowBlock == Blocks.air;
        blockData = replaceable ? findBlockData(blockBelow) : null;

        // 贴地修正 / 搭塔镜头
        if (towering() || towerMoving()) {
            mc.thePlayer.cameraPitch = 0.0F;
        } else if (distY(blockBelow.getY()) == 1.0) {
            mc.thePlayer.onGround = true;
            mc.thePlayer.motionY = 0.0;
        }

        updateSilentRotation();
    }

    private void onPost() {
        if (blockData == null) return;
        if (towering() && !canPlace) return;
        placeBlock();
    }

    /** 静默旋转：移动时朝向移动反方向，静止时垂直向下；俯仰角始终对准待点击的面。 */
    private void updateSilentRotation() {
        if (blockData != null) {
            Vec3 center = faceCenter(blockData.position, blockData.facing);
            double diffX = center.xCoord - mc.thePlayer.posX;
            double diffY = center.yCoord - (mc.thePlayer.posY + mc.thePlayer.getEyeHeight());
            double diffZ = center.zCoord - mc.thePlayer.posZ;
            double dist = MathHelper.sqrt_double(diffX * diffX + diffZ * diffZ);
            aimYaw = MathHelper.wrapAngleTo180_float((float) (Math.atan2(diffZ, diffX) * 180.0D / Math.PI) - 90.0F);
            aimPitch = MathHelper.clamp_float((float) (-(Math.atan2(diffY, dist) * 180.0D / Math.PI)), -90.0F, 90.0F);
        }

        boolean moving = isMoving();
        float targetYaw = moving ? getYawBackward() : (blockData != null ? aimYaw : mc.thePlayer.rotationYaw);
        float targetPitch = moving ? (blockData != null ? aimPitch : 90.0F) : 90.0F;
        RotationUtil.setTargetRotation(new Rotation(targetYaw, targetPitch), 0);
    }

    // ================================================================
    //  放置
    // ================================================================

    private void placeBlock() {
        int slot = neededSlot();
        ItemStack stack = mc.thePlayer.inventory.getStackInSlot(slot);
        if (stack == null) return;

        if (silent.isEnabled()) {
            sendPacket(new C09PacketHeldItemChange(slot));
        } else if (mc.thePlayer.inventory.currentItem != slot) {
            mc.thePlayer.inventory.currentItem = slot;
        }

        BlockPos pos = blockData.position;
        EnumFacing facing = blockData.facing;
        Vec3 hitVec = getHitVec(pos, facing);

        if (mc.playerController.onPlayerRightClick(mc.thePlayer, mc.theWorld, stack, pos, facing, hitVec)) {
            placeTimes.addLast(System.currentTimeMillis());
            if (swingItem.isEnabled()) {
                mc.thePlayer.swingItem();
            } else {
                sendPacket(new C0APacketAnimation());
            }
        }
    }

    @Event
    public void onPacket(PacketEvent event) {
        if (event.getType() != PacketType.SEND) return;

        if (silent.isEnabled() && event.getPacket() instanceof C09PacketHeldItemChange) {
            C09PacketHeldItemChange packet = (C09PacketHeldItemChange) event.getPacket();
            if (packet.getSlotId() != neededSlot()) {
                // 静默模式下屏蔽客户端自己的切槽包，避免服务端持有的槽位被改回去
                event.setCancelled(true);
            }
        }

        if (event.getPacket() instanceof C03PacketPlayer && towering()) {
            C03PacketPlayer packet = (C03PacketPlayer) event.getPacket();
            canPlace = !packet.isMoving();
        }
    }

    @Event
    public void onJump(JumpEvent event) {
        if (towering() || towerMoving()) {
            event.setCancelled(true);
        }
    }

    // ================================================================
    //  搭塔 / KeepY
    // ================================================================

    private boolean towering() {
        return tower.isEnabled() && !isMoving()
                && mc.gameSettings.keyBindJump.isKeyDown()
                && !mc.thePlayer.isPotionActive(Potion.jump);
    }

    private boolean towerMoving() {
        return towerMove.isEnabled() && !isKeepingY()
                && mc.gameSettings.keyBindJump.isKeyDown() && isMoving();
    }

    private boolean isKeepingY() {
        if (!keepY.isEnabled()) return false;
        String mode = keepYMode.getSelected();
        if ("Always".equals(mode)) return true;
        return "Speed Only".equals(mode) && Speed.INSTANCE.isEnabled() && !mc.gameSettings.keyBindJump.isKeyDown();
    }

    private void towerMove() {
        if (isOnGround(0.76) && !isOnGround(0.75)
                && mc.thePlayer.motionY > 0.23 && mc.thePlayer.motionY < 0.25) {
            mc.thePlayer.motionY = Math.round(mc.thePlayer.posY) - mc.thePlayer.posY;
        }

        if (isOnGround(0.0001)) {
            mc.thePlayer.motionY = 0.41999998688698;
            setSpeed(0.9);
        } else if (mc.thePlayer.posY >= Math.round(mc.thePlayer.posY) - 0.0001
                && mc.thePlayer.posY <= Math.round(mc.thePlayer.posY) + 0.0001
                && !mc.gameSettings.keyBindSneak.isKeyDown()) {
            mc.thePlayer.motionY = 0.0;
        }
    }

    private void tower() {
        mc.thePlayer.setSprinting(false);
        setSpeed(0.0);
        towerMove();
    }

    private void setSpeed(double speed) {
        double forward = mc.thePlayer.moveForward, strafe = mc.thePlayer.moveStrafing;
        double yaw = mc.thePlayer.rotationYaw;
        if (isMoving()) {
            boolean forwardKey = forward > 0.0F, backwardKey = forward < 0.0F;
            boolean rightKey = strafe > 0.0F, leftKey = strafe < 0.0F;
            boolean sideways = leftKey || rightKey, straight = forwardKey || backwardKey;
            if (forwardKey && !sideways) {
                yaw += 0.0;
            } else if (backwardKey && !sideways) {
                yaw += 180;
            } else if (forwardKey && leftKey) {
                yaw += 45;
            } else if (forwardKey) {
                yaw -= 45;
            } else if (!straight && leftKey) {
                yaw += 90;
            } else if (!straight && rightKey) {
                yaw -= 90;
            } else if (backwardKey && leftKey) {
                yaw += 126;
            } else if (backwardKey) {
                yaw -= 126;
            }
            yaw = Math.toRadians(yaw);
            mc.thePlayer.motionX = -MathHelper.sin((float) yaw) * speed;
            mc.thePlayer.motionZ = MathHelper.cos((float) yaw) * speed;
        } else {
            mc.thePlayer.motionX = 0;
            mc.thePlayer.motionZ = 0;
        }
    }

    // ================================================================
    //  换块（Swapper / Swap Slot）
    // ================================================================

    private void handleSwapper() {
        if (swapper.isEnabled()) {
            if (!timer.delay(250)) return;
            int bestInvSlot = getBiggestBlockSlotInv();
            int bestHotBarSlot = getBiggestBlockSlotHotbar();
            int bestSlot = bestHotBarSlot > 0 ? bestHotBarSlot : bestInvSlot;
            int spoofSlot = 42;

            if (bestHotBarSlot > 0 && bestInvSlot > 0 && hasStack(bestInvSlot) && hasStack(bestHotBarSlot)
                    && stackSize(bestHotBarSlot) < stackSize(bestInvSlot)) {
                bestSlot = bestInvSlot;
            }

            if (hotBarContainBlock()) {
                for (int a = 36; a < 45; a++) {
                    if (mc.thePlayer.inventoryContainer.getSlot(a).getHasStack()) {
                        Item item = mc.thePlayer.inventoryContainer.getSlot(a).getStack().getItem();
                        if (item instanceof ItemBlock && isValid(item)) {
                            spoofSlot = a;
                            break;
                        }
                    }
                }
                if (spoofSlot != bestSlot && bestSlot > 0) {
                    InventoryUtil.swap(bestSlot, spoofSlot - 36);
                }
            } else {
                for (int a = 36; a < 45; a++) {
                    if (!mc.thePlayer.inventoryContainer.getSlot(a).getHasStack()) {
                        spoofSlot = a;
                        break;
                    }
                }
                if (spoofSlot != bestSlot && bestSlot > 0) {
                    InventoryUtil.swap(bestSlot, hotbarIndex());
                }
            }
            timer.reset();
        } else if (getBlockCountHotBar() <= 0) {
            int bestInvSlot = getBiggestBlockSlotInv();
            if (bestInvSlot > 0) {
                InventoryUtil.swap(bestInvSlot, hotbarIndex());
            }
        }
    }

    private int hotbarIndex() {
        return MathHelper.clamp_int(swapSlot.getValue().intValue() - 1, 0, 8);
    }

    private int neededSlot() {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.thePlayer.inventory.getStackInSlot(i);
            if (stack != null && stack.stackSize != 0 && isValid(stack.getItem())) {
                return i;
            }
        }
        return mc.thePlayer.inventory.currentItem;
    }

    private boolean hotBarContainBlock() {
        for (int i = 36; i < 45; i++) {
            try {
                ItemStack stack = mc.thePlayer.inventoryContainer.getSlot(i).getStack();
                if (stack == null || stack.getItem() == null || !(stack.getItem() instanceof ItemBlock) || !isValid(stack.getItem())) {
                    continue;
                }
                return true;
            } catch (Exception ignored) {
            }
        }
        return false;
    }

    private boolean isValid(Item item) {
        if (!(item instanceof ItemBlock)) return false;
        Block block = ((ItemBlock) item).getBlock();
        return !BLACKLISTED.contains(block);
    }

    private int getBlockCount() {
        int count = 0;
        for (int i = 9; i < 45; i++) {
            if (!mc.thePlayer.inventoryContainer.getSlot(i).getHasStack()) continue;
            ItemStack stack = mc.thePlayer.inventoryContainer.getSlot(i).getStack();
            if (!(stack.getItem() instanceof ItemBlock) || BLACKLISTED.contains(((ItemBlock) stack.getItem()).getBlock())) {
                continue;
            }
            count += stack.stackSize;
        }
        return count;
    }

    private int getBlockCountHotBar() {
        int count = 0;
        for (int i = 36; i < 45; i++) {
            if (!mc.thePlayer.inventoryContainer.getSlot(i).getHasStack()) continue;
            ItemStack stack = mc.thePlayer.inventoryContainer.getSlot(i).getStack();
            if (!(stack.getItem() instanceof ItemBlock) || BLACKLISTED.contains(((ItemBlock) stack.getItem()).getBlock())) {
                continue;
            }
            count += stack.stackSize;
        }
        return count;
    }

    private int getBiggestBlockSlotInv() {
        if (getBlockCount() == 0) return -1;
        int slot = -1, size = 0;
        for (int i = 9; i < 36; i++) {
            if (!mc.thePlayer.inventoryContainer.getSlot(i).getHasStack()) continue;
            ItemStack stack = mc.thePlayer.inventoryContainer.getSlot(i).getStack();
            if (stack.getItem() instanceof ItemBlock && isValid(stack.getItem()) && stack.stackSize > size) {
                size = stack.stackSize;
                slot = i;
            }
        }
        return slot;
    }

    private int getBiggestBlockSlotHotbar() {
        if (getBlockCount() == 0) return -1;
        int slot = -1, size = 0;
        for (int i = 36; i < 45; i++) {
            if (!mc.thePlayer.inventoryContainer.getSlot(i).getHasStack()) continue;
            ItemStack stack = mc.thePlayer.inventoryContainer.getSlot(i).getStack();
            if (stack.getItem() instanceof ItemBlock && isValid(stack.getItem()) && stack.stackSize > size) {
                size = stack.stackSize;
                slot = i;
            }
        }
        return slot;
    }

    private boolean hasStack(int containerSlot) {
        return mc.thePlayer.inventoryContainer.getSlot(containerSlot).getHasStack();
    }

    private int stackSize(int containerSlot) {
        ItemStack stack = mc.thePlayer.inventoryContainer.getSlot(containerSlot).getStack();
        return stack == null ? 0 : stack.stackSize;
    }

    // ================================================================
    //  找依附方块（移植自 Novoline getBlockData）
    // ================================================================

    private BlockData findBlockData(BlockPos base) {
        for (int[] offset : SEARCH_OFFSETS) {
            BlockPos target = base.add(offset[0], offset[1], offset[2]);
            for (int i = 0; i < SUPPORT_OFFSETS.length; i++) {
                int[] s = SUPPORT_OFFSETS[i];
                BlockPos support = target.add(s[0], s[1], s[2]);
                EnumFacing face = SUPPORT_FACES[i];
                if (isPosSolid(support) && canReach(support, face)) {
                    return new BlockData(support, face);
                }
            }
        }
        return null;
    }

    private boolean isPosSolid(BlockPos pos) {
        Block block = mc.theWorld.getBlockState(pos).getBlock();
        return !UNSUPPORTABLE.contains(block) && !block.getMaterial().isReplaceable();
    }

    private boolean canReach(BlockPos support, EnumFacing face) {
        Vec3 center = faceCenter(support, face);
        double dx = center.xCoord - mc.thePlayer.posX;
        double dy = center.yCoord - (mc.thePlayer.posY + mc.thePlayer.getEyeHeight());
        double dz = center.zCoord - mc.thePlayer.posZ;
        return dx * dx + dy * dy + dz * dz <= 4.5D * 4.5D;
    }

    private static Vec3 faceCenter(BlockPos pos, EnumFacing face) {
        Vec3i dir = face.getDirectionVec();
        return new Vec3(pos.getX() + 0.5D + dir.getX() * 0.5D,
                pos.getY() + 0.5D + dir.getY() * 0.5D,
                pos.getZ() + 0.5D + dir.getZ() * 0.5D);
    }

    /** 点击位置：Novoline MathHelper.getVec3 —— 方块角点 + 随机偏移（落在被点击面内）。 */
    private static Vec3 getHitVec(BlockPos pos, EnumFacing facing) {
        double x = pos.getX(), y = pos.getY(), z = pos.getZ();
        double random = ThreadLocalRandom.current().nextDouble();

        if (facing == EnumFacing.NORTH) {
            x += random;
        } else if (facing == EnumFacing.SOUTH) {
            x += random;
            z += 1.0;
        } else if (facing == EnumFacing.WEST) {
            z += random;
        } else if (facing == EnumFacing.EAST) {
            z += random;
            x += 1.0;
        }

        if (facing == EnumFacing.UP) {
            x += random;
            z += random;
            y += 1.0;
        } else {
            y += random;
        }

        return new Vec3(x, y, z);
    }

    // ================================================================
    //  辅助
    // ================================================================

    private boolean isMoving() {
        return mc.thePlayer.moveForward != 0 || mc.thePlayer.moveStrafing != 0;
    }

    private double distY(double y) {
        double d = mc.thePlayer.posY - y;
        return MathHelper.sqrt_double(d * d);
    }

    private boolean isOnGround(double height) {
        return !mc.theWorld.getCollidingBoundingBoxes(mc.thePlayer,
                mc.thePlayer.getEntityBoundingBox().offset(0.0D, -height, 0.0D)).isEmpty();
    }

    /** 移动方向的反向 yaw（Novoline getYawBackward）。 */
    private float getYawBackward() {
        float yaw = MathHelper.wrapAngleTo180_float(mc.thePlayer.rotationYaw);
        float strafe = mc.thePlayer.movementInput.moveStrafe;
        float forward = mc.thePlayer.movementInput.moveForward;

        if (forward != 0) {
            if (strafe < 0) {
                yaw += forward < 0 ? 135 : 45;
            } else if (strafe > 0) {
                yaw -= forward < 0 ? 135 : 45;
            } else if (forward < 0) {
                yaw -= 180;
            }
        } else {
            if (strafe < 0) {
                yaw += 90;
            } else if (strafe > 0) {
                yaw -= 90;
            }
        }
        return MathHelper.wrapAngleTo180_float(yaw - 180);
    }

    private void sendPacket(net.minecraft.network.Packet<?> packet) {
        mc.getNetHandler().getNetworkManager().sendPacket(packet);
    }

    private void resetBps() {
        placeTimes.clear();
    }

    /** 近 1s 内成功放块次数 = 瞬时 BPS。 */
    private float instantaneousBps(long now) {
        while (!placeTimes.isEmpty() && placeTimes.peekFirst() < now - RATE_WINDOW_MS) {
            placeTimes.pollFirst();
        }
        return placeTimes.size();
    }

    @Event(Priority.HIGH)
    public void onRender2D(Render2DEvent e) {
        if (mc.thePlayer == null) return;

        // 独立 BPS 面板（出现 / 收起动画）由常驻 ScaffoldBpsOverlay 驱动；
        // 这里只维护灵动岛进度面板的 post / remove。
        boolean active = this.isEnabled() && blockCount.isEnabled();
        if (active && DynamicIsland.INSTANCE.isEnabled()) {
            long now = System.currentTimeMillis();
            float bps = instantaneousBps(now);
            int count = getBlockCount();
            float remaining = currentRemaining();
            String detail = String.format(Locale.ROOT, "%.1f BPS · %d blocks", bps, count);
            DynamicIslandManager.postScaffold(detail, remaining, null,
                    new String[]{String.valueOf(count),
                            String.format(Locale.ROOT, "%.1f BPS", bps),
                            Math.round(remaining * 100) + "% remaining"});
        } else {
            DynamicIslandManager.remove(DynamicIslandState.SCAFFOLD_KEY);
        }
    }

    /**
     * 无灵动岛时的独立 BPS 波浪面板：布局 / 配色与灵动岛的 BPS 面板完全一致
     * （Blocks + 剩余方块数 / BPS + 剩余百分比 + 状态点 / 底部正弦波进度条），
     * 整体居中放在准星下方。
     */
    void drawStandaloneHud(Render2DEvent e, boolean frozen) {
        float appear = appearAnim.get();
        if (appear <= 0.01f) return;

        final Font font = Fonts.SPACE_GROTESK_MEDIUM;
        final float TITLE_SIZE = 10f;
        final float COUNT_SIZE = 12f;
        final float BPS_SIZE = 10f;
        final float PCT_SIZE = 8f;
        final float PAD_X = 11f;
        final float PANEL_H = DynamicIslandState.SCAFFOLD_HEIGHT;
        final float RADIUS = DynamicIslandState.RADIUS;
        final float GAP_BELOW_CROSSHAIR = 18f;

        long now = System.currentTimeMillis();
        float bps = instantaneousBps(now);
        float remaining = currentRemaining();
        String countText = String.valueOf(getBlockCount());
        String bpsText = String.format(Locale.ROOT, "%.1f BPS", bps);
        String remainText = Math.round(remaining * 100) + "% remaining";
        if (frozen) {
            // 收起动画期间冻结最后一帧数据，避免 BPS / 方块数 / 进度条突变
            countText = hudData.countText;
            bpsText = hudData.bpsText;
            remainText = hudData.remainText;
        } else {
            hudData.capture(countText, bpsText, remainText, remaining);
            progressAnim.update(remaining);
        }

        float textW = Math.max(
                RenderUtil.getStringWidth("Blocks", TITLE_SIZE, font)
                        + RenderUtil.getStringWidth(countText, COUNT_SIZE, font) + 12f,
                RenderUtil.getStringWidth(bpsText, BPS_SIZE, font) + 10f
                        + RenderUtil.getStringWidth(remainText, PCT_SIZE, font) + 6f);
        float fullW = PAD_X + textW + PAD_X;

        // ★ 从中间展开：当前宽 = fullW * appear
        float curW = fullW * appear;
        float srW = e.getSr().getScaledWidth();
        float srH = e.getSr().getScaledHeight();
        float x = (srW - curW) / 2f;
        float y = Math.min(srH / 2f + GAP_BELOW_CROSSHAIR, srH - PANEL_H - 4f);
        y += (1f - appear) * 3f;   // 出现时轻微上浮

        int ink = RenderUtil.withAlpha(DynamicIslandPainter.TEXT, appear);
        int muted = RenderUtil.withAlpha(DynamicIslandPainter.MUTED_TEXT, appear);
        int track = RenderUtil.withAlpha(DynamicIslandPainter.DIM_LINE, appear);

        // 1) 同步模糊（GL 队列在 NVG 帧前；curW 随展开动画变，模糊区域也跟着变）
        if (BlurRenderer.isAvailable() && curW > 4f) {
            final float bx = x, by = y, bw = curW, bh = PANEL_H, br = RADIUS;
            NanoVGQueue.gl(() -> BlurRenderer.render(bx, by, bw, bh, br));
        }

        // 2) 阴影
        RenderUtil.drawDropShadow(x, y, curW, PANEL_H, 2f, 1.5f, RADIUS,
                RenderUtil.withAlpha(0x40000000, appear));

        // 3) 10% 白底 + 细描边
        RenderUtil.drawRoundedRect(x, y, curW, PANEL_H, RADIUS,
                RenderUtil.withAlpha(0x1AFFFFFF, appear));
        RenderUtil.drawRoundedOutline(x, y, curW, PANEL_H, RADIUS, 1f, 0,
                RenderUtil.withAlpha(0x26FFFFFF, appear));

        // ★ 文字在 appear > 0.5 后才画（淡入 + 防「展开中文字挤成一团」）
        if (appear > 0.5f) {
            float textAlpha = Math.min(1f, (appear - 0.5f) * 2f);
            int ink2 = RenderUtil.withAlpha(DynamicIslandPainter.TEXT, textAlpha);
            int muted2 = RenderUtil.withAlpha(DynamicIslandPainter.MUTED_TEXT, textAlpha);

            float left = x + PAD_X;
            float right = x + curW - PAD_X;
            float span = right - left;

            // 第一行
            RenderUtil.drawStringVCentered("Blocks", left, y + 12f, ink2, TITLE_SIZE, font);
            RenderUtil.drawStringVCentered(countText,
                    right - RenderUtil.getStringWidth(countText, COUNT_SIZE, font),
                    y + 12f, ink2, COUNT_SIZE, font);

            // 第二行
            RenderUtil.drawStringVCentered(bpsText, left, y + 25f, ink2, BPS_SIZE, font);
            float bpsW = RenderUtil.getStringWidth(bpsText, BPS_SIZE, font);
            RenderUtil.drawStringVCentered(remainText, left + bpsW + 10f, y + 25f, muted2, PCT_SIZE, font);
            RenderUtil.drawRoundedRect(right - 3f, y + 23.5f, 3f, 3f, 1.5f, ink2);

            // 底部正弦波进度条（单路径平滑描边 + 进度段柔光）
            float waveY = y + 40f;
            float amp = 2.6f;
            float period = 22f;
            float stroke = 1.8f;
            RenderUtil.drawWave(left, waveY, span, amp, period, stroke, track);

            float progress = Math.max(0f, Math.min(1f, progressAnim.get()));
            float filled = span * progress;
            if (filled > 0.5f) {
                // 柔光底层：同一条曲线加宽 + 低 alpha，让进度段有轻微发光感
                RenderUtil.drawWave(left, waveY, filled, amp, period, stroke * 2.8f,
                        RenderUtil.withAlpha(ink2, 0.18f));
                RenderUtil.drawWave(left, waveY, filled, amp, period, stroke, ink2);
                float endY = waveY - (float) Math.sin(filled / period * Math.PI * 2f) * amp;
                RenderUtil.drawCircle(left + filled, endY, 4.6f, RenderUtil.withAlpha(ink2, 0.16f));
                RenderUtil.drawCircle(left + filled, endY, 1.8f, ink2);
            }
        }
    }

    private String currentDetail() {
        long now = System.currentTimeMillis();
        float bps = instantaneousBps(now);
        int count = getBlockCount();
        return String.format(Locale.ROOT, "%.1f BPS · %d blocks", bps, count);
    }

    private float currentRemaining() {
        int count = getBlockCount();
        if (count > maxBlockCount) maxBlockCount = count;
        return maxBlockCount > 0 ? Math.min(1f, count / (float) maxBlockCount) : 0f;
    }


    private static final class BlockData {
        private final BlockPos position;
        private final EnumFacing facing;

        private BlockData(BlockPos position, EnumFacing facing) {
            this.position = position;
            this.facing = facing;
        }
    }
}
