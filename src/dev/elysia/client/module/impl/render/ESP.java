package dev.elysia.client.module.impl.render;
import cc.polyfrost.oneconfig.config.options.impl.Dropdown;
import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.RenderWorldLastEvent;
import dev.elysia.client.event.events.TickEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.DefaultOpen;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.impl.combat.Target;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.player.ChatUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;

import java.awt.*;


/**
 * @author Z0ne
 * @date 2026/12/19
 */
public class ESP extends Module {
    public static final ESP INSTANCE = new ESP();

    public final Dropdown modeValue = new Dropdown("Mode", "Box", "Box", "Glow");
    private boolean noticed;

    protected ESP() {
        super("ESP", Category.RENDER);
        initialize();
    }

    @Event
    public void onRenderWorld(RenderWorldLastEvent event) {
        if (mc.theWorld == null || mc.thePlayer == null) return;
        for (Entity entity : mc.theWorld.loadedEntityList) {
            if (!(entity instanceof EntityLivingBase)) continue;
            if (Target.isTargetIgnoreTeam(entity)) {
                this.drawESP((EntityLivingBase) entity, event.getPartialTicks());
            }
        }
    }

    @Event
    public void onTick(TickEvent e) {
        if (mc.theWorld == null || mc.thePlayer == null) return;

        if (this.isEnabled() && "Glow".equals(this.modeValue.getMode())) {
            if (!noticed) {
                noticed = true;
                ChatUtil.chat("Glow mode is unavailable on 1.8.8, use Box instead.");
            }
        } else {
            noticed = false;
        }
    }

    @Override
    public void onDisable() {
        // 禁用时关掉所有实体的 glow flag（清理）
        if (mc.theWorld == null) return;
        for (Entity entity : mc.theWorld.loadedEntityList) {
            if (entity instanceof EntityLivingBase) {
                entity.setFlag(6, false);
            }
        }
    }

    private void drawESP(EntityLivingBase entity, float partialTicks) {
        if (entity == null || entity == mc.thePlayer) return;
        switch (this.modeValue.getMode()) {
            case "Box":
                if (entity.getEntityBoundingBox() == null) return;
                RenderUtil.drawEntity(entity, new Color(255, 255, 255, 30));
                break;
            case "Glow":
                entity.setFlag(6, true);
                break;
        }
    }
}