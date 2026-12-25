package net.minecraft.client.gui;

import com.google.common.collect.Lists;
import cc.polyfrost.oneconfig.ColorCodes;
import dev.elysia.client.nvg.NanoVGQueue;
import cc.polyfrost.oneconfig.renderer.font.Font;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.client.Animation;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MathHelper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.nanovg.NVGColor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import static org.lwjgl.nanovg.NanoVG.*;

/**
 * 聊天栏渲染 —— 用客户端当前的 NanoVG 字体（{@link Fonts#MONO}）重写。
 *
 * <p>原版用 {@code mc.fontRendererObj}（MC 位图字体）逐行绘制聊天；这里整体换成 NanoVG：
 * <ul>
 *   <li>字体：JetBrains Mono，缺中文字形时由 {@code FontHelperImpl} 注册的
 *       {@link Fonts#CJK}（Noto Sans SC）自动回退，所以中英文混排都能显示；</li>
 *   <li>折行：{@link #wrapComponent} 用 NanoVG 的真实字形宽度计算（支持中文按字折行、
 *       英文按空格折行），不再依赖 {@code GuiUtilRenderComponents} 的 MC 字体宽度；</li>
 *   <li>样式：完整解析 {@code §} 颜色 / 粗体 / 下划线 / 删除线代码，并保留原版的
 *       阴影、淡出、滑入动画与滚动条；</li>
 *   <li>交互：每行仍拆成带样式的文本块，悬停提示 / 点击事件（链接、复制等）照常工作。</li>
 * </ul>
 */
public class GuiNewChat extends Gui
{
    private static final Logger logger = LogManager.getLogger();

    /** 聊天正文字体（客户端当前的等宽字体；中文走自动回退） */
    private static final Font CHAT_FONT = Fonts.MONO;
    /** 聊天空间内的字号 / 行高（会被 chatScale 再缩放） */
    private static final float FONT_SIZE = 9f;
    private static final float LINE_HEIGHT = 9f;
    /** 逻辑行高（和原版 fontRendererObj.FONT_HEIGHT 一致，用于滚动 / 点击命中计算） */
    private static final int FONT_HEIGHT = 9;

    private static final Map<Character, EnumChatFormatting> FORMATTING_BY_CODE = new HashMap<>();

    static
    {
        for (EnumChatFormatting f : EnumChatFormatting.values())
        {
            String s = f.toString(); // "§a" 形式
            if (s != null && s.length() >= 2)
            {
                FORMATTING_BY_CODE.put(Character.toLowerCase(s.charAt(1)), f);
            }
        }
    }

    private final Minecraft mc;
    private final List<String> sentMessages = Lists.<String>newArrayList();
    private final List<ChatLine> chatLines = Lists.<ChatLine>newArrayList();
    private final List<ChatLine> field_146253_i = Lists.<ChatLine>newArrayList();
    private int scrollPos;
    private boolean isScrolled;

    /** 每行独立的透明度动画，key 用 ChatLine 的 updatedCounter + hash 保证唯一 */
    private final Map<ChatLine, Animation> lineAlpha = new HashMap<>();

    /** 需要 rainbowSoft 渐变着色的聊天行（[Dev] 前缀 / §bElysia |  消息） */
    private final Map<ChatLine, Boolean> rainbowLines = new HashMap<>();

    /** 整体滑入动画（0 = 完全收起，1 = 完全展开） */
    private final Animation slide = new Animation(0f, 18f);

    public GuiNewChat(Minecraft mcIn)
    {
        this.mc = mcIn;
    }

    public void drawChat(int updateCounter)
    {
        if (this.mc.gameSettings.chatVisibility == EntityPlayer.EnumChatVisibility.HIDDEN)
        {
            return;
        }

        final int maxLines = this.getLineCount();
        final int total = this.field_146253_i.size();
        if (total <= 0)
        {
            return;
        }

        final boolean chatOpen = this.getChatOpen();
        final float opacity = this.mc.gameSettings.chatOpacity * 0.9F + 0.1F;
        final float chatScale = this.getChatScale();

        // 聊天打开时整体滑入；关闭时滑回 0
        slide.setTarget(chatOpen ? 1f : 0f);
        slide.update();

        // 先算出这一帧每一行的淡出 / 淡入与透明度，再交给 NanoVG 任务按结果绘制
        final List<RenderedLine> visible = new ArrayList<>();
        int drawn = 0;

        for (int i = 0; i + this.scrollPos < this.field_146253_i.size() && i < maxLines; ++i)
        {
            ChatLine chatLine = this.field_146253_i.get(i + this.scrollPos);
            if (chatLine == null)
            {
                continue;
            }

            int age = updateCounter - chatLine.getUpdatedCounter();
            if (age >= 200 && !chatOpen)
            {
                continue;
            }

            // 淡出：200 tick 内从 1 衰减到 0；聊天打开时保持 1
            double fade = (double) age / 200.0D;
            fade = 1.0D - fade;
            fade = fade * 10.0D;
            fade = MathHelper.clamp_double(fade, 0.0D, 1.0D);
            fade = fade * fade;
            int alpha = (int) (255.0D * fade);
            if (chatOpen)
            {
                alpha = 255;
            }

            // 每行动画：打开时淡入，关闭时淡出
            Animation anim = this.lineAlpha.get(chatLine);
            if (anim == null)
            {
                anim = new Animation(0f, 22f);
                this.lineAlpha.put(chatLine, anim);
            }
            anim.setTarget(chatOpen ? 1f : (age < 200 ? 1f : 0f));
            anim.update();
            alpha = (int) (alpha * anim.get());
            alpha = (int) ((float) alpha * opacity);

            ++drawn;
            if (alpha > 3)
            {
                boolean rainbow = Boolean.TRUE.equals(this.rainbowLines.get(chatLine));
                visible.add(new RenderedLine(chatLine, i, alpha, rainbow));
            }
        }

        final int drawnCount = drawn;
        final int scroll = this.scrollPos;
        final boolean scrolled = this.isScrolled;
        final int scaledHeight = new ScaledResolution(this.mc).getScaledHeight();
        final float slideOffset = slide.get();

        if (!visible.isEmpty() || chatOpen)
        {
            NanoVGQueue.nvg(new Runnable()
            {
                @Override
                public void run()
                {
                    renderChat(scaledHeight, chatScale, slideOffset, chatOpen,
                            visible, drawnCount, total, scroll, scrolled);
                }
            });
        }

        // 清理已经不在列表中的动画条目，避免 Map 无限增长
        if (this.lineAlpha.size() > 200)
        {
            this.lineAlpha.keySet().removeIf(line -> !this.field_146253_i.contains(line));
            this.rainbowLines.keySet().removeIf(line -> !this.field_146253_i.contains(line));
        }
    }

    /** 给聊天行前插特殊用户前缀：玩家名匹配时，在整行前插入带颜色的 [Dev]/[BestUser]/[Runaway]。 */
    private static IChatComponent applySpecialPrefix(IChatComponent line) {
        String plain = EnumChatFormatting.getTextWithoutFormattingCodes(line.getUnformattedText());
        if (plain == null || plain.isEmpty()) return line;

        // 常见聊天格式：<PlayerName> 消息 / PlayerName: 消息 / [Rank] PlayerName 消息
        String username = extractChatUsername(plain);
        if (username == null) return line;

        String prefix = specialPrefix(username);
        if (prefix == null) return line;

        ChatComponentText wrapped = new ChatComponentText("");
        ChatComponentText tag = new ChatComponentText(prefix);
        tag.setChatStyle(prefixStyle(username));
        wrapped.appendSibling(tag);
        wrapped.appendSibling(line);
        return wrapped;
    }

    /** 从整行纯文本里抽发送者名：兼容 <name> xxx / name: xxx / 名字后跟空格 三种常见格式。 */
    private static String extractChatUsername(String plain) {
        String trimmed = plain.trim();
        // <Name> 消息
        if (trimmed.startsWith("<")) {
            int end = trimmed.indexOf('>');
            if (end > 1) return trimmed.substring(1, end);
        }
        // Name: 消息 / Name 消息
        int colon = trimmed.indexOf(':');
        if (colon > 0) {
            String candidate = trimmed.substring(0, colon).trim();
            if (isLikelyName(candidate)) return candidate;
        }
        int space = trimmed.indexOf(' ');
        if (space > 0) {
            String candidate = trimmed.substring(0, space).trim();
            if (isLikelyName(candidate)) return candidate;
        }
        return null;
    }

    /** 只接受纯用户名字符（3~16 位字母数字下划线）。 */
    private static boolean isLikelyName(String s) {
        if (s == null || s.length() < 3 || s.length() > 16) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!(c == '_' || (c >= '0' && c <= '9')
                    || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z'))) {
                return false;
            }
        }
        return true;
    }

    /** 特殊用户对应的前缀文本；不是特殊用户返回 null。 */
    private static String specialPrefix(String name) {
        if ("ImNotElysia_".equalsIgnoreCase(name)) return "[Dev] ";
        if ("Rocket_l_1".equalsIgnoreCase(name))   return "[BestUser] ";
        if ("Lroz_".equalsIgnoreCase(name))        return "[Runaway] ";
        return null;
    }

    /** 前缀颜色（与原版 § 码一致）。 */
    private static ChatStyle prefixStyle(String name) {
        ChatStyle style = new ChatStyle();
        if ("ImNotElysia_".equalsIgnoreCase(name)) {
            style.setColor(EnumChatFormatting.LIGHT_PURPLE);
        } else if ("Rocket_l_1".equalsIgnoreCase(name)) {
            style.setColor(EnumChatFormatting.GOLD);
        } else if ("Lroz_".equalsIgnoreCase(name)) {
            style.setColor(EnumChatFormatting.AQUA);
        }
        return style;
    }

    /**
     * 判定聊天行是否需要 rainbowSoft 渐变：
     * <ul>
     *   <li>带 {@code [Dev] } 特殊前缀的行（{@code ImNotElysia_} 发的消息）；</li>
     *   <li>以 {@code §bElysia |  } 开头的客户端消息（{@link dev.elysia.client.util.player.ChatUtil#info}）。</li>
     * </ul>
     */
    private static boolean isRainbowLine(IChatComponent component)
    {
        if (component == null)
        {
            return false;
        }
        String raw = component.getUnformattedText();
        if (raw == null || raw.isEmpty())
        {
            return false;
        }
        if (raw.startsWith("[Dev] "))
        {
            return true;
        }
        return raw.length() > 11 && raw.charAt(0) == '\u00a7'
                && (raw.charAt(1) == 'b' || raw.charAt(1) == 'B')
                && raw.substring(2).startsWith("ELYSIA | ");
    }

    /**
     * 在当前 NanoVG 帧里画聊天：坐标变换复刻原版
     * {@code GuiIngame.translate(0, H - 48) + GuiNewChat.translate(2, 20) / scale(chatScale)}，
     * 这样所有行 / 点击命中的位置和原版保持一致。
     */
    private void renderChat(int scaledHeight, float chatScale, float slideOffset, boolean chatOpen,
                            List<RenderedLine> visible, int drawn, int total, int scrollPos, boolean scrolled)
    {
        long vg = NanoVGQueue.vg();
        NVGColor scratch = NVGColor.calloc();
        nvgSave(vg);
        try
        {
            nvgTranslate(vg, 2f, scaledHeight - 48f + 20f);
            nvgScale(vg, chatScale, chatScale);
            // 整体向上滑入：未打开时整体上移 12px（按缩放前单位）
            nvgTranslate(vg, 0f, -12f * (1f - slideOffset));

            nvgFontSize(vg, FONT_SIZE);
            nvgFontFace(vg, CHAT_FONT.getName());
            nvgTextAlign(vg, NVG_ALIGN_LEFT | NVG_ALIGN_MIDDLE);
            nvgFontBlur(vg, 0f);

            for (int i = 0; i < visible.size(); i++)
            {
                RenderedLine rl = visible.get(i);
                // 原版第 i 行文字顶部 = -i*9 - 8，这里取该 9px 行格的垂直中线
                float centerY = -rl.row * LINE_HEIGHT - 8f + LINE_HEIGHT / 2f;
                drawChatLine(vg, rl.line.getChatComponent(), 0f, centerY, rl.alpha, rl.rainbow, scratch);
            }

            // 滚动条：仅在已滚动时显示一条细指示条（位置计算同原版）
            if (chatOpen && scrolled && total > 0)
            {
                int fullHeight = total * FONT_HEIGHT + total;
                int visibleHeight = drawn * FONT_HEIGHT + drawn;
                if (fullHeight != visibleHeight && fullHeight > 0)
                {
                    int scrollOffset = scrollPos * visibleHeight / total;
                    int thumbHeight = visibleHeight * visibleHeight / fullHeight;
                    nvgTranslate(vg, -3f, 0f);
                    fillRect(vg, 0f, -scrollOffset - thumbHeight, 2f, thumbHeight, 0xAACC3333, scratch);
                    fillRect(vg, 2f, -scrollOffset - thumbHeight, 1f, thumbHeight, 0xAACCCCCC, scratch);
                }
            }
        }
        finally
        {
            nvgRestore(vg);
            scratch.free();
        }
    }

    /** 画一整行：按文本块依次绘制，带同色系阴影、下划线 / 删除线；rainbow 行走 rainbowSoft 流动渐变。 */
    private static void drawChatLine(long vg, IChatComponent component, float x, float centerY,
                                     int alpha, boolean rainbow, NVGColor scratch)
    {
        List<IChatComponent> parts = component.getSiblings();
        if (parts == null || parts.isEmpty())
        {
            return;
        }

        float cursor = x;
        for (int i = 0; i < parts.size(); i++)
        {
            IChatComponent part = parts.get(i);
            if (!(part instanceof ChatComponentText))
            {
                continue;
            }
            String text = ((ChatComponentText) part).getChatComponentText_TextValue();
            if (text == null || text.isEmpty())
            {
                continue;
            }

            ChatStyle style = part.getChatStyle();
            int colorIdx = colorIndex(style);
            boolean bold = style != null && style.getBold();
            String fontFace = bold ? Fonts.SPACE_GROTESK_BOLD.getName() : CHAT_FONT.getName();
            nvgFontFace(vg, fontFace);

            float width = measure(text);
            if (rainbow)
            {
                // 阴影：同色相 1/4 亮度，向右下偏移 1px
                fillRainbowText(vg, text, cursor + 1f, centerY + 1f, alpha, 0.25f, fontFace, scratch);
                fillRainbowText(vg, text, cursor, centerY, alpha, 1f, fontFace, scratch);
                int decoColor = (alpha << 24) | (RenderUtil.rainbow((int) (cursor * 24f), 0.35f, 0.85f) & 0xFFFFFF);
                if (style != null && style.getUnderlined())
                {
                    fillRect(vg, cursor, centerY + FONT_SIZE * 0.48f, width, 0.8f, decoColor, scratch);
                }
                if (style != null && style.getStrikethrough())
                {
                    fillRect(vg, cursor, centerY - 0.2f, width, 0.8f, decoColor, scratch);
                }
            }
            else
            {
                // 阴影：同色相 1/4 亮度（ColorCodes 16~31 即原版阴影色表），向右下偏移 1px
                fillText(vg, text, cursor + 1f, centerY + 1f,
                        (alpha << 24) | ColorCodes.colorCode[colorIdx + 16], scratch);
                // 正文
                int textColor = (alpha << 24) | ColorCodes.colorCode[colorIdx];
                fillText(vg, text, cursor, centerY, textColor, scratch);

                if (style != null && style.getUnderlined())
                {
                    fillRect(vg, cursor, centerY + FONT_SIZE * 0.48f, width, 0.8f, textColor, scratch);
                }
                if (style != null && style.getStrikethrough())
                {
                    fillRect(vg, cursor, centerY - 0.2f, width, 0.8f, textColor, scratch);
                }
            }
            cursor += width;
        }
    }

    /** 逐字符取 rainbowSoft（s=0.35, b=0.85）+ 时间流动，沿文字横向渐变。 */
    private static void fillRainbowText(long vg, String text, float x, float y,
                                        int alpha, float shade, String fontFace, NVGColor scratch)
    {
        if (text == null || text.isEmpty())
        {
            return;
        }
        float cx = x;
        for (int i = 0; i < text.length(); i++)
        {
            String ch = String.valueOf(text.charAt(i));
            int rgb = RenderUtil.rainbow((int) (cx * 24f), 0.35f, 0.85f);
            if (shade < 1f)
            {
                rgb = RenderUtil.darker(rgb, shade);
            }
            nvgFontFace(vg, fontFace);
            fillText(vg, ch, cx, y, (alpha << 24) | (rgb & 0xFFFFFF), scratch);
            cx += measure(ch);
        }
    }

    /** 设置填充色并画一段文字（NanoVG 当前字体 / 对齐已在外层设好）。 */
    private static void fillText(long vg, String text, float x, float y, int argb, NVGColor scratch)
    {
        nvgRGBA((byte) ((argb >> 16) & 0xFF), (byte) ((argb >> 8) & 0xFF),
                (byte) (argb & 0xFF), (byte) ((argb >>> 24) & 0xFF), scratch);
        nvgFillColor(vg, scratch);
        nvgText(vg, x, y, text);
    }

    private static void fillRect(long vg, float x, float y, float w, float h, int argb, NVGColor scratch)
    {
        if (w <= 0f || h <= 0f)
        {
            return;
        }
        nvgBeginPath(vg);
        nvgRect(vg, x, y, w, h);
        nvgRGBA((byte) ((argb >> 16) & 0xFF), (byte) ((argb >> 8) & 0xFF),
                (byte) (argb & 0xFF), (byte) ((argb >>> 24) & 0xFF), scratch);
        nvgFillColor(vg, scratch);
        nvgFill(vg);
    }

    /** 用聊天字体测量宽度（NanoVG 真实字形宽度，含中文回退字形）。 */
    private static float measure(String text)
    {
        if (text == null || text.isEmpty())
        {
            return 0f;
        }
        return RenderUtil.getStringWidth(text, FONT_SIZE, CHAT_FONT);
    }

    /** 取样式对应的 MC 颜色索引（0~15），没有则按白色（15）处理。 */
    private static int colorIndex(ChatStyle style)
    {
        if (style != null)
        {
            EnumChatFormatting color = style.getColor();
            if (color != null && color.isColor())
            {
                int idx = color.getColorIndex();
                if (idx >= 0 && idx <= 15)
                {
                    return idx;
                }
            }
        }
        return 15;
    }

    /**
     * 把聊天组件摊平成“纯文本 + 解析后的样式”片段：
     * 迭代器会按显示顺序给出整棵组件树（每项样式已合并父级），
     * 这里再把文本里内嵌的 § 颜色 / 格式代码解析成具体样式，换行变成换行标记。
     */
    private static List<ChatRun> flatten(IChatComponent component, boolean colors)
    {
        List<ChatRun> runs = new ArrayList<>();
        for (IChatComponent piece : component)
        {
            String raw = piece.getUnformattedTextForChat();
            if (raw == null || raw.isEmpty())
            {
                continue;
            }

            ChatStyle base = piece.getChatStyle().createDeepCopy();
            if (!colors)
            {
                // 关闭聊天颜色：忽略组件自带样式（和原版 func_178909_a 行为一致）
                base.setColor(null);
                base.setBold(Boolean.FALSE);
                base.setItalic(Boolean.FALSE);
                base.setUnderlined(Boolean.FALSE);
                base.setStrikethrough(Boolean.FALSE);
                base.setObfuscated(Boolean.FALSE);
            }

            ChatStyle current = base.createShallowCopy();
            StringBuilder buf = new StringBuilder();
            int i = 0;
            while (i < raw.length())
            {
                char c = raw.charAt(i);
                if (c == '\n')
                {
                    flushRun(runs, buf, current);
                    runs.add(new ChatRun("", null, true));
                    i++;
                    continue;
                }
                if (c == '\u00a7' && i + 1 < raw.length())
                {
                    EnumChatFormatting fmt = FORMATTING_BY_CODE.get(Character.toLowerCase(raw.charAt(i + 1)));
                    if (fmt != null)
                    {
                        flushRun(runs, buf, current);
                        if (colors)
                        {
                            applyFormat(current, fmt);
                        }
                        i += 2;
                        continue;
                    }
                }
                buf.append(c);
                i++;
            }
            flushRun(runs, buf, current);
        }
        return runs;
    }

    private static void flushRun(List<ChatRun> runs, StringBuilder buf, ChatStyle style)
    {
        if (buf.length() == 0)
        {
            return;
        }
        runs.add(new ChatRun(buf.toString(), style.createShallowCopy(), false));
        buf.setLength(0);
    }

    /** § 格式代码 -> 样式（颜色码会同时清除粗体/斜体等格式，和原版一致）。 */
    private static void applyFormat(ChatStyle style, EnumChatFormatting fmt)
    {
        if (fmt == EnumChatFormatting.RESET)
        {
            style.setColor(EnumChatFormatting.WHITE);
            clearFormatting(style);
        }
        else if (fmt.isColor())
        {
            style.setColor(fmt);
            clearFormatting(style);
        }
        else if (fmt == EnumChatFormatting.BOLD)
        {
            style.setBold(Boolean.TRUE);
        }
        else if (fmt == EnumChatFormatting.ITALIC)
        {
            style.setItalic(Boolean.TRUE);
        }
        else if (fmt == EnumChatFormatting.UNDERLINE)
        {
            style.setUnderlined(Boolean.TRUE);
        }
        else if (fmt == EnumChatFormatting.STRIKETHROUGH)
        {
            style.setStrikethrough(Boolean.TRUE);
        }
        else if (fmt == EnumChatFormatting.OBFUSCATED)
        {
            style.setObfuscated(Boolean.TRUE);
        }
    }

    private static void clearFormatting(ChatStyle style)
    {
        style.setBold(Boolean.FALSE);
        style.setItalic(Boolean.FALSE);
        style.setUnderlined(Boolean.FALSE);
        style.setStrikethrough(Boolean.FALSE);
        style.setObfuscated(Boolean.FALSE);
    }

    /**
     * 把组件按宽度折行，产出若干行；每行是“空根 ChatComponentText + 若干带样式的兄弟文本块”。
     * 这样 {@link #getChatComponent(int, int)} 仍然可以按块判断悬停 / 点击目标（链接、hover 文本不丢）。
     */
    private List<IChatComponent> wrapComponent(IChatComponent component, int maxWidth)
    {
        final boolean colors = this.mc.gameSettings.chatColours;
        List<ChatRun> runs = flatten(component, colors);
        LineAccumulator acc = new LineAccumulator();

        for (int r = 0; r < runs.size(); r++)
        {
            ChatRun run = runs.get(r);
            if (run.lineBreak)
            {
                acc.breakLine();
                continue;
            }

            String text = run.text;
            StringBuilder token = new StringBuilder();
            for (int i = 0; i < text.length(); i++)
            {
                char c = text.charAt(i);
                if (isCjk(c))
                {
                    // 中文（及全角标点）每个字都可以断行
                    if (token.length() > 0)
                    {
                        acc.appendToken(token.toString(), run.style, maxWidth);
                        token.setLength(0);
                    }
                    acc.appendToken(String.valueOf(c), run.style, maxWidth);
                }
                else
                {
                    token.append(c);
                    if (c == ' ')
                    {
                        // 英文按单词（空格）断行
                        acc.appendToken(token.toString(), run.style, maxWidth);
                        token.setLength(0);
                    }
                }
            }
            if (token.length() > 0)
            {
                acc.appendToken(token.toString(), run.style, maxWidth);
            }
        }

        acc.finish();
        return acc.lines;
    }

    private static boolean isCjk(char c)
    {
        return (c >= 0x4E00 && c <= 0x9FFF)     // CJK 统一汉字
                || (c >= 0x3400 && c <= 0x4DBF) // 扩展 A
                || (c >= 0xF900 && c <= 0xFAFF) // 兼容汉字
                || (c >= 0x3000 && c <= 0x303F) // CJK 标点
                || (c >= 0xFF00 && c <= 0xFFEF); // 全角字符
    }

    /** 折行累加器：逐 token 拼行，按宽度切行并合并同样式文本块。 */
    private static final class LineAccumulator
    {
        final List<IChatComponent> lines = new ArrayList<>();
        private final List<IChatComponent> chunks = new ArrayList<>();
        private ChatStyle pendingStyle;
        private final StringBuilder pendingText = new StringBuilder();
        private float width;

        void appendToken(String token, ChatStyle style, float maxWidth)
        {
            if (token.isEmpty())
            {
                return;
            }
            float tokenWidth = measure(token);
            if (width > 0f && width + tokenWidth > maxWidth)
            {
                breakLine();
            }
            if (width <= 0f && tokenWidth > maxWidth)
            {
                // 单个超长词（无空格 / 长 URL）：逐字符硬折行
                for (int i = 0; i < token.length(); i++)
                {
                    String ch = String.valueOf(token.charAt(i));
                    float chWidth = measure(ch);
                    if (width > 0f && width + chWidth > maxWidth)
                    {
                        breakLine();
                    }
                    addChunk(ch, style);
                    width += chWidth;
                }
                return;
            }
            addChunk(token, style);
            width += tokenWidth;
        }

        private void addChunk(String text, ChatStyle style)
        {
            if (pendingStyle != null && pendingStyle.equals(style))
            {
                pendingText.append(text);
                return;
            }
            flushPending();
            pendingStyle = style.createShallowCopy();
            pendingText.append(text);
        }

        private void flushPending()
        {
            if (pendingText.length() == 0)
            {
                return;
            }
            ChatComponentText chunk = new ChatComponentText(pendingText.toString());
            chunk.setChatStyle(pendingStyle);
            chunks.add(chunk);
            pendingText.setLength(0);
            pendingStyle = null;
        }

        /** 结束当前行（换行符或宽度溢出时调用） */
        void breakLine()
        {
            flushPending();
            ChatComponentText lineRoot = new ChatComponentText("");
            for (int i = 0; i < chunks.size(); i++)
            {
                lineRoot.appendSibling(chunks.get(i));
            }
            lines.add(lineRoot);
            chunks.clear();
            width = 0f;
        }

        /** 文本结束：收尾最后一行 */
        void finish()
        {
            if (width > 0f || pendingText.length() > 0 || !chunks.isEmpty() || lines.isEmpty())
            {
                breakLine();
            }
        }
    }

    private static final class ChatRun
    {
        final String text;
        final ChatStyle style;
        final boolean lineBreak;

        ChatRun(String text, ChatStyle style, boolean lineBreak)
        {
            this.text = text;
            this.style = style;
            this.lineBreak = lineBreak;
        }
    }

    private static final class RenderedLine
    {
        final ChatLine line;
        final int row;
        final int alpha;
        final boolean rainbow;

        RenderedLine(ChatLine line, int row, int alpha, boolean rainbow)
        {
            this.line = line;
            this.row = row;
            this.alpha = alpha;
            this.rainbow = rainbow;
        }
    }

    /**
     * Clears the chat.
     */
    public void clearChatMessages()
    {
        this.field_146253_i.clear();
        this.chatLines.clear();
        this.sentMessages.clear();
        this.lineAlpha.clear();
        this.rainbowLines.clear();
    }

    public void printChatMessage(IChatComponent p_146227_1_)
    {
        this.printChatMessageWithOptionalDeletion(p_146227_1_, 0);
    }

    /**
     * prints the ChatComponent to Chat. If the ID is not 0, deletes an existing Chat Line of that ID from the GUI
     */
    public void printChatMessageWithOptionalDeletion(IChatComponent p_146234_1_, int p_146234_2_)
    {
        this.setChatLine(p_146234_1_, p_146234_2_, this.mc.ingameGUI.getUpdateCounter(), false);
        logger.info("[CHAT] " + p_146234_1_.getUnformattedText());
    }

    private void setChatLine(IChatComponent p_146237_1_, int p_146237_2_, int p_146237_3_, boolean p_146237_4_)
    {
        if (p_146237_2_ != 0)
        {
            this.deleteChatLine(p_146237_2_);
        }

        // ★ 特殊用户前缀：整行前插 [Dev]/[BestUser]/[Runaway]
        IChatComponent withPrefix = applySpecialPrefix(p_146237_1_);
        boolean rainbow = isRainbowLine(withPrefix);

        int i = MathHelper.floor_float((float) this.getChatWidth() / this.getChatScale());
        List<IChatComponent> list = this.wrapComponent(withPrefix, i);
        boolean flag = this.getChatOpen();

        for (IChatComponent ichatcomponent : list)
        {
            if (flag && this.scrollPos > 0)
            {
                this.isScrolled = true;
                this.scroll(1);
            }

            ChatLine line = new ChatLine(p_146237_3_, ichatcomponent, p_146237_2_);
            this.field_146253_i.add(0, line);
            this.rainbowLines.put(line, rainbow);
        }

        while (this.field_146253_i.size() > 100)
        {
            this.field_146253_i.remove(this.field_146253_i.size() - 1);
        }

        if (!p_146237_4_)
        {
            // chatLines 存的是原始组件（供刷新重建），也走同一前缀
            this.chatLines.add(0, new ChatLine(p_146237_3_, withPrefix, p_146237_2_));

            while (this.chatLines.size() > 100)
            {
                this.chatLines.remove(this.chatLines.size() - 1);
            }
        }
    }

    public void refreshChat()
    {
        this.field_146253_i.clear();
        this.resetScroll();
        this.lineAlpha.clear();
        this.rainbowLines.clear();

        for (int i = this.chatLines.size() - 1; i >= 0; --i)
        {
            ChatLine chatline = this.chatLines.get(i);
            this.setChatLine(chatline.getChatComponent(), chatline.getChatLineID(), chatline.getUpdatedCounter(), true);
        }
    }

    public List<String> getSentMessages()
    {
        return this.sentMessages;
    }

    /**
     * Adds this string to the list of sent messages, for recall using the up/down arrow keys
     */
    public void addToSentMessages(String p_146239_1_)
    {
        if (this.sentMessages.isEmpty() || !((String) this.sentMessages.get(this.sentMessages.size() - 1)).equals(p_146239_1_))
        {
            this.sentMessages.add(p_146239_1_);
        }
    }

    /**
     * Resets the chat scroll (executed when the GUI is closed, among others)
     */
    public void resetScroll()
    {
        this.scrollPos = 0;
        this.isScrolled = false;
    }

    /**
     * Scrolls the chat by the given number of lines.
     */
    public void scroll(int p_146229_1_)
    {
        this.scrollPos += p_146229_1_;
        int i = this.field_146253_i.size();

        if (this.scrollPos > i - this.getLineCount())
        {
            this.scrollPos = i - this.getLineCount();
        }

        if (this.scrollPos <= 0)
        {
            this.scrollPos = 0;
            this.isScrolled = false;
        }
    }

    /**
     * Gets the chat component under the mouse（坐标换算与原版一致，宽度改按当前字体测量）
     */
    public IChatComponent getChatComponent(int p_146236_1_, int p_146236_2_)
    {
        if (!this.getChatOpen())
        {
            return null;
        }
        else
        {
            ScaledResolution scaledresolution = new ScaledResolution(this.mc);
            int i = scaledresolution.getScaleFactor();
            float f = this.getChatScale();
            int j = p_146236_1_ / i - 3;
            int k = p_146236_2_ / i - 27;
            j = MathHelper.floor_float((float) j / f);
            k = MathHelper.floor_float((float) k / f);

            if (j >= 0 && k >= 0)
            {
                int l = Math.min(this.getLineCount(), this.field_146253_i.size());

                if (j <= MathHelper.floor_float((float) this.getChatWidth() / f) && k < FONT_HEIGHT * l + l)
                {
                    int i1 = k / FONT_HEIGHT + this.scrollPos;

                    if (i1 >= 0 && i1 < this.field_146253_i.size())
                    {
                        ChatLine chatline = this.field_146253_i.get(i1);
                        float j1 = 0f;

                        for (IChatComponent ichatcomponent : chatline.getChatComponent().getSiblings())
                        {
                            if (ichatcomponent instanceof ChatComponentText)
                            {
                                j1 += measure(((ChatComponentText) ichatcomponent).getChatComponentText_TextValue());

                                if (j1 > (float) j)
                                {
                                    return ichatcomponent;
                                }
                            }
                        }
                    }

                    return null;
                }
                else
                {
                    return null;
                }
            }
            else
            {
                return null;
            }
        }
    }

    /**
     * Returns true if the chat GUI is open
     */
    public boolean getChatOpen()
    {
        return this.mc.currentScreen instanceof GuiChat;
    }

    /**
     * finds and deletes a Chat line by ID
     */
    public void deleteChatLine(int p_146242_1_)
    {
        Iterator<ChatLine> iterator = this.field_146253_i.iterator();

        while (iterator.hasNext())
        {
            ChatLine chatline = iterator.next();

            if (chatline.getChatLineID() == p_146242_1_)
            {
                iterator.remove();
            }
        }

        iterator = this.chatLines.iterator();

        while (iterator.hasNext())
        {
            ChatLine chatline1 = iterator.next();

            if (chatline1.getChatLineID() == p_146242_1_)
            {
                iterator.remove();
                break;
            }
        }
    }

    public int getChatWidth()
    {
        return calculateChatboxWidth(this.mc.gameSettings.chatWidth);
    }

    public int getChatHeight()
    {
        return calculateChatboxHeight(this.getChatOpen() ? this.mc.gameSettings.chatHeightFocused : this.mc.gameSettings.chatHeightUnfocused);
    }

    /**
     * Returns the chatscale from mc.gameSettings.chatScale
     */
    public float getChatScale()
    {
        return this.mc.gameSettings.chatScale;
    }

    public static int calculateChatboxWidth(float p_146233_0_)
    {
        int i = 320;
        int j = 40;
        return MathHelper.floor_float(p_146233_0_ * (float) (i - j) + (float) j);
    }

    public static int calculateChatboxHeight(float p_146243_0_)
    {
        int i = 180;
        int j = 20;
        return MathHelper.floor_float(p_146243_0_ * (float) (i - j) + (float) j);
    }

    public int getLineCount()
    {
        return this.getChatHeight() / 9;
    }
}
