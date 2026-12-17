package dev.elysia.client.music.util.data;

import dev.elysia.client.music.MusicManager;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * 网络图片下载（Aluminium 原版基于 URL.openStream，这里补上超时与重试，并且不再抛 NPE 打死线程）。
 */
public class HttpUtil {

    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Safari/537.36";

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(15000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", UA);
        return conn;
    }

    public static BufferedImage downloadImage(String imageUrl) {
        return downloadImage(imageUrl, 0);
    }

    public static void downloadImage(String imageURL, File file, boolean rewrite) throws IOException {
        if (file.exists() && !rewrite) return;
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try {
            HttpURLConnection conn = open(imageURL);
            conn.setRequestProperty("Referer", "https://music.163.com/");
            try (InputStream inputStream = conn.getInputStream()) {
                Files.copy(inputStream, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } finally {
                conn.disconnect();
            }
        } catch (IOException e) {
            MusicManager.LOGGER.warn("[Music] Failed to download image {}: {}", imageURL, e.toString());
        }
    }

    private static BufferedImage downloadImage(String imageUrl, int count) {
        if (imageUrl == null || imageUrl.isEmpty()) return blank();
        try {
            HttpURLConnection conn = open(imageUrl);
            conn.setRequestProperty("Referer", "https://music.163.com/");
            try (InputStream inputStream = conn.getInputStream()) {
                BufferedImage image = ImageIO.read(inputStream);
                if (image != null) return image;
            } finally {
                conn.disconnect();
            }
            if (count >= 3) return blank();
            Thread.sleep(200L);
            return downloadImage(imageUrl, count + 1);
        } catch (Throwable e) {
            if (count >= 3) {
                MusicManager.LOGGER.warn("[Music] Failed to download image {}: {}", imageUrl, e.toString());
                return blank();
            }
            try {
                Thread.sleep(200L);
            } catch (InterruptedException ignored) {
            }
            return downloadImage(imageUrl, count + 1);
        }
    }

    private static BufferedImage blank() {
        BufferedImage img = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0, 0, 0xFF2E2E2E);
        return img;
    }
}
