package dev.elysia.client.module.impl.movement;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.EventState;
import dev.elysia.client.event.events.MotionEvent;
import dev.elysia.client.event.events.MoveEvent;
import dev.elysia.client.event.events.StrafeEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.impl.combat.KillAura;
import dev.elysia.client.module.impl.combat.Target;
import dev.elysia.client.module.setting.Dropdown;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.util.client.TimerUtil;
import dev.elysia.client.util.player.MovementUtils;
import dev.elysia.client.util.rotation.Rotation;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * TargetStrafe — 绕目标转圈（移植自 Orbit / exhibition 的核心算法）。
 *
 * <p>独立生效：每 tick 选定目标（Aura Only 用 KillAura 目标，Nearby 取范围内最近敌人），
 * 在 {@link StrafeEvent} 里算出一个绕目标的 yaw，用 {@link Rotation#applyStrafe} 静默改写
 * 移动向量。撞墙时按 Anti-Stuck 翻转绕行方向。
 *
 * <p>只搬核心：去掉了原版的 3D 圈渲染、好友 / 反机器人 / 队伍判断、Path Mode 寻路和虚空检测；
 * 目标合法性交给 Elysia 的 {@link Target#isTarget}，旋转靠 KillAura 已写入的静默朝向。
 */
public class TargetStrafe extends Module {

    public static final TargetStrafe INSTANCE = new TargetStrafe();

    public final Dropdown targetMode = new Dropdown("Target Mode", "Aura Only", "Aura Only", "Nearby");
    public final Slider range = new Slider("Range", 5f, 1f, 10f, 0.1f);
    public final Slider radius = new Slider("Radius", 2f, 0.1f, 5f, 0.1f);
    public final Switch behind = new Switch("Behind", "Aim for a spot behind the target", false);
    public final Switch antiStuck = new Switch("Anti-Stuck", "Flip direction when stuck against a wall", true);
    public final Switch reverseValue = new Switch("Reverse", "Start circling in reverse", false);

    private EntityLivingBase target;
    private boolean reverse;
    private final TimerUtil flipDelay = new TimerUtil();

    private TargetStrafe() {
        super("TargetStrafe", Category.MOVEMENT);
        initialize();
    }

    @Override
    protected void onEnable() {
        reverse = reverseValue.getValue();
        flipDelay.reset();
    }

    /** 每 tick 选目标 + 防卡翻转。 */
    @Event
    public void onMotion(MotionEvent event) {
        if (mc.thePlayer == null || mc.theWorld == null) return;
        if (event.getState() != EventState.PRE) return;

        target = "Aura Only".equalsIgnoreCase(targetMode.getMode())
                ? KillAura.INSTANCE.target
                : findNearest(range.getValue().floatValue());

        if (antiStuck.getValue() && flipDelay.delay(450f)) {
            if (mc.thePlayer.isCollidedHorizontally) {
                reverse = !reverse;
                flipDelay.reset();
            }
        }
    }

    /** 核心：用算出的绕目标 yaw 静默改写移动方向。 */
    @Event
    public void onStrafe(StrafeEvent event) {
        if (mc.thePlayer == null || event.isCancelled()) return;
        if (!isEnabled()) return;
        if (mc.thePlayer.moveForward == 0F && mc.thePlayer.moveStrafing == 0F) return;
        // Speed 启用时由 onMove 统一驱动绕行，避免 StrafeEvent 与 MoveEvent 双重叠加
        if (Speed.INSTANCE.isEnabled()) return;
        if (!canStrafe()) return;
        // 搭桥时不要绕人，避免把方块走位带偏
        if (Scaffold.INSTANCE.isEnabled()) return;

        float yaw = getTargetYaw(event.getYaw());
        new Rotation(yaw, mc.thePlayer.rotationPitch).applyStrafe(event);
    }

    /** Speed 等移动模块调用：是否具备绕目标条件。 */
    public boolean canStrafe() {
        if (!isEnabled() || mc.thePlayer == null) return false;
        EntityLivingBase active = activeTarget();
        return active != null && Target.isTarget(active) && MovementUtils.isMoving()
                && !Scaffold.INSTANCE.isEnabled() && !TellyBridge.INSTANCE.isEnabled();
    }

    /**
     * 接入 Tenacity Speed 的 MoveEvent 绕行接口：按当前绕行朝向直接改写本次位移向量。
     * 返回是否实际改写了事件。
     */
    public boolean strafe(MoveEvent event) {
        if (event == null || event.isCancelled() || !canStrafe()) return false;
        float yaw = getTargetYaw(mc.thePlayer.rotationYaw);
        double moveSpeed = MovementUtils.getSpeed();
        double rad = Math.toRadians(yaw);
        event.setX(-Math.sin(rad) * moveSpeed);
        event.setZ(Math.cos(rad) * moveSpeed);
        return true;
    }

    private EntityLivingBase activeTarget() {
        if (target == null) {
            target = "Aura Only".equalsIgnoreCase(targetMode.getMode())
                    ? KillAura.INSTANCE.target
                    : findNearest(range.getValue().floatValue());
        }
        return target;
    }

    private EntityLivingBase findNearest(float rangeValue) {
        double rangeSq = rangeValue * rangeValue;
        List<EntityLivingBase> candidates = mc.theWorld.loadedEntityList.stream()
                .filter(EntityLivingBase.class::isInstance)
                .map(entity -> (EntityLivingBase) entity)
                .filter(Entity::isEntityAlive)
                .filter(entity -> entity != mc.thePlayer)
                .filter(Target::isTarget)
                .filter(entity -> mc.thePlayer.getDistanceSq(entity.posX, entity.posY, entity.posZ) <= rangeSq)
                .sorted(Comparator.comparingDouble(e -> mc.thePlayer.getDistanceSq(e.posX, e.posY, e.posZ)))
                .collect(Collectors.toList());
        return candidates.isEmpty() ? null : candidates.get(0);
    }

    /**
     * Orbit TargetStrafe#getTargetYaw 的核心（去掉寻路 / 虚空 / 3D 调试）：
     * 在目标周围 radius 半径上采样若干点，选离玩家最近、离目标距离合适的点，
     * 把移动朝向旋转到那个点。behind 时改选目标身后的点。
     */
    private float getTargetYaw(float speedYaw) {
        if (target == null) return speedYaw;

        double rad = radius.getValue().doubleValue();
        double x = target.posX;
        double z = target.posZ;

        int factor = 10;
        int closest = -1;
        double lowestDist = Double.MAX_VALUE;
        // 目标朝向 -90 后对齐到 10° 网格，作为采样起始角
        float targetYaw = yawToEntity(target);
        double diff = getIncremental(MathHelper.wrapAngleTo180_float(targetYaw - 90F), 10);

        List<Vec3> posList = new ArrayList<>();
        for (int i = 0; i < (360 / factor); i++) {
            int i1 = i * (reverse ? -1 : 1);
            if (i > (behind.getValue() ? 10 : 2)) break;

            double cos = Math.cos(((i1 * factor) + diff) * (Math.PI * 2.0D / 360.0D));
            double sin = Math.sin(((i1 * factor) + diff) * (Math.PI * 2.0D / 360.0D));
            double rotX = rad * cos;
            double rotZ = rad * sin;

            double distance = mc.thePlayer.getDistance(x + rotX, mc.thePlayer.posY, z + rotZ)
                    + target.getDistance(x + rotX, target.posY, z + rotZ);
            if (distance < lowestDist) {
                lowestDist = distance;
                closest = i;
            }
            posList.add(new Vec3(rotX, 0.0D, rotZ));
        }

        if (posList.isEmpty()) return speedYaw;

        Vec3 chosen;
        if (behind.getValue()) {
            Vec3 best = null;
            for (Vec3 pos : posList) {
                float currentYaw = Math.abs(MathHelper.wrapAngleTo180_float(yawDeltaToPos(target, pos)));
                float bestYaw = best == null ? 0F : Math.abs(MathHelper.wrapAngleTo180_float(yawDeltaToPos(target, best)));
                if (currentYaw >= bestYaw && currentYaw > 150F) best = pos;
            }
            chosen = best;
        } else {
            int currentStep = 1;
            if (closest == 0) closest = posList.size();
            int closestPos = (36 + closest + currentStep) % posList.size();
            chosen = posList.get(Math.max(closestPos, posList.size() - 1));
        }

        if (chosen == null) return speedYaw;
        return speedYaw + getYawChangeGiven(x + chosen.xCoord, z + chosen.zCoord, speedYaw);
    }

    /** 玩家到目标点的朝向 yaw。 */
    private float yawToEntity(Entity entity) {
        double diffX = entity.posX - mc.thePlayer.posX;
        double diffZ = entity.posZ - mc.thePlayer.posZ;
        return (float) (Math.atan2(diffZ, diffX) * 180.0D / Math.PI) - 90F;
    }

    /** 目标看向某点的 yaw 差（behind 判定用）。 */
    private float yawDeltaToPos(EntityLivingBase entity, Vec3 pos) {
        double diffX = entity.posX + pos.xCoord - entity.posX;
        double diffZ = entity.posZ + pos.zCoord - entity.posZ;
        float yaw = (float) (Math.atan2(diffZ, diffX) * 180.0D / Math.PI) - 90F;
        return MathHelper.wrapAngleTo180_float(entity.rotationYaw - yaw);
    }

    /** 从当前朝向转到面向 (posX,posZ) 所需的 yaw 增量。 */
    private float getYawChangeGiven(double posX, double posZ, float currentYaw) {
        double diffX = posX - mc.thePlayer.posX;
        double diffZ = posZ - mc.thePlayer.posZ;
        float newYaw = (float) (Math.atan2(diffZ, diffX) * 180.0D / Math.PI) - 90F;
        return MathHelper.wrapAngleTo180_float(newYaw - currentYaw);
    }

    /** 把角度对齐到 increment 的整数倍（MathUtils.getIncremental）。 */
    private static double getIncremental(double value, double increment) {
        double one = 1.0D / increment;
        return Math.round(value * one) / one;
    }
}
