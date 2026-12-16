package dev.elysia.client.module.impl.movement;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.UpdateEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.DefaultOpen;
import dev.elysia.client.module.Module;
import dev.elysia.client.util.client.NullPointerHelper;

@DefaultOpen
public class Sprint extends Module {
    public static final Sprint INSTANCE = new Sprint();

    protected Sprint() {
        super("Sprint", Category.MOVEMENT);
        // 必须是构造器最后一行：注册 @Event 监听、开关回调，并登记到 ModuleManager。
        // 漏掉这一行时 toggle() 只改 enabled 字段，onUpdate / onEnable / onDisable 永远不会被调用。
        initialize();
    }

    @Event
    public void onUpdate(UpdateEvent e) {
        if (!NullPointerHelper.isPlayerInWorld()) return;
        if (mc.thePlayer.isDead || mc.thePlayer.isSneaking() || mc.thePlayer.isUsingItem()) return;

        // 用 movementInput.moveForward，而不是 EntityLivingBase.moveForward：
        // 后者在客户端每 tick 被 *0.98F 衰减且不会重新赋值，几乎永远是 0。
        // 0.8F 与 MC 自己 onLivingUpdate 的判定阈值一致，避免刚设上就被 setSprinting(false) 覆盖。
        if (mc.thePlayer.movementInput.moveForward >= 0.8f) {
            mc.thePlayer.setSprinting(true);
        }
    }

    @Override
    protected void onDisable() {
        if (NullPointerHelper.isPlayerInWorld()) {
            mc.thePlayer.setSprinting(false);
        }
    }
}
