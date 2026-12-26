package dev.elysia.client.module.impl.combat;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.PacketType;
import dev.elysia.client.event.events.PacketEvent;
import dev.elysia.client.event.events.UpdateEvent;
import dev.elysia.client.event.events.WorldEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Dropdown;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.util.player.ChatUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.network.play.client.C02PacketUseEntity;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.potion.Potion;
import net.minecraft.util.MovingObjectPosition;
import org.lwjgl.input.Mouse;

/**
 * 刀刀暴击（拦截所有 C02 ATTACK 出手时机，保证打出的每一刀都满足暴击条件）。
 *
 * <p>服务端暴击判定（EntityPlayer.attackTargetEntityWithCurrentItem）：
 * {@code fallDistance > 0 && !onGround && 不在水里/梯子上/没骑乘/没失明}。
 *
 * <ul>
 *   <li><b>Jump</b> —— 暴击状态没就绪就先取消这一刀并起跳，等下落（fallDistance 攒起来）再放行，
 *       每一刀都是真实暴击；有攻击意图（KillAura 锁目标 / 按住左键指着人）且在地面时提前起跳。</li>
 *   <li><b>Packet</b> —— 出手前往发两个假 C04：先 {@code y+0.0625, onGround=false}
 *       （触发服务端 processPlayer 里 "onGround && 上移 → jump()" 的同步，把服务端玩家带离地面），
 *       再 {@code y, onGround=false}（handleFalling 收到负 dy，fallDistance 累积），
 *       紧跟其后的 C02 即被判为暴击；下一 tick 发 {@code onGround=true} 还原落地状态。</li>
 * </ul>
 */
public class Crits extends Module {
    public static final Crits INSTANCE = new Crits();

    public final Dropdown mode = new Dropdown("Mode", "Jump", "Jump", "Packet");
    /** debug：成功打出一刀暴击时打印 "crit on <目标名>"。 */
    public final Switch debug = new Switch("Debug", false);

    /** Packet 模式：攻击包已出，等待下一 tick 还原服务端 onGround。 */
    private boolean restorePending = false;

    /** Jump 模式：连续取消的次数，防止极端环境（矮天花板等）下永远打不出去。 */
    private int cancelStreak = 0;
    private static final int MAX_CANCEL_STREAK = 20;

    private Crits() {
        super("Crits", Category.COMBAT);
        initialize();
    }

    private boolean isJumpMode() {
        return "Jump".equals(mode.getMode());
    }

    @Override
    protected void onDisable() {
        flushRestore();
        restorePending = false;
        cancelStreak = 0;
    }

    @Override
    public String getSuffix() {
        return mode.getSelected().toString();
    }

    @Event
    public void onWorld(WorldEvent e) {
        restorePending = false;
        cancelStreak = 0;
    }

    @Event
    public void onUpdate(UpdateEvent e) {
        if (!canBegin()) return;

        // Packet 模式：C02 之后的下一 tick 把服务端 onGround 还原为 true（C04 带坐标才会走
        // processPlayer 的移动分支更新 onGround，普通 C03 非移动包不会）。
        if (restorePending) {
            restorePending = false;
            flushRestore();
        }

        // Jump 模式：有攻击意图且在地面就提前起跳，让第一次出手尽量落在下落阶段
        if (isJumpMode() && canCritNaturally() && mc.thePlayer.onGround && hasAttackIntent()) {
            mc.thePlayer.jump();
        }
    }

    @Event
    public void onPacket(PacketEvent e) {
        if (!canBegin()) return;
        if (e.getType() != PacketType.SEND) return;
        if (!(e.getPacket() instanceof C02PacketUseEntity)) return;

        C02PacketUseEntity pkt = (C02PacketUseEntity) e.getPacket();
        if (pkt.getAction() != C02PacketUseEntity.Action.ATTACK) return;
        if (mc.getNetHandler() == null) return;

        Entity target = pkt.getEntityFromWorld(mc.theWorld);
        // 暴击只对生物生效（服务端 flag 要求 instanceof EntityLivingBase），矿车/船等不干预
        if (!(target instanceof EntityLivingBase)) return;
        // 水里/爬梯/骑乘/失明：暴击条件永远不满足，拦截没有意义，放行
        if (!canCritNaturally()) {
            cancelStreak = 0;
            return;
        }
        // 已经在下落：状态本来就对，什么都不用做
        if (critReady()) {
            cancelStreak = 0;
            debugCrit(target);
            return;
        }

        if (isJumpMode()) {
            // 极端情况兜底：连续取消超过 1 秒（跳不起来等）就照常出刀，别把人锁死
            if (cancelStreak >= MAX_CANCEL_STREAK) {
                cancelStreak = 0;
                return;
            }
            cancelStreak++;
            e.setCancelled(true);
            if (mc.thePlayer.onGround) {
                mc.thePlayer.jump();
            }
        } else {
            double x = mc.thePlayer.posX;
            double y = mc.thePlayer.posY;
            double z = mc.thePlayer.posZ;
            mc.getNetHandler().addToSendQueue(
                    new C03PacketPlayer.C04PacketPlayerPosition(x, y + 0.0625D, z, false));
            mc.getNetHandler().addToSendQueue(
                    new C03PacketPlayer.C04PacketPlayerPosition(x, y, z, false));
            restorePending = true;
            debugCrit(target);
        }
    }

    private void debugCrit(Entity target) {
        if (!debug.isEnabled() || target == null) return;
        ChatUtil.info("§a[Crits] §fcrit on §e" + target.getName());
    }

    private void flushRestore() {
        if (mc.thePlayer == null || mc.getNetHandler() == null) return;
        mc.getNetHandler().addToSendQueue(new C03PacketPlayer.C04PacketPlayerPosition(
                mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ, true));
    }

    /** 客户端视角的暴击状态（与服务端 flag 同款条件，水/梯等已由 canCritNaturally 单独判断）。 */
    private boolean critReady() {
        return !mc.thePlayer.onGround && mc.thePlayer.fallDistance > 0.0F;
    }

    /** 服务端判定暴击的环境条件。 */
    private boolean canCritNaturally() {
        return !mc.thePlayer.isInWater()
                && !mc.thePlayer.isOnLadder()
                && mc.thePlayer.ridingEntity == null
                && !mc.thePlayer.isPotionActive(Potion.blindness);
    }

    /** 有没有"想打人"：KillAura 锁了目标，或者按住左键且准星指着实体。 */
    private boolean hasAttackIntent() {
        if (KillAura.INSTANCE.isEnabled() && KillAura.INSTANCE.target != null) {
            return true;
        }
        return Mouse.isButtonDown(0)
                && mc.objectMouseOver != null
                && mc.objectMouseOver.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY;
    }
}
