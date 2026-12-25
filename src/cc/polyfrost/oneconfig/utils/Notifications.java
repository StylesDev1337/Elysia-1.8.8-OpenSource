/*
 * This file is part of OneConfig.
 * OneConfig - Next Generation Config Library for Minecraft: Java Edition
 * Copyright (C) 2021~2023 Polyfrost.
 *   <https://polyfrost.cc> <https://github.com/Polyfrost/>
 *
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 *   OneConfig is licensed under the terms of version 3 of the GNU Lesser
 * General Public License as published by the Free Software Foundation, AND
 * under the Additional Terms Applicable to OneConfig, as published by Polyfrost,
 * either version 1.0 of the Additional Terms, or (at your option) any later
 * version.
 *
 *   This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 *   You should have received a copy of the GNU Lesser General Public
 * License.  If not, see <https://www.gnu.org/licenses/>. You should
 * have also received a copy of the Additional Terms Applicable
 * to OneConfig, as published by Polyfrost. If not, see
 * <https://polyfrost.cc/legal/oneconfig/additional-terms>
 */

package cc.polyfrost.oneconfig.utils;

import cc.polyfrost.oneconfig.events.event.RenderEvent;
import cc.polyfrost.oneconfig.events.event.Stage;
import cc.polyfrost.oneconfig.events.event.TickEvent;
import cc.polyfrost.oneconfig.gui.OneConfigGui;
import cc.polyfrost.oneconfig.gui.animations.Animation;
import cc.polyfrost.oneconfig.gui.animations.DummyAnimation;
import cc.polyfrost.oneconfig.gui.animations.EaseInOutQuad;
import cc.polyfrost.oneconfig.internal.assets.SVGs;
import cc.polyfrost.oneconfig.internal.config.Preferences;
import cc.polyfrost.oneconfig.internal.utils.Notification;
import cc.polyfrost.oneconfig.internal.utils.NotificationStyle;
import cc.polyfrost.oneconfig.libs.universal.UMinecraft;
import me.kbrewster.eventbus.Subscribe;
import cc.polyfrost.oneconfig.libs.universal.UResolution;
import cc.polyfrost.oneconfig.platform.Platform;
import cc.polyfrost.oneconfig.renderer.NanoVGHelper;
import cc.polyfrost.oneconfig.renderer.asset.Icon;
import cc.polyfrost.oneconfig.utils.gui.GuiUtils;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;

public final class Notifications {
    public static final Notifications INSTANCE = new Notifications();
    // animation stores the bottom y of the notification
    private final LinkedHashMap<Notification, Animation> notifications = new LinkedHashMap<>();
    private final float DEFAULT_DURATION = 4000;

    /** Global kill switch for notifications (controlled by the Notification module). */
    public volatile boolean enabled = true;
    /** If &gt; 0, overrides the duration (in ms) of every notification (set by the Notification module). */
    public volatile float durationOverride = 0f;
    public volatile NotificationStyle style = NotificationStyle.DEFAULT;

    /**
     * Custom notification colors (ARGB). 0 means "use the default OneConfig palette".
     * Controlled by the client's Theme module.
     */
    public volatile int backgroundColor = 0;
    /** Progress bar fill color; the track is derived from it by darkening. */
    public volatile int progressBarColor = 0;
    /** Title and message text color. */
    public volatile int textColor = 0;

    private Notifications() {
    }

    /** Removes all notifications that are currently on screen. */
    public void clearAll() {
        notifications.clear();
    }

    /**
     * Sends a notification with a time-based progress bar that fills over the given
     * duration and then dismisses itself.
     *
     * @param title    The title of the notification
     * @param message  The message of the notification
     * @param duration How long the progress bar takes to fill, in ms
     */
    public void sendWithProgress(String title, String message, float duration) {
        sendWithProgress(title, message, null, duration);
    }

    /**
     * Sends a notification with a time-based progress bar that fills over the given
     * duration and then dismisses itself.
     *
     * @param title    The title of the notification
     * @param message  The message of the notification
     * @param icon     The icon of the notification, null for none
     * @param duration How long the progress bar takes to fill, in ms
     */
    public void sendWithProgress(String title, String message, @Nullable Icon icon, float duration) {
        sendWithProgress(title, message, icon, duration, null);
    }

    /**
     * Sends a notification with a time-based progress bar that fills over the given
     * duration and then dismisses itself.
     *
     * @param title    The title of the notification
     * @param message  The message of the notification
     * @param icon     The icon of the notification, null for none
     * @param duration How long the progress bar takes to fill, in ms
     * @param action   The action executed when the notification is pressed
     */
    public void sendWithProgress(String title, String message, @Nullable Icon icon, float duration, @Nullable Runnable action) {
        final float total = Math.max(1f, duration);
        final long start = System.currentTimeMillis();
        send(title, message, icon, total, () -> Math.min((System.currentTimeMillis() - start) / total, 1f), action);
    }

    /**
     * Send a notification to the user
     *
     * @param title       The title of the notification
     * @param message     The message of the notification
     * @param icon        The icon of the notification, null for none
     * @param duration    The duration the notification is on screen in ms
     * @param progressbar A callable that returns the progress from 0-1
     * @param action      The action executed when the notification is pressed
     */
    public void send(String title, String message, @Nullable Icon icon, float duration, @Nullable Callable<Float> progressbar, @Nullable Runnable action) {
        if (!enabled || !isModuleAllowed()) return;
        // don't override "infinite" durations (<= 0, e.g. the welcome notification)
        if (durationOverride > 0f && duration > 0f) duration = durationOverride;
        Notification notification = new Notification(title, message, icon, duration, progressbar, action);
        notifications.put(notification, new DummyAnimation(-1));
    }

    public void send(String title, String message, @Nullable Icon icon, Notification.Type type) {
        send(title, message, icon, type, DEFAULT_DURATION, null, null);
    }

    public void send(String title, String message, @Nullable Icon icon, Notification.Type type,
                     float duration, @Nullable Callable<Float> progressbar, @Nullable Runnable action) {
        if (!enabled || !isModuleAllowed()) return;
        if (durationOverride > 0f && duration > 0f) duration = durationOverride;
        Notification notification = new Notification(title, message, icon, type, duration, progressbar, action);
        notifications.put(notification, new DummyAnimation(-1));
    }

    /**
     * Notifications 模块关闭时，所有 send* 调用方静默跳过。
     * 模块尚未注册/初始化时视为允许，避免启动早期误杀欢迎通知。
     */
    private static boolean isModuleAllowed() {
        try {
            dev.elysia.client.module.impl.render.NotificationsModule mod =
                    dev.elysia.client.module.impl.render.NotificationsModule.INSTANCE;
            return mod == null || !mod.isInitialized() || mod.isEnabled();
        } catch (Throwable ignored) {
            return true;
        }
    }

    /**
     * Send a notification to the user
     *
     * @param title       The title of the notification
     * @param message     The message of the notification
     * @param duration    The duration the notification is on screen in ms
     * @param progressbar A callable that returns the progress from 0-1
     * @param action      The action executed when the notification is pressed
     */
    public void send(String title, String message, float duration, @Nullable Callable<Float> progressbar, @Nullable Runnable action) {
        send(title, message, null, duration, progressbar, action);
    }

    /**
     * Send a notification to the user
     *
     * @param title       The title of the notification
     * @param message     The message of the notification
     * @param icon        The icon of the notification, null for none
     * @param duration    The duration the notification is on screen in ms
     * @param progressbar A callable that returns the progress from 0-1
     */
    public void send(String title, String message, @Nullable Icon icon, float duration, @Nullable Callable<Float> progressbar) {
        send(title, message, icon, duration, progressbar, null);
    }

    /**
     * Send a notification to the user
     *
     * @param title    The title of the notification
     * @param message  The message of the notification
     * @param icon     The icon of the notification, null for none
     * @param duration The duration the notification is on screen in ms
     * @param action   The action executed when the notification is pressed
     */
    public void send(String title, String message, @Nullable Icon icon, float duration, @Nullable Runnable action) {
        send(title, message, icon, duration, null, action);
    }

    /**
     * Send a notification to the user
     *
     * @param title       The title of the notification
     * @param message     The message of the notification
     * @param duration    The duration the notification is on screen in ms
     * @param progressbar A callable that returns the progress from 0-1
     */
    public void send(String title, String message, float duration, @Nullable Callable<Float> progressbar) {
        send(title, message, duration, progressbar, null);
    }

    /**
     * Send a notification to the user
     *
     * @param title    The title of the notification
     * @param message  The message of the notification
     * @param duration The duration the notification is on screen in ms
     * @param action   The action executed when the notification is pressed
     */
    public void send(String title, String message, float duration, @Nullable Runnable action) {
        send(title, message, duration, null, action);
    }

    /**
     * Send a notification to the user
     *
     * @param title       The title of the notification
     * @param message     The message of the notification
     * @param icon        The icon of the notification, null for none
     * @param progressbar A callable that returns the progress from 0-1
     */
    public void send(String title, String message, @Nullable Icon icon, @Nullable Callable<Float> progressbar) {
        send(title, message, icon, DEFAULT_DURATION, progressbar);
    }

    /**
     * Send a notification to the user
     *
     * @param title   The title of the notification
     * @param message The message of the notification
     * @param icon    The icon of the notification, null for none
     * @param action  The action executed when the notification is pressed
     */
    public void send(String title, String message, @Nullable Icon icon, @Nullable Runnable action) {
        send(title, message, icon, DEFAULT_DURATION, action);
    }

    /**
     * Send a notification to the user
     *
     * @param title       The title of the notification
     * @param message     The message of the notification
     * @param progressbar A callable that returns the progress from 0-1
     */
    public void send(String title, String message, @Nullable Callable<Float> progressbar) {
        send(title, message, DEFAULT_DURATION, progressbar);
    }

    /**
     * Send a notification to the user
     *
     * @param title    The title of the notification
     * @param message  The message of the notification
     * @param icon     The icon of the notification, null for none
     * @param duration The duration the notification is on screen in ms
     */
    public void send(String title, String message, @Nullable Icon icon, float duration) {
        send(title, message, icon, duration, (Callable<Float>) null);
    }

    /**
     * Send a notification to the user
     *
     * @param title   The title of the notification
     * @param message The message of the notification
     * @param action  The action executed when the notification is pressed
     */
    public void send(String title, String message, @Nullable Runnable action) {
        send(title, message, DEFAULT_DURATION, action);
    }

    /**
     * Send a notification to the user
     *
     * @param title    The title of the notification
     * @param message  The message of the notification
     * @param duration The duration the notification is on screen in ms
     */
    public void send(String title, String message, float duration) {
        send(title, message, duration, (Callable<Float>) null);
    }

    /**
     * Send a notification to the user
     *
     * @param title   The title of the notification
     * @param message The message of the notification
     * @param icon    The icon of the notification, null for none
     */
    public void send(String title, String message, @Nullable Icon icon) {
        send(title, message, icon, (Callable<Float>) null);
    }

    /**
     * Send a notification to the user
     *
     * @param title   The title of the notification
     * @param message The message of the notification
     */
    public void send(String title, String message) {
        send(title, message, (Callable<Float>) null);
    }

    public void sendWarn(String title, String message, float ms) {
        sendWithProgress(title, message, new Icon(SVGs.NOTIFICATION_WARNING), ms);
    }

    public void sendSuccess(String title, String message, float ms) {
        sendWithProgress(title, message, new Icon(SVGs.NOTIFICATION_ENABLED), ms);
    }
    public void sendDisable(String title, String message, float ms) {
        sendWithProgress(title, message, new Icon(SVGs.NOTIFICATION_DISABLED), ms);
    }

    public void sendInfo(String title, String message, float ms) {
        sendWithProgress(title, message, new Icon(SVGs.NOTIFICATION_INFO), ms);
    }

    private float deltaTime = 0;

    @Subscribe
    private void onRenderEvent(RenderEvent event) {
        if (event.stage == Stage.START) {
            deltaTime += GuiUtils.getDeltaTime();
            return;
        }
        if (notifications.isEmpty()) {
            deltaTime = 0;
            return;
        }

        float scale = OneConfigGui.getNotificationScaleFactor();
        float desired = -16f;

        // ★ 预糊：在 setupAndDraw（nvg 帧）之前，用 BlurRenderer 画每条通知的圆角模糊
        //   此时不在 nvg 帧内，可以直接 GL；BlurRenderer 拍的是当前屏幕（通知还没画）
        if (dev.elysia.client.nvg.render.BlurRenderer.isAvailable()) {
            for (Map.Entry<Notification, Animation> entry : notifications.entrySet()) {
                Notification n = entry.getKey();
                float[] r = n.getBlurBounds(desired, scale, deltaTime);
                if (r != null) {
                    // BlurRenderer 要屏幕像素坐标（逻辑坐标 × scale）
                    dev.elysia.client.nvg.render.BlurRenderer.render(
                            r[0] * scale, r[1] * scale, r[2] * scale, r[3] * scale, 8f * scale);
                }
                desired -= r[3] + 16f;
            }
        }

        NanoVGHelper.INSTANCE.setupAndDraw((vg) -> {
            float desiredPosition = -16f;
            for (Map.Entry<Notification, Animation> entry : notifications.entrySet()) {
                Notification n = entry.getKey();

                if (style == NotificationStyle.NAVEN && !n.isLeaving()) {
                    boolean progressDone = false;
                    if (n.getProgressBar() != null) {
                        try {
                            Float v = n.getProgressBar().call();
                            progressDone = v != null && v >= 1f;
                        } catch (Exception ignored) {}
                    }
                    if (progressDone || n.isDurationExpired()) {
                        n.startLeaving();
                    }
                }

                if (entry.getValue().getEnd() == -1f)
                    entry.setValue(new DummyAnimation(desiredPosition));
                else if (desiredPosition != entry.getValue().getEnd())
                    entry.setValue(new EaseInOutQuad(250, entry.getValue().get(0), desiredPosition, false));

                float height = n.draw(vg, UResolution.getWindowHeight() / scale + entry.getValue().get(deltaTime),
                        scale, deltaTime);
                desiredPosition -= height + 16f;
            }
            notifications.entrySet().removeIf(entry -> entry.getKey().isFinished());
        });
        deltaTime = 0;
    }


    private Animation dummyAnimation;
    private static final Icon DEFAULT_ICON = new Icon(SVGs.ONECONFIG_HEAD_DARK);
    private static final File crashPatchSkyClientFile = new File("./OneConfig/CrashPatch/SKYCLIENT");
    private static final File oldCrashPatchSkyClientFile = new File("./W-OVERFLOW/CrashPatch/SKYCLIENT");

    @Subscribe
    private void onTickEvent(TickEvent event) {
        if (Preferences.firstLaunch.getValue()) {
            if (event.stage == Stage.START && !(Platform.getGuiPlatform().getCurrentScreen() instanceof OneConfigGui) && Platform.getServerPlatform().doesPlayerExist() && UMinecraft.getMinecraft().thePlayer.ticksExisted > 20) {
                Preferences.firstLaunch.setValue(false);
                Preferences.getInstance().save();
                dummyAnimation = new EaseInOutQuad(4000, 0, 1, false);
//                boolean isSkyClient = isSkyClient();
//                String message = isSkyClient ? "SkyClient now includes OneConfig, the next-gen config library for Minecraft. You can now simply press '" + Preferences.INSTANCE.oneConfigKeyBind.getValue().getDisplay() + "' to configure all your mods!" : "Press '" + Preferences.INSTANCE.oneConfigKeyBind.getValue().getDisplay() + "' to open OneConfig, the next-gen config library for Minecraft.";
                send("Welcome to Elysia Client!", "Press '" + Preferences.INSTANCE.oneConfigKeyBind.getValue().getDisplay() + "' to open the Click GUI.", new Icon(SVGs.NATURE), -1f, () -> {
                    if (Platform.getGuiPlatform().getCurrentScreen() instanceof OneConfigGui || Preferences.oneconfigOpened) {
                        Preferences.oneconfigOpened = true;
                        Preferences.getInstance().save();
                        return dummyAnimation.get(GuiUtils.getDeltaTime());
                    } else {
                        return 0f;
                    }
                }, () -> GuiUtils.displayScreen(OneConfigGui.create()));
            }
        }
    }

//    private boolean isSkyClient() {
//        if (crashPatchSkyClientFile.exists()) return true;
//        if (oldCrashPatchSkyClientFile.exists()) return true;
//        return false;
////        return Platform.getLoaderPlatform().getLoadedMods().stream().anyMatch(mod -> mod != null && StringUtils.contains(mod.id, "skyclient") || StringUtils.contains(mod.id, "skyblockclient") || StringUtils.equals(mod.id, "scc"));
//    }
}
