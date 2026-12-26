package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;

/**
 * 世界渲染最后一帧事件：在 {@code EntityRenderer.renderWorldPass} 完成方块/实体渲染、
 * 相机矩阵已就位（世界坐标即可直接绘制）之后、第一人称手部渲染之前分发。
 * 用于 ChestESP 这类需要直接在世界空间画 GL 几何体的模块。
 */
public class RenderWorldLastEvent extends CancellableEvent {
    private final float partialTicks;

    public RenderWorldLastEvent(float partialTicks) {
        this.partialTicks = partialTicks;
    }

    public float getPartialTicks() {
        return partialTicks;
    }

    @Override
    public boolean isCancellable() {
        return false;
    }
}
