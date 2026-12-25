package dev.elysia.client.module.impl.combat;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.UpdateEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Dropdown;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.util.player.ChatUtil;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C09PacketHeldItemChange;

/**
 * AutoGapple —— 低血量自动吃金苹果（移植自 NightX-Reborn V2.2）。
 *
 * <p>三种模式：
 * <ul>
 *   <li><b>Auto</b> —— 血量低于阈值且冷却就绪时自动吃金苹果；</li>
 *   <li><b>Once</b> —— 立即吃一次后自动关闭模块；</li>
 *   <li><b>Head</b> —— 血量低时改吃玩家头颅（快速回血，消耗饥饿较低）。</li>
 * </ul>
 *
 * <p>原版吃东西需要按住右键约 32 tick 咀嚼动画；{@code FastEat} 开启后
 * 在发完放置包后立刻补发 35 个 C03（onGround），跳过服务端咀嚼计时，瞬间吃完。
 * 关闭时则本地等待 35 tick 再切回原槽位。
 *
 * <p>{@code NoAbsorption} 默认开启：身上已有吸收（金苹果/Notch 苹果效果）时不再浪费金苹果。
 *
 * <p>每步关键动作都会往聊天栏打一条带 {@code [AutoGapple]} 前缀的提示（节流），
 * 方便在游戏里直接确认：是否真的进了 onUpdate、是否找到金苹果、是否触发了吃。
 */
public class AutoGapple extends Module {

    public static final AutoGapple INSTANCE = new AutoGapple();

    public final Dropdown mode = new Dropdown("Mode", "Auto", "Auto", "Once", "Head");
    public final Slider health = new Slider("Health", 10.0f, 1.0f, 20.0f, 0.5f);
    public final Slider delay = new Slider("Delay", 150.0f, 0.0f, 1000.0f, 50.0f);
    public final Switch noAbsorption = new Switch("NoAbsorption", true);
    public final Switch fastEat = new Switch("FastEat", false);

    /** 是否正在咀嚼（非 FastEat 模式下等待 35 tick）。 */
    private boolean eating = false;
    private int eatTick = 0;
    private long lastEatTime = 0L;
    private long lastAction = 0L;
    /** 节流提示：上一次往聊天栏推进信息的时间。 */
    private long lastHint = 0L;

    private AutoGapple() {
        super("AutoGapple", Category.COMBAT);
        initialize();
    }

    @Override
    protected void onEnable() {
        lastEatTime = System.currentTimeMillis();
        lastAction = 0L;
        lastHint = 0L;
        eating = false;
        eatTick = 0;
        hint("§a[AutoGapple] §fon §7(mode=" + mode.getMode()
                + ", health≤" + health.getValue()
                + ", fastEat=" + fastEat.isEnabled() + ")");
    }

    @Override
    protected void onDisable() {
        // 正在咀嚼时被关掉，立刻切回原来的槽位，避免手一直举着食物
        if (eating && mc.thePlayer != null && mc.getNetHandler() != null) {
            mc.getNetHandler().getNetworkManager().sendPacket(
                    new C09PacketHeldItemChange(mc.thePlayer.inventory.currentItem));
        }
        eating = false;
        eatTick = 0;
    }

    @Event
    public void onUpdate(UpdateEvent e) {
        if (!canBegin()) return;
        if (mc.thePlayer == null || mc.getNetHandler() == null) return;

        // 非 FastEat：咀嚼计时中，满 35 tick 后切回原槽位并重置冷却
        if (eating && !fastEat.isEnabled()) {
            eatTick++;
            if (eatTick < 35) return;
            mc.getNetHandler().getNetworkManager().sendPacket(
                    new C09PacketHeldItemChange(mc.thePlayer.inventory.currentItem));
            eating = false;
            eatTick = 0;
            long now = System.currentTimeMillis();
            hint("§d[AutoGapple] §fGapple eaten in " + (now - lastEatTime) + "ms");
            lastEatTime = now;
            lastAction = now;
            return;
        }

        String m = mode.getMode();
        if ("Once".equals(m)) {
            if (eating) return;
            doEat(true);
            setEnabled(false); // Once：吃完自动关
            return;
        }

        if (!"Head".equals(m) && !"Auto".equals(m)) return;

        long now = System.currentTimeMillis();
        if (now - lastAction < delay.getValue().longValue()) return;
        if (mc.thePlayer.getHealth() > health.getValue()) return;

        if ("Head".equals(m)) {
            eatHead();
        } else {
            doEat(false);
        }
    }

    /** 吃金苹果：找到热栏里的金苹果，切槽 → 放置 → 快速吞或等待咀嚼。 */
    private void doEat(boolean warn) {
        if (!warn && noAbsorption.isEnabled() && mc.thePlayer.getAbsorptionAmount() > 0.0f) {
            hintThrottled("§7[AutoGapple] §fskip: has absorption");
            return;
        }

        int slot = findItemInHotbar(Items.golden_apple);
        if (slot == -1) {
            if (warn) hint("§c[AutoGapple] §fNo gapple found in hotbar");
            else hintThrottled("§c[AutoGapple] §fNo gapple in hotbar");
            return;
        }
        hint("§d[AutoGapple] §fEat gapple (slot " + slot + ", HP " + mc.thePlayer.getHealth() + ")");
        consume(slot);
    }

    /** 吃玩家头颅：回到低血量时消耗头颅回血。 */
    private void eatHead() {
        int slot = findItemInHotbar(Items.skull);
        if (slot == -1) {
            hintThrottled("§c[AutoGapple] §fNo skull in hotbar");
            return;
        }
        hint("§d[AutoGapple] §fEat head (slot " + slot + ", HP " + mc.thePlayer.getHealth() + ")");
        consume(slot);
    }

    /** 切到 slot、发放置包、按 FastEat 决定瞬间吞下还是等待动画。 */
    private void consume(int slot) {
        mc.getNetHandler().getNetworkManager().sendPacket(new C09PacketHeldItemChange(slot));
        ItemStack stack = mc.thePlayer.inventory.mainInventory[slot];
        if (stack == null) return;
        mc.getNetHandler().getNetworkManager().sendPacket(new C08PacketPlayerBlockPlacement(stack));

        if (fastEat.isEnabled()) {
            // 连发 35 个 C03(onGround) 跳过服务端咀嚼计时
            for (int i = 0; i < 35; i++) {
                mc.getNetHandler().getNetworkManager().sendPacket(
                        new C03PacketPlayer(mc.thePlayer.onGround));
            }
            mc.getNetHandler().getNetworkManager().sendPacket(
                    new C09PacketHeldItemChange(mc.thePlayer.inventory.currentItem));
            long now = System.currentTimeMillis();
            hint("§d[AutoGapple] §fGapple eaten in " + (now - lastEatTime) + "ms");
            lastEatTime = now;
            lastAction = now;
        } else {
            eating = true;
            eatTick = 0;
        }
    }

    /** 在热栏（0~8）里找指定物品，返回槽位索引，找不到返回 -1。 */
    private int findItemInHotbar(Item item) {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.thePlayer.inventory.mainInventory[i];
            if (stack != null && stack.getItem() == item) return i;
        }
        return -1;
    }

    /** 往聊天栏打一条提示（启动早期聊天栏可能还没建好，安全检查）。 */
    private void hint(String msg) {
        if (mc.ingameGUI == null) return;
        try {
            ChatUtil.info(msg);
        } catch (Throwable ignored) {
        }
    }

    /** 同一条状态提示 2 秒内只发一次，避免每 tick 刷屏。 */
    private void hintThrottled(String msg) {
        long now = System.currentTimeMillis();
        if (now - lastHint < 2000L) return;
        lastHint = now;
        hint(msg);
    }
}
