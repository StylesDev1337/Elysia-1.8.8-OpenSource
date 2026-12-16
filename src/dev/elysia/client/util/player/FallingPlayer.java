package dev.elysia.client.util.player;

import dev.elysia.client.util.Util;
import dev.elysia.client.util.client.Vec3Util;
import lombok.Getter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.*;

public class FallingPlayer extends Util {
    @Getter
    private double x;
    @Getter
    private double y;
    @Getter
    private double z;
    @Getter
    private double motionX;
    @Getter
    private double motionY;
    @Getter
    private double motionZ;
    private float yaw;
    @Getter
    private float strafe;
    @Getter
    private float forward;
    @Getter
    private float jumpMovementFactor;

    public FallingPlayer(double x, double y, double z, double motionX, double motionY, double motionZ,
                         float yaw, float strafe, float forward, float jumpMovementFactor) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.motionX = motionX;
        this.motionY = motionY;
        this.motionZ = motionZ;
        this.yaw = yaw;
        this.strafe = strafe;
        this.forward = forward;
        this.jumpMovementFactor = jumpMovementFactor;
    }

    public FallingPlayer(EntityPlayer player) {
        this(
                player.posX, player.posY, player.posZ,
                player.motionX, player.motionY, player.motionZ,
                player.rotationYaw,
                player instanceof EntityPlayerSP ? ((EntityPlayerSP) player).moveStrafing : 0f,
                player instanceof EntityPlayerSP ? ((EntityPlayerSP) player).moveForward : 0f,
                player.jumpMovementFactor
        );
    }

    private void calculateForTick() {
        float sr = strafe * 0.9800000190734863f;
        float fw = forward * 0.9800000190734863f;
        float v = sr * sr + fw * fw;
        if (v >= 0.0001f) {
            v = MathHelper.sqrt_float(v);
            if (v < 1.0f) {
                v = 1.0f;
            }
            float fixedJumpFactor = jumpMovementFactor;
            if (mc.thePlayer.isSprinting()) {
                fixedJumpFactor = fixedJumpFactor * 1.3f;
            }
            v = fixedJumpFactor / v;
            sr *= v;
            fw *= v;
            float f1 = MathHelper.sin(yaw * (float) Math.PI / 180.0f);
            float f2 = MathHelper.cos(yaw * (float) Math.PI / 180.0f);
            motionX += sr * f2 - fw * f1;
            motionZ += fw * f2 + sr * f1;
        }
        motionY -= 0.08;
        motionY *= 0.9800000190734863;
        x += motionX;
        y += motionY;
        z += motionZ;
        motionX *= 0.91;
        motionZ *= 0.91;
    }

    public void calculate(int ticks) {
        for (int i = 0; i < ticks; i++) {
            calculateForTick();
        }
    }

    public BlockPos findCollision(int ticks) {
        for (int i = 0; i < ticks; i++) {
            Vec3 start = new Vec3(x, y, z);
            calculateForTick();
            Vec3 end = new Vec3(x, y, z);
            BlockPos raytracedBlock;
            float w = mc.thePlayer.width / 2f;
            if ((raytracedBlock = rayTrace(start, end)) != null) return raytracedBlock;
            if ((raytracedBlock = rayTrace(Vec3Util.add(start, w, 0.0, w), end)) != null) return raytracedBlock;
            if ((raytracedBlock = rayTrace(Vec3Util.add(start, -w, 0.0, w), end)) != null) return raytracedBlock;
            if ((raytracedBlock = rayTrace(Vec3Util.add(start, w, 0.0, -w), end)) != null) return raytracedBlock;
            if ((raytracedBlock = rayTrace(Vec3Util.add(start, -w, 0.0, -w), end)) != null) return raytracedBlock;
            if ((raytracedBlock = rayTrace(Vec3Util.add(start, w, 0.0, w / 2f), end)) != null) return raytracedBlock;
            if ((raytracedBlock = rayTrace(Vec3Util.add(start, -w, 0.0, w / 2f), end)) != null) return raytracedBlock;
            if ((raytracedBlock = rayTrace(Vec3Util.add(start, w / 2f, 0.0, w), end)) != null) return raytracedBlock;
            if ((raytracedBlock = rayTrace(Vec3Util.add(start, w / 2f, 0.0, -w), end)) != null) return raytracedBlock;
        }
        return null;
    }

    private BlockPos rayTrace(Vec3 start, Vec3 end) {
        MovingObjectPosition result = mc.theWorld.rayTraceBlocks(start, end, true);
        if (result != null
                && result.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                && result.sideHit == EnumFacing.UP) {
            return result.getBlockPos();
        } else {
            return null;
        }
    }
}
