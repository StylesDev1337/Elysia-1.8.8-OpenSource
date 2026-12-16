package dev.elysia.client.module.impl.combat;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.EventState;
import dev.elysia.client.event.events.MotionEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.impl.movement.Scaffold;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.util.client.TimerUtil;
import dev.elysia.client.util.rotation.Rotation;
import dev.elysia.client.util.rotation.RotationUtil;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemEgg;
import net.minecraft.item.ItemSnowball;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.util.MathHelper;

import java.util.Comparator;

/**
 * ThrowableAura —— 自动朝附近目标扔鸡蛋 / 雪球。
 *
 * <p>投掷时序（关键）：
 * <ul>
 *   <li>PRE：算好朝向并 {@link RotationUtil#setTargetRotation}（沉默旋转）或直接改玩家角度，
 *       切到投掷物槽位 —— 这样本 tick 随后发出的 C03 移动包会带上正确角度；</li>
 *   <li>POST：C03 已发，服务端玩家朝向已更新，此时发 C08(direction=255) 触发
 *       {@code tryUseItem → ItemEgg.onItemRightClick}，服务端用"已更新的朝向"生成 EntityEgg。</li>
 * </ul>
 * 旧实现把 C08 放在 PRE，早于 C03 发出，服务端用的还是旧角度 → 扔偏/扔不中。
 */
public class ThrowableAura extends Module {

    public static final ThrowableAura INSTANCE = new ThrowableAura();

    public final Slider range = new Slider("Range", 4.0f, 1.0f, 8.0f, 0.1f);
    public final Slider delay = new Slider("Delay (ms)", 250f, 50f, 1000f, 10f);

    public final Switch throwEgg = new Switch("Throw Egg", true);
    public final Switch throwSnowball = new Switch("Throw Snowball", true);
    public final Switch silentRotation = new Switch("Silent Rotation", true);

    private final TimerUtil timer = new TimerUtil();

    /** PRE 已经切好槽并算好朝向，等 POST 抛。 */
    private boolean pending;
    private int throwSlot = -1;
    private int restoreSlot = -1;

    protected ThrowableAura() {
        super("ThrowableAura", Category.COMBAT);
        initialize();
    }

    @Event
    public void onMotion(MotionEvent event) {
        if (mc.thePlayer == null || mc.theWorld == null) return;
        if (!this.isEnabled()) return;

        // 1. Scaffold 开启时不抢槽
        if (Scaffold.INSTANCE.isEnabled()) return;

        // 2. KillAura 正在攻击时不扔
        if (KillAura.INSTANCE.isEnabled() && KillAura.INSTANCE.target != null) {
            return;
        }

        if (event.getState() == EventState.PRE) {
            onPre();
        } else {
            onPost();
        }
    }

    private void onPre() {
        pending = false;
        if (!timer.hasReached(delay.getValue().longValue())) return;

        EntityLivingBase target = getTarget();
        if (target == null) return;

        int slot = findThrowableSlot();
        if (slot == -1) return;

        // 朝向目标
        Rotation rotation = rotationTo(target);
        if (silentRotation.getValue()) {
            // 沉默旋转：C03 会用 targetRotation 发包，玩家视角不动
            RotationUtil.setTargetRotation(rotation, 2);
        } else {
            mc.thePlayer.rotationYaw = rotation.yaw;
            mc.thePlayer.rotationPitch = rotation.pitch;
        }

        // 切到投掷物槽（PRE 切好，POST 时手持已是投掷物）
        restoreSlot = mc.thePlayer.inventory.currentItem;
        if (slot != restoreSlot) {
            mc.thePlayer.inventory.currentItem = slot;
            mc.getNetHandler().getNetworkManager().sendPacket(new C09PacketHeldItemChange(slot));
        }
        throwSlot = slot;
        pending = true;
    }

    private void onPost() {
        if (!pending) return;
        pending = false;

        // C03（带新朝向）已在 PRE 与 POST 之间发出，服务端朝向已更新。
        // direction=255 → 服务端 processPlayerBlockPlacement 走 tryUseItem → onItemRightClick。
        ItemStack stack = mc.thePlayer.getHeldItem();
        if (stack != null) {
            mc.getNetHandler().getNetworkManager().sendPacket(new C08PacketPlayerBlockPlacement(stack));
            mc.thePlayer.swingItem();
        }

        // 还原槽位
        if (throwSlot != restoreSlot && restoreSlot >= 0) {
            mc.thePlayer.inventory.currentItem = restoreSlot;
            mc.getNetHandler().getNetworkManager().sendPacket(new C09PacketHeldItemChange(restoreSlot));
        }
        throwSlot = -1;
        restoreSlot = -1;
        timer.reset();
    }

    /** 朝目标中心（眼睛高度）的朝向。 */
    private Rotation rotationTo(EntityLivingBase target) {
        double dx = target.posX - mc.thePlayer.posX;
        double dy = (target.posY + target.getEyeHeight() * 0.5) - (mc.thePlayer.posY + mc.thePlayer.getEyeHeight());
        double dz = target.posZ - mc.thePlayer.posZ;
        double dist = MathHelper.sqrt_double(dx * dx + dz * dz);

        float yaw = (float) (Math.atan2(dz, dx) * 180.0D / Math.PI) - 90.0F;
        float pitch = (float) -(Math.atan2(dy, dist) * 180.0D / Math.PI);
        return new Rotation(yaw, pitch);
    }

    private EntityLivingBase getTarget() {
        double rangeSq = range.getValue() * range.getValue();
        return mc.theWorld.playerEntities.stream()
                .filter(p -> p != mc.thePlayer)
                .filter(p -> !p.isDead && p.getHealth() > 0)
                .filter(p -> mc.thePlayer.getDistanceSqToEntity(p) <= rangeSq)
                .min(Comparator.comparingDouble(p -> mc.thePlayer.getDistanceSqToEntity(p)))
                .orElse(null);
    }

    private int findThrowableSlot() {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.thePlayer.inventory.getStackInSlot(i);
            if (stack != null) {
                if (stack.getItem() instanceof ItemEgg && throwEgg.getValue()) return i;
                if (stack.getItem() instanceof ItemSnowball && throwSnowball.getValue()) return i;
            }
        }
        return -1;
    }
}
