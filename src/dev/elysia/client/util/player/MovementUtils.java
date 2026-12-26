package dev.elysia.client.util.player;

import dev.elysia.client.event.events.MoveEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.potion.Potion;

/**
 * 移动工具（移植自 Tenacity MovementUtils，适配 1.8.8 / Elysia 事件）。
 */
public final class MovementUtils {

    private MovementUtils() {}

    public static boolean isMoving() {
        EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
        return player != null
                && (player.movementInput.moveForward != 0F || player.movementInput.moveStrafe != 0F);
    }

    public static double getSpeed() {
        EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
        if (player == null) return 0.0D;
        return Math.hypot(player.motionX, player.motionZ);
    }

    public static double getBaseMoveSpeed() {
        EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
        if (player == null) return 0.2873D;
        double baseSpeed = player.capabilities.getWalkSpeed() * 2.873D;
        if (player.isPotionActive(Potion.moveSlowdown)) {
            baseSpeed /= 1.0D + 0.2D * (player.getActivePotionEffect(Potion.moveSlowdown).getAmplifier() + 1);
        }
        if (player.isPotionActive(Potion.moveSpeed)) {
            baseSpeed *= 1.0D + 0.2D * (player.getActivePotionEffect(Potion.moveSpeed).getAmplifier() + 1);
        }
        return baseSpeed;
    }

    public static void setSpeed(double moveSpeed) {
        EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
        if (player == null) return;
        setSpeed(player, moveSpeed, player.rotationYaw,
                player.movementInput.moveStrafe, player.movementInput.moveForward);
    }

    public static void setSpeed(EntityPlayerSP player, double moveSpeed, float yaw, double strafe, double forward) {
        double[] vec = direction(yaw, strafe, forward);
        player.motionX = vec[0] * moveSpeed;
        player.motionZ = vec[1] * moveSpeed;
    }

    public static void setSpeed(MoveEvent event, double moveSpeed) {
        EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
        if (player == null) return;
        setSpeed(event, moveSpeed, player.rotationYaw,
                player.movementInput.moveStrafe, player.movementInput.moveForward);
    }

    public static void setSpeed(MoveEvent event, double moveSpeed, float yaw, double strafe, double forward) {
        double[] vec = direction(yaw, strafe, forward);
        event.setX(vec[0] * moveSpeed);
        event.setZ(vec[1] * moveSpeed);
    }

    /** 按输入方向把 (strafe, forward) 归一化为水平单位向量。 */
    private static double[] direction(float yaw, double strafe, double forward) {
        if (forward != 0.0D) {
            if (strafe > 0.0D) {
                yaw += ((forward > 0.0D) ? -45 : 45);
            } else if (strafe < 0.0D) {
                yaw += ((forward > 0.0D) ? 45 : -45);
            }
            strafe = 0.0D;
            forward = forward > 0.0D ? 1.0D : -1.0D;
        }
        if (strafe > 0.0D) {
            strafe = 1.0D;
        } else if (strafe < 0.0D) {
            strafe = -1.0D;
        }
        double mx = Math.cos(Math.toRadians(yaw + 90.0F));
        double mz = Math.sin(Math.toRadians(yaw + 90.0F));
        return new double[]{
                forward * mx + strafe * mz,
                forward * mz - strafe * mx
        };
    }
}
