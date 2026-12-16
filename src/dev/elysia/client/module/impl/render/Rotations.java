package dev.elysia.client.module.impl.render;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.PacketEvent;
import dev.elysia.client.event.events.RotationUpdateEvent;
import dev.elysia.client.event.events.TickEvent;
import dev.elysia.client.event.events.YawUpdateEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.DefaultOpen;
import dev.elysia.client.module.Module;
import dev.elysia.client.util.rotation.RotationUtil;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.util.MathHelper;

/**
 * 把静默旋转（silent rotation）画到玩家模型上：
 * 身体（renderYawOffset）和头（renderHeadYaw / renderHeadPitch）都跟着服务器视角转，
 * 但不会影响鼠标控制的实际视角。
 */
@DefaultOpen
public class Rotations extends Module {
    public static final Rotations INSTANCE = new Rotations();

    private float yaw, pitch, prevYaw, prevPitch;

    public Rotations() {
        super("Rotations", Category.RENDER);
        initialize();
    }

    @Event
    @SuppressWarnings("unused")
    public void onTick(TickEvent event) {
        prevYaw = yaw;
        prevPitch = pitch;
    }

    @Event
    @SuppressWarnings("unused")
    public void onPacket(PacketEvent event) {
        if (event.getPacket() instanceof C03PacketPlayer) {
            yaw = RotationUtil.serverRotation.yaw;
            pitch = RotationUtil.serverRotation.pitch;
        }
    }

    /**
     * 只有静默旋转真的在生效时才覆盖渲染视角。
     * 用 targetRotation 判断：它是每 tick 由 aura 写入的，停手后会被 keepLength 清掉，
     * 身体才会自然转回鼠标方向；不能拿 serverRotation 比较，那个值在停手后会残留。
     */
    private boolean silentActive() {
        return mc.thePlayer != null && RotationUtil.targetRotation != null;
    }

    @Event
    @SuppressWarnings("unused")
    public void onYawUpdate(YawUpdateEvent event) {
        if (!silentActive()) return;
        event.setYaw(interpolateAngle(mc.getTimer().renderPartialTicks, prevYaw, yaw));
    }

    @Event
    @SuppressWarnings("unused")
    public void onSelfRotation(RotationUpdateEvent event) {
        if (!silentActive()) return;

        final Entity entity = event.getEntity();
        float partialTicks = event.getPartialTicks();

        if (entity instanceof EntityPlayerSP && entity.getRidingEntity() == null) {
            event.setRenderHeadPitch(lerp(partialTicks, prevPitch, pitch));
            event.setRenderHeadYaw(interpolateAngle(partialTicks, prevYaw, yaw) - event.getRenderYawOffset());
        }
    }

    public float interpolateAngle(float partialTicks, float start, float end) {
        return start + partialTicks * MathHelper.wrapDegrees(end - start);
    }

    public float lerp(float pct, float start, float end) {
        return start + pct * (end - start);
    }
}
