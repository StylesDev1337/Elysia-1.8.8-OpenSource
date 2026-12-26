package dev.elysia.client.module.impl.movement;

import dev.elysia.client.nvg.NanoVGQueue;
import dev.elysia.client.nvg.font.Font;
import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.event.Event;
import dev.elysia.client.event.EventState;
import dev.elysia.client.event.Priority;
import dev.elysia.client.event.events.*;
import dev.elysia.client.gui.island.DynamicIslandManager;
import dev.elysia.client.gui.island.DynamicIslandPainter;
import dev.elysia.client.gui.island.DynamicIslandState;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.impl.render.DynamicIsland;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.nvg.render.BlurRenderer;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.client.MathUtil;
import dev.elysia.client.util.client.SmoothFloat;
import dev.elysia.client.util.player.ChatUtil;
import dev.elysia.client.util.player.FallingPlayer;
import dev.elysia.client.util.player.InventoryUtil;
import dev.elysia.client.util.rotation.Rotation;
import dev.elysia.client.util.rotation.RotationUtil;
import lombok.Getter;
import net.minecraft.block.Block;
import net.minecraft.block.BlockAir;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.network.play.server.S12PacketEntityVelocity;
import net.minecraft.util.*;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;

public class TellyBridge extends Module {
    public static final TellyBridge INSTANCE = new TellyBridge();

    public final Switch switchBack = new Switch("Switch Back", "", true);
    public final Switch blockCount = new Switch("Block Count", "", true);
    protected final Switch debug = new Switch("Debug", "", false);

    public TellyBridge() {
        super("TellyBridge", Category.MOVEMENT);
        initialize();
    }

    public static final List<Block> invalidBlocks = Arrays.asList(Blocks.enchanting_table, Blocks.chest, Blocks.ender_chest,
            Blocks.trapped_chest, Blocks.anvil, Blocks.sand, Blocks.web, Blocks.torch,
            Blocks.crafting_table, Blocks.furnace, Blocks.waterlily, Blocks.dispenser,
            Blocks.stone_pressure_plate, Blocks.wooden_pressure_plate, Blocks.noteblock,
            Blocks.dropper, Blocks.tnt, Blocks.standing_banner, Blocks.wall_banner, Blocks.redstone_torch, Blocks.crafting_table);

    public int baseY = -1;
    private int slot;
    private boolean canPlace;
    public int bigVelocityTick = 0;
    private int rotateCount = 0;
    private BlockPos blockPos;
    private BlockPos lastBlockPos;
    private EnumFacing enumFacing;
    private EnumFacing lastEnumFacing;
    @Getter
    private int offGroundTicks = 0;

    // ---- 动画 ----
    /** 面板出现/消失：0=收起，1=完全展开（由常驻 ScaffoldBpsOverlay 驱动，禁用后也能播完收起）。 */
    final SmoothFloat appearAnim = new SmoothFloat(0f, 16f);
    /** 波浪进度：平滑逼近 remaining。 */
    final SmoothFloat progressAnim = new SmoothFloat(0f, 5f);
    /** 收起期间冻结的最后一帧显示数据。 */
    final ScaffoldBpsOverlay.PanelData hudData = new ScaffoldBpsOverlay.PanelData();

    // ---- BPS 统计 ----
    private static final long RATE_WINDOW_MS = 1000L;
    /** 放块时间戳（ms）。 */
    private final java.util.ArrayDeque<Long> placeTimes = new java.util.ArrayDeque<>();
    /** 本次启用时的方块基数。 */
    private int maxBlockCount;

    @Override
    protected void onEnable() {
        // 出现动画交给常驻 ScaffoldBpsOverlay：禁用时从当前值平滑收起，快速重开也能无缝接回
        progressAnim.reset(0f);
        if (mc.thePlayer == null) return;
        lastBlockPos = null;
        blockPos = null;
        this.slot = mc.thePlayer.inventory.currentItem;
        baseY = -1;
        canPlace = true;
        bigVelocityTick = 0;
        resetBps();
        maxBlockCount = getBlockCount();
    }

    @Override
    protected void onDisable() {
        DynamicIslandManager.remove(DynamicIslandState.SCAFFOLD_KEY);
        // 不重置 appearAnim：由 ScaffoldBpsOverlay 接管，播完收起动画
        resetBps();
        if (mc.thePlayer == null) return;
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindSneak.getKeyCode(), false);
        mc.thePlayer.inventory.currentItem = slot;
    }

    @Event(Priority.HIGH)
    public void onRender2D(Render2DEvent e) {
        if (mc.thePlayer == null) return;

        // 独立 BPS 面板（出现 / 收起动画）由常驻 ScaffoldBpsOverlay 驱动；
        // 这里只维护灵动岛进度面板的 post / remove。
        boolean active = this.isEnabled() && blockCount.getValue();
        if (active && DynamicIsland.INSTANCE.isEnabled()) {
            long now = System.currentTimeMillis();
            float bps = instantaneousBps(now);
            int count = getBlockCount();
            float remaining = currentRemaining();
            String detail = String.format(Locale.ROOT, "%.1f BPS · %d blocks", bps, count);
            String[] extras = {
                    String.valueOf(count),
                    String.format(Locale.ROOT, "%.1f BPS", bps),
                    Math.round(remaining * 100) + "% remaining"
            };
            DynamicIslandManager.postScaffold(detail, remaining, null, extras);
        } else {
            DynamicIslandManager.remove(DynamicIslandState.SCAFFOLD_KEY);
        }
    }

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

        // ★ 从中间展开
        float curW = fullW * appear;
        float srW = e.getSr().getScaledWidth();
        float srH = e.getSr().getScaledHeight();
        float x = (srW - curW) / 2f;
        float y = Math.min(srH / 2f + GAP_BELOW_CROSSHAIR, srH - PANEL_H - 4f);
        y += (1f - appear) * 3f;

        int bg = RenderUtil.withAlpha(DynamicIslandPainter.BACKGROUND, appear);
        int ink = RenderUtil.withAlpha(DynamicIslandPainter.TEXT, appear);
        int muted = RenderUtil.withAlpha(DynamicIslandPainter.MUTED_TEXT, appear);
        int track = RenderUtil.withAlpha(DynamicIslandPainter.DIM_LINE, appear);

        RenderUtil.drawDropShadow(x, y, curW, PANEL_H, 2f, 1.5f, RADIUS,
                RenderUtil.withAlpha(0x40000000, appear));
        if (BlurRenderer.isAvailable()) {
            final float bx = x, by = y, bw = curW, bh = PANEL_H, br = RADIUS;
            NanoVGQueue.gl(() -> BlurRenderer.render(bx, by, bw, bh, br));
        }

// 10% alpha 白底 + 细描边（保持和通知一致）
        RenderUtil.drawRoundedRect(x, y, curW, PANEL_H, RADIUS,
                RenderUtil.withAlpha(0x1AFFFFFF, appear));
        RenderUtil.drawRoundedOutline(x, y, curW, PANEL_H, RADIUS, 1f, 0,
                RenderUtil.withAlpha(0x26FFFFFF, appear));

        if (appear > 0.5f) {
            float textAlpha = Math.min(1f, (appear - 0.5f) * 2f);
            int ink2 = RenderUtil.withAlpha(DynamicIslandPainter.TEXT, textAlpha);
            int muted2 = RenderUtil.withAlpha(DynamicIslandPainter.MUTED_TEXT, textAlpha);

            float left = x + PAD_X;
            float right = x + curW - PAD_X;
            float span = right - left;

            RenderUtil.drawStringVCentered("Blocks", left, y + 12f, ink2, TITLE_SIZE, font);
            RenderUtil.drawStringVCentered(countText,
                    right - RenderUtil.getStringWidth(countText, COUNT_SIZE, font),
                    y + 12f, ink2, COUNT_SIZE, font);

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
                RenderUtil.drawWave(left, waveY, filled, amp, period, stroke * 2.8f,
                        RenderUtil.withAlpha(ink2, 0.18f));
                RenderUtil.drawWave(left, waveY, filled, amp, period, stroke, ink2);
                float endY = waveY - (float) Math.sin(filled / period * Math.PI * 2f) * amp;
                RenderUtil.drawCircle(left + filled, endY, 4.6f, RenderUtil.withAlpha(ink2, 0.16f));
                RenderUtil.drawCircle(left + filled, endY, 1.8f, ink2);
            }
        }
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

    /** 0~1 剩余百分比。 */
    private float currentRemaining() {
        int count = getBlockCount();
        if (count > maxBlockCount) maxBlockCount = count;
        return maxBlockCount > 0 ? Math.min(1f, count / (float) maxBlockCount) : 0f;
    }

    @Event
    public void onUpdate(UpdateEvent e) {
        BlockPos playerPos = new BlockPos(mc.thePlayer);
        IBlockState state = mc.theWorld.getBlockState(playerPos);
        if (state.getBlock() != Blocks.air && state.getBlock().isPassable(mc.theWorld, playerPos)) return;

        if (mc.thePlayer.ticksExisted <= 5) return;

        if (bigVelocityTick > 0) {
            bigVelocityTick--;
        }
        if (mc.thePlayer.onGround && bigVelocityTick <= 30) {
            bigVelocityTick = 0;
        }

        double motion = Math.max(mc.thePlayer.motionX, mc.thePlayer.motionZ);
        if (motion <= 0.4) {
            if (Math.abs(mc.thePlayer.motionX) < 0.03 || Math.abs(mc.thePlayer.motionZ) < 0.03) {
                if (!mc.thePlayer.onGround && getOffGroundTicks() <= 2) return;
            } else {
                if (!mc.thePlayer.onGround && getOffGroundTicks() <= 1) return;
            }
        }

        if (baseY == -1 || baseY > (int) mc.thePlayer.posY - 1 || bigVelocityTick > 0
                || mc.thePlayer.onGround || mc.gameSettings.keyBindJump.isKeyDown()) {
            baseY = (int) mc.thePlayer.posY - 1;
        }

        this.findBlock();
        if (!InventoryUtil.switchBlock()) return;

        canPlace = mc.thePlayer.onGround || !mc.gameSettings.keyBindJump.isKeyDown() || getOffGroundTicks() >= 2;
        if (mc.gameSettings.keyBindJump.isKeyDown() && !canPlace) {
            return;
        }

        if (blockPos != null) {
            boolean reachable = true;
            if (mc.thePlayer.motionY < -0.1) {
                FallingPlayer fallingPlayer = new FallingPlayer(mc.thePlayer);
                fallingPlayer.calculate(2);
                if (blockPos.getY() > fallingPlayer.getY()) {
                    reachable = false;
                }
            }

            if ((!reachable || bigVelocityTick > 0) && rotateCount <= 8) {
                Rotation rotation = RotationUtil.getRotationBlock(blockPos, 0F);
                if (debug.getValue()) {
                    ChatUtil.info("working " + rotateCount);
                }
                rotateCount++;
                mc.getNetHandler().getNetworkManager().sendPacket(
                        new C03PacketPlayer.C05PacketPlayerLook(rotation.yaw, rotation.pitch, mc.thePlayer.onGround)
                );
                place(false);
                this.onUpdate(e);
            } else {
                Rotation rotation = RotationUtil.getRotationBlock(blockPos, 1F);
                rotateCount = 0;
                RotationUtil.setTargetRotation(rotation, 0);
                place(false);
            }
        }

        if (mc.thePlayer.isSpectator()) {
            this.setEnabled(false);
        }
    }

    @Event
    public void onMoveInput(MoveInputEvent e) {
        if (mc.thePlayer.onGround && e.getMoveForward() > 0 && !mc.gameSettings.keyBindJump.isKeyDown()) {
            e.setJump(true);
        }
    }

    private void place(boolean rotate) {
        if (!canPlace) {
            return;
        }
        if (!InventoryUtil.switchBlock()) return;

        if (blockPos != null) {
            ItemStack held = mc.thePlayer.getHeldItem();
            if (mc.playerController.onPlayerRightClick(
                    mc.thePlayer, mc.theWorld, held, blockPos, enumFacing,
                    getVec3(blockPos, enumFacing))) {
                placeTimes.addLast(System.currentTimeMillis());   // ★ 记一次
                mc.thePlayer.swingItem();
            }
            if (this.blockPos != null) {
                this.lastBlockPos = this.blockPos;
            }
            if (this.enumFacing != null) {
                this.lastEnumFacing = this.enumFacing;
            }
            blockPos = null;
            if (rotate) {
                RotationUtil.setTargetRotation(
                        new Rotation(mc.thePlayer.rotationYaw, mc.thePlayer.rotationPitch), 0);
            }
        }
    }
    @Event
    public void onPacket(PacketEvent event) {
        if (event.getPacket() instanceof S12PacketEntityVelocity) {
            S12PacketEntityVelocity velocity = (S12PacketEntityVelocity) event.getPacket();
            if (mc.thePlayer != null && velocity.getEntityID() == mc.thePlayer.getEntityId()) {
                Vec3 vec = new Vec3(velocity.getMotionX() / 8000D, 0, velocity.getMotionZ() / 8000D);
                double strength = vec.lengthVector();
                if (strength >= 1.5D) {
                    ChatUtil.info("bye bro: " + strength);
                    bigVelocityTick = 60;
                }
            }
        }
    }

    @Event
    public void onMotion(MotionEvent event) {
        if (event.getState() == EventState.PRE) {
            offGroundTicks = mc.thePlayer.onGround ? 0 : offGroundTicks + 1;
        }
        if (event.getState() == EventState.POST && switchBack.getValue()) {
            if (mc.thePlayer.inventory.currentItem != slot) {
                mc.getNetHandler().getNetworkManager().sendPacket(new C09PacketHeldItemChange(slot));
                mc.thePlayer.inventory.currentItem = slot;
            }
        }
    }

    private void findBlock() {
        Vec3 baseVec = mc.thePlayer.getPositionEyes(2F);
        BlockPos base = new BlockPos(baseVec.xCoord, baseY + 0.1f, baseVec.zCoord);
        int baseX = base.getX();
        int baseZ = base.getZ();

        AxisAlignedBB box = mc.theWorld.getBlockState(base).getBlock()
                .getCollisionBoundingBox(mc.theWorld, base, mc.theWorld.getBlockState(base));
        if (box != null && box.maxY >= base.getY() + 1.0) return;
        if (checkBlock(baseVec, base)) {
            return;
        }

        for (int d = 1; d <= 6; d++) {
            if (checkBlock(baseVec, new BlockPos(baseX, baseY - d, baseZ))) {
                return;
            }
            for (int x = 1; x <= d; x++) {
                for (int z = 0; z <= d - x; z++) {
                    int y = d - x - z;
                    for (int rev1 = 0; rev1 <= 1; rev1++) {
                        for (int rev2 = 0; rev2 <= 1; rev2++) {
                            if (checkBlock(baseVec, new BlockPos(
                                    baseX + (rev1 == 0 ? x : -x),
                                    baseY - y,
                                    baseZ + (rev2 == 0 ? z : -z)
                            ))) return;
                        }
                    }
                }
            }
        }
    }

    private boolean checkBlock(Vec3 baseVec, BlockPos pos) {
        if (!(mc.theWorld.getBlockState(pos).getBlock() instanceof BlockAir)) return false;

        Vec3 center = new Vec3(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);

        for (EnumFacing face : EnumFacing.values()) {
            Vec3i dirVec = face.getDirectionVec();
            Vec3 hit = center.addVector(dirVec.getX() * 0.5, dirVec.getY() * 0.5, dirVec.getZ() * 0.5);
            BlockPos baseBlock = pos.add(dirVec);

            if (!mc.theWorld.getBlockState(baseBlock).getBlock().isBlockNormalCube()) {
                continue;
            }

            Vec3 relevant = hit.subtract(baseVec);
            if (relevant.xCoord * relevant.xCoord + relevant.yCoord * relevant.yCoord + relevant.zCoord * relevant.zCoord <= 4.5 * 4.5
                    && relevant.dotProduct(new Vec3(dirVec.getX(), dirVec.getY(), dirVec.getZ())) >= 0) {
                blockPos = baseBlock;
                enumFacing = face.getOpposite();
                return true;
            }
        }
        return false;
    }

    public static Vec3 getVec3(BlockPos pos, EnumFacing face) {
        double x = (double) pos.getX() + 0.5;
        double y = (double) pos.getY() + 0.5;
        double z = (double) pos.getZ() + 0.5;
        if (face == EnumFacing.UP || face == EnumFacing.DOWN) {
            x += MathUtil.getRandomInRange(0.3, -0.3);
            z += MathUtil.getRandomInRange(0.3, -0.3);
        } else {
            y += MathUtil.getRandomInRange(0.3, -0.3);
        }
        if (face == EnumFacing.WEST || face == EnumFacing.EAST) {
            z += MathUtil.getRandomInRange(0.3, -0.3);
        }
        if (face == EnumFacing.SOUTH || face == EnumFacing.NORTH) {
            x += MathUtil.getRandomInRange(0.3, -0.3);
        }
        return new Vec3(x, y, z);
    }

    private boolean isValid(final Item item) {
        return item instanceof ItemBlock && !invalidBlocks.contains(((ItemBlock) (item)).getBlock());
    }

    public void getBlock(int switchSlot) {
        for (int i = 9; i < 45; ++i) {
            if (mc.thePlayer.inventoryContainer.getSlot(i).getHasStack()
                    && (mc.currentScreen == null || mc.currentScreen instanceof GuiInventory)) {
                ItemStack is = mc.thePlayer.inventoryContainer.getSlot(i).getStack();
                if (is.getItem() instanceof ItemBlock) {
                    ItemBlock block = (ItemBlock) is.getItem();
                    if (isValid(block)) {
                        if (36 + switchSlot != i) {
                            InventoryUtil.swap(i, switchSlot);
                        }
                        break;
                    }
                }
            }
        }
    }

    public int getBlockCount() {
        int blockCount = 0;
        for (int i = 9; i < 45; ++i) {
            if (mc.thePlayer.inventoryContainer.getSlot(i).getHasStack()) {
                ItemStack is = mc.thePlayer.inventoryContainer.getSlot(i).getStack();
                if (is.getItem() instanceof ItemBlock) {
                    ItemBlock block = (ItemBlock) is.getItem();
                    if (isValid(block)) {
                        blockCount += is.stackSize;
                    }
                }
            }
        }
        return blockCount;
    }
}