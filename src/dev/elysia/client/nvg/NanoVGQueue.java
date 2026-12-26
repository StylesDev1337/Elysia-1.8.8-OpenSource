package dev.elysia.client.nvg;

/**
 * NanoVG 渲染队列 —— 手机版（GLES / LWJGL2）下不再有 NanoVG 帧，
 * 所有任务改为「立即执行」以保持调用方代码不变。
 *
 * <p>原来 gl / nvg / glAfter 三个队列区分的是「NanoVG 帧前 / 帧内 / 帧后」的绘制时机；
 * 现在统一走原版 GL 立即模式，谁先调用谁先画，所以直接 run。
 */
public final class NanoVGQueue {

    private NanoVGQueue() {}

    /** 无 NanoVG 上下文：恒返回 0（调用方不应再依赖该值）。 */
    public static long vg() {
        return 0L;
    }

    /** 立即执行一个裸 GL 任务。 */
    public static void gl(Runnable task) {
        if (task != null) {
            try {
                task.run();
            } catch (Throwable t) {
                System.err.println("[Elysia] NanoVGQueue.gl task failed:");
                t.printStackTrace();
            }
        }
    }

    /** 立即执行一个原本排给 NanoVG 的任务。 */
    public static void nvg(Runnable task) {
        if (task != null) {
            try {
                task.run();
            } catch (Throwable t) {
                System.err.println("[Elysia] NanoVGQueue.nvg task failed:");
                t.printStackTrace();
            }
        }
    }

    /** 立即执行一个帧末 GL 任务。 */
    public static void glAfter(Runnable task) {
        if (task != null) {
            try {
                task.run();
            } catch (Throwable t) {
                System.err.println("[Elysia] NanoVGQueue.glAfter task failed:");
                t.printStackTrace();
            }
        }
    }

    /** 无队列可刷：保留空实现以兼容各渲染入口的调用。 */
    public static void flush() {
    }

    public static void clear() {
    }
}
