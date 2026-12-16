package dev.elysia.client.nvg.render;

import dev.elysia.client.nvg.render.shader.ShaderUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL20;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

/**
 * 2D 模糊渲染器。
 *
 * <p>每次调用都在<b>调用位置现场</b>把屏幕那块区域拷进纹理 → 降采样 → 高斯模糊 →
 * 带圆角遮罩画回屏幕，然后把 GL 状态原样还原。
 *
 * <p>为什么不改用"帧首全屏快照"：帧首快照会把整帧缓冲拷走一次，
 * 一旦快照留下的 FBO / program / 纹理绑定没有 100% 干净地还原，
 * 主帧就会一直是黑的（进世界黑屏、HUD 也一起消失都来源于此）。
 * 现场拷贝只碰目标区域，任何失败都可以安全地熔断回退纯色。
 */
public final class BlurRenderer {

    private static final String VERT =
            "#version 120\n" +
                    "void main() {\n" +
                    "    gl_Position = gl_ModelViewProjectionMatrix * gl_Vertex;\n" +
                    "    gl_TexCoord[0] = gl_MultiTexCoord0;\n" +
                    "}\n";

    /** 5-tap 高斯近似（两方向共用）：dir 传方向向量，srcScale 处理降采样 UV。 */
    private static final String BLUR_FRAG =
            "#version 120\n" +
                    "uniform sampler2D tex;\n" +
                    "uniform vec2 dir;\n" +
                    "uniform vec2 srcScale;\n" +
                    "void main() {\n" +
                    "    vec2 uv = gl_TexCoord[0].st * srcScale;\n" +
                    "    vec4 sum = texture2D(tex, uv) * 0.2270270270;\n" +
                    "    sum += texture2D(tex, uv + dir * 1.3846153846) * 0.3162162162;\n" +
                    "    sum += texture2D(tex, uv - dir * 1.3846153846) * 0.3162162162;\n" +
                    "    sum += texture2D(tex, uv + dir * 3.2307692308) * 0.0702702703;\n" +
                    "    sum += texture2D(tex, uv - dir * 3.2307692308) * 0.0702702703;\n" +
                    "    gl_FragColor = sum;\n" +
                    "}\n";

    /** 圆角遮罩：只保留圆角矩形内部的模糊像素。 */
    private static final String MASK_FRAG =
            "#version 120\n" +
                    "uniform sampler2D tex;\n" +
                    "uniform vec2 rectSize;\n" +
                    "uniform float radius;\n" +
                    "uniform vec2 uvOffset;\n" +
                    "uniform vec2 uvScale;\n" +
                    "void main() {\n" +
                    "    vec2 uv = uvOffset + gl_TexCoord[0].st * uvScale;\n" +
                    "    vec2 p = gl_TexCoord[0].st * rectSize - rectSize * 0.5;\n" +
                    "    vec2 b = rectSize * 0.5 - radius - 1.0;\n" +
                    "    float d = length(max(abs(p) - b, 0.0)) - radius;\n" +
                    "    float mask = 1.0 - smoothstep(-1.0, 1.0, d);\n" +
                    "    gl_FragColor = vec4(texture2D(tex, uv).rgb, mask);\n" +
                    "}\n";

    private static ShaderUtils blurShader;
    private static ShaderUtils maskShader;
    private static boolean unavailable;

    /** 屏幕区域拷贝纹理（按整窗尺寸 8 对齐分配，只在 resize 时重建）。 */
    private static int sceneTex = -1;
    private static int sceneW;
    private static int sceneH;

    /** 降采样链：0 = 1/2 窗口，1 = 1/4（水平模糊输出），2 = 1/4（垂直模糊输出）。 */
    private static final int LEVELS = 3;
    private static final int[] fbo = new int[LEVELS];
    private static final int[] fboTex = new int[LEVELS];
    private static final int[] fboW = new int[LEVELS];
    private static final int[] fboH = new int[LEVELS];

    /** 探针：每个阶段最多打印 4 次 GL 错误。 */
    private static final Map<String, Integer> probeHits = new HashMap<>();

    /** 排空全部 GL 错误并返回是否有过错误。 */
    private static boolean probe(String stage) {
        boolean hit = false;
        int e;
        while ((e = GL11.glGetError()) != 0) {
            hit = true;
            int hits = probeHits.getOrDefault(stage, 0);
            if (hits >= 4) continue;
            probeHits.put(stage, hits + 1);
            System.out.println("[blur] " + stage + " -> GL error 0x" + Integer.toHexString(e));
        }
        return hit;
    }

    private BlurRenderer() {}

    // ============================================================
    //  渲染入口
    // ============================================================

    /**
     * 在 (x, y, w, h) 处绘制圆角模糊背景。
     *
     * @return 是否成功绘制（FBO / shader 不可用时返回 false，调用方回退纯色）
     */
    public static boolean isAvailable() {
        return !unavailable;
    }

    public static boolean render(float x, float y, float w, float h, float radius) {
        if (unavailable || w <= 0f || h <= 0f) return false;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.theWorld == null) return false;
        if (!OpenGlHelper.framebufferSupported || !OpenGlHelper.shadersSupported) {
            unavailable = true;
            return false;
        }

        int displayW = mc.displayWidth;
        int displayH = mc.displayHeight;
        if (displayW <= 0 || displayH <= 0) return false;

        // GUI 坐标 → 像素坐标（y 翻转）
        int scale = RenderUtil.getGuiScale();
        int sx = Math.round(x * scale);
        int sw = Math.max(1, Math.round(w * scale));
        int sh = Math.max(1, Math.round(h * scale));
        int sy = displayH - Math.round((y + h) * scale);
        if (sx < 0) { sw += sx; sx = 0; }
        if (sy < 0) { sh += sy; sy = 0; }
        if (sx + sw > displayW) sw = displayW - sx;
        if (sy + sh > displayH) sh = displayH - sy;
        if (sw <= 0 || sh <= 0) return false;

        while (GL11.glGetError() != 0) { /* drain */ }

        boolean ok = true;
        boolean scissorOn = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean depthOn = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean blendOn = GL11.glIsEnabled(GL11.GL_BLEND);
        int prevFbo = GL11.glGetInteger(36006) /* GL_DRAW_FRAMEBUFFER_BINDING */;
        int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int prevMatrix = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
        probe("snapshot");
        if (scissorOn) GL11.glDisable(GL11.GL_SCISSOR_TEST);

        try {
            ensureTargets(Math.max(1, displayW / 2), Math.max(1, displayH / 2));
            if (probe("ensureTargets")) ok = false;
            ensureScene(displayW, displayH);
            if (probe("ensureScene")) ok = false;

            // ensure* 内部绑定过 FBO/纹理，切回调用方的帧缓冲再拷屏
            OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, prevFbo);
            if (probe("bind-prev-fbo")) ok = false;

            GlStateManager.enableTexture2D();
            GlStateManager.bindTexture(sceneTex);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, sx, sy, sw, sh);
            if (probe("copy")) ok = false;

            float uScale = sw / (float) sceneW;
            float vScale = sh / (float) sceneH;

            if (ok) {
                pass(0, sceneTex, 0f, 0f, uScale, vScale);
                if (probe("pass0")) ok = false;
            }
            if (ok) {
                pass(1, fboTex[0], 0f, 0f, 1f, 1f);
                if (probe("pass1")) ok = false;
            }
            if (ok) {
                pass(2, fboTex[1], 1f / fboW[1], 0f, 1f, 1f);
                if (probe("pass2")) ok = false;
            }
            if (ok) {
                pass(1, fboTex[2], 0f, 1f / fboH[1], 1f, 1f);
                if (probe("pass3")) ok = false;
            }
        } catch (Exception e) {
            e.printStackTrace();
            ok = false;
        } finally {
            try {
                GL20.glUseProgram(prevProgram);
                OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, prevFbo);
                GlStateManager.bindTexture(prevTex);
                GlStateManager.viewport(0, 0, displayW, displayH);
                float swG = displayW / (float) scale;
                float shG = displayH / (float) scale;
                GlStateManager.matrixMode(GL11.GL_PROJECTION);
                GlStateManager.loadIdentity();
                GlStateManager.ortho(0.0, swG, shG, 0.0, 1000.0, 3000.0);
                GlStateManager.matrixMode(GL11.GL_MODELVIEW);
                GlStateManager.loadIdentity();
                GlStateManager.translate(0f, 0f, -2000f);
                GlStateManager.matrixMode(prevMatrix);
                GlStateManager.color(1f, 1f, 1f, 1f);
                if (blendOn) GlStateManager.enableBlend(); else GlStateManager.disableBlend();
                if (depthOn) GlStateManager.enableDepth();
                if (scissorOn) GL11.glEnable(GL11.GL_SCISSOR_TEST);
                probe("restore");
            } catch (Exception e) {
                e.printStackTrace();
                unavailable = true;
                return false;
            }
        }

        if (!ok) {
            // 卷进黑块就不画了，回退纯色
            unavailable = true;
            return false;
        }

        // 带圆角遮罩画回屏幕（此时矩阵/视口已还原到 2D overlay 状态）
        try {
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
            GlStateManager.enableTexture2D();
            GlStateManager.bindTexture(fboTex[1]);
            GlStateManager.color(1f, 1f, 1f, 1f);
            if (maskShader == null) maskShader = new ShaderUtils(MASK_FRAG, VERT);
            maskShader.rememberProgram();
            maskShader.init();
            maskShader.setUniformi("tex", 0);
            maskShader.setUniformf("rectSize", w, h);
            maskShader.setUniformf("radius", radius);
            maskShader.setUniformf("uvOffset", 0f, 0f);
            maskShader.setUniformf("uvScale", 1f, 1f);
            probe("mask-init");
            GL11.glBegin(GL11.GL_QUADS);
            GL11.glTexCoord2f(0f, 1f); GL11.glVertex2f(x, y);
            GL11.glTexCoord2f(0f, 0f); GL11.glVertex2f(x, y + h);
            GL11.glTexCoord2f(1f, 0f); GL11.glVertex2f(x + w, y + h);
            GL11.glTexCoord2f(1f, 1f); GL11.glVertex2f(x + w, y);
            GL11.glEnd();
            probe("mask-draw");
        } catch (Exception e) {
            e.printStackTrace();
            unavailable = true;
            return false;
        } finally {
            try {
                GL20.glUseProgram(prevProgram);
                GlStateManager.bindTexture(prevTex);
                GlStateManager.color(1f, 1f, 1f, 1f);
                if (blendOn) GlStateManager.enableBlend(); else GlStateManager.disableBlend();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        return true;
    }

    // ============================================================
    //  内部：pass / 纹理分配
    // ============================================================

    /** 对 fboTex[idx] 画满屏，采样 srcTex，方向 dir * srcScale。 */
    private static void pass(int idx, int srcTex, float dirX, float dirY, float srcX, float srcY) {
        int w = fboW[idx];
        int h = fboH[idx];
        OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, fbo[idx]);
        GlStateManager.viewport(0, 0, w, h);
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.loadIdentity();
        GlStateManager.ortho(0.0, w, h, 0.0, -1.0, 1.0);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.loadIdentity();
        GlStateManager.disableBlend();
        GlStateManager.disableDepth();
        GlStateManager.enableTexture2D();
        GlStateManager.bindTexture(srcTex);

        if (blurShader == null) blurShader = new ShaderUtils(BLUR_FRAG, VERT);
        blurShader.rememberProgram();
        blurShader.init();
        blurShader.setUniformi("tex", 0);
        blurShader.setUniformf("dir", dirX, dirY);
        blurShader.setUniformf("srcScale", srcX, srcY);

        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0f, 1f); GL11.glVertex2f(0f, 0f);
        GL11.glTexCoord2f(0f, 0f); GL11.glVertex2f(0f, h);
        GL11.glTexCoord2f(1f, 0f); GL11.glVertex2f(w, h);
        GL11.glTexCoord2f(1f, 1f); GL11.glVertex2f(w, 0f);
        GL11.glEnd();
        blurShader.unload();
    }

    /** 屏幕区域拷贝纹理：按整窗尺寸 8 对齐分配，只在 resize 时重建。 */
    private static void ensureScene(int w, int h) {
        int allocW = Math.max(8, ((w + 7) / 8) * 8);
        int allocH = Math.max(8, ((h + 7) / 8) * 8);
        if (sceneTex != -1 && sceneW == allocW && sceneH == allocH) return;
        if (sceneTex == -1) sceneTex = GL11.glGenTextures();
        sceneW = allocW;
        sceneH = allocH;
        GlStateManager.bindTexture(sceneTex);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, sceneW, sceneH, 0,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
    }

    /** 三级降采样链，只在窗口尺寸变化时重建。 */
    private static void ensureTargets(int w, int h) {
        int quarterW = Math.max(1, w / 2);
        int quarterH = Math.max(1, h / 2);
        if (fbo[0] != 0 && fboW[0] == w && fboH[0] == h
                && fboW[1] == quarterW && fboH[1] == quarterH) {
            return;
        }
        createTarget(0, w, h);
        createTarget(1, quarterW, quarterH);
        createTarget(2, quarterW, quarterH);
    }

    private static void createTarget(int idx, int w, int h) {
        fboW[idx] = w;
        fboH[idx] = h;
        if (fbo[idx] != 0) OpenGlHelper.glDeleteFramebuffers(fbo[idx]);
        if (fboTex[idx] != 0) GL11.glDeleteTextures(fboTex[idx]);

        fboTex[idx] = GL11.glGenTextures();
        GlStateManager.bindTexture(fboTex[idx]);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, w, h, 0,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);

        fbo[idx] = OpenGlHelper.glGenFramebuffers();
        OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, fbo[idx]);
        OpenGlHelper.glFramebufferTexture2D(OpenGlHelper.GL_FRAMEBUFFER,
                OpenGlHelper.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, fboTex[idx], 0);
        if (OpenGlHelper.glCheckFramebufferStatus(OpenGlHelper.GL_FRAMEBUFFER)
                != OpenGlHelper.GL_FRAMEBUFFER_COMPLETE) {
            System.out.println("[blur] target " + idx + " (" + w + "x" + h + ") incomplete -> disabled");
            unavailable = true;
        }
    }
}
