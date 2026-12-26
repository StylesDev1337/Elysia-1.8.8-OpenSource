package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;
import dev.elysia.client.util.player.MovementUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;

/**
 * moveFlying 阶段的移动事件，同时承担 Tenacity 的 PlayerMoveUpdateEvent 职责：
 * strafe / forward / friction / yaw 可写，并提供 applyMotion 用于 Hop/Dev 类速度控制。
 */
public class StrafeEvent extends CancellableEvent {
    private float strafe;
    private float forward;
    private float friction;
    private float yaw;
    public boolean jumped = false;

    public StrafeEvent(float strafe, float forward, float friction, float yaw) {
        this.strafe = strafe;
        this.forward = forward;
        this.friction = friction;
        this.yaw = yaw;
    }

    public float getStrafe() {
        return strafe;
    }

    public float getForward() {
        return forward;
    }

    public float getFriction() {
        return friction;
    }

    public float getYaw() {
        return yaw;
    }

    public void setStrafe(float strafe) {
        this.strafe = strafe;
    }

    public void setForward(float forward) {
        this.forward = forward;
    }

    public void setFriction(float friction) {
        this.friction = friction;
    }

    public void setYaw(float yaw) {
        this.yaw = yaw;
    }

    /** 移植自 Tenacity PlayerMoveUpdateEvent#applyMotion。 */
    public void applyMotion(double speed, float strafeMotion) {
        float remainder = 1F - strafeMotion;
        EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
        if (player == null) return;
        strafeMotion *= 0.91F;
        if (player.onGround) {
            MovementUtils.setSpeed(speed);
        } else {
            player.motionX *= strafeMotion;
            player.motionZ *= strafeMotion;
            friction = (float) speed * remainder;
        }
    }

    @Override
    public boolean isCancellable() {
        return true;
    }
}
