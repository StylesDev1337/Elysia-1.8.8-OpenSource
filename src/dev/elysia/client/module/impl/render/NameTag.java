package dev.elysia.client.module.impl.render;

import dev.elysia.client.nvg.render.RenderUtil.ScreenPos;
import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.Render2DEvent;
import dev.elysia.client.event.events.RenderEntityEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.impl.combat.Target;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
import dev.elysia.client.nvg.render.RenderUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumChatFormatting;

import java.awt.*;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class NameTag extends Module {
    public static final NameTag INSTANCE = new NameTag();

    private final Map<UUID, ScreenPos> screenPos = new HashMap<>();

    private static final float FONT_SIZE = 14f;
    private static final float EXTRA_WIDTH = 60f;
    private static final float HEALTH_SIZE = 8f;
    private static final float RADIUS = 2.5f;
    private static final float BAR_HEIGHT = 3f;

    protected NameTag() {
        super("NameTag", Category.RENDER);
        initialize();
    }

    @Event
    public void onRenderEntity(RenderEntityEvent e) {
        if (!isEnabled()) return;
        Entity entity = e.getEntity();
        if (!(entity instanceof EntityLivingBase)) return;
        if (entity == mc.thePlayer) return;

        ScreenPos pos = RenderUtil.entityScreenPos(entity, e.getPartialTicks());
        if (pos != null) {
            screenPos.put(entity.getUniqueID(), pos);
        } else {
            screenPos.remove(entity.getUniqueID());
        }
    }

    @Event
    public void onRender2D(Render2DEvent e) {
        if (!isEnabled()) return;
        if (mc.theWorld == null || mc.thePlayer == null) return;

        screenPos.keySet().removeIf(uuid -> mc.theWorld.getPlayerEntityByUUID(uuid) == null);

        float screenW = e.getSr().getScaledWidth();
        float screenH = e.getSr().getScaledHeight();

        for (Entity entity : mc.theWorld.loadedEntityList) {
            if (!(entity instanceof EntityLivingBase)) continue;
            if (entity == mc.thePlayer) continue;
            if (!Target.isTargetIgnoreTeam(entity)) continue;

            ScreenPos pos = screenPos.get(entity.getUniqueID());
            if (pos == null) continue;

            // ★ 屏幕外不绘制（留一点边距，避免名字牌贴边被裁一半）
            if (pos.x < -50f || pos.x > screenW + 50f
                    || pos.y < -50f || pos.y > screenH + 50f) {
                continue;
            }

            drawNameTag((EntityLivingBase) entity, pos.x, pos.y);
        }
    }

    private void drawNameTag(EntityLivingBase entity, float screenX, float screenY) {
        String rawName = entity.getName();
        String name = entity.getDisplayName().getFormattedText();

        boolean team = false;
        if (entity instanceof EntityPlayer) {
            if (!Target.isTarget(entity) && Target.isTargetIgnoreTeam(entity)) {
                team = true;
            }
        }

        if (team) {
            name = EnumChatFormatting.GREEN + "[Team] " + EnumChatFormatting.RESET + name;
        }

        // ★ Dev 标签
        boolean dev = "ImNotElysia_".equals(rawName);
        if (dev) {
            name = EnumChatFormatting.LIGHT_PURPLE + "[Dev] " + EnumChatFormatting.RESET + name;
        }

        String finalName = name;
        float width = RenderUtil.getStringWidth(finalName, FONT_SIZE, Fonts.MONO);
        float fontHeight = RenderUtil.getTextHeight(FONT_SIZE, Fonts.MONO);

        float half = (width + EXTRA_WIDTH) / 2f;
        float left = screenX - half;
        float right = screenX + half;
        float top = screenY + fontHeight - 60f;
        float bottom = screenY - 10f;

        float rate = Math.max(0f, Math.min(1f, entity.getHealth() / entity.getMaxHealth()));

        float barTop = bottom - BAR_HEIGHT;
        RenderUtil.drawRoundedRectVaried(left, top, right - left, barTop - top,
                new Color(20, 20, 20, 130).getRGB(),
                RADIUS, RADIUS, 0f, 0f);

        float barWidth = right - left;
        RenderUtil.drawRoundedRectVaried(left, barTop, barWidth, BAR_HEIGHT,
                0x66000000, 0f, 0f, RADIUS, RADIUS);

        float filled = barWidth * rate;
        if (filled > 0f) {
            RenderUtil.drawRoundedRectVaried(left, barTop, filled, BAR_HEIGHT,
                    0xFFFFFFFF, 0f, 0f, RADIUS, RADIUS);
        }

        RenderUtil.drawStringFormatted(finalName, left + 5f, top + 13f, -1, FONT_SIZE, false);
    }

    public static boolean renderVanillaNameTags() {
        return !INSTANCE.isEnabled();
    }
}