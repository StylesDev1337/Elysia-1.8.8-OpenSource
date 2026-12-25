package dev.elysia.client.module.impl.render;

import dev.elysia.client.nvg.render.RenderUtil.ScreenPos;
import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.Render2DEvent;
import dev.elysia.client.event.events.RenderEntityEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.impl.combat.Target;
import dev.elysia.client.module.setting.Dropdown;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
import dev.elysia.client.nvg.render.RenderUtil;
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

    // ★ 模式切换：Southside（原版）/ Elysia（三栏圆角）
    public final Dropdown mode = new Dropdown("Mode", "Southside", "Southside", "Elysia");

    // ---- Elysia 模式常量 ----
    private static final float E_PAD = 4f;         // 栏内左右留白
    private static final float E_GAP = 3f;         // 栏与栏之间的间距
    private static final float E_HEIGHT = 16f;     // 栏高
    private static final float E_RADIUS = 4f;      // 圆角
    private static final float E_FONT = 10f;       // 栏内字号
    private static final float E_ROW_GAP = 3f;     // 三栏之间的行间距（这里三栏横排，纵向一个间距就够）
    private static final int E_BG = 0xCC101018;    // 栏底色（深色半透明）
    private static final int E_OUTLINE = 0x22FFFFFF;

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

            if ("elysia".equalsIgnoreCase(mode.getMode())) {
                drawElysia((EntityLivingBase) entity, pos.x, pos.y);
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

        RenderUtil.drawString(String.valueOf(entity.getHealth()), left, top,
                new Color(255, 255, 255).getRGB());

        float filled = barWidth * rate;
        if (filled > 0f) {
            RenderUtil.drawRect(left, barTop, filled, BAR_HEIGHT, 0xFFFFFFFF);
        }

        RenderUtil.drawStringFormatted(finalName, left + 5f, top + 13f, -1, FONT_SIZE, false);
    }

    // ============================================================
    //  新模式 Elysia：三栏独立圆角矩形
    // ============================================================

    /**
     * 三栏布局：
     *   [称号] [玩家名] [血量]
     *  - 称号栏：无特殊称号（Dev / BestUser / Runaway / Team）则**不画**，玩家名栏左移补齐；
     *  - 玩家名栏：始终画，宽度按名字实际宽度；
     *  - 血量栏：始终画，按血量百分比自动变色（绿→黄→红），宽度按血量文字宽度。
     *
     * 整行水平居中在屏幕 x（entity 投影点）上方；三栏底边对齐（顶部 y 统一）。
     */
    private void drawElysia(EntityLivingBase entity, float screenX, float screenY) {
        String rawName = entity.getName();

        // ---- 三栏内容 ----
        String title = specialTitle(entity, rawName);   // null 表示无称号栏
        String name = rawName;
        float health = entity.getHealth();
        float maxHealth = entity.getMaxHealth();
        float rate = maxHealth > 0f ? clamp01(health / maxHealth) : 0f;
        String healthText = formatHealth(health);

        // ---- 各栏宽度（文字宽 + 左右留白）----
        float titleW = title == null ? 0f
                : RenderUtil.getStringWidth(title, E_FONT, RenderUtil.FONT_SEMIBOLD) + E_PAD * 2f;
        float nameW = RenderUtil.getStringWidth(name, E_FONT, RenderUtil.FONT_REGULAR) + E_PAD * 2f;
        float healthW = RenderUtil.getStringWidth(healthText, E_FONT, RenderUtil.FONT_REGULAR) + E_PAD * 2f;

        // ---- 整行总宽 ----
        float totalW = nameW + healthW;
        if (title != null) totalW += titleW + E_GAP;
        totalW += E_GAP;    // 名字栏与血量栏间距

        // ---- 定位：整行水平居中在屏幕 x，垂直在投影点上方 ----
        float startX = screenX - totalW / 2f;
        float rowY = screenY - E_HEIGHT - 4f;   // 整体在屏幕投影点上方，留 4px

        // ---- 1) 称号栏（有才画）----
        float cursorX = startX;
        if (title != null) {
            int titleColor = specialColor(rawName);
            drawPill(cursorX, rowY, titleW, E_HEIGHT, E_RADIUS, E_BG, E_OUTLINE);
            drawCenteredText(title, cursorX, rowY, titleW, E_HEIGHT, titleColor);
            cursorX += titleW + E_GAP;
        }

        // ---- 2) 玩家名栏 ----
        drawPill(cursorX, rowY, nameW, E_HEIGHT, E_RADIUS, E_BG, E_OUTLINE);
        drawCenteredText(name, cursorX, rowY, nameW, E_HEIGHT, 0xFFFFFFFF);
        cursorX += nameW + E_GAP;

        // ---- 3) 血量栏（自动变色）----
        int healthColor = healthBarColor(rate);
        drawPill(cursorX, rowY, healthW, E_HEIGHT, E_RADIUS, E_BG, E_OUTLINE);
        drawCenteredText(healthText, cursorX, rowY, healthW, E_HEIGHT, healthColor);
    }

    /** 画一个圆角胶囊（底色 + 细描边）。 */
    private static void drawPill(float x, float y, float w, float h, float radius,
                                 int bg, int outline) {
        RenderUtil.drawRoundedRect(x, y, w, h, radius, bg);
        RenderUtil.drawRoundedOutline(x, y, w, h, radius, 1f, 0, outline);
    }

    /** 在胶囊内画居中文字。 */
    private static void drawCenteredText(String text, float x, float y,
                                         float boxW, float boxH, int color) {
        float tw = RenderUtil.getStringWidth(text, E_FONT, RenderUtil.FONT_REGULAR);
        float tx = x + (boxW - tw) / 2f;
        float cy = y + boxH / 2f;
        RenderUtil.drawStringVCentered(text, tx, cy, color, E_FONT, RenderUtil.FONT_REGULAR);
    }

    /** 血量格式化：整数或一位小数（如 20 / 19.5）。 */
    private static String formatHealth(float h) {
        if (Math.abs(h - Math.round(h)) < 0.05f) return String.valueOf(Math.round(h));
        return String.format(java.util.Locale.ROOT, "%.1f", h);
    }

    /** 血量颜色：绿 → 黄 → 红（按 rate 渐变）。 */
    private static int healthBarColor(float rate) {
        if (rate >= 0.75f) return 0xFF55FF55;
        if (rate >= 0.50f) return 0xFFB0E057;
        if (rate >= 0.25f) return 0xFFFFD54F;
        if (rate >= 0.10f) return 0xFFFF9E3D;
        return 0xFFFF5555;
    }

    /** 称号文本：无称号返回 null。 */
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

    /** 称号颜色。 */
    private static int specialColor(String rawName) {
        if ("ImNotElysia_".equals(rawName)) return 0xFFFF7BFF;   // 紫粉（Dev）
        if ("Rocket_l_1".equals(rawName)) return 0xFFFFD54F;     // 金（BestUser）
        if ("Lroz_".equals(rawName)) return 0xFF9AD0FF;          // 淡蓝（Runaway）
        return 0xFF55FF55;                                        // 绿（Team）
    }

    /** 原 Southside 模式的「带格式码前缀」文本。 */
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