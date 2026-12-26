package dev.elysia.client.module.impl.render;

import dev.elysia.client.nvg.render.RenderUtil.ScreenPos;
import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.Render2DEvent;
import dev.elysia.client.event.events.RenderEntityEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.impl.combat.Target;
import dev.elysia.client.module.setting.Dropdown;
import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.nvg.render.RenderUtil;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumChatFormatting;

import java.awt.*;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class NameTag extends Module {
    public static final NameTag INSTANCE = new NameTag();

    private final Map<UUID, TagPos> screenPos = new HashMap<>();
    private static final long STALE_MS = 200L;

    private static final float FONT_SIZE = 14f;
    private static final float EXTRA_WIDTH = 60f;
    private static final float HEALTH_SIZE = 8f;
    private static final float BAR_HEIGHT = 3f;

    // ★ 模式切换：Southside（原版）/ Minimal（新极简）
    public final Dropdown mode = new Dropdown("Mode", "Southside", "Southside", "Minimal");

    // ---- Minimal 模式常量 ----
    private static final float M_PAD_X = 6f;
    private static final float M_PAD_Y = 4f;
    private static final float M_RADIUS = 4f;
    private static final float M_NAME_SIZE = 11f;
    private static final float M_HEALTH_SIZE = 8.5f;
    private static final float M_BAR_H = 2.5f;
    private static final float M_GAP = 3f;
    private static final int M_BG = 0xCC0C0C12;
    private static final int M_OUTLINE = 0x2AFFFFFF;

    protected NameTag() {
        super("NameTag", Category.RENDER);
        initialize();
    }

    // ============================================================
    //  渲染入口
    // ============================================================

    @Event
    public void onRenderEntity(RenderEntityEvent e) {
        if (!isEnabled()) return;
        Entity entity = e.getEntity();
        if (!(entity instanceof EntityLivingBase)) return;
        if (entity == mc.thePlayer) return;

        ScreenPos pos = RenderUtil.entityScreenPos(entity, e.getPartialTicks());
        if (pos != null) {
            screenPos.put(entity.getUniqueID(), new TagPos(pos, System.currentTimeMillis()));
        } else {
            screenPos.remove(entity.getUniqueID());
        }
    }

    @Event
    public void onRender2D(Render2DEvent e) {
        if (!isEnabled()) return;
        if (mc.theWorld == null || mc.thePlayer == null) return;
        if (mc.currentScreen != null && !(mc.currentScreen instanceof GuiChat)) return;

        Set<UUID> present = new HashSet<>();
        for (Entity entity : mc.theWorld.loadedEntityList) present.add(entity.getUniqueID());
        screenPos.keySet().removeIf(uuid -> !present.contains(uuid));

        long now = System.currentTimeMillis();
        float screenW = e.getSr().getScaledWidth();
        float screenH = e.getSr().getScaledHeight();

        for (Entity entity : mc.theWorld.loadedEntityList) {
            if (!(entity instanceof EntityLivingBase)) continue;
            if (entity == mc.thePlayer) continue;
            if (!Target.isTargetIgnoreTeam(entity)) continue;

            TagPos tag = screenPos.get(entity.getUniqueID());
            if (tag == null) continue;
            if (now - tag.time > STALE_MS) continue;
            ScreenPos pos = tag.pos;
            if (pos.x < -50f || pos.x > screenW + 50f
                    || pos.y < -50f || pos.y > screenH + 50f) continue;

            if ("minimal".equalsIgnoreCase(mode.getMode())) {
                drawMinimal((EntityLivingBase) entity, pos.x, pos.y);
            } else {
                drawSouthside((EntityLivingBase) entity, pos.x, pos.y);
            }
        }
    }

    private static final class TagPos {
        final ScreenPos pos;
        final long time;
        TagPos(ScreenPos pos, long time) {
            this.pos = pos;
            this.time = time;
        }
    }

    // ============================================================
    //  原模式 Southside
    // ============================================================

    private void drawSouthside(EntityLivingBase entity, float screenX, float screenY) {
        String rawName = entity.getName();
        String name = entity.getDisplayName().getFormattedText();

        if (entity instanceof EntityPlayer
                && !Target.isTarget(entity) && Target.isTargetIgnoreTeam(entity)) {
            name = EnumChatFormatting.GREEN + "[Team] " + EnumChatFormatting.RESET + name;
        }

        String prefix = specialPrefix(rawName);
        if (prefix != null) {
            name = prefix + EnumChatFormatting.RESET + name;
        }

        String finalName = name;
        float width = RenderUtil.getStringWidth(finalName, FONT_SIZE, Fonts.MONO);
        float fontHeight = RenderUtil.getTextHeight(FONT_SIZE, Fonts.MONO);

        float half = (width + EXTRA_WIDTH) / 2f;
        float left = screenX - half;
        float right = screenX + half;
        float top = screenY + fontHeight - 60f;
        float bottom = screenY - 10f;

        float rate = clamp01(entity.getHealth() / entity.getMaxHealth());

        float barTop = bottom - BAR_HEIGHT;
        RenderUtil.drawRect(left, top, right - left, barTop - top,
                new Color(20, 20, 20, 130).getRGB());

        float barWidth = right - left;
        RenderUtil.drawRect(left, barTop, barWidth, BAR_HEIGHT, 0x66000000);

        RenderUtil.drawString("Health " + String.valueOf(entity.getHealth()), left, top,
                new Color(255, 255, 255).getRGB());

        float filled = barWidth * rate;
        if (filled > 0f) {
            RenderUtil.drawRect(left, barTop, filled, BAR_HEIGHT, 0xFFFFFFFF);
        }

        RenderUtil.drawStringFormatted(finalName, left + 5f, top + 13f, -1, FONT_SIZE, false);
    }

    // ============================================================
    //  新模式 Minimal（极简）
    // ============================================================

    /**
     * Minimal 布局：
     *  - 单块半透明圆角卡片；
     *  - 可选称号标签（有才画）；
     *  - 玩家名 + 血量数值；
     *  - 底部细血量条。
     */
    private void drawMinimal(EntityLivingBase entity, float screenX, float screenY) {
        String rawName = entity.getName();
        String title = specialTitle(entity, rawName);
        String name = rawName;

        float health = entity.getHealth();
        float maxHealth = entity.getMaxHealth();
        float rate = maxHealth > 0f ? clamp01(health / maxHealth) : 0f;
        String healthText = formatHealth(health);

        // 宽度测量
        float titleW = title == null ? 0f
                : RenderUtil.getStringWidth(title, M_HEALTH_SIZE, RenderUtil.FONT_SEMIBOLD) + 8f;
        float nameW = RenderUtil.getStringWidth(name, M_NAME_SIZE, RenderUtil.FONT_SEMIBOLD);
        float healthW = RenderUtil.getStringWidth(healthText, M_HEALTH_SIZE, RenderUtil.FONT_REGULAR);

        // 行宽 = 称号 + 间距 + 名字 + 间距 + 血量
        float rowW = nameW + M_GAP + healthW;
        if (title != null) rowW += titleW + M_GAP;

        // 卡片宽高
        float cardW = Math.max(rowW + M_PAD_X * 2f, 60f);
        float contentH = RenderUtil.getTextHeight(M_NAME_SIZE, RenderUtil.FONT_SEMIBOLD);
        float cardH = M_PAD_Y * 2f + contentH + 3f + M_BAR_H;

        // 定位：以投影点 screenX 居中，放在屏幕投影点上方
        float x = screenX - cardW / 2f;
        float y = screenY - cardH - 8f;

        // 底卡 + 描边
        RenderUtil.drawRoundedRect(x, y, cardW, cardH, M_RADIUS, M_BG);
        RenderUtil.drawRoundedOutline(x, y, cardW, cardH, M_RADIUS, 1f, 0, M_OUTLINE);

        // 第一行内容
        float cursorX = x + M_PAD_X;
        float rowY = y + M_PAD_Y;

        if (title != null) {
            int titleColor = specialColor(rawName);
            RenderUtil.drawStringVCentered(title, cursorX, rowY + contentH / 2f,
                    titleColor, M_HEALTH_SIZE, RenderUtil.FONT_SEMIBOLD);
            cursorX += titleW + M_GAP;
        }

        RenderUtil.drawStringVCentered(name, cursorX, rowY + contentH / 2f,
                0xFFFFFFFF, M_NAME_SIZE, RenderUtil.FONT_SEMIBOLD);

        // 血量文字靠右
        float healthX = x + cardW - M_PAD_X - healthW;
        RenderUtil.drawStringVCentered(healthText, healthX, rowY + contentH / 2f,
                healthBarColor(rate), M_HEALTH_SIZE, RenderUtil.FONT_REGULAR);

        // 底部血量条
        float barX = x + M_PAD_X;
        float barY = y + cardH - M_PAD_Y - M_BAR_H;
        float barW = cardW - M_PAD_X * 2f;
        RenderUtil.drawRoundedRect(barX, barY, barW, M_BAR_H, M_BAR_H / 2f, 0x33FFFFFF);
        float fillW = barW * rate;
        if (fillW > 0.5f) {
            RenderUtil.drawRoundedRect(barX, barY, fillW, M_BAR_H, M_BAR_H / 2f, healthBarColor(rate));
        }
    }

    // ============================================================
    //  工具
    // ============================================================

    private static String formatHealth(float h) {
        if (Math.abs(h - Math.round(h)) < 0.05f) return String.valueOf(Math.round(h));
        return String.format(java.util.Locale.ROOT, "%.1f", h);
    }

    private static int healthBarColor(float rate) {
        if (rate >= 0.75f) return 0xFF55FF55;
        if (rate >= 0.50f) return 0xFFB0E057;
        if (rate >= 0.25f) return 0xFFFFD54F;
        if (rate >= 0.10f) return 0xFFFF9E3D;
        return 0xFFFF5555;
    }

    private static String specialTitle(EntityLivingBase entity, String rawName) {
        if ("ImNotElysia_".equals(rawName)) return "Dev";
        if ("Rocket_l_1".equals(rawName)) return "BestUser";
        if ("Lroz_".equals(rawName)) return "Runaway";
        if (entity instanceof EntityPlayer
                && !Target.isTarget(entity) && Target.isTargetIgnoreTeam(entity)) {
            return "Team";
        }
        return null;
    }

    private static int specialColor(String rawName) {
        if ("ImNotElysia_".equals(rawName)) return 0xFFFF7BFF;
        if ("Rocket_l_1".equals(rawName)) return 0xFFFFD54F;
        if ("Lroz_".equals(rawName)) return 0xFF9AD0FF;
        return 0xFF55FF55;
    }

    private static String specialPrefix(String rawName) {
        if ("ImNotElysia_".equals(rawName)) return EnumChatFormatting.LIGHT_PURPLE + "[Dev] ";
        if ("Rocket_l_1".equals(rawName)) return EnumChatFormatting.GOLD + "[BestUser] ";
        if ("Lroz_".equals(rawName)) return EnumChatFormatting.AQUA + "[Runaway] ";
        return null;
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : Math.min(v, 1f);
    }

    public static boolean renderVanillaNameTags() {
        return !INSTANCE.isEnabled();
    }
}