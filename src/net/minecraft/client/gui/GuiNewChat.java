package net.minecraft.client.gui;

import com.google.common.collect.Lists;
import dev.elysia.client.nvg.NanoVGQueue;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.client.Animation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MathHelper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 聊天栏渲染 —— 使用 GL 版 RenderUtil（原版 FontRenderer）重写，无 NanoVG。
 *
 * <ul>
 *   <li>字体：原版 {@code Minecraft#fontRendererObj}（与游戏内其它文字一致，中文走原版 unicode 字库）；</li>
 *   <li>折行：{@link #wrapComponent} 按原版字体宽度计算（中文按字、英文按空格）；</li>
 *   <li>样式：颜色 / 粗体 / 下划线 / 删除线，阴影、淡出、滑入动画与滚动条；</li>
 *   <li>交互：每行仍拆成带样式的文本块，悬停提示 / 点击事件照常工作。</li>
 * </ul>
 */
public class GuiNewChat extends Gui
{
    private static final Logger logger = LogManager.getLogger();

    /** 聊天行高 / 字号（与原版 fontRendererObj.FONT_HEIGHT 一致，会被 chatScale 再缩放） */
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

        // 先算出这一帧每一行的淡出 / 淡入与透明度，再按结果用 RenderUtil 绘制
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
                visible.add(new RenderedLine(chatLine, i, alpha));
            }
        }

        final int drawnCount = drawn;
        final int scroll = this.scrollPos;
        final boolean scrolled = this.isScrolled;
        final float slideOffset = slide.get();

        if (!visible.isEmpty() || chatOpen)
        {
            NanoVGQueue.nvg(new Runnable()
            {
                @Override
                public void run()
                {
                    renderChat(chatScale, slideOffset, chatOpen,
                            visible, drawnCount, total, scroll, scrolled);
                }
            });
        }

        // 清理已经不在列表中的动画条目，避免 Map 无限增长
        if (this.lineAlpha.size() > 200)
        {
            this.lineAlpha.keySet().removeIf(line -> !this.field_146253_i.contains(line));
        }
    }

    /** 原版 16 色表（RGB）。 */
    private static final int[] CHAT_COLORS = {
            0x000000, 0x0000AA, 0x00AA00, 0x00AAAA,
            0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
            0x555555, 0x5555FF, 0x55FF55, 0x55FFFF,
            0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF
    };

    /**
     * 立即用 GL 画聊天（GL 版同步执行）：坐标变换复刻原版。
     *
     * <p>注意：{@code GuiIngame.renderGameOverlay} 调 {@code drawChat} 之前已经
     * {@code pushMatrix + translate(0, scaledHeight - 48)}，所以这里只需要再补
     * {@code translate(2, 20) + scale(chatScale)}；原 NanoVG 版因为坐标系与 GL 无关
     * 才需要自己再加 {@code scaledHeight - 48}，GL 版再加一次就会把整个聊天栏
     * 推到屏幕下方（约 2 倍屏高）看不见。
     */
    private void renderChat(float chatScale, float slideOffset, boolean chatOpen,
                            List<RenderedLine> visible, int drawn, int total, int scrollPos, boolean scrolled)
    {
        GlStateManager.pushMatrix();
        try
        {
            GlStateManager.translate(2f, 20f, 0f);
            GlStateManager.scale(chatScale, chatScale, 1f);
            GlStateManager.translate(0f, -12f * (1f - slideOffset), 0f);

            for (int i = 0; i < visible.size(); i++)
            {
                RenderedLine rl = visible.get(i);
                // 原版第 i 行文字顶部 = -i*9 - 8
                float topY = -rl.row * LINE_HEIGHT - 8f;
                drawChatLine(rl.line.getChatComponent(), 0f, topY, rl.alpha);
            }

            // 滚动条：仅在已滚动时显示一条细指示条（位置计算同原版）
            if (chatOpen && scrolled && total > 0)
            {
                int fullHeight = total * FONT_HEIGHT + total;
                int visibleHeight = drawn * FONT_HEIGHT + drawn;
                if (fullHeight != visibleHeight && fullHeight > 0)
                {
                    float scrollOffset = (float) (scrollPos * visibleHeight) / (float) total;
                    float thumbHeight = (float) (visibleHeight * visibleHeight) / (float) fullHeight;
                    RenderUtil.drawRect(-3f, -scrollOffset - thumbHeight, 2f, thumbHeight, 0xAACC3333);
                    RenderUtil.drawRect(-1f, -scrollOffset - thumbHeight, 1f, thumbHeight, 0xAACCCCCC);
                }
            }
        }
        finally
        {
            GlStateManager.popMatrix();
        }
    }

    /** 画一整行：按文本块依次绘制，带同色系阴影、粗体、下划线 / 删除线。 */
    private static void drawChatLine(IChatComponent component, float x, float topY, int alpha)
    {
        List<IChatComponent> parts = component.getSiblings();
        if (parts == null || parts.isEmpty())
        {
            return;
        }

        float cursor = x;
        boolean rainbow = isRainbowLine(component);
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
            FontRenderer fr = Minecraft.getMinecraft().fontRendererObj;

            int rgb = CHAT_COLORS[colorIdx];
            int textColor = (alpha << 24) | rgb;

            // 原版字体：粗体用 §l 走原版伪粗体，阴影用原版自带 +1,+1 阴影（坐标 1:1，行高即 FONT_HEIGHT）
            String shown = bold ? "\u00a7l" + text : text;
            float width = 0f;
            if (fr != null && (alpha & 0xFF) >= 4)
            {
                if (rainbow)
                {
                    // rainbowSoft 逐字符流动渐变（原 Elysia GuiNewChat 特性）
                    float tx = cursor;
                    for (int ci = 0; ci < text.length(); ci++)
                    {
                        String ch = String.valueOf(text.charAt(ci));
                        int cr = (alpha << 24) | (RenderUtil.rainbow((int) (tx * 24f), 0.35f, 0.85f) & 0xFFFFFF);
                        GlStateManager.pushMatrix();
                        GlStateManager.translate(tx, topY, 0f);
                        fr.drawString(ch, 0f, 0f, cr, true);
                        GlStateManager.popMatrix();
                        tx += fr.getStringWidth(ch);
                    }
                    GlStateManager.color(1f, 1f, 1f, 1f);
                    GlStateManager.disableAlpha();
                    width = fr.getStringWidth(text);
                }
                else
                {
                    GlStateManager.pushMatrix();
                    GlStateManager.translate(cursor, topY, 0f);
                    fr.drawString(shown, 0f, 0f, textColor, true);
                    GlStateManager.popMatrix();
                    GlStateManager.color(1f, 1f, 1f, 1f);
                    GlStateManager.disableAlpha();
                    width = fr.getStringWidth(shown);
                }
            }
            if (style != null && style.getUnderlined())
            {
                RenderUtil.drawRect(cursor, topY + LINE_HEIGHT - 1f, width, 0.8f, textColor);
            }
            if (style != null && style.getStrikethrough())
            {
                RenderUtil.drawRect(cursor, topY + LINE_HEIGHT * 0.5f, width, 0.8f, textColor);
            }
            cursor += width;
        }
    }

    /** 需要 rainbowSoft 渐变着色的聊天行：[Dev] 前缀 / Elysia |  官方消息。 */
    private static boolean isRainbowLine(IChatComponent component)
    {
        if (component == null)
        {
            return false;
        }
        String plain = component.getUnformattedText();
        return plain != null && (plain.startsWith("[Dev] ") || plain.startsWith("Elysia | "));
    }

    /** 用原版字体测量宽度（§ 代码跳过、中文走原版 unicode 字库，和实际绘制 1:1 一致）。 */
    private static float measure(String text)
    {
        if (text == null || text.isEmpty())
        {
            return 0f;
        }
        FontRenderer fr = Minecraft.getMinecraft().fontRendererObj;
        return fr == null ? 0f : fr.getStringWidth(text);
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

        RenderedLine(ChatLine line, int row, int alpha)
        {
            this.line = line;
            this.row = row;
            this.alpha = alpha;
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

        int i = MathHelper.floor_float((float) this.getChatWidth() / this.getChatScale());
        // 用当前字体的真实宽度折行（替换原版基于 MC 位图字体的 GuiUtilRenderComponents）
        List<IChatComponent> list = this.wrapComponent(p_146237_1_, i);
        boolean flag = this.getChatOpen();

        for (IChatComponent ichatcomponent : list)
        {
            if (flag && this.scrollPos > 0)
            {
                this.isScrolled = true;
                this.scroll(1);
            }

            this.field_146253_i.add(0, new ChatLine(p_146237_3_, ichatcomponent, p_146237_2_));
        }

        while (this.field_146253_i.size() > 100)
        {
            this.field_146253_i.remove(this.field_146253_i.size() - 1);
        }

        if (!p_146237_4_)
        {
            this.chatLines.add(0, new ChatLine(p_146237_3_, p_146237_1_, p_146237_2_));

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
