package dev.elysia.client.module.impl.movement;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.UpdateEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.util.player.FallingPlayer;
import net.minecraft.block.BlockAir;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;

/**
 * Clutch —— 踩空/高空坠落时的自动自救。
 */
public class Clutch extends Module {
    public static final Clutch INSTANCE = new Clutch();

    /** 冻结最长持续时间（毫秒），超时后放弃并恢复下落。 */
    public final Slider timeout = new Slider("Timeout", 1500f, 300f, 5000f, 50f);
    /** 脚下连续多少格空气才触发。 */
    public final Slider blocks = new Slider("Blocks", 5f, 1f, 35f, 1f);

    /** 用 FallingPlayer 预测落点时最多模拟的 tick 数（约 15 秒，足够覆盖建筑高度上限内的坠落）。 */
    private static final int FALL_PREDICT_TICKS = 300;

    private boolean frozen;
    private boolean scaffoldOpened;
    private boolean armed = true;
    private long frozenAt;

    private Clutch() {
        super("Clutch", Category.MOVEMENT);
        initialize();
    }

    @Override
    protected void onEnable() {
        resetState();
    }

    @Override
    protected void onDisable() {
        release();
    }

    private void resetState() {
        frozen = false;
        scaffoldOpened = false;
        armed = true;
        frozenAt = 0L;
    }

    public boolean isPlayerFrozen(EntityPlayerSP player) {
        return frozen && player != null && player == mc.thePlayer;
    }

    @Event
    public void onUpdate(UpdateEvent e) {
        if (mc.thePlayer == null || mc.theWorld == null) {
            release();
            return;
        }
        EntityPlayerSP player = mc.thePlayer;

        if (frozen) {
            if (player.onGround || player.isDead || player.isSpectator()
                    || player.isInWater() || player.isInLava() || player.isOnLadder()) {
                release();
                return;
            }
            if (scaffoldOpened && !Scaffold.INSTANCE.isEnabled()) {
                release();
                return;
            }
            if (!isBlockAir(underFeet(player))) {
                release();
                return;
            }
            if (System.currentTimeMillis() - frozenAt >= timeout.getValue()) {
                release();
                return;
            }
            player.motionX = 0.0D;
            player.motionY = 0.0D;
            player.motionZ = 0.0D;
            return;
        }

        // 非冻结状态下若 Scaffold 已被手动打开，则不介入（冻结期间由本模块自动打开的除外）
        if (Scaffold.INSTANCE.isEnabled()) {
            return;
        }

        if (player.onGround) {
            armed = true;
            return;
        }
        if (!armed) return;

        if (!shouldTrigger(player)) return;

        armed = false;
        frozen = true;
        frozenAt = System.currentTimeMillis();
        player.motionX = 0.0D;
        player.motionY = 0.0D;
        player.motionZ = 0.0D;
        if (!Scaffold.INSTANCE.isEnabled()) {
            Scaffold.INSTANCE.setEnabled(true);
            scaffoldOpened = true;
        }
    }

    private void release() {
        frozen = false;
        // 无论 frozen 状态如何都尝试收尾，避免自动打开的 Scaffold 遗留为常开
        if (scaffoldOpened) {
            scaffoldOpened = false;
            if (Scaffold.INSTANCE.isEnabled()) {
                Scaffold.INSTANCE.setEnabled(false);
            }
        }
    }

    private boolean shouldTrigger(EntityPlayerSP player) {
        if (player.ticksExisted < 10) return false;
        if (player.onGround || player.isDead || player.isRiding() || player.isSpectator()
                || player.isOnLadder() || player.isInWater() || player.isInLava()
                || player.capabilities.isFlying || player.capabilities.allowFlying) {
            return false;
        }
        if (player.motionY >= 0.0D) return false;

        BlockPos feetBelow = underFeet(player);
        if (!mc.theWorld.isBlockLoaded(feetBelow)) return false;

        int depth = Math.max(1, Math.round(blocks.getValue()));
        for (int i = 0; i < depth; i++) {
            if (!isBlockAir(feetBelow.up(-i))) return false;
        }

        // 用当前水平速度和下坠速度做抛物线下落预测：
        // 只要轨迹能落到下方任意方块上（包括斜向落到旁边的平台），就不触发自救。
        if (willLandOnBlock(player)) return false;
        return true;
    }

    /**
     * 用 {@link FallingPlayer} 按当前速度模拟下落，判断玩家是否会落到方块上。
     * 只取当前速度，不叠加键盘输入，避免把玩家的空中操作算进落点预测。
     */
    private boolean willLandOnBlock(EntityPlayerSP player) {
        FallingPlayer fall = new FallingPlayer(
                player.posX, player.posY, player.posZ,
                player.motionX, player.motionY, player.motionZ,
                player.rotationYaw, 0f, 0f, 0f);
        return fall.findCollision(FALL_PREDICT_TICKS) != null;
    }

    private BlockPos underFeet(EntityPlayerSP player) {
        return new BlockPos(MathHelper.floor_double(player.posX),
                MathHelper.floor_double(player.getEntityBoundingBox().minY) - 1,
                MathHelper.floor_double(player.posZ));
    }

    private boolean isBlockAir(BlockPos pos) {
        if (!mc.theWorld.isBlockLoaded(pos)) return false;
        return mc.theWorld.getBlockState(pos).getBlock() instanceof BlockAir;
    }
}