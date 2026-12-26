package dev.elysia.client.module.impl.render;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.PacketEvent;
import dev.elysia.client.event.events.RotationUpdateEvent;
import dev.elysia.client.event.events.TickEvent;
import dev.elysia.client.event.events.YawUpdateEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.DefaultOpen;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Switch;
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

    /** NoRotate：忽略服务端强制旋转（S08 只应用位置，视角保持鼠标方向）。 */
    public final Switch noRotate = new Switch("NoRotate", "Ignore server-forced rotation", false);
    /** Turn Body：静默旋转时身体（renderYawOffset）也跟着转，而不是只有头转。 */
    public final Switch turnBody = new Switch("Turn Body", "Rotate the body together with silent rotation", true);

    public Rotations() {
        super("Rotations", Category.RENDER);
        initialize();
    }

    /** NetHandlerPlayClient.handlePlayerPosLook 收到包时查询：是否忽略本次强制旋转。 */
    public boolean shouldIgnoreServerRotation() {
        return isEnabled() && noRotate.isEnabled() && mc.thePlayer != null;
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
            float renderYaw = interpolateAngle(partialTicks, prevYaw, yaw);
            event.setRenderHeadPitch(lerp(partialTicks, prevPitch, pitch));
            if (turnBody.isEnabled()) {
                // 身体和头一起朝向静默视角（否则只有 renderHeadYaw 转、身体留在原方向）
                event.setRenderYawOffset(renderYaw);
                event.setRenderHeadYaw(0.0F);
            } else {
                event.setRenderHeadYaw(renderYaw - event.getRenderYawOffset());
            }
        }
    }

    public float interpolateAngle(float partialTicks, float start, float end) {
        return start + partialTicks * MathHelper.wrapDegrees(end - start);
    }

    public float lerp(float pct, float start, float end) {
        return start + pct * (end - start);
    }
}
