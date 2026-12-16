package dev.elysia.client.nvg;

import dev.elysia.client.nvg.font.FontHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.nanovg.NanoVG;
import org.lwjgl.nanovg.NanoVGGL2;
import org.lwjgl.opengl.GL11;

import java.util.ArrayDeque;

/**
 * 每帧只开一个 NanoVG 帧的渲染队列。
 *
 * <p>NanoVG 的绘制必须发生在 nvgBeginFrame / nvgEndFrame 之间，如果每个
 * RenderUtil 调用都自己开一帧，一帧下来要开关几百次（还有对应的 GL 状态
 * 保存/恢复）。{@code NanoVGQueue} 把"开帧"推迟到每帧最后一次性处理：
 *
 * <pre>
 *   // 渲染阶段（事件 / drawScreen 里）
 *   RenderUtil.drawRect(...);          // 只是把任务排队，不开帧
 *   RenderUtil.drawRoundedRect(...);
 *
 *   // EntityRenderer.func_181560_a 结束时
 *   NanoVGQueue.flush();               // GL 任务先跑，然后开一个 nvg 帧画完所有任务
 * </pre>
 *
 * <p>队列分两类：
 * <ul>
 *   <li>{@link #nvg(Runnable)} —— NanoVG 帧内执行（矢量图元 / 文字 / SVG）；</li>
 *   <li>{@link #gl(Runnable)} —— nvg 帧之前执行（BlurRenderer 等裸 GL 管线，
 *       不能在 nvg 帧里跑）。入队顺序即执行顺序，所以 blur + 圆角面板的
 *       层次关系是正确的。</li>
 * </ul>
 */
public final class NanoVGQueue {

    private static long vg = -1;
    private static final ArrayDeque<Runnable> GL_TASKS = new ArrayDeque<>();
    private static final ArrayDeque<Runnable> NVG_TASKS = new ArrayDeque<>();
    /** nvg 帧结束之后执行的 GL 任务：用于把物品图标等 GL 图元画在 NanoVG 外壳之上。 */
    private static final ArrayDeque<Runnable> POST_GL_TASKS = new ArrayDeque<>();
    private static boolean flushing = false;

    private NanoVGQueue() {}

    /** NanoVG 上下文（懒创建，整个客户端共用一个）。 */
    public static long vg() {
        if (vg == -1) {
            // 兜底：保证首次触碰 LWJGL 3 之前 natives 已就位（ElysiaClient.init 里已调一次）
            Lwjgl3Natives.bootstrap();
            vg = NanoVGGL2.nvgCreate(NanoVGGL2.NVG_ANTIALIAS | NanoVGGL2.NVG_STENCIL_STROKES);
            if (vg == -1) {
                throw new RuntimeException("Failed to create NanoVG context");
            }
            // 把 OneConfig 的全部字体注册到这个上下文（RenderUtil 文字 / OneConfig GUI 都要用）
            FontHelper.INSTANCE.initialize(vg);
        }
        return vg;
    }

    /** 提交一个裸 GL 任务（nvg 帧开始前执行）。flush 期间调用则立即执行。 */
    public static void gl(Runnable task) {
        if (flushing) {
            task.run();
        } else {
            GL_TASKS.add(task);
        }
    }

    /** 提交一个 NanoVG 任务（nvg 帧内执行）。flush 期间调用则立即执行。 */
    public static void nvg(Runnable task) {
        if (flushing) {
            task.run();
        } else {
            NVG_TASKS.add(task);
        }
    }

    /**
     * 提交一个在 NanoVG 帧「之后」执行的裸 GL 任务。
     *
     * <p>用途：灵动岛外壳由 NanoVG 绘制，而箱子里的物品图标只能走 GL 固定管线
     * （{@code RenderItem}）。若用 {@link #gl(Runnable)} 提交，物品会画在外壳底下被
     * 遮住；本队列在 nvgEndFrame 之后执行，保证物品图标浮在外壳之上。
     */
    public static void glAfter(Runnable task) {
        if (flushing) {
            task.run();
        } else {
            POST_GL_TASKS.add(task);
        }
    }

    /**
     * 每帧调用一次（EntityRenderer.func_181560_a 末尾）：
     * 先按入队顺序跑完 GL 任务，再开一个 nvg 帧画完所有 NVG 任务。
     */
    public static void flush() {
        if (GL_TASKS.isEmpty() && NVG_TASKS.isEmpty() && POST_GL_TASKS.isEmpty()) return;

        flushing = true;
        try {
            Runnable glTask;
            while ((glTask = GL_TASKS.pollFirst()) != null) {
                glTask.run();
            }

            if (!NVG_TASKS.isEmpty()) {
                Minecraft mc = Minecraft.getMinecraft();
                ScaledResolution sr = new ScaledResolution(mc);

                GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
                GlStateManager.disableAlpha();

                NanoVG.nvgBeginFrame(vg(),
                        sr.getScaledWidth(), sr.getScaledHeight(), sr.getScaleFactor());

                Runnable nvgTask;
                while ((nvgTask = NVG_TASKS.pollFirst()) != null) {
                    nvgTask.run();
                }

                NanoVG.nvgEndFrame(vg);

                GlStateManager.enableAlpha();
                GL11.glPopAttrib();
            }

            // nvgEndFrame 之后：GL 固定管线的物品图标画在外壳之上（箱子岛屿面板）。
            // nvg 帧已经 popAttrib，这里恢复到 overlay 的干净状态后重建 2D 正交投影。
            if (!POST_GL_TASKS.isEmpty()) {
                Minecraft mc = Minecraft.getMinecraft();
                mc.entityRenderer.setupOverlayRendering();
                GlStateManager.pushMatrix();
                try {
                    Runnable postTask;
                    while ((postTask = POST_GL_TASKS.pollFirst()) != null) {
                        postTask.run();
                    }
                } finally {
                    GlStateManager.popMatrix();
                }
            }
        } catch (Throwable t) {
            System.err.println("[Hazel] NanoVGQueue.flush failed:");
            t.printStackTrace();
        } finally {
            flushing = false;
            GL_TASKS.clear();
            NVG_TASKS.clear();
            POST_GL_TASKS.clear();
        }
    }

    /** 丢弃所有未执行的任务（异常 / 关闭时兜底用）。 */
    public static void clear() {
        GL_TASKS.clear();
        NVG_TASKS.clear();
        POST_GL_TASKS.clear();
    }
}
