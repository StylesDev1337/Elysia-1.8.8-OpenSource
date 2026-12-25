package dev.elysia.client.module.impl.movement;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.PacketType;
import dev.elysia.client.event.events.HigherPacketEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Slider;
import net.minecraft.network.play.client.C03PacketPlayer;

/**
 * NoFall —— 摔落伤害免疫（Packet 模式）。
 *
 * <p>原理：服务端 {@code NetHandlerPlayServer.processPlayer → handleFalling}
 * 只有在移动包 {@code onGround == false} 且 y 坐标下降时才累计玩家的 {@code fallDistance}；
 * 一旦收到 {@code onGround == true} 的移动包，就会按当前 fallDistance 结算并清零。
 * 因此在下落过程中把发出去的 {@code C03PacketPlayer} 的 onGround 改成 true，
 * 服务端始终以为玩家在地面，fallDistance 永远攒不起来，落地自然不掉血。
 *
 * <p>为什么默认阈值是 2.0 而不是 3.0：第一次开启伪造时服务端手里已经攒了
 * 与客户端差不多的 fallDistance，若超过 3 会立刻按摔落结算一次（掉半颗心）；
 * 在 2.0 触发时服务端 fallDistance < 3，结算伤害为 0 并清零，之后每 tick 继续伪造，
 * 服务端 fallDistance 一直保持 0，落地完全不掉血。同时 2.0 也避开了普通起跳暴击
 * （原版起跳最高下落约 1.25 格），不会影响 Crits。
 *
 * <p>只改发包、不改本地 {@code mc.thePlayer.onGround} / {@code fallDistance}，
 * 所以客户端自己的落地判定、动画、Sprint 等都不受影响。
 */
public class NoFall extends Module {

    public static final NoFall INSTANCE = new NoFall();

    /** 触发伪造的最小客户端下落距离（格）。保持 < 3.0，避免首次伪造时被服务端结算伤害。 */
    public final Slider minFall = new Slider("Min Fall", 2.0f, 0.5f, 5.0f, 0.1f);

    private NoFall() {
        super("NoFall", Category.MOVEMENT);
        initialize();
    }

    @Event
    public void onPacket(HigherPacketEvent event) {
        if (!canBegin()) return;
        if (event.getType() != PacketType.SEND) return;
        if (!(event.getPacket() instanceof C03PacketPlayer)) return;

        C03PacketPlayer packet = (C03PacketPlayer) event.getPacket();
        if (packet.isOnGround()) return;
        if (!shouldSpoof()) return;

        packet.setOnGround(true);
    }

    /** 当前是否处于“下落中、且可能受到摔落伤害”的状态。 */
    private boolean shouldSpoof() {
        if (mc.thePlayer == null || mc.theWorld == null) return false;
        if (mc.thePlayer.isDead || !mc.thePlayer.isEntityAlive()) return false;
        if (mc.thePlayer.onGround) return false;
        if (mc.thePlayer.fallDistance < minFall.getValue()) return false;

        // 这些状态本来就不会/不应该受摔落伤害，别去碰网络包
        if (mc.thePlayer.capabilities.isFlying || mc.thePlayer.capabilities.isCreativeMode) return false;
        if (mc.thePlayer.capabilities.disableDamage) return false;
        if (mc.thePlayer.capabilities.allowFlying) return false;
        if (mc.thePlayer.isInWater() || mc.thePlayer.isOnLadder()) return false;
        if (mc.thePlayer.ridingEntity != null) return false;
        if (mc.thePlayer.isSpectator()) return false;
        // 创造模式飞行/旁观以外，船、矿车等骑乘也已经由 ridingEntity 判断排除
        return true;
    }
}
