package dev.elysia.client.nvg;

import cc.polyfrost.oneconfig.renderer.font.FontHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.nanovg.NanoVG;
import org.lwjgl.nanovg.NanoVGGL2;
import org.lwjgl.opengl.GL11;

import java.util.ArrayDeque;

public final class NanoVGQueue {

    private static long vg = -1;
    private static final ArrayDeque<Runnable> GL_TASKS = new ArrayDeque<>();
    private static final ArrayDeque<Runnable> NVG_TASKS = new ArrayDeque<>();
    private static final ArrayDeque<Runnable> GL_AFTER_TASKS = new ArrayDeque<>();
    private static boolean flushing = false;

    private NanoVGQueue() {}

    public static long vg() {
        if (vg == -1) {
            Lwjgl3Natives.bootstrap();
            vg = NanoVGGL2.nvgCreate(NanoVGGL2.NVG_ANTIALIAS | NanoVGGL2.NVG_STENCIL_STROKES);
            if (vg == -1) {
                throw new RuntimeException("Failed to create NanoVG context");
            }
            FontHelper.INSTANCE.initialize(vg);
        }
        return vg;
    }

    /** 提交一个裸 GL 任务（nvg 帧开始前执行）。 */
    public static void gl(Runnable task) {
        if (flushing) {
            task.run();
        } else {
            GL_TASKS.add(task);
        }
    }

    /** 提交一个 NanoVG 任务（nvg 帧内执行）。 */
    public static void nvg(Runnable task) {
        if (flushing) {
            task.run();
        } else {
            NVG_TASKS.add(task);
        }
    }

    /** 提交一个裸 GL 任务（nvg 帧结束后执行）。用于需要盖在 NanoVG 之上的 GL 绘制。 */
    public static void glAfter(Runnable task) {
        GL_AFTER_TASKS.add(task);
    }

    public static void flush() {
        if (GL_TASKS.isEmpty() && NVG_TASKS.isEmpty() && GL_AFTER_TASKS.isEmpty()) return;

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
                // 单个任务抛异常不能跳过收尾：否则 glPopAttrib / nvgEndFrame 不执行，
                // GL 属性栈每帧多压一层 → 下一帧开始刷 GL 1283 Stack overflow。
                boolean frameBegun = false;
                try {
                    NanoVG.nvgBeginFrame(vg(),
                            sr.getScaledWidth(), sr.getScaledHeight(), sr.getScaleFactor());
                    frameBegun = true;

                    Runnable nvgTask;
                    while ((nvgTask = NVG_TASKS.pollFirst()) != null) {
                        nvgTask.run();
                    }
                } catch (Throwable t) {
                    System.err.println("[Elysia] NanoVGQueue: nvg task failed:");
                    t.printStackTrace();
                } finally {
                    if (frameBegun) {
                        try {
                            NanoVG.nvgEndFrame(vg);
                        } catch (Throwable t) {
                            t.printStackTrace();
                        }
                    }
                    GlStateManager.enableAlpha();
                    GL11.glPopAttrib();
                }
            }

            Runnable after;
            while ((after = GL_AFTER_TASKS.pollFirst()) != null) {
                after.run();
            }
        } catch (Throwable t) {
            System.err.println("[Elysia] NanoVGQueue.flush failed:");
            t.printStackTrace();
        } finally {
            flushing = false;
            GL_TASKS.clear();
            NVG_TASKS.clear();
            GL_AFTER_TASKS.clear();
        }
    }

    public static void clear() {
        GL_TASKS.clear();
        NVG_TASKS.clear();
        GL_AFTER_TASKS.clear();
    }
}