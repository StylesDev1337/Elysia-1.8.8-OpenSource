package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;
import net.minecraft.entity.EntityLivingBase;

/**
 * 生物死亡事件（客户端）：收到服务端的死亡状态包 {@code S19PacketEntityStatus(opCode = 3)}，
 * 并已完成原版 {@code handleStatusUpdate(3)}（此时血量已归零、死亡动画已触发）后派发。
 */
public class EntityDeathEvent extends CancellableEvent {
    private final EntityLivingBase entity;

    public EntityDeathEvent(EntityLivingBase entity) {
        this.entity = entity;
    }

    public EntityLivingBase getEntity() {
        return entity;
    }

    @Override
    public boolean isCancellable() {
        return false;
    }
}
