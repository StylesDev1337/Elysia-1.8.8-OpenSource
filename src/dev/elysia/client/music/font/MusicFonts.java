package dev.elysia.client.music.font;

import cc.polyfrost.oneconfig.renderer.font.Fonts;
import cc.polyfrost.oneconfig.utils.IOUtils;
import org.lwjgl.nanovg.NanoVG;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 音乐播放器的字体注册表：按需把 {@code resources/client/music/font/*.ttf}
 * 注册进 Elysia 的 NanoVG 上下文，并给每个字体挂上中文回退字体。
 */
public final class MusicFonts {

    /** key = 字形名（如 "noto-bold"），value = NanoVG font id */
    private static final Map<String, Integer> IDS = new HashMap<>();
    private static final Set<String> FAILED = new HashSet<>();
    /** nvgCreateFontMem(freeData=0) 要求缓冲区一直存活到上下文销毁 */
    private static final List<ByteBuffer> BUFFERS = new ArrayList<>();

    private MusicFonts() {}

    private static ByteBuffer read(String resource) {
        try (InputStream in = MusicFonts.class.getResourceAsStream(resource)) {
            if (in == null) return null;
            byte[] bytes = org.apache.commons.io.IOUtils.toByteArray(in);
            ByteBuffer data = ByteBuffer.allocateDirect(bytes.length).order(java.nio.ByteOrder.nativeOrder());
            data.put(bytes);
            data.flip();
            return data;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 获取（必要时加载）字体 id；找不到字体时回退到 Elysia 自带的中文字体，找不到返回 -1。 */
    public static synchronized int id(long vg, String name) {
        if (name == null) return fallback(vg);
        Integer cached = IDS.get(name);
        if (cached != null) return cached;
        if (FAILED.contains(name)) return fallback(vg);

        // pingfang-bold → 先试 pingfang-bold.ttf，没有就退回 pingfang.ttf
        ByteBuffer data = read("/client/music/font/" + name + ".ttf");
        String face = "music-" + name;
        if (data == null && name.endsWith("-bold")) {
            String base = name.substring(0, name.length() - 5);
            data = read("/client/music/font/" + base + ".ttf");
        }
        if (data == null && !name.endsWith("-bold")) {
            // 没有单独的粗体文件时，粗体请求复用常规体
        }
        if (data == null) {
            FAILED.add(name);
            return fallback(vg);
        }
        BUFFERS.add(data);
        int created = NanoVG.nvgCreateFontMem(vg, face, data, 0);
        if (created == -1) {
            FAILED.add(name);
            return fallback(vg);
        }
        int cjk = fallback(vg);
        if (cjk != -1) {
            try {
                NanoVG.nvgAddFallbackFontId(vg, created, cjk);
            } catch (Throwable ignored) {
            }
        }
        IDS.put(name, created);
        return created;
    }

    private static int fallback(long vg) {
        int cjk = -1;
        try {
            cjk = NanoVG.nvgFindFont(vg, Fonts.CJK.getName());
            if (cjk == -1) {
                Fonts.SPACE_GROTESK_MEDIUM.toString();
                cjk = NanoVG.nvgFindFont(vg, Fonts.SPACE_GROTESK_MEDIUM.getName());
            }
        } catch (Throwable ignored) {
        }
        return cjk;
    }

    /** 字体文件不存在时也允许粗体名复用常规体文件（调用方在结束前检查）。 */
    public static boolean exists(long vg, String name) {
        return id(vg, name) != -1;
    }
}
