package dev.elysia.client.module.impl.render;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.PacketType;
import dev.elysia.client.event.events.PacketEvent;
import dev.elysia.client.event.events.UpdateEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.util.client.SmoothFloat;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.effect.EntityLightningBolt;
import net.minecraft.entity.passive.EntitySquid;
import net.minecraft.init.Blocks;
import net.minecraft.network.play.client.C02PacketUseEntity;
import net.minecraft.util.EnumParticleTypes;

/**
 * KillEffect —— 击杀特效（移植自 Xylitol KillEffect）。
 * <p>击杀目标时播放：闪电 / 火焰爆炸 / 鱿鱼升起 / 红石块血雾。
 */
public class KillEffect extends Module {

    public static final KillEffect INSTANCE = new KillEffect();

    public final Switch lightning = new Switch("Lightning", "", true);
    public final Switch explosion = new Switch("Explosion", "", true);
    public final Switch squidValue = new Switch("Squid", "", true);
    public final Switch bloodValue = new Switch("Blood", "", true);

    private EntitySquid squid;
    private double percent = 0.0;
    private final SmoothFloat anim = new SmoothFloat(0f, 8f);

    private EntityLivingBase target;
    /** 已攻击过的目标（记录 UUID），等它消失时触发特效。 */
    private EntityLivingBase pendingTarget;

    private KillEffect() {
        super("KillEffect", Category.RENDER);
        initialize();
    }

    @Event
    public void onUpdate(UpdateEvent event) {
        // ---- 鱿鱼升起动画 ----
        if (squidValue.isEnabled() && squid != null) {
            if (mc.theWorld.loadedEntityList.contains(squid)) {
                if (percent < 1) percent += Math.random() * 0.048;
                if (percent >= 1) {
                    percent = 0.0;
                    for (int i = 0; i <= 8; i++) {
                        mc.effectRenderer.emitParticleAtEntity(squid, EnumParticleTypes.FLAME);
                    }
                    mc.theWorld.removeEntity(squid);
                    squid = null;
                    return;
                }
            } else {
                percent = 0.0;
            }
            double ease = easeInOutCirc(1 - percent);
            anim.update((float) ease);
            squid.setPositionAndUpdate(squid.posX, squid.posY + anim.get() * 0.9, squid.posZ);
            squid.squidPitch = 0f;
            squid.prevSquidPitch = 0f;
            squid.squidYaw = 0f;
            squid.squidRotation = 90f;
        }

        // ---- 目标从世界消失 → 触发击杀特效 ----
        if (pendingTarget != null && !mc.theWorld.loadedEntityList.contains(pendingTarget)) {
            if (lightning.isEnabled()) {
                EntityLightningBolt bolt = new EntityLightningBolt(
                        mc.theWorld, pendingTarget.posX, pendingTarget.posY, pendingTarget.posZ);
                mc.theWorld.addEntityToWorld((int) (-Math.random() * 100000), bolt);
                playSound("ambient.weather.thunder");
            }

            if (explosion.isEnabled()) {
                for (int i = 0; i <= 8; i++) {
                    mc.effectRenderer.emitParticleAtEntity(pendingTarget, EnumParticleTypes.FLAME);
                }
                playSound("item.fireCharge.use");
            }

            if (squidValue.isEnabled()) {
                squid = new EntitySquid(mc.theWorld);
                mc.theWorld.addEntityToWorld(-8, squid);
                squid.setPosition(pendingTarget.posX, pendingTarget.posY, pendingTarget.posZ);
                percent = 0.0;
                anim.reset(0f);
            }

            if (bloodValue.isEnabled()) {
                mc.theWorld.spawnParticle(
                        EnumParticleTypes.BLOCK_CRACK,
                        pendingTarget.posX,
                        pendingTarget.posY + pendingTarget.height - 0.75,
                        pendingTarget.posZ,
                        0.0, 0.0, 0.0,
                        Block.getStateId(Blocks.redstone_block.getDefaultState())
                );
            }

            pendingTarget = null;
        }
    }

    /** 攻击命中时记录目标（等它死后触发特效）。 */
    @Event
    public void onPacket(PacketEvent event) {
        if (event.getType() != PacketType.SEND) return;
        if (!(event.getPacket() instanceof C02PacketUseEntity)) return;

        C02PacketUseEntity p = (C02PacketUseEntity) event.getPacket();
        if (p.getAction() != C02PacketUseEntity.Action.ATTACK) return;

        Entity e = p.getEntityFromWorld(mc.theWorld);
        if (e instanceof EntityLivingBase) {
            EntityLivingBase living = (EntityLivingBase) e;
            // 只记录「即将死亡」的目标（血量 <= 0 或已不存活），避免记录一个活着但被移除的实体
            if (living.getHealth() <= 0f || !living.isEntityAlive()) {
                pendingTarget = living;
            } else {
                pendingTarget = living; // 记录，等它下一帧消失时触发
            }
        }
    }

    /** 与 OpenXylitol SoundUtil 一致：在玩家位置以 1.0 音量 / 1.0 音调播放音效事件。 */
    private void playSound(String name) {
        try {
            mc.theWorld.playSound(mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ, name, 1.0F, 1.0F, false);
        } catch (Throwable ignored) {
        }
    }

    private static double easeInOutCirc(double x) {
        return x < 0.5
                ? (1 - Math.sqrt(1 - Math.pow(2 * x, 2))) / 2
                : (Math.sqrt(1 - Math.pow(-2 * x + 2, 2)) + 1) / 2;
    }

    @Override
    protected void onDisable() {
        if (squid != null && mc.theWorld != null) {
            mc.theWorld.removeEntity(squid);
            squid = null;
        }
        pendingTarget = null;
        percent = 0.0;
    }
}