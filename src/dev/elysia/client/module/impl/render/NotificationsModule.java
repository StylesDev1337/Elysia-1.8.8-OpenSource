package dev.elysia.client.module.impl.render;

import cc.polyfrost.oneconfig.config.core.OneColor;
import cc.polyfrost.oneconfig.config.options.impl.Color;
import dev.elysia.client.util.notification.NotificationManager;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.DefaultOpen;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import lombok.Getter;


/**
 * @author Z0ne
 * @date 2026/12/24
 */
@Getter
@DefaultOpen
public class NotificationsModule extends Module {
    public static final NotificationsModule INSTANCE = new NotificationsModule();

    private final Switch toggleSound = new Switch("PlaySound", false);
    private final Slider ms = new Slider("Stay Time", 0.1f, 10f, 2f);
    private final Switch rainbowProgress = new Switch("Rainbow Progress", false);
    private final Color progressFillColor = new Color("Progress Filled Color", new OneColor(255, 255, 255));
    private final Color progressBGColor = new Color("Progress Background Color", new OneColor(java.awt.Color.GRAY));

    protected NotificationsModule() {
        super("Notifications", Category.RENDER);
        initialize();
        syncToNotifications();
        // 开关/停留时间改动时同步到 Notifications 调用方
        registerToggleListener(state -> syncToNotifications());
        ms.onChange(v -> syncToNotifications());
    }

    /** 把模块状态写回自研 {@link NotificationManager} 的开关 / 时长覆盖。 */
    private void syncToNotifications() {
        NotificationManager.INSTANCE.enabled = isEnabled();
        float stay = ms.getValue(); // Stay Time（秒）；Slider 保证非 null
        NotificationManager.INSTANCE.durationOverride = stay > 0f ? stay * 1000f : 0f;
    }
}