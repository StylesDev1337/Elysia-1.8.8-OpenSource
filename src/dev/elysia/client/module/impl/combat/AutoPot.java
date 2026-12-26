package dev.elysia.client.module.impl.combat;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.EventState;
import dev.elysia.client.event.PacketType;
import dev.elysia.client.event.events.MotionEvent;
import dev.elysia.client.event.events.PacketEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.impl.movement.Scaffold;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.util.client.TimerUtil;
import dev.elysia.client.util.player.ChatUtil;
import dev.elysia.client.util.rotation.Rotation;
import dev.elysia.client.util.rotation.RotationUtil;
import net.minecraft.item.ItemPotion;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.network.play.server.S32PacketConfirmTransaction;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;

import java.util.List;

/**
 * AutoPot —— 自动朝脚下扔正面喷溅药水。
 *
 * <p>触发：<b>整个背包</b>（快捷栏 0..8 优先，其次主背包 9..35）里有「正面效果的喷溅药水」
 * 且满足条件时投掷。
 * <ul>
 *   <li>即时治疗（瞬间治疗）：血量 ≤ Health 阈值才扔；</li>
 *   <li>持续型 buff（力量/速度/抗性/防火/再生/吸收…）：身上没有该效果
 *       （或刚扔过还没生效）才扔；关掉 {@code Only Missing} 则有药就扔。</li>
 * </ul>
 * 负面效果（伤害/中毒/虚弱等）一律忽略，混合药水按其中的正面部分判断。
 *
 * <p><b>快捷栏药水</b>：PRE 静默转头 + C09 切槽，POST 发 C08 抛出并还原槽位。
 *
 * <p><b>主背包药水</b>：绝不和当前手持槽（武器）互换。只借用「空快捷栏槽」做两阶段事务：
 * <ol>
 *   <li>PRE：C0E(mode 2) 把主背包药水移进空热栏槽，等服务端
 *       {@code S32PacketConfirmTransaction} 确认；</li>
 *   <li>收到确认后：C09 切到该空槽 + C08 抛出 + 挥手；</li>
 *   <li>下一 tick：C0E(mode 2) 把剩余药水换回原主背包槽，再等 S32 确认后
 *       C09 还原手持槽。</li>
 * </ol>
 * 服务端每处理一笔 C0E 都会把 {@code getCanCraft} 置 false 直到客户端回 S32，
 * 因此两笔 C0E 之间必须隔着 S32，不能在同一 tick 连发，否则后一笔会被直接丢弃，
 * 造成「武器被顶掉」或「只切槽、扔不出药水」。
 */
public class AutoPot extends Module {

    public static final AutoPot INSTANCE = new AutoPot();

    public final Slider delay = new Slider("Delay", 500f, 0f, 3000f, 50f);
    /** 即时治疗药水的血量阈值：低于它才扔。 */
    public final Slider health = new Slider("Health", 12f, 1f, 20f, 0.5f);
    /** 只在缺少 buff 效果时投掷（关掉 = 有药就扔）。 */
    public final Switch onlyMissing = new Switch("Only Missing", true);
    /** 静默切槽：只发 C09 给服务端，客户端手持外观不变。 */
    public final Switch silentSwitch = new Switch("Silent Switch", true);
    /** 静默转头：只改发包朝向（pitch=90），客户端视角不动。 */
    public final Switch silentRotate = new Switch("Silent Rotate", true);
    public final Switch debug = new Switch("Debug", false);

    /** 快捷栏药水：PRE 切好槽并算好朝向，等 POST 抛出。 */
    private boolean pending;
    private ItemStack throwStack;
    private int throwSlot = -1;
    private int restoreSlot = -1;

    /** 主背包药水事务状态。 */
    private enum Stage {
        IDLE,
        /** 已发 C0E 把药水移进空热栏槽，等 S32 确认。 */
        WAIT_MOVE,
        /** C08 已发出，等下一 tick 发还原 C0E。 */
        WAIT_SWING,
        /** 已发还原 C0E，等 S32 确认后恢复手持槽。 */
        WAIT_RETURN
    }

    private Stage stage = Stage.IDLE;
    private int swapFromSlot = -1;
    private int swapHotbarSlot = -1;
    private long stageSince;
    /** S32 丢失时的兜底超时，防止事务永久卡住。 */
    private static final long STAGE_TIMEOUT = 1500L;

    private final TimerUtil timer = new TimerUtil();
    /** 各效果最近一次投掷的截止时间戳（药水在飞 + 刚生效的窗口内不重复扔）。 */
    private final long[] recentThrowAt = new long[32];
    /** 刚扔过的判定窗口（毫秒）。 */
    private static final long RECENT_MS = 2500L;

    private AutoPot() {
        super("AutoPot", Category.COMBAT);
        initialize();
    }

    @Override
    protected void onEnable() {
        resetAll();
        timer.reset();
    }

    @Override
    protected void onDisable() {
        if (stage != Stage.IDLE) {
            // 兜底：把借用的空热栏槽还原，并恢复原手持槽
            sendSwapClick();
            sendHeldChange(restoreSlot);
            clearStage();
        }
        // 兜底：POST 还没跑就被关掉时，把服务端槽位还原，避免一直手持药水
        if (pending && mc.thePlayer != null && mc.getNetHandler() != null) {
            int restore = restoreSlot >= 0 ? restoreSlot : mc.thePlayer.inventory.currentItem;
            if (!silentSwitch.isEnabled()) mc.thePlayer.inventory.currentItem = restore;
            sendHeldChange(restore);
        }
        resetAll();
    }

    @Event
    public void onMotion(MotionEvent event) {
        if (!canBegin()) {
            if (stage != Stage.IDLE) abortStage();
            return;
        }
        if (mc.thePlayer == null || mc.theWorld == null || mc.getNetHandler() == null) return;
        if (event.getState() == EventState.PRE) onPre();
        else onPost();
    }

    /** S32 确认到达才能推进下一笔 C0E，否则服务端 canCraft=false 会直接丢包。 */
    @Event
    public void onPacket(PacketEvent event) {
        if (event.getType() != PacketType.RECEIVE) return;
        if (stage == Stage.IDLE) return;
        if (!(event.getPacket() instanceof S32PacketConfirmTransaction)) return;

        S32PacketConfirmTransaction packet = (S32PacketConfirmTransaction) event.getPacket();
        if (mc.thePlayer == null || mc.thePlayer.inventoryContainer == null) return;
        if (packet.getWindowId() != mc.thePlayer.inventoryContainer.windowId) return;

        boolean accepted = packet.func_148888_e();
        if (stage == Stage.WAIT_MOVE) {
            if (!accepted) {
                if (debug.isEnabled()) ChatUtil.info("§d[AutoPot] §cMove transaction rejected");
                abortStage();
                return;
            }
            ItemStack potion = mc.thePlayer.inventory.getStackInSlot(swapHotbarSlot);
            if (!isSplashPotion(potion)) {
                abortStage();
                return;
            }
            // 服务端空槽里现在确实是药水 → 切过去并向下抛
            sendHeldChange(swapHotbarSlot);
            mc.getNetHandler().getNetworkManager().sendPacket(new C08PacketPlayerBlockPlacement(potion));
            mc.thePlayer.swingItem();
            markThrown(potion);
            if (debug.isEnabled()) {
                ChatUtil.info("§d[AutoPot] §fSplash potion thrown (slot " + swapFromSlot
                        + ", HP " + mc.thePlayer.getHealth() + ")");
            }
            stage = Stage.WAIT_SWING;
            stageSince = System.currentTimeMillis();
        } else if (stage == Stage.WAIT_RETURN) {
            // 还原 C0E 已确认（成功或失败都结束事务），恢复原手持槽
            sendHeldChange(restoreSlot);
            clearStage();
            timer.reset();
        }
    }

    private void onPre() {
        // 主背包事务进行中：超时兜底；C08 之后隔一 tick 再发还原 C0E，确保服务端 canCraft 已恢复
        if (stage != Stage.IDLE) {
            long elapsed = System.currentTimeMillis() - stageSince;
            if (elapsed > STAGE_TIMEOUT) {
                abortStage();
                return;
            }
            if (stage == Stage.WAIT_SWING && elapsed >= 150L) {
                sendSwapClick();
                stage = Stage.WAIT_RETURN;
                stageSince = System.currentTimeMillis();
            }
            return;
        }

        pending = false;
        throwStack = null;

        if (!timer.hasReached(delay.getValue())) return;
        if (mc.thePlayer.isUsingItem()) return;
        // 不和搭路抢槽、不抢 KillAura 的旋转（否则会打断攻击朝向）
        if (Scaffold.INSTANCE.isEnabled()) return;
        if (KillAura.INSTANCE.isEnabled() && KillAura.INSTANCE.target != null) return;

        // 血量低时优先找治疗药水，否则找缺效果的 buff 药水
        boolean lowHealth = mc.thePlayer.getHealth() <= health.getValue();
        int slot = lowHealth ? findPotion(true) : -1;
        if (slot == -1) slot = findPotion(false);
        if (slot == -1) return;

        // 静默转头：pitch=90 直视脚下；多保持几 tick 覆盖主背包药水的事务往返
        if (silentRotate.isEnabled()) {
            RotationUtil.setTargetRotation(new Rotation(mc.thePlayer.rotationYaw, 90f), 8);
        } else {
            mc.thePlayer.rotationPitch = 90f;
        }

        throwStack = mc.thePlayer.inventory.getStackInSlot(slot);
        restoreSlot = mc.thePlayer.inventory.currentItem;
        throwSlot = slot;

        if (slot < 9) {
            // 药水本来就在快捷栏：沿用原逻辑（服务端 C09 切槽必须在 C08 之前）
            if (slot != restoreSlot) {
                sendHeldChange(slot);
                if (!silentSwitch.isEnabled()) mc.thePlayer.inventory.currentItem = slot;
            }
            pending = true;
            timer.reset();
            return;
        }

        // 主背包药水：只借用空热栏槽，绝不换掉当前手持的武器
        int empty = findEmptyHotbarSlot();
        if (empty < 0) {
            if (debug.isEnabled()) {
                ChatUtil.info("§d[AutoPot] §fNo empty hotbar slot, skip main-inventory potion");
            }
            return;
        }
        swapFromSlot = slot;
        swapHotbarSlot = empty;
        stage = Stage.WAIT_MOVE;
        stageSince = System.currentTimeMillis();
        timer.reset();
        sendSwapClick();
    }

    private void onPost() {
        if (!pending) return;
        pending = false;

        ItemStack stack = throwStack;
        int slot = throwSlot;
        int restore = restoreSlot;
        throwStack = null;
        throwSlot = -1;
        restoreSlot = -1;

        if (stack == null || mc.thePlayer == null || mc.getNetHandler() == null) return;

        // C03（带朝下角度）已发出，服务端朝向已更新 → 现在抛，正好落在脚下
        mc.getNetHandler().getNetworkManager().sendPacket(new C08PacketPlayerBlockPlacement(stack));
        mc.thePlayer.swingItem();
        markThrown(stack);

        if (slot < 9 && slot != restore && restore >= 0) {
            if (!silentSwitch.isEnabled()) mc.thePlayer.inventory.currentItem = restore;
            sendHeldChange(restore);
        }
    }

    /** 找一个非当前手持的空快捷栏槽位；没有就返回 -1（宁可不扔，也不顶武器）。 */
    private int findEmptyHotbarSlot() {
        if (mc.thePlayer == null || mc.thePlayer.inventory == null) return -1;
        int held = mc.thePlayer.inventory.currentItem;
        for (int i = 0; i < 9; i++) {
            if (i == held) continue;
            if (mc.thePlayer.inventory.getStackInSlot(i) == null) return i;
        }
        return -1;
    }

    /** C0E mode 2：在 swapFromSlot 与 swapHotbarSlot 之间互换，客户端与服务端同步执行。 */
    private void sendSwapClick() {
        if (swapFromSlot < 0 || swapHotbarSlot < 0 || mc.thePlayer == null
                || mc.playerController == null || mc.getNetHandler() == null) return;
        if (mc.thePlayer.openContainer != mc.thePlayer.inventoryContainer) return;
        mc.playerController.windowClick(mc.thePlayer.inventoryContainer.windowId,
                swapFromSlot, swapHotbarSlot, 2, mc.thePlayer);
    }

    private void sendHeldChange(int slot) {
        if (slot < 0 || mc.getNetHandler() == null) return;
        mc.getNetHandler().getNetworkManager().sendPacket(new C09PacketHeldItemChange(slot));
    }

    private void abortStage() {
        if (stage == Stage.WAIT_MOVE || stage == Stage.WAIT_SWING) {
            sendSwapClick();
        }
        sendHeldChange(restoreSlot);
        clearStage();
        timer.reset();
    }

    private void clearStage() {
        stage = Stage.IDLE;
        swapFromSlot = -1;
        swapHotbarSlot = -1;
        stageSince = 0L;
    }

    private void resetAll() {
        clearStage();
        pending = false;
        throwStack = null;
        throwSlot = -1;
        restoreSlot = -1;
    }

    /**
     * 找一个「现在扔有意义」的喷溅药水，返回背包索引（0..8 快捷栏 / 9..35 主背包），找不到返回 -1。
     *
     * <p>先扫快捷栏（0..8，不用换槽），再扫主背包（索引 9..35）；主背包找到时会由
     * {@link #onPre()} 借空热栏槽换位，S32 确认后投掷、再换回。
     * 主背包药水只有在背包界面关着（openContainer 是自己的背包）时才可用，否则跳过。
     */
    private int findPotion(boolean healPass) {
        for (int i = 0; i < 9; i++) {
            if (isUsefulPotion(mc.thePlayer.inventory.getStackInSlot(i), healPass)) return i;
        }
        // 主背包：需要能发 windowClick 换位（没有开着别的容器界面）
        if (mc.playerController == null || mc.currentScreen != null
                || mc.thePlayer.openContainer != mc.thePlayer.inventoryContainer) {
            return -1;
        }
        for (int i = 9; i < 36; i++) {
            if (isUsefulPotion(mc.thePlayer.inventory.getStackInSlot(i), healPass)) return i;
        }
        return -1;
    }

    private boolean isSplashPotion(ItemStack stack) {
        return stack != null && stack.getItem() instanceof ItemPotion
                && ItemPotion.isSplash(stack.getMetadata());
    }

    /** 该槽位的物品是不是一瓶当前值得扔的喷溅药水。 */
    private boolean isUsefulPotion(ItemStack stack, boolean healPass) {
        if (!isSplashPotion(stack)) return false;
        return isUseful(stack, healPass);
    }

    /**
     * 这瓶药水现在扔有没有意义。
     *
     * @param healPass true 时只认即时治疗（血量 ≤ Health 才算有用），
     *                 用于低血量时优先把治疗药水扔出去。
     */
    private boolean isUseful(ItemStack stack, boolean healPass) {
        List<PotionEffect> effects = ((ItemPotion) stack.getItem()).getEffects(stack);
        if (effects == null || effects.isEmpty()) return false;

        long now = System.currentTimeMillis();
        for (PotionEffect effect : effects) {
            int id = effect.getPotionID();
            Potion potion = Potion.potionTypes[id];
            if (potion == null || potion.isBadEffect()) continue;   // 负面效果不算数

            boolean isHeal = potion.getId() == Potion.heal.getId();
            if (healPass) {
                if (isHeal && mc.thePlayer.getHealth() <= health.getValue()) return true;
                continue;
            }
            if (isHeal) {
                // 治疗只在血量低于阈值时有用，满血扔纯浪费
                if (mc.thePlayer.getHealth() <= health.getValue()) return true;
                continue;
            }
            if (potion.isInstant()) continue;                       // 其它即时效果（如饱和）跳过

            if (!onlyMissing.isEnabled()) return true;
            if (mc.thePlayer.isPotionActive(id)) continue;          // 效果已在身上
            if (now < recentThrowAt[id]) continue;                  // 刚扔过，等它生效
            return true;
        }
        return false;
    }

    /** 记录本次投掷涉及的正面效果，窗口期内不重复扔同一种药水。 */
    private void markThrown(ItemStack stack) {
        List<PotionEffect> effects = ((ItemPotion) stack.getItem()).getEffects(stack);
        if (effects == null) return;
        long until = System.currentTimeMillis() + RECENT_MS;
        for (PotionEffect effect : effects) {
            int id = effect.getPotionID();
            Potion potion = Potion.potionTypes[id];
            if (potion == null || potion.isBadEffect()) continue;
            recentThrowAt[id] = until;
        }
    }
}
