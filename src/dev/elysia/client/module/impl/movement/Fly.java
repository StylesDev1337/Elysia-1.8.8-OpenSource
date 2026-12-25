package dev.elysia.client.module.impl.movement;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.EventState;
import dev.elysia.client.event.PacketType;
import dev.elysia.client.event.events.HigherPacketEvent;
import dev.elysia.client.event.events.MotionEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.network.play.client.C03PacketPlayer;

/**
 * Fly —— 原版运动式飞行（vanilla motion fly）。
 *
 * <p>原理：本项目的 {@link MotionEvent#PRE} 注入在 {@code EntityPlayerSP.onUpdateWalkingPlayer()}
 * 开头、即 {@code super.onUpdate()} 的物理运算之后触发。原版物理会在移动后施加重力
 * ({@code motionY -= 0.08}) 与水平摩擦 ({@code *= 0.91})；由于我们每 tick 在 PRE 里
 * 重新写入 motion，这几项衰减在下一 tick 被覆盖，于是：
 * <ul>
 *     <li>水平：按视角方向把 motionX/motionZ 设成恒定速度，配合 jumpMovementFactor 的微小
 *         叠加，实际每 tick 位移稳定在 {@link #speed} 附近；</li>
 *     <li>垂直：jump 上升、sneak 下降、都不按则 motionY = 0 稳定悬停（重力下一 tick 被覆盖）。</li>
 * </ul>
 *
 * <p>不发 {@code C03PacketPlayer} Abilities 包、不改 {@code capabilities.isFlying}，
 * 因此不会像创造飞行那样被服务端直接拒绝；飞行期间的下落伤害由 {@link #spoofGround}
 * 把发出的移动包 onGround 伪造成 true 来规避（与 NoFall 同源）。若与 NoFall 同时开启，
 * 两者都只改发包 onGround，互不冲突。
 *
 * <p>关闭模块后不做残留状态清理：重力和摩擦会自然接管，速度在数 tick 内衰减归零。
 */
public class Fly extends Module {

    public static final Fly INSTANCE = new Fly();

    /** 水平飞行速度（格/tick）。0.25 ≈ 5 格/秒，较温和，降低 "moved too quickly" 风险。 */
    public final Slider speed = new Slider("Speed", 0.25f, 0.05f, 2.0f, 0.05f, "Horizontal fly speed in blocks per tick");
    /** 上升 / 下降速度（格/tick）。 */
    public final Slider verticalSpeed = new Slider("Vertical Speed", 0.25f, 0.05f, 2.0f, 0.05f, "Ascend / descend speed");
    /** 飞行期间把发出的移动包 onGround 伪造成 true，避免累积 fallDistance 而摔落伤害。 */
    public final Switch spoofGround = new Switch("Spoof Ground", "Send onGround=true while flying to avoid fall damage", true);
    /** 无水平输入时是否把水平速度归零（否则会保留上一 tick 的惯性滑行）。 */
    public final Switch stopMotion = new Switch("Stop Motion", "Cancel leftover horizontal momentum when no input", true);

    private Fly() {
        super("Fly", Category.MOVEMENT);
        initialize();
    }

    @Event
    public void onMotion(MotionEvent event) {
        if (!canBegin()) return;
        EntityPlayerSP player = mc.thePlayer;
        if (player.isDead || player.isRiding() || player.isSpectator()) return;
        // 飞行只接管 PRE：POST 里写 motion 会被下一 tick 物理前的一堆判定覆盖，且没必要。
        if (event.getState() != EventState.PRE) return;

        float yaw = player.rotationYaw;
        float forward = player.movementInput.moveForward;
        float strafe = player.movementInput.moveStrafe;

        // ---- 水平：按视角方向归一化后乘速度，斜向不超速 ----
        if (forward != 0F || strafe != 0F) {
            double speedValue = speed.getValue().doubleValue();
            double rad = Math.toRadians(yaw);
            double sin = Math.sin(rad);
            double cos = Math.cos(rad);
            double len = Math.max(1.0D, Math.sqrt(strafe * strafe + forward * forward));
            player.motionX = (strafe * cos - forward * sin) / len * speedValue;
            player.motionZ = (forward * cos + strafe * sin) / len * speedValue;
        } else if (stopMotion.isEnabled()) {
            player.motionX = 0.0D;
            player.motionZ = 0.0D;
        }

        // ---- 垂直：jump 上升 / sneak 下降 / 无输入悬停 ----
        // 重力在本 tick 物理末尾施加的 -0.08，会在下一 tick 的 PRE 被这里覆盖，故能稳定悬停。
        double vertical = verticalSpeed.getValue().doubleValue();
        if (player.movementInput.jump) {
            player.motionY = vertical;
        } else if (player.movementInput.sneak) {
            player.motionY = -vertical;
        } else {
            player.motionY = 0.0D;
        }
    }

    @Event
    public void onPacket(HigherPacketEvent event) {
        if (!canBegin()) return;
        if (!spoofGround.isEnabled()) return;
        if (event.getType() != PacketType.SEND) return;
        if (!(event.getPacket() instanceof C03PacketPlayer)) return;

        // C04(Pos) / C05(Look) / C06(PosLook) 都继承 C03PacketPlayer，一并覆盖。
        ((C03PacketPlayer) event.getPacket()).setOnGround(true);
    }
}
