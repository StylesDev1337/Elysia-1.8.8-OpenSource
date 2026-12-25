package dev.elysia.client.module.impl.player;
import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.UpdateEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.DefaultOpen;
import dev.elysia.client.module.Module;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;


/**
 * @author Z0ne
 * @date 2026/12/17
 */
@DefaultOpen
public class FastPlace extends Module {
    public static final FastPlace INSTANCE = new FastPlace();

    protected FastPlace() {
        super("FastPlace", Category.PLAYER);
        initialize();
    }

    @Event
    public void onUpdate(UpdateEvent e) {
        if (!isEnabled()) return;                                       // ★ 先看是否启用
        if (mc.thePlayer == null || mc.theWorld == null) return;        // ★ 判空
        ItemStack held = mc.thePlayer.getHeldItem();                    // ★ 先取出来
        if (held == null || !(held.getItem() instanceof ItemBlock)) return;
        mc.setRightClickDelayTimer(0);
    }
}