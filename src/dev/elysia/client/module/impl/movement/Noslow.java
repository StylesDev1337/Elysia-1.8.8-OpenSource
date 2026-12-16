package dev.elysia.client.module.impl.movement;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.SlowDownEvent;
import dev.elysia.client.event.events.WorldEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Dropdown;
import dev.elysia.client.module.setting.Switch;
import net.minecraft.item.*;

/**
 * 移动无减速（使用物品时保持速度）。
 *
 * <p>移植自 Hazel-NextGen Noslow。接入点是 Elysia 已有的
 * {@link SlowDownEvent}（EntityPlayerSP 在原版 ×0.2 减速后 post），
 * 按 ×5 还原被缩放前的真实输入方向。
 */
public class Noslow extends Module {

    public static final Noslow INSTANCE = new Noslow();

    public final Dropdown modeValue = new Dropdown("Mode", "Vanilla", "Vanilla", "Grim", "Hypixel");
    public final Switch sprintValue = new Switch("Sprint", "", true);
    public final Switch swordValue = new Switch("Sword", "", true);
    public final Switch bowValue = new Switch("Bow", "", true);
    public final Switch consumeValue = new Switch("Consume", "", true);
    public final Switch runEatValue = new Switch("RunEat", "", true);

    private boolean canEat = true;
    public static boolean shouldSlow;
    public static boolean severSideBlocking = false;

    private Noslow() {
        super("Noslow", Category.MOVEMENT);
        initialize();
    }

    @Event
    public void onWorld(WorldEvent event) {
        severSideBlocking = false;
    }

    @Event
    public void onSlowdown(SlowDownEvent event) {
        if (mc.thePlayer == null || mc.theWorld == null) return;

        ItemStack heldItem = mc.thePlayer.getHeldItem();
        if (heldItem == null || heldItem.getItem() == null) return;

        if (checkItem(heldItem.getItem(), true, true, true)) {
            String mode = modeValue.getMode();

            switch (mode) {
                case "Grim":
                    if (shouldSlow && checkItem(heldItem.getItem(), false, true, false)) {
                        return;
                    }
                    // 按 ×5 还原被原版 ×0.2 缩放前的真实输入方向。
                    // 之前固定 setForward(1.0)/setStrafe(1.0) 会无视按键
                    // 强制产生 45° 斜向移动（KillAura 格挡时自动斜走的原因）。
                    event.setForward(event.getForward() * 5F);
                    event.setStrafe(event.getStrafe() * 5F);
                    break;
                case "Vanilla":
                case "Hypixel":
                    event.setForward(event.getForward() * 5F);
                    event.setStrafe(event.getStrafe() * 5F);
                    break;
                default:
                    break;
            }
        }
    }

    private static boolean checkItem(Item item, boolean sword, boolean consume, boolean bow) {
        if (item == null) return false;

        // 判断是否是普通的非喷溅药水
        boolean isRegularPotion = item instanceof ItemPotion && !ItemPotion.isSplash(0);

        return (item instanceof ItemSword && INSTANCE.swordValue.getValue() && sword)
                || (item instanceof ItemBow && INSTANCE.bowValue.getValue() && bow)
                || (isRegularPotion
                || item instanceof ItemFood
                || item instanceof ItemBucketMilk) && INSTANCE.consumeValue.getValue() && consume;
    }
}
