package dev.elysia.client.module.impl.combat;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.UpdateEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.util.player.ChatUtil;
import net.minecraft.network.play.client.C03PacketPlayer;

/**
 * Regen —— 快速回血（移植自 NightX-Reborn V2.2 的 QuickExploits.Regen）。
 *
 * <p>原理：1.8.9 服务端 {@code NetHandlerPlayServer.processPlayer} 每收到一个玩家包
 * 就会调用 {@code EntityPlayerMP.onUpdateEntity() → EntityPlayer.onUpdate()}，
 * 里面会推进 {@code FoodStats.onUpdate(player)} 的自然回血计时。
 * 饱和度高（食物等级 &gt; 18）且血量未满时，一 tick 内连发 N 个 C03PacketPlayer
 * （仅带 onGround，无坐标），服务端就会把健康快速结算到满，实现瞬间回血。
 *
 * <p>条件与 NightX 一致：非创造模式、食物等级达标、玩家存活、血量 &lt; Health 阈值。
 * 食物等级阈值做成可调，避免低饱和度时白发包。
 *
 * <p>跳过原因（创造模式 / 饱食度不足）和发包动作都会节流打印到聊天栏，
 * 方便直接确认模块到底有没有进 onUpdate、卡在了哪一条条件上。
 */
public class Regen extends Module {

    public static final Regen INSTANCE = new Regen();

    /** 每 tick 连发的 C03 数量（回血速度，1~25）。 */
    public final Slider speed = new Slider("Speed", 25.0f, 1.0f, 25.0f, 1.0f);
    /** 血量低于此值才开始回血。 */
    public final Slider health = new Slider("Health", 18.0f, 1.0f, 20.0f, 0.5f);
    /** 需要的最低食物等级（原版自然回血要求食物等级 &gt; 18，即至少 19）。 */
    public final Slider minFood = new Slider("Min Food", 19.0f, 1.0f, 20.0f, 1.0f);
    /** 回血完成（满血）后是否自动关闭模块。 */
    public final Switch autoDisable = new Switch("AutoDisable", false);

    /** 节流提示：上一次往聊天栏推进信息的时间。 */
    private long lastHint = 0L;

    private Regen() {
        super("Regen", Category.COMBAT);
        initialize();
    }

    @Override
    protected void onEnable() {
        lastHint = 0L;
        hint("§a[Regen] §fon §7(health<" + health.getValue()
                + ", food≥" + minFood.getValue().intValue()
                + ", " + speed.getValue().intValue() + " packets/tick)");
    }

    @Event
    public void onUpdate(UpdateEvent e) {
        if (!canBegin()) return;
        if (mc.thePlayer == null || mc.getNetHandler() == null) return;

        // 与 NightX 一致的前置条件：非创造、食物等级足够、存活、血量低于阈值
        if (mc.thePlayer.capabilities.isCreativeMode) {
            hintThrottled("§7[Regen] §fskip: creative mode");
            return;
        }
        if (mc.thePlayer.getFoodStats().getFoodLevel() < minFood.getValue()) {
            hintThrottled("§7[Regen] §fskip: food "
                    + mc.thePlayer.getFoodStats().getFoodLevel()
                    + " < " + minFood.getValue().intValue());
            return;
        }
        if (!mc.thePlayer.isEntityAlive() || mc.thePlayer.isDead) return;
        if (mc.thePlayer.getHealth() >= health.getValue()) return;

        int count = (int) Math.max(1.0f, Math.min(25.0f, speed.getValue()));
        for (int i = 0; i < count; i++) {
            mc.getNetHandler().getNetworkManager().sendPacket(
                    new C03PacketPlayer(mc.thePlayer.onGround));
        }

        hintThrottled("§d[Regen] §fhealing... HP " + mc.thePlayer.getHealth()
                + "/" + mc.thePlayer.getMaxHealth() + " · " + count + " packets");

        if (autoDisable.isEnabled() && mc.thePlayer.getHealth() >= mc.thePlayer.getMaxHealth()) {
            setEnabled(false);
        }
    }

    /** 往聊天栏打一条提示（启动早期聊天栏可能还没建好，安全检查）。 */
    private void hint(String msg) {
        if (mc.ingameGUI == null) return;
        try {
            ChatUtil.info(msg);
        } catch (Throwable ignored) {
        }
    }

    /** 同一条状态提示 1 秒内只发一次，避免每 tick 刷屏。 */
    private void hintThrottled(String msg) {
        long now = System.currentTimeMillis();
        if (now - lastHint < 1000L) return;
        lastHint = now;
        hint(msg);
    }
}
