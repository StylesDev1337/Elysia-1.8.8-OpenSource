package dev.elysia.client.module.impl.combat;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.PacketEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.util.player.ChatUtil;
import net.minecraft.network.play.server.S12PacketEntityVelocity;

public class AntiVelocity extends Module {
    public static final AntiVelocity INSTANCE = new AntiVelocity();

    public final Switch dbg = new Switch("Debug", false);

    protected AntiVelocity() {
        super("AntiVelocity", Category.COMBAT);
        initialize();
    }

    @Event
    public void onPacket(PacketEvent e) {
        if (canBegin()) {
            if (e.getPacket() instanceof S12PacketEntityVelocity) {
                if (((S12PacketEntityVelocity) e.getPacket()).getEntityID() == mc.thePlayer.getEntityId()) {
                    e.setCancelled(true);
                    if (dbg.isEnabled()) {
                        ChatUtil.chat("velocity reduced, " + mc.thePlayer.getEntityId());
                    }
                }
            }
        }
    }
}
