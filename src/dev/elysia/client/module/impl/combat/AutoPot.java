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
import dev.elysia.client.util.player.ChatUtil;
import dev.elysia.client.util.rotation.Rotation;
import dev.elysia.client.util.rotation.RotationUtil;
import net.minecraft.item.ItemPotion;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;

import java.util.List;

/**
 * AutoPot —— 自动朝脚下扔正面喷溅药水。
 *
 * <p>触发：<b>整个背包</b>（快捷栏 0..8 优先，其次主背包 9..35）里有「正面效果的喷溅药水」
 * 且满足条件时投掷；药水在主背包时先用 windowClick 热栏换位（mode 2）换到当前手持槽，
 * 扔完再换回去（与静默切槽一样不打断正常操作）。
 * <ul>
 *   <li>即时治疗（瞬间治疗）：血量 ≤ Health 阈值才扔；</li>
 *   <li>持续型 buff（力量/速度/抗性/防火/再生/吸收…）：身上没有该效果
 *       （或刚扔过还没生效）才扔；关掉 {@code Only Missing} 则有药就扔。</li>
 * </ul>
 * 负面效果（伤害/中毒/虚弱等）一律忽略，混合药水按其中的正面部分判断。
 *
 * <p>投掷时序（与 ThrowableAura 一致，缺一不可）：
 * <ol>
 *   <li><b>PRE</b>：静默旋转（{@link RotationUtil#setTargetRotation}，pitch=90 直视脚下，
 *       只改发包朝向，客户端视角不动）+ 静默切槽（只发 C09 切到药水槽，
 *       客户端手持显示不变，{@code Silent Switch} 关掉才真的切客户端槽位）；</li>
 *   <li>C03（带朝下角度）在 PRE 与 POST 之间发出，服务端朝向已更新；</li>
 *   <li><b>POST</b>：发 C08(direction=255) 触发服务端
 *       {@code tryUseItem → ItemPotion.onItemRightClick} 生成 EntityPotion，
 *       服务端用「已更新的朝向」向下抛；随后还原槽位。</li>
 * </ol>
 *
 * <p>注意：服务端 {@code processPlayerBlockPlacement} 用的是<b>它自己的当前槽位</b>
 * （不是包里的物品），所以 PRE 里那发 C09 必须先于 C08 到达服务端。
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

    /** 投掷中：PRE 切好槽并算好朝向，等 POST 抛出。 */
    private boolean pending;
    private ItemStack throwStack;
    private int throwSlot = -1;
    private int restoreSlot = -1;
    /** 本次投掷是「主背包药水换到快捷栏」时记录：背包槽位 / 目标快捷栏槽位（-1 = 不需要换回）。 */
    private int swapFromSlot = -1;
    private int swapToHotbar = -1;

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
        timer.reset();
        pending = false;
        throwStack = null;
        throwSlot = -1;
        restoreSlot = -1;
    }

    @Override
    protected void onDisable() {
        // 兜底：主背包药水已换进快捷栏但还没换回 → 先换回
        restoreSwappedPotion();
        // 兜底：POST 还没跑就被关掉时，把服务端槽位还原，避免一直手持药水
        if (pending && mc.thePlayer != null && mc.getNetHandler() != null) {
            int restore = restoreSlot >= 0 ? restoreSlot : mc.thePlayer.inventory.currentItem;
            if (!silentSwitch.isEnabled()) mc.thePlayer.inventory.currentItem = restore;
            mc.getNetHandler().getNetworkManager().sendPacket(new C09PacketHeldItemChange(restore));
        }
        pending = false;
        throwStack = null;
        throwSlot = -1;
        restoreSlot = -1;
    }

    @Event
    public void onMotion(MotionEvent event) {
        if (!canBegin()) return;
        if (mc.thePlayer == null || mc.theWorld == null || mc.getNetHandler() == null) return;
        if (event.getState() == EventState.PRE) onPre();
        else onPost();
    }

    private void onPre() {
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

        // 静默转头：pitch=90 直视脚下
        if (silentRotate.isEnabled()) {
            RotationUtil.setTargetRotation(new Rotation(mc.thePlayer.rotationYaw, 90f), 2);
        } else {
            mc.thePlayer.rotationPitch = 90f;
        }

        throwStack = mc.thePlayer.inventory.getStackInSlot(slot);
        restoreSlot = mc.thePlayer.inventory.currentItem;
        throwSlot = slot;
        swapFromSlot = -1;
        swapToHotbar = -1;

        if (slot < 9) {
            // 药水本来就在快捷栏：沿用原逻辑（服务端 C09 切槽必须在 C08 之前）
            if (slot != restoreSlot) {
                mc.getNetHandler().getNetworkManager().sendPacket(new C09PacketHeldItemChange(slot));
                if (!silentSwitch.isEnabled()) mc.thePlayer.inventory.currentItem = slot;
            }
        } else {
            // 药水在主背包：换到当前手持的快捷栏槽位（客户端 + 服务端同步），扔完 POST 再换回。
            // 换位前确保服务端当前手持槽也是 restoreSlot。
            swapFromSlot = slot;
            swapToHotbar = restoreSlot;
            mc.getNetHandler().getNetworkManager().sendPacket(new C09PacketHeldItemChange(restoreSlot));
            mc.playerController.windowClick(mc.thePlayer.inventoryContainer.windowId,
                    swapFromSlot, swapToHotbar, 2, mc.thePlayer);
            ItemStack swapped = mc.thePlayer.inventory.getStackInSlot(restoreSlot);
            if (swapped != null) throwStack = swapped;
        }
        pending = true;
        timer.reset();
    }

    /** 把 onPre 换进快捷栏的主背包药水换回原槽位（若本次未换位则什么也不做）。 */
    private void restoreSwappedPotion() {
        if (swapFromSlot >= 0 && swapToHotbar >= 0 && mc.thePlayer != null && mc.playerController != null) {
            if (mc.thePlayer.openContainer == mc.thePlayer.inventoryContainer) {
                mc.playerController.windowClick(mc.thePlayer.inventoryContainer.windowId,
                        swapFromSlot, swapToHotbar, 2, mc.thePlayer);
            }
        }
        swapFromSlot = -1;
        swapToHotbar = -1;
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

        if (stack == null || mc.thePlayer == null || mc.getNetHandler() == null) {
            restoreSwappedPotion();   // 兜底：异常路径也要把换进快捷栏的药水换回去
            return;
        }

        // C03（带朝下角度）已发出，服务端朝向已更新 → 现在抛，正好落在脚下
        mc.getNetHandler().getNetworkManager().sendPacket(new C08PacketPlayerBlockPlacement(stack));
        mc.thePlayer.swingItem();
        markThrown(stack);

        // 主背包药水：C08 之后立刻换回原槽位
        restoreSwappedPotion();

        if (slot < 9 && slot != restore && restore >= 0) {
            if (!silentSwitch.isEnabled()) mc.thePlayer.inventory.currentItem = restore;
            mc.getNetHandler().getNetworkManager().sendPacket(new C09PacketHeldItemChange(restore));
        }

        if (debug.isEnabled()) {
            ChatUtil.info("§d[AutoPot] §fSplash potion thrown (slot " + slot
                    + ", HP " + mc.thePlayer.getHealth() + ")");
        }
    }

    /**
     * 找一个「现在扔有意义」的喷溅药水，返回背包索引（0..8 快捷栏 / 9..35 主背包），找不到返回 -1。
     *
     * <p>先扫快捷栏（0..8，不用换槽），再扫主背包（索引 9..35）；主背包找到时会由
     * {@link #onPre()} 自动换进当前手持槽位，POST 里再换回去。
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

    /** 该槽位的物品是不是一瓶当前值得扔的喷溅药水。 */
    private boolean isUsefulPotion(ItemStack stack, boolean healPass) {
        if (stack == null || !(stack.getItem() instanceof ItemPotion)) return false;
        if (!ItemPotion.isSplash(stack.getMetadata())) return false;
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
