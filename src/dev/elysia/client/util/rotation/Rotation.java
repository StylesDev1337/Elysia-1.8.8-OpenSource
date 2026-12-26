package dev.elysia.client.util.rotation;

import net.minecraft.client.Minecraft;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import dev.elysia.client.event.events.StrafeEvent;

/**
 * A yaw/pitch rotation pair, ported from Southside.
 */
public class Rotation implements Cloneable{

    public float yaw, pitch;
    public double distanceSq;

    /** Set by RotationUtil.setTargetRotation; used by movement modules (e.g. keeping strafe aligned). */
    public float movementYaw;

    public Runnable task;
    public Runnable postTask;

    public Rotation(float yaw, float pitch) {
        this.yaw = yaw;
        this.pitch = pitch;
    }

    public Rotation(Vec3 from, Vec3 to) {
        Vec3 diff = to.subtract(from);
        this.yaw = MathHelper.wrapAngleTo180_float((float) Math.toDegrees(Math.atan2(diff.zCoord, diff.xCoord)) - 90F);
        this.pitch = MathHelper.wrapAngleTo180_float((float) (-Math.toDegrees(Math.atan2(diff.yCoord, Math.sqrt(diff.xCoord * diff.xCoord + diff.zCoord * diff.zCoord)))));
    }

    public Rotation(Vec3 to) {
        this(new Vec3(0, 0, 0), to);
    }

    public Rotation onApply(Runnable task) {
        this.task = task;
        return this;
    }

    public Rotation onPost(Runnable task) {
        this.postTask = task;
        return this;
    }

    @Override
    public Rotation clone() throws CloneNotSupportedException {
        return (Rotation) super.clone();
    }

    /** Applies this rotation to the client player (non-silent). */
    public void apply() {
        Minecraft.getMinecraft().thePlayer.rotationYaw = this.yaw;
        Minecraft.getMinecraft().thePlayer.rotationPitch = this.pitch;
    }

    /**
     * Rotates the player's movement vector to match this rotation (silent-strafe helper used by
     * movement modules). Mirrors Southside's Rotation#applyStrafe.
     */
    public void applyStrafe(StrafeEvent event) {
        if (event.isCancelled()) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        float strafe = event.getStrafe();
        float forward = event.getForward();
        float friction = event.getFriction();
        float factor = strafe * strafe + forward * forward;

        int angleDiff = (int) ((MathHelper.wrapAngleTo180_float(mc.thePlayer.rotationYaw - yaw - 22.5f - 135.0f) + 180.0D) / (45.0D));
        float calcYaw = yaw + 45.0f * angleDiff;

        float calcMoveDir = Math.max(Math.abs(strafe), Math.abs(forward));
        calcMoveDir = calcMoveDir * calcMoveDir;
        float calcMultiplier = MathHelper.sqrt_float(calcMoveDir / Math.min(1.0f, calcMoveDir * 2.0f));
        switch (angleDiff) {
            case 1:
            case 3:
            case 5:
            case 7:
            case 9: {
                boolean b = Math.abs(forward) > 0.005 && Math.abs(strafe) > 0.005;
                if ((Math.abs(forward) > 0.005 || Math.abs(strafe) > 0.005) && !b) {
                    friction = friction / calcMultiplier;
                } else if (b) {
                    friction = friction * calcMultiplier;
                }
                break;
            }
        }

        if (factor >= 1.0E-4F) {
            factor = MathHelper.sqrt_float(factor);

            if (factor < 1.0F) {
                factor = 1.0F;
            }

            factor = friction / factor;
            strafe *= factor;
            forward *= factor;

            float yawSin = MathHelper.sin((float) (calcYaw * 0.017453292F));
            float yawCos = MathHelper.cos((float) (calcYaw * 0.017453292F));

            mc.thePlayer.motionX += strafe * yawCos - forward * yawSin;
            mc.thePlayer.motionZ += forward * yawCos + strafe * yawSin;
        }
    }

    public void fixPitch() {
        if (this.pitch > 90F) this.pitch = 90F;
        if (this.pitch < -90F) this.pitch = -90F;
    }

    public void fixedSensitivity(float sensitivity) {
        float f = sensitivity * 0.6F + 0.2F;
        float gcd = f * f * f * 1.2F;
        yaw -= yaw % gcd;
        pitch -= pitch % gcd;
    }
}
