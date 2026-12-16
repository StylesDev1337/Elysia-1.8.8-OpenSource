package dev.elysia.client.util.rotation;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.EventState;
import dev.elysia.client.event.events.HigherPacketEvent;
import dev.elysia.client.event.events.MotionEvent;
import dev.elysia.client.event.events.TickEvent;
import dev.elysia.client.util.Util;
import dev.elysia.client.util.client.MathUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.util.*;

import java.util.Arrays;
import java.util.List;

public class RotationUtil extends Util {

    public static final RotationUtil INSTANCE = new RotationUtil();

//    public static void initialize() {
//
//    }

    public static Rotation targetRotation;
    public static Rotation serverRotation = new Rotation(0, 0);
    public static int keepLength, revTick;

    private static List<Double> xzPercents = Arrays.asList(0.5, 0.4, 0.3, 0.2, 0.1, 0.0, -0.1, -0.2, -0.3, -0.4, -0.5);

    private static Runnable postTask;

    private static Minecraft mc() {
        return Minecraft.getMinecraft();
    }

    @Event
    public void onPacket(HigherPacketEvent event) {
        if (mc().thePlayer == null) return;
        if (event.getPacket() instanceof C03PacketPlayer) {
            C03PacketPlayer packet = (C03PacketPlayer) event.getPacket();

            if (targetRotation != null && (targetRotation.yaw != serverRotation.yaw || targetRotation.pitch != serverRotation.pitch)) {
                packet.setYaw(targetRotation.yaw);
                packet.setPitch(targetRotation.pitch);
                packet.setRotating(true);

                if (targetRotation.task != null) {
                    targetRotation.task.run();
                }

                postTask = targetRotation.postTask;
            }

            if (packet.getRotating()) {
                serverRotation = new Rotation(packet.getYaw(), packet.getPitch());
            }
        }
    }

    @Event
    public void onPost(MotionEvent event) {
        if (mc().thePlayer == null) return;
        if (event.getState() != EventState.POST) return;
        if (postTask != null) {
            postTask.run();
            postTask = null;
        }
    }

    public static Rotation toRotation(final Vec3 vec, float partialTicks) {
        final Vec3 eyesPos = new Vec3(mc().thePlayer.posX, mc().thePlayer.getEntityBoundingBox().minY +
                mc().thePlayer.getEyeHeight(), mc().thePlayer.posZ).addVector(mc().thePlayer.motionX * partialTicks, mc().thePlayer.motionY * partialTicks, mc().thePlayer.motionZ * partialTicks);
        return new Rotation(eyesPos, vec);
    }

    public static double getRotationDifference(Entity entity) {
        final Rotation rotation = toRotation(getCenter(entity.getEntityBoundingBox()), 1.0F);

        return getRotationDifference(rotation, new Rotation(mc().thePlayer.rotationYaw, mc().thePlayer.rotationPitch));
    }

    public static double getRotationDifference(final Rotation rotation) {
        return serverRotation == null ? 0D : getRotationDifference(rotation, serverRotation);
    }

    public static double getRotationDifference(final Rotation a, final Rotation b) {
        return Math.hypot(getAngleDifference(a.yaw, b.yaw), a.pitch - b.pitch);
    }

    public static float getAngleDifference(final float a, final float b) {
        return ((((a - b) % 360F) + 540F) % 360F) - 180F;
    }

    public static Vec3 getCenter(AxisAlignedBB bb) {
        return new Vec3(bb.minX + (bb.maxX - bb.minX) * 0.5, bb.minY + (bb.maxY - bb.minY) * 0.5, bb.minZ + (bb.maxZ - bb.minZ) * 0.5);
    }

    public static Rotation limitAngleChange(final Rotation currentRotation, final Rotation targetRotation, final float turnSpeed) {
        final float yawDifference = getAngleDifference(targetRotation.yaw, currentRotation.yaw);
        final float pitchDifference = getAngleDifference(targetRotation.pitch, currentRotation.pitch);

        return new Rotation(
                currentRotation.yaw + (yawDifference > turnSpeed ? turnSpeed : Math.max(yawDifference, -turnSpeed)),
                currentRotation.pitch + (pitchDifference > turnSpeed ? turnSpeed : Math.max(pitchDifference, -turnSpeed)
                ));
    }

    public static Rotation getPlayerRotation() {
        return new Rotation(mc().thePlayer.rotationYaw, mc().thePlayer.rotationPitch);
    }

    public static Vec3 getVec(Entity entity) {
        return new Vec3(entity.posX, entity.posY, entity.posZ);
    }

    public static Rotation calculateSimple(final Entity entity, double range, double wallRange, float predict, float predictPlayer) {
        AxisAlignedBB aabb = entity.getEntityBoundingBox();
        if (predict != 0) {
            aabb = aabb.offset(
                    (entity.posX - entity.lastTickPosX) * predict,
                    (entity.posY - entity.lastTickPosY) * predict,
                    (entity.posZ - entity.lastTickPosZ) * predict
            );
        }
        Vec3 eyePos = mc().thePlayer.getPositionEyes(predictPlayer);
        Vec3 nearest = new Vec3(
                MathUtil.clamp(eyePos.xCoord, aabb.minX, aabb.maxX),
                MathUtil.clamp(eyePos.yCoord, aabb.minY, aabb.maxY),
                MathUtil.clamp(eyePos.zCoord, aabb.minZ, aabb.maxZ)
        );
        Rotation rotation = toRotation(nearest, predictPlayer);
        if (nearest.squareDistanceTo(eyePos) <= wallRange * wallRange) {
            return rotation;
        }

        MovingObjectPosition result = RayCastUtil.rayCast(rotation, range, 0F, mc().thePlayer, false, predict, predictPlayer);
        final double maxRange = Math.max(wallRange, range);
        if (result != null && result.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY && result.entityHit == entity && result.hitVec.squareDistanceTo(eyePos) <= maxRange * maxRange) {
            return rotation;
        }

        return null;
    }

    public static Rotation calculate(Entity entity, final double range, final double wallRange, float predict, float predictPlayer) {
        if (mc().thePlayer == null) return null;

        Vec3 entityPos = entity.getPositionEyes(predict);

        Rotation normalRotations = toRotation(
                new Vec3(
                        entityPos.xCoord,
                        MathUtil.clamp(mc().thePlayer.getPositionEyes(predictPlayer).yCoord, entity.getEntityBoundingBox().minY, entity.getEntityBoundingBox().maxY),
                        entityPos.zCoord
                ), predictPlayer
        );

        MovingObjectPosition normalResult = RayCastUtil.rayCast(normalRotations, range, 0F, mc().thePlayer, false, predict, predictPlayer);
        if (normalResult != null && normalResult.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY) {
            return normalRotations;
        }

        Rotation simpleRotation = calculateSimple(entity, range, wallRange, predict, predictPlayer);
        if (simpleRotation != null) return simpleRotation;

        return null;
    }

    public static Rotation turn(Rotation targetRotation, String mode, float speed) {
        if ("Smooth".equals(mode)) {
            return new Rotation(MathUtil.interpolateFloat(serverRotation.yaw, targetRotation.yaw, 0.9), MathUtil.interpolateFloat(serverRotation.pitch, targetRotation.pitch, 0.9));
        } else if ("Normal".equals(mode)) {
            return limitAngleChange(serverRotation, targetRotation, speed);
        }
        return null;
    }

    public static void reset() {
        keepLength = 0;
        if (revTick > 0 && targetRotation != null) {
            // NOTE: upstream (Southside) passed the pitch difference to the yaw argument here — fixed.
            targetRotation = new Rotation(targetRotation.yaw - getAngleDifference(targetRotation.yaw, mc().thePlayer.rotationYaw) / revTick,
                    targetRotation.pitch - getAngleDifference(targetRotation.pitch, mc().thePlayer.rotationPitch) / revTick);
            targetRotation.fixedSensitivity(mc().gameSettings.mouseSensitivity);
        } else {
            targetRotation = null;
        }
    }

    public static void setTargetRotation(final Rotation rotation, int keepLength) {
        if (Double.isNaN(rotation.yaw) || Double.isNaN(rotation.pitch)
                || rotation.pitch > 90 || rotation.pitch < -90) {
            return;
        }

        targetRotation = rotation;
        revTick = 0;
        RotationUtil.keepLength = keepLength;
    }

    @Event
    public void onTick(TickEvent event) {
        if (mc().thePlayer == null) return;
        if (targetRotation != null) {
            keepLength--;
            if (keepLength < 0) {
                if (revTick > 0) {
                    revTick--;
                }
                reset();
            }
        }
    }

    public static Vec3 getVectorForRotation(final Rotation rotation) {
        float yawCos = MathHelper.cos(-rotation.yaw * 0.017453292F - (float) Math.PI);
        float yawSin = MathHelper.sin(-rotation.yaw * 0.017453292F - (float) Math.PI);
        float pitchCos = -MathHelper.cos(-rotation.pitch * 0.017453292F);
        float pitchSin = MathHelper.sin(-rotation.pitch * 0.017453292F);
        return new Vec3(yawSin * pitchCos, pitchSin, yawCos * pitchCos);
    }

    public static Rotation getRotationBlock(final BlockPos pos, float predict) {
        return new Rotation(mc().thePlayer.getPositionEyes(predict), new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
    }

    public static int wrapAngleToDirection(float yaw, int zones) {
        int angle = (int) ((double) (yaw + (float) (360 / (2 * zones))) + 0.5) % 360;
        if (angle < 0) {
            angle += 360;
        }
        return angle / (360 / zones);
    }
}
