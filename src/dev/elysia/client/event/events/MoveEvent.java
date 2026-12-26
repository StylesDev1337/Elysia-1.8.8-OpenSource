package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;
import dev.elysia.client.util.player.MovementUtils;

/**
 * 本地玩家移动事件（等价于 Tenacity 的 MoveEvent）。
 * x/y/z 可写，Speed 等移动模块可在此直接改写本次位移向量。
 */
public class MoveEvent extends CancellableEvent {
    private double x;
    private double y;
    private double z;
    private boolean isSafeWalk;

    public MoveEvent(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public double getX() {
        return x;
    }

    public void setX(double x) {
        this.x = x;
    }

    public double getY() {
        return y;
    }

    public void setY(double y) {
        this.y = y;
    }

    public double getZ() {
        return z;
    }

    public void setZ(double z) {
        this.z = z;
    }

    public void setSafeWalk(boolean safeWalk) {
        isSafeWalk = safeWalk;
    }

    public boolean isSafeWalk() {
        return isSafeWalk;
    }

    /** 按当前输入方向把本次位移的水平速度设为 speed。 */
    public void setSpeed(double speed) {
        MovementUtils.setSpeed(this, speed);
    }

    @Override
    public boolean isCancellable() {
        return true;
    }
}
