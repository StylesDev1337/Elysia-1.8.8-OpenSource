package dev.elysia.client.nvg.render.shader;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import org.lwjgl.opengl.GL20;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL20.*;

public class ShaderUtils {

    private static final Minecraft mc = Minecraft.getMinecraft();

    private final int programID;

    public ShaderUtils(String fragmentSource, String vertexSource) {
        int program = glCreateProgram();
        try {
            int frag = createShader(fragmentSource, GL_FRAGMENT_SHADER);
            int vert = createShader(vertexSource, GL_VERTEX_SHADER);
            glAttachShader(program, frag);
            glAttachShader(program, vert);
            glLinkProgram(program);

            if (glGetProgrami(program, GL_LINK_STATUS) == 0) {
                throw new IllegalStateException(
                        "Shader 链接失败 bye bro!: " + glGetProgramInfoLog(program, 4096));
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        this.programID = program;
    }

    public int getProgramID() {
        return programID;
    }

    public void init()   { glUseProgram(programID); }

    /**
     * 解绑。
     *
     * <p>以前是 {@code glUseProgram(0)} —— 在 Minecraft 1.8 里那是错的：
     * 原版渲染全程使用 ShaderGroup 的固定 program，粗暴置 0 会让之后所有
     * 原版顶点/纹理着色失效，表现就是「画面还在画但全黑、HUD 也一起消失」。
     * 现在改成还原调用前真正绑定的那个 program。
     */
    public void unload() { glUseProgram(previousProgram); }

    /** 记录当前绑定 program，供 {@link #unload()} 还原。 */
    public void rememberProgram() {
        previousProgram = glGetInteger(GL_CURRENT_PROGRAM);
    }

    private int previousProgram;

    /** uniform 名 → location 缓存；避免每次设值都拿字符串去驱动里查一遍。 */
    private final java.util.Map<String, Integer> uniformLocations = new java.util.HashMap<String, Integer>();

    public int getUniform(String name) {
        Integer cached = uniformLocations.get(name);
        if (cached != null) return cached;
        int loc = glGetUniformLocation(programID, name);
        uniformLocations.put(name, loc);
        return loc;
    }

    // 固定参数重载：优先于 varargs 绑定，省掉每次调用分配的 float[] 数组

    public void setUniformf(String name, float a) {
        glUniform1f(getUniform(name), a);
    }

    public void setUniformf(String name, float a, float b) {
        glUniform2f(getUniform(name), a, b);
    }

    public void setUniformf(String name, float a, float b, float c) {
        glUniform3f(getUniform(name), a, b, c);
    }

    public void setUniformf(String name, float a, float b, float c, float d) {
        glUniform4f(getUniform(name), a, b, c, d);
    }

    public void setUniformf(String name, float... args) {
        int loc = getUniform(name);
        switch (args.length) {
            case 1: glUniform1f(loc, args[0]); break;
            case 2: glUniform2f(loc, args[0], args[1]); break;
            case 3: glUniform3f(loc, args[0], args[1], args[2]); break;
            case 4: glUniform4f(loc, args[0], args[1], args[2], args[3]); break;
        }
    }

    public void setUniformi(String name, int a) {
        glUniform1i(getUniform(name), a);
    }

    public void setUniformi(String name, int a, int b) {
        glUniform2i(getUniform(name), a, b);
    }

    public void setUniformi(String name, int... args) {
        int loc = getUniform(name);
        if (args.length > 1) glUniform2i(loc, args[0], args[1]);
        else glUniform1i(loc, args[0]);
    }

    // ---------- 静态工具 ----------

    /** 绘制一整个屏幕大小的四边形（NDC 覆盖） */
    public static void drawQuads() {
        ScaledResolution sr = new ScaledResolution(mc);
        float w = (float) sr.getScaledWidth_double();
        float h = (float) sr.getScaledHeight_double();
        drawQuads(0, 0, w, h);
    }

    /** 绘制指定区域的四边形 */
    public static void drawQuads(float x, float y, float width, float height) {
        glBegin(GL_QUADS);
        glTexCoord2f(0, 0); glVertex2f(x, y);
        glTexCoord2f(0, 1); glVertex2f(x, y + height);
        glTexCoord2f(1, 1); glVertex2f(x + width, y + height);
        glTexCoord2f(1, 0); glVertex2f(x + width, y);
        glEnd();
    }

    // ---------- 私有 ----------

    private static int createShader(String source, int type) {
        int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == 0) {
            System.err.println("Shader 编译失败: "
                    + glGetShaderInfoLog(shader, 4096));
        }
        return shader;
    }

    public static String readStream(InputStream in) {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in))) {
            String line;
            while ((line = reader.readLine()) != null) sb.append(line).append('\n');
        } catch (Exception e) {
            e.printStackTrace();
        }
        return sb.toString();
    }
}
