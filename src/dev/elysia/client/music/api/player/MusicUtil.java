package dev.elysia.client.music.api.player;

import org.bytedeco.ffmpeg.global.avutil;
import org.bytedeco.javacv.FFmpegFrameGrabber;
import org.bytedeco.javacv.FFmpegFrameRecorder;
import org.bytedeco.javacv.Frame;

import java.io.File;
import java.io.IOException;

/**
 * 音频转码：用本来就打包在 librarins/ 里的 FFmpeg（javacv）把在线 mp3 / flac 解码成
 * 16bit PCM WAV，这样就能用 JDK 自带的 javax.sound.sampled.Clip 播放（无需 JavaFX / jflac）。
 */
public class MusicUtil {

    private static volatile boolean quiet = false;

    private static void quietLogs() {
        if (quiet) return;
        quiet = true;
        try {
            avutil.av_log_set_level(avutil.AV_LOG_QUIET);
        } catch (Throwable ignored) {
        }
    }

    /**
     * 把 url 对应的音频转码为 wav 文件（输出文件必须是 .wav 结尾的真实 WAV 容器）。
     * 失败时抛出异常，由调用方处理。
     */
    public static void convert(String url, File file) throws Exception {
        quietLogs();
        FFmpegFrameGrabber grabber = new FFmpegFrameGrabber(url);
        grabber.setOption("user_agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Safari/537.36");
        grabber.setOption("referer", "https://music.163.com/");
        grabber.setOption("timeout", "15000000");

        FFmpegFrameRecorder recorder = null;
        try {
            grabber.start();
            int channels = grabber.getAudioChannels();
            int sampleRate = grabber.getSampleRate();
            if (channels <= 0 || sampleRate <= 0) {
                throw new IOException("No audio stream in " + url);
            }
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            if (file.exists()) file.delete();

            recorder = new FFmpegFrameRecorder(file, channels);
            recorder.setSampleRate(sampleRate);
            recorder.setFormat("wav");
            recorder.start();

            Frame frame;
            while ((frame = grabber.grabSamples()) != null) {
                recorder.record(frame);
            }
            recorder.stop();
            recorder.release();
            recorder = null;
            grabber.stop();
        } finally {
            if (recorder != null) {
                try {
                    recorder.release();
                } catch (Throwable ignored) {
                }
            }
            try {
                grabber.release();
            } catch (Throwable ignored) {
            }
        }
    }
}
