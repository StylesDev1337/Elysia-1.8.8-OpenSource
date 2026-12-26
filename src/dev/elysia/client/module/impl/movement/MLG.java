package dev.elysia.client.module.impl.movement;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.EventState;
import dev.elysia.client.event.events.MotionEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.util.client.TimerUtil;
import dev.elysia.client.util.player.FallingPlayer;
import dev.elysia.client.util.rotation.Rotation;
import dev.elysia.client.util.rotation.RotationUtil;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

/**
 * MLG —— 高空坠落时自动在落点放水免摔。
 *
 * <p>关键点：
 * <ul>
 *   <li><b>落点预测</b>：用 {@link FallingPlayer#findCollision} 模拟未来轨迹，得到真正要落地的方块。
 *       旧实现从脚下垂直往下 raytrace —— 只要有一点水平速度，水就放在了别的列，落地照样摔死（成功率 0 的主因）。</li>
 *   <li><b>同 tick 出手</b>：检测到落点的这一个 tick 内就设朝向+切槽（PRE），C03 带朝向发出后
 *       立刻在 POST 发 C08 —— 旧实现检测与放置分两个 tick，下落快时落地伤害已经结算，水才放下去。</li>
 *   <li><b>放水方式</b>：水桶只有 {@code onItemRightClick}（无 {@code onItemUse}），必须发
 *       {@code direction=255} 的 C08 → 服务端 {@code tryUseItem → onItemRightClick}，
 *       用服务端玩家朝向做 5 格 raycast。因此瞄准点距眼睛必须 < 5（这里留余量 4.9），
 *       且朝向要在 C03 之前由 {@link RotationUtil#setTargetRotation} 设好（沉默旋转）。</li>
 * </ul>
 */
public class MLG extends Module {
    public static final MLG INSTANCE = new MLG();

    public final Slider range = new Slider("Range", 3.0f, 1.0f, 5.0f, 0.1f);
    public final Switch autoPickup = new Switch("Auto Pickup", true);

    private enum State { NONE, PLACING, WAIT_LANDING, PICKING }
    private State state = State.NONE;

    private int waterSlot = -1;
    private int prevSlot = -1;
    private final TimerUtil pickupTimer = new TimerUtil();

    /** PRE 已设好朝向/切好槽，POST 需要发包。 */
    private boolean pendingUse;

    /** 服务端 raycast 只有 5 格，瞄准点距眼睛留 0.1 格余量（正好 5.0 会因终点落点判定打空）。 */
    private static final double SERVER_RAY_LIMIT = 4.9;

    protected MLG() {
        super("MLG", Category.MOVEMENT);
        initialize();
    }

    @Event
    public void onMotion(MotionEvent event) {
        if (mc.thePlayer == null || mc.theWorld == null) return;
        if (!isEnabled()) return;
        if (Scaffold.INSTANCE.isEnabled()) return;

        if (mc.thePlayer.capabilities.isFlying) {
            resetState();
            return;
        }

        if (event.getState() == EventState.PRE) {
            onPre();
        } else if (pendingUse) {
            onPostUse();
        }
    }

    // ============================================================
    //  PRE：状态推进 + 检测落点 + 设朝向 + 切槽
    // ============================================================
    private void onPre() {
        switch (state) {
            case NONE:
                tryStartPlacing();
                break;

            case PLACING:
                // 正常情况下 POST 会在同一 tick 内消费 pendingUse，此分支只做兜底。
                if (!pendingUse) {
                    tryStartPlacing();
                }
                break;

            case WAIT_LANDING:
                // 落地/入水后等 200ms 让服务端同步水方块，再决定是否收水
                if ((mc.thePlayer.onGround || mc.thePlayer.isInWater()) && pickupTimer.hasReached(200)) {
                    if (autoPickup.getValue()) {
                        state = State.PICKING;
                        pickupTimer.reset();
                    } else {
                        resetState();
                    }
                }
                break;

            case PICKING:
                if (!pickupTimer.hasReached(100)) break;
                // 人又掉下去了就别乱收
                if (!mc.thePlayer.onGround && !mc.thePlayer.isInWater()) {
                    resetState();
                    break;
                }
                // 放水成功后原槽位是空桶；若还是水桶说明上次没放出去，收水没有意义
                ItemStack slotStack = mc.thePlayer.inventory.getStackInSlot(waterSlot);
                if (waterSlot == -1 || slotStack == null || slotStack.getItem() != Items.bucket) {
                    resetState();
                    break;
                }
                if (mc.thePlayer.inventory.currentItem != waterSlot) {
                    switchSlot(waterSlot);
                }
                // 垂直向下看：空桶 onItemRightClick(useLiquids=true) 会 raycast 打到脚下方块的水
                RotationUtil.setTargetRotation(new Rotation(mc.thePlayer.rotationYaw, 88.0f), 2);
                pendingUse = true;
                break;
        }
    }

    /**
     * 检测坠落 → 预测落点 → 同 tick 内设朝向、切水桶、挂上 POST 发包。
     * 任一条件不满足就等下一 tick（人还在空中，条件会随下落逐步满足）。
     */
    private void tryStartPlacing() {
        if (mc.thePlayer.onGround || mc.thePlayer.isInWater()) {
            waterSlot = -1;
            return;
        }
        if (mc.thePlayer.motionY >= -0.1) return;

        int slot = findWaterSlot();
        if (slot == -1) return;

        // 预测落点（含水平漂移）：返回将要踩上去的方块（顶面 UP 命中）
        BlockPos landing = new FallingPlayer(mc.thePlayer).findCollision(20);
        if (landing == null) return;

        // 脚底到落点顶面的垂直距离
        double feetDist = mc.thePlayer.posY - (landing.getY() + 1.0);
        // 触发距离：Range 设定，但下落快时要提前按 |motionY| 触发，否则等满足 Range 时已经落地
        double trigger = Math.max(range.getValue(), Math.abs(mc.thePlayer.motionY));
        if (feetDist > trigger) return;

        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0f);
        // 瞄准落点顶面中心：服务端沿此朝向 raycast 打到该面 → sideHit=UP → 水放在落点列
        Vec3 target = new Vec3(landing.getX() + 0.5, landing.getY() + 1.0, landing.getZ() + 0.5);
        // 服务端 ray 只有 5 格，打不到就等下一 tick（距离会随下落变近）
        if (eyes.distanceTo(target) > SERVER_RAY_LIMIT) return;

        waterSlot = slot;
        prevSlot = mc.thePlayer.inventory.currentItem;

        RotationUtil.setTargetRotation(getRotation(target), 2);
        if (mc.thePlayer.inventory.currentItem != waterSlot) {
            switchSlot(waterSlot);
        }
        pendingUse = true;
        state = State.PLACING;
    }

    // ============================================================
    //  POST：C03 已带朝向发出，此时发 direction=255 的 use 包
    // ============================================================
    private void onPostUse() {
        pendingUse = false;

        ItemStack held = mc.thePlayer.getHeldItem();
        if (held != null && (held.getItem() == Items.water_bucket || held.getItem() == Items.bucket)) {
            // direction=255（单参构造）→ 服务端 tryUseItem → onItemRightClick
            mc.getNetHandler().getNetworkManager().sendPacket(new C08PacketPlayerBlockPlacement(held));
            mc.thePlayer.swingItem();
        }

        if (state == State.PLACING) {
            // 放完水切回原槽，进入等待落地
            if (prevSlot != -1 && prevSlot != mc.thePlayer.inventory.currentItem) {
                switchSlot(prevSlot);
            }
            state = State.WAIT_LANDING;
            pickupTimer.reset();
        } else if (state == State.PICKING) {
            resetState();
        }
    }

    // ============================================================
    //  工具
    // ============================================================

    private void switchSlot(int slot) {
        mc.thePlayer.inventory.currentItem = slot;
        mc.getNetHandler().getNetworkManager().sendPacket(new C09PacketHeldItemChange(slot));
    }

    private Rotation getRotation(Vec3 pos) {
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0f);
        double dx = pos.xCoord - eyes.xCoord;
        double dy = pos.yCoord - eyes.yCoord;
        double dz = pos.zCoord - eyes.zCoord;
        double dist = MathHelper.sqrt_double(dx * dx + dz * dz);

        float yaw = (float) (Math.atan2(dz, dx) * 180.0D / Math.PI) - 90.0F;
        float pitch = (float) -(Math.atan2(dy, dist) * 180.0D / Math.PI);
        return new Rotation(yaw, pitch);
    }

    private int findWaterSlot() {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.thePlayer.inventory.getStackInSlot(i);
            if (stack != null && stack.getItem() == Items.water_bucket) {
                return i;
            }
        }
        return -1;
    }

    private void resetState() {
        if (prevSlot != -1 && prevSlot != mc.thePlayer.inventory.currentItem) {
            switchSlot(prevSlot);
        }
        state = State.NONE;
        waterSlot = -1;
        prevSlot = -1;
        pendingUse = false;
    }

    @Override
    protected void onDisable() {
        resetState();
    }
}
