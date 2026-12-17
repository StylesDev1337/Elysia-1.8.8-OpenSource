package dev.elysia.client.module.impl.combat;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.EventState;
import dev.elysia.client.event.events.MotionEvent;
import dev.elysia.client.event.events.UpdateEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.impl.movement.Scaffold;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import cc.polyfrost.oneconfig.renderer.NanoVGHelper;
import dev.elysia.client.util.client.TimerUtil;
import dev.elysia.client.util.player.FallingPlayer;
import dev.elysia.client.event.events.Render2DEvent;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.player.ChatUtil;
import dev.elysia.client.util.player.MovingPlayer;
import dev.elysia.client.util.rotation.Rotation;
import dev.elysia.client.util.rotation.RotationUtil;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemEgg;
import net.minecraft.item.ItemSnowball;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;


/**
 * ThrowableAura —— 自动朝附近目标扔鸡蛋 / 雪球。
 *
 * <p>投掷时序（关键）：
 * <ul>
 *   <li>PRE：算好朝向并 {@link RotationUtil#setTargetRotation}（沉默旋转）或直接改玩家角度，
 *       切到投掷物槽位 —— 这样本 tick 随后发出的 C03 移动包会带上正确角度；</li>
 *   <li>POST：C03 已发，服务端玩家朝向已更新，此时发 C08(direction=255) 触发
 *       {@code tryUseItem → ItemEgg.onItemRightClick}，服务端用"已更新的朝向"生成 EntityEgg。</li>
 * </ul>
 * 旧实现把 C08 放在 PRE，早于 C03 发出，服务端用的还是旧角度 → 扔偏/扔不中。
 */
public class ThrowableAura extends Module {

    public static final ThrowableAura INSTANCE = new ThrowableAura();

    public final Slider range = new Slider("Range", 4.0f, 1.0f, 8.0f, 0.1f);
    public final Slider delay = new Slider("Delay (ms)", 250f, 50f, 1000f, 10f);

    public final Switch throwEgg = new Switch("Throw Egg", true);
    public final Switch throwSnowball = new Switch("Throw Snowball", true);
    public final Switch silentRotation = new Switch("Silent Rotation", true);
    /** 命中率优化：把玩家自身移动速度计入弹道初速度（服务端投掷物会继承投掷者速度）。 */
    public final Switch usePlayerVelocity = new Switch("Use Player Velocity", true);
    /** debug：每次投掷后打印命中结果（success / missing）。 */
    public final Switch debug = new Switch("Debug", false);

    private final TimerUtil timer = new TimerUtil();

    /** PRE 已经切好槽并算好朝向，等 POST 抛。 */
    private boolean pending;
    private int throwSlot = -1;
    private int restoreSlot = -1;
    private Vec3 predictedLanding;
    private long predictedAt;

    /** debug：本次投掷锁定的目标及其初始 hurtTime，用于判定是否命中。 */
    private int trackedTargetId = -1;
    private int trackedHurtTime;
    private long trackedAt;

    /** 目标较远时切换瞄准点的距离阈值（水平距离，格）。 */
    private static final double FAR_DISTANCE = 6.0D;
    /** 视线上下判定的角度阈值（度）：目标相对玩家视线仰角超过它算“上方”。 */
    private static final double UP_ANGLE = 8.0D;
    private static final double DOWN_ANGLE = -8.0D;


    protected ThrowableAura() {
        super("ThrowableAura", Category.COMBAT);
        initialize();
    }

    @Event
    public void onMotion(MotionEvent event) {
        if (mc.thePlayer == null || mc.theWorld == null) return;
        if (!this.isEnabled()) return;
        if (mc.thePlayer.isUsingItem()) return;

        // 1. Scaffold 开启时不抢槽
        if (Scaffold.INSTANCE.isEnabled()) return;

        // 2. KillAura 正在攻击时不扔
        if (KillAura.INSTANCE.isEnabled() && KillAura.INSTANCE.target != null) {
            return;
        }

        if (event.getState() == EventState.PRE) {
            onPre();
        } else {
            onPost();
        }
    }

    /** debug：投掷后跟踪目标 hurtTime，判定命中并在超时后打印 missing。 */
    @Event
    public void onUpdate(UpdateEvent e) {
        if (trackedTargetId < 0) return;
        Entity target = mc.theWorld.getEntityByID(trackedTargetId);
        if (!(target instanceof EntityLivingBase) || target.isDead) {
            // 目标消失（被击杀/下线）按命中处理
            reportResult(true);
            return;
        }
        EntityLivingBase living = (EntityLivingBase) target;
        if (living.hurtTime > trackedHurtTime) {
            reportResult(true);
            return;
        }
        // 投掷物最多飞 4 秒（80 tick），超时仍未受伤判为 missing
        if (System.currentTimeMillis() - trackedAt > 4000L) {
            reportResult(false);
        }
    }

    private void reportResult(boolean hit) {
        if (debug.isEnabled()) {
            ChatUtil.info(hit ? "§a[ThrowableAura] §fSuccess" : "§c[ThrowableAura] §fMissing");
        }
        trackedTargetId = -1;
    }

    @Event
    public void onRender2D(Render2DEvent e) {
        if (!this.isEnabled() || predictedLanding == null || mc.thePlayer == null) return;

        Vec3 landing = predictedLanding;
        // 世界→屏幕：先转相机相对坐标再 project
        double rx = landing.xCoord - mc.getRenderManager().viewerPosX;
        double ry = landing.yCoord - mc.getRenderManager().viewerPosY;
        double rz = landing.zCoord - mc.getRenderManager().viewerPosZ;

        float factor = RenderUtil.getGuiScale();
        Vec3 projected = RenderUtil.project(factor, rx, ry, rz);
        if (projected == null) return;
        if (projected.zCoord < -1 || projected.zCoord > 1) return;

        float sx = (float) projected.xCoord;
        float sy = (float) projected.yCoord;

        // 渐变：两个 rainbow，柔和→鲜艳
        int c1 = RenderUtil.rainbowSoft();
        int c2 = RenderUtil.rainbowVivid();

        // 落点：外圈 + 内点，颜色用渐变（用圆角矩形的 gradient 或直接两个圆叠加）
        float radius = 5f;
        // 外圈：用小圆环（c2 鲜艳）
        RenderUtil.drawCircleOutline(sx, sy, radius, 1.5f, c2);
        // 内点：小圆（c1 柔和）
        RenderUtil.drawCircle(sx, sy, 2.5f, c1);

        RenderUtil.drawGradientRoundedRect(sx - 4f, sy - 4f, 8f, 8f, c1, c2, 4f, NanoVGHelper.GradientDirection.DOWN);
    }

    private void onPre() {
        pending = false;
        predictedLanding = null;
        if (!timer.hasReached(delay.getValue().longValue())) return;

        EntityLivingBase target = getTarget();
        if (target == null) return;

        int slot = findThrowableSlot();
        if (slot == -1) return;

        // 朝向目标（含弹道、移动预判、方块遮挡检测；无解 = 隔墙/打不到，本次不扔）
        Rotation rotation = rotationTo(target);
        if (rotation == null) return;

        predictedLanding = simulateLanding(rotation);
        predictedAt = System.currentTimeMillis();

        if (silentRotation.getValue()) {
            // 沉默旋转：C03 会用 targetRotation 发包，玩家视角不动
            RotationUtil.setTargetRotation(rotation, 2);
        } else {
            mc.thePlayer.rotationYaw = rotation.yaw;
            mc.thePlayer.rotationPitch = rotation.pitch;
        }

        // 切到投掷物槽（PRE 切好，POST 时手持已是投掷物）
        restoreSlot = mc.thePlayer.inventory.currentItem;
        if (slot != restoreSlot) {
            mc.thePlayer.inventory.currentItem = slot;
            mc.getNetHandler().getNetworkManager().sendPacket(new C09PacketHeldItemChange(slot));
        }
        throwSlot = slot;
        pending = true;

        // debug：记录本次投掷的目标与当前 hurtTime，POST 真正投出后开始计时
        trackedTargetId = target.getEntityId();
        trackedHurtTime = target.hurtTime;
    }

    private void onPost() {
        if (!pending) return;
        pending = false;
        predictedLanding = null;

        // C03（带新朝向）已在 PRE 与 POST 之间发出，服务端朝向已更新。
        // direction=255 → 服务端 processPlayerBlockPlacement 走 tryUseItem → onItemRightClick。
        ItemStack stack = mc.thePlayer.getHeldItem();
        if (stack != null) {
            mc.getNetHandler().getNetworkManager().sendPacket(new C08PacketPlayerBlockPlacement(stack));
            mc.thePlayer.swingItem();
            trackedAt = System.currentTimeMillis();
        }

        // 还原槽位
        if (throwSlot != restoreSlot && restoreSlot >= 0) {
            mc.thePlayer.inventory.currentItem = restoreSlot;
            mc.getNetHandler().getNetworkManager().sendPacket(new C09PacketHeldItemChange(restoreSlot));
        }
        throwSlot = -1;
        restoreSlot = -1;
        timer.reset();
    }

    // ---- 投掷物弹道预测（与 EntityThrowable 物理一致） ----
    /** 鸡蛋 / 雪球初速度。 */
    private static final double THROW_SPEED = 1.5D;
    /** 投掷物生成点：眼睛高度 -0.1。 */
    private static final double THROW_EYE_OFFSET = 0.1D;
    /** 投掷物生成点：沿视线反方向后退 0.16。 */
    private static final double THROW_BACK_OFFSET = 0.16D;
    /** 最多模拟的飞行 tick 数。 */
    private static final int MAX_SIM_TICKS = 80;

    /**
     * 统一的投掷物模拟入口：初速度 = 朝向速度 +（可选）玩家自身速度。
     * <p>1.8.8 原版 EntityThrowable 只用 yaw/pitch 算初速度，但很多服务端/环境会让投掷物
     * 继承投掷者速度，玩家边跑边扔时落点会整体偏移一个 motion。把它计入初速度后，
     * 弹道解算、落点渲染、遮挡检测三处始终用同一套参数，不会出现"算的和扔的不一致"。
     */
    private FallingPlayer newProjectile(double yaw, double pitch) {
        EntityPlayerSP p = mc.thePlayer;
        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(pitch);
        double cosPitch = Math.cos(pitchRad);
        double mx = -Math.sin(yawRad) * cosPitch * THROW_SPEED;
        double my = -Math.sin(pitchRad) * THROW_SPEED;
        double mz = Math.cos(yawRad) * cosPitch * THROW_SPEED;
        if (usePlayerVelocity.isEnabled()) {
            mx += p.motionX;
            my += p.motionY;
            mz += p.motionZ;
        }
        return FallingPlayer.projectile(
                p.posX - Math.cos(yawRad) * THROW_BACK_OFFSET,
                p.posY + (double) p.getEyeHeight() - THROW_EYE_OFFSET,
                p.posZ - Math.sin(yawRad) * THROW_BACK_OFFSET,
                mx, my, mz);
    }

    /**
     * 解算投掷朝向：用 {@link FallingPlayer#projectile} 模拟抛物线、{@link MovingPlayer} 预判目标走位，
     * 扫 yaw/pitch 找到能真正穿过「目标未来碰撞箱」的角度。
     *
     * <p>流程：
     * <ol>
     *   <li>射线检测：眼睛到目标碰撞箱中心被方块挡住 → 直接返回 null（不打）；</li>
     *   <li>用 {@link MovingPlayer} 预估飞行 tick 后目标的位置，据此定初始 yaw（提前量）；</li>
     *   <li>扫描 pitch（粗 2° + 细 0.05°），模拟时目标碰撞箱同步按 MovingPlayer 移动；</li>
     *   <li>按当前解命中的 tick 更新预判位置重解 yaw，迭代两轮；</li>
     *   <li>最终轨迹再做一次方块碰撞验证，被墙挡住/打不中 → 返回 null。</li>
     * </ol>
     */
    private Rotation rotationTo(EntityLivingBase target) {
        EntityPlayerSP p = mc.thePlayer;
        AxisAlignedBB box = target.getEntityBoundingBox().expand(0.3D, 0.3D, 0.3D);

        // ★ 瞄准点：远距离 + 视线上/下方时瞄胸/腿，否则瞄中心
        Vec3 aim = aimPoint(target, box);
        double centerX = aim.xCoord;
        double centerY = aim.yCoord;
        double centerZ = aim.zCoord;

        // 1) 视线射线检测
        Vec3 eye = new Vec3(p.posX, p.posY + (double) p.getEyeHeight(), p.posZ);
        if (mc.theWorld.rayTraceBlocks(eye, aim, false, true, false) != null) {
            return null;
        }

        // 目标未来 MAX_SIM_TICKS tick 的移动轨迹只算一次，所有 pitch 候选共用。
        AimContext ctx = new AimContext(target, box);

        // 2) 初始提前量
        double horiz = Math.sqrt((centerX - p.posX) * (centerX - p.posX) + (centerZ - p.posZ) * (centerZ - p.posZ));
        int flightTicks = MathHelper.clamp_int((int) Math.round(horiz / 1.35D), 1, 20);
        MovingPlayer preview = new MovingPlayer(target);
        preview.calculate(flightTicks);
        double leadX = centerX + (preview.getX() - target.posX);
        double leadZ = centerZ + (preview.getZ() - target.posZ);

        float yaw = 0f;
        float bestPitch = 0f;
        // 3) 两轮：解 yaw → 扫 pitch → 用实际命中 tick 预判目标位置更新 yaw。
        for (int pass = 0; pass < 2; pass++) {
            yaw = solveYaw(leadX, leadZ);
            Float solvedPitch = solvePitch(ctx, yaw);
            if (solvedPitch == null) return null;
            bestPitch = solvedPitch;

            ShotEval eval = evaluateShot(ctx, yaw, bestPitch, false);
            if (eval.hitTick < 0) break;
            MovingPlayer mover = new MovingPlayer(target);
            mover.calculate(eval.hitTick);
            leadX = centerX + (mover.getX() - target.posX);
            leadZ = centerZ + (mover.getZ() - target.posZ);
        }

        // 4) 最终方案带方块碰撞复核：真实飞行路径上撞到方块（或没打中）就不扔。
        ShotEval finalEval = evaluateShot(ctx, yaw, bestPitch, true);
        if (finalEval.miss > 0.0D || finalEval.hitTick < 0) {
            return null;
        }
        return new Rotation(yaw, bestPitch);
    }

    /** 对准目标预判点 (leadX, leadZ)，并迭代修正投掷物生成点沿视线后退 0.16 的偏移。 */
    private float solveYaw(double leadX, double leadZ) {
        EntityPlayerSP p = mc.thePlayer;
        float yaw = yawTo(leadX, leadZ, p.posX, p.posZ);
        for (int i = 0; i < 3; i++) {
            double yawRad = Math.toRadians(yaw);
            double sx = p.posX - Math.cos(yawRad) * THROW_BACK_OFFSET;
            double sz = p.posZ - Math.sin(yawRad) * THROW_BACK_OFFSET;
            yaw = yawTo(leadX, leadZ, sx, sz);
        }
        return yaw;
    }

    private static float yawTo(double tx, double tz, double sx, double sz) {
        return (float) (Math.atan2(tz - sz, tx - sx) * 180.0D / Math.PI) - 90.0F;
    }

    /**
     * 一次弹道评估的结果。
     * miss 是轨迹到目标碰撞箱的最小距离平方（<=0 表示命中）；
     * centerDist 是轨迹到碰撞箱中心的最小距离平方——用于在多个都能命中的 pitch 中
     * 选最居中的解，而不是旧实现里最先碰到的"擦边"解。
     */
    private static final class ShotEval {
        double miss = Double.MAX_VALUE;
        double centerDist = Double.MAX_VALUE;
        int hitTick = -1;
    }

    /** 预计算的移动目标轨迹（相对 tick 0 位置的位移），每次 rotationTo 只算一次。 */
    private final class AimContext {
        final AxisAlignedBB box;
        final double[] dx = new double[MAX_SIM_TICKS + 1];
        final double[] dy = new double[MAX_SIM_TICKS + 1];
        final double[] dz = new double[MAX_SIM_TICKS + 1];
        final double playerX;
        final double playerY;
        final double playerZ;
        final double eyeY;
        final double playerMotionX;
        final double playerMotionY;
        final double playerMotionZ;

        AimContext(EntityLivingBase target, AxisAlignedBB box) {
            this.box = box;
            MovingPlayer mover = new MovingPlayer(target);
            double sx = target.posX, sy = target.posY, sz = target.posZ;
            for (int i = 0; i < MAX_SIM_TICKS; i++) {
                mover.tick();
                dx[i + 1] = mover.getX() - sx;
                dy[i + 1] = mover.getY() - sy;
                dz[i + 1] = mover.getZ() - sz;
            }
            EntityPlayerSP p = mc.thePlayer;
            this.playerX = p.posX;
            this.playerY = p.posY;
            this.playerZ = p.posZ;
            this.eyeY = p.posY + (double) p.getEyeHeight() - THROW_EYE_OFFSET;
            if (usePlayerVelocity.isEnabled()) {
                this.playerMotionX = p.motionX;
                this.playerMotionY = p.motionY;
                this.playerMotionZ = p.motionZ;
            } else {
                this.playerMotionX = 0.0D;
                this.playerMotionY = 0.0D;
                this.playerMotionZ = 0.0D;
            }
        }
    }

    /**
     * 对给定 yaw/pitch 做一次完整弹道评估。
     *
     * <p>物理与原实现完全一致（初速度、后退 0.16、每 tick 0.99 阻力 + 0.03 重力），
     * 但目标轨迹使用预计算的 {@link AimContext} 数组，投掷物状态用局部原始类型变量，
     * 不在每个 pitch 候选里 new FallingPlayer / MovingPlayer。</p>
     *
     * @param checkBlocks 为 true 时逐 tick 做方块射线检测：撞墙处轨迹终止（目标在墙前仍可命中）
     */
    private ShotEval evaluateShot(AimContext ctx, float yaw, float pitch, boolean checkBlocks) {
        AxisAlignedBB box = ctx.box;
        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(pitch);
        double cosPitch = Math.cos(pitchRad);
        double sinPitch = Math.sin(pitchRad);

        double x = ctx.playerX - Math.cos(yawRad) * THROW_BACK_OFFSET;
        double y = ctx.eyeY;
        double z = ctx.playerZ - Math.sin(yawRad) * THROW_BACK_OFFSET;
        double vx = -Math.sin(yawRad) * cosPitch * THROW_SPEED + ctx.playerMotionX;
        double vy = -sinPitch * THROW_SPEED + ctx.playerMotionY;
        double vz = Math.cos(yawRad) * cosPitch * THROW_SPEED + ctx.playerMotionZ;

        ShotEval result = new ShotEval();
        double cx = (box.minX + box.maxX) * 0.5D;
        double cy = (box.minY + box.maxY) * 0.5D;
        double cz = (box.minZ + box.maxZ) * 0.5D;

        for (int tick = 0; tick < MAX_SIM_TICKS; tick++) {
            double pox = x, poy = y, poz = z;
            x += vx;
            y += vy;
            z += vz;
            vx *= 0.99D;
            vy *= 0.99D;
            vz *= 0.99D;
            vy -= 0.03D;

            double maxT = 1.0D;
            if (checkBlocks) {
                MovingObjectPosition hit = mc.theWorld.rayTraceBlocks(
                        new Vec3(pox, poy, poz), new Vec3(x, y, z), false, true, false);
                if (hit != null && hit.hitVec != null) {
                    double segX = x - pox, segY = y - poy, segZ = z - poz;
                    double segSq = segX * segX + segY * segY + segZ * segZ;
                    if (segSq > 1e-12) {
                        double hx = hit.hitVec.xCoord - pox;
                        double hy = hit.hitVec.yCoord - poy;
                        double hz = hit.hitVec.zCoord - poz;
                        double frac = Math.sqrt((hx * hx + hy * hy + hz * hz) / segSq);
                        maxT = Math.max(0.0D, Math.min(1.0D, frac));
                    }
                }
            }

            double dx0 = ctx.dx[tick], dy0 = ctx.dy[tick], dz0 = ctx.dz[tick];
            double ddx = ctx.dx[tick + 1] - dx0;
            double ddy = ctx.dy[tick + 1] - dy0;
            double ddz = ctx.dz[tick + 1] - dz0;

            // 每 tick 飞行约 1.5 格，按 1/4 tick 采样避免跨过目标碰撞箱。
            for (int s = 0; s <= 4; s++) {
                double t = s * 0.25D;
                if (t > maxT + 1e-9) break;
                double tq = Math.min(t, maxT);
                double px = pox + (x - pox) * tq - (dx0 + ddx * tq);
                double py = poy + (y - poy) * tq - (dy0 + ddy * tq);
                double pz = poz + (z - poz) * tq - (dz0 + ddz * tq);

                double miss = distSqToBox(px, py, pz, box);
                if (miss < result.miss) result.miss = miss;
                double dcx = px - cx, dcy = py - cy, dcz = pz - cz;
                double centerDist = dcx * dcx + dcy * dcy + dcz * dcz;
                if (centerDist < result.centerDist) result.centerDist = centerDist;
                if (miss <= 0.0D && result.hitTick < 0) result.hitTick = tick;
            }

            if (maxT < 1.0D) break;
            if (y < box.minY + ctx.dy[tick + 1] - 3.0D) break;
        }
        return result;
    }

    private static boolean betterEval(ShotEval e, ShotEval best) {
        boolean eHit = e.miss <= 0.0D;
        boolean bHit = best.miss <= 0.0D;
        if (eHit != bHit) return eHit;
        if (eHit) return e.centerDist < best.centerDist;
        return e.miss < best.miss;
    }

    /**
     * 给定 yaw，解能命中目标的 pitch。
     *
     * <p>旧实现是 2° 粗扫 + 对粗扫最优点 ±2° 做 0.05° 细扫（约 170 次完整弹道模拟），
     * 且所有命中 pitch 的 miss 都是 0，实际会停在最先命中的"擦边 pitch"。
     * 现在改为 4° 粗扫 + 逐级缩小的局部细化（4° → 1° → 0.25° → 0.0625° → 0.0156°），
     * 命中候选按到碰撞箱中心的距离选最居中的解：最坏约 77 次评估，同时命中率更高。</p>
     */
    private Float solvePitch(AimContext ctx, float yaw) {
        ShotEval best = null;
        float bestPitch = 0f;
        for (float pitch = -88f; pitch <= 88f; pitch += 4f) {
            ShotEval e = evaluateShot(ctx, yaw, pitch, false);
            if (best == null || betterEval(e, best)) {
                best = e;
                bestPitch = pitch;
            }
        }
        float step = 4f;
        for (int level = 0; level < 4; level++) {
            step /= 4f;
            float center = bestPitch;
            for (int i = -4; i <= 4; i++) {
                if (i == 0) continue;
                float pitch = center + i * step;
                if (pitch < -90f || pitch > 90f) continue;
                ShotEval e = evaluateShot(ctx, yaw, pitch, false);
                if (betterEval(e, best)) {
                    best = e;
                    bestPitch = pitch;
                }
            }
        }
        return best != null && best.miss <= 0.0D ? bestPitch : null;
    }

    private static double distSqToBox(double x, double y, double z, AxisAlignedBB box) {
        double dx = x < box.minX ? box.minX - x : (x > box.maxX ? x - box.maxX : 0.0D);
        double dy = y < box.minY ? box.minY - y : (y > box.maxY ? y - box.maxY : 0.0D);
        double dz = z < box.minZ ? box.minZ - z : (z > box.maxZ ? z - box.maxZ : 0.0D);
        return dx * dx + dy * dy + dz * dz;
    }

    private EntityLivingBase getTarget() {
        double rangeSq = range.getValue() * range.getValue();
        EntityLivingBase best = null;
        double bestDistSq = rangeSq;
        // 不用 stream：每个候选只算一次距离，且不产生中间对象（原实现每 tick 都会调用这里）。
        for (Object o : mc.theWorld.playerEntities) {
            if (!(o instanceof EntityLivingBase)) continue;
            EntityLivingBase p = (EntityLivingBase) o;
            if (p == mc.thePlayer || p.isDead || p.getHealth() <= 0) continue;
            double distSq = mc.thePlayer.getDistanceSqToEntity(p);
            if (distSq <= bestDistSq) {
                bestDistSq = distSq;
                best = p;
            }
        }
        return best;
    }

    private int findThrowableSlot() {
        // 从当前槽位往后找：手里已经是可扔的物品时不再发多余的切换槽包。
        int current = mc.thePlayer.inventory.currentItem;
        for (int i = 0; i < 9; i++) {
            int slot = (current + i) % 9;
            ItemStack stack = mc.thePlayer.inventory.getStackInSlot(slot);
            if (stack != null) {
                if (stack.getItem() instanceof ItemEgg && throwEgg.getValue()) return slot;
                if (stack.getItem() instanceof ItemSnowball && throwSnowball.getValue()) return slot;
            }
        }
        return -1;
    }

    private Vec3 simulateLanding(Rotation rotation) {
        FallingPlayer projectile = newProjectile(rotation.yaw, rotation.pitch);

        Vec3 last = new Vec3(projectile.getX(), projectile.getY(), projectile.getZ());
        for (int tick = 0; tick < MAX_SIM_TICKS; tick++) {
            double pox = projectile.getX(), poy = projectile.getY(), poz = projectile.getZ();
            projectile.calculate(1);
            double pnx = projectile.getX(), pny = projectile.getY(), pnz = projectile.getZ();

            MovingObjectPosition hit = mc.theWorld.rayTraceBlocks(
                    new Vec3(pox, poy, poz), new Vec3(pnx, pny, pnz), false, true, false);
            if (hit != null && hit.hitVec != null) {
                return new Vec3(hit.hitVec.xCoord, hit.hitVec.yCoord, hit.hitVec.zCoord);
            }
            last = new Vec3(pnx, pny, pnz);
            // 掉到世界底部以下就停
            if (pny < 0) break;
        }
        return last;
    }

    /**
     * 计算目标的瞄准点（世界坐标）。
     * 默认瞄碰撞箱中心；目标较远且在玩家视线上方时瞄胸部，下方时瞄腿部。
     */
    private Vec3 aimPoint(EntityLivingBase target, AxisAlignedBB box) {
        double cx = (box.minX + box.maxX) * 0.5D;
        double cy = (box.minY + box.maxY) * 0.5D;
        double cz = (box.minZ + box.maxZ) * 0.5D;

        EntityPlayerSP p = mc.thePlayer;
        double horiz = Math.sqrt((cx - p.posX) * (cx - p.posX) + (cz - p.posZ) * (cz - p.posZ));

        if (horiz >= FAR_DISTANCE) {
            // 目标相对玩家视线的仰角：用目标中心 - 玩家眼睛
            double eyeY = p.posY + p.getEyeHeight();
            double dy = cy - eyeY;
            double pitchToTarget = -Math.toDegrees(Math.atan2(dy, Math.max(0.001D, horiz)));
            // 玩家当前视线 pitch：向下为正的 MC 约定，和 pitchToTarget 同号约定
            double playerPitch = p.rotationPitch;
            // 目标在视线“上方”（玩家要抬头看，pitchToTarget < playerPitch）时瞄胸部；
            // 在视线“下方”时瞄腿部。
            double delta = pitchToTarget - playerPitch;
            if (delta < -UP_ANGLE) {
                // 目标在视线上方 → 瞄胸部（碰撞箱高度 65% 处）
                cy = box.minY + (box.maxY - box.minY) * 0.65D;
            } else if (delta > Math.abs(DOWN_ANGLE)) {
                // 目标在视线下方 → 瞄腿部（碰撞箱高度 25% 处）
                cy = box.minY + (box.maxY - box.minY) * 0.25D;
            }
        }
        return new Vec3(cx, cy, cz);
    }
}
