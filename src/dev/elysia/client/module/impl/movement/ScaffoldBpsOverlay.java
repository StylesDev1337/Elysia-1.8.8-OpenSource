package dev.elysia.client.module.impl.movement;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.Priority;
import dev.elysia.client.event.events.Render2DEvent;
import dev.elysia.client.module.impl.render.DynamicIsland;
import net.minecraft.client.Minecraft;

/**
 * Scaffold / TellyBridge 独立 BPS 面板的常驻渲染器。
 *
 * <p>{@link dev.elysia.client.module.Module} 禁用时会把自己从事件总线注销，
 * 所以收起动画不能交给模块自己的 {@code onRender2D} 驱动：否则 onDisable 之后
 * 面板会瞬间消失，没有收起过渡。本类在 ElysiaClient.init() 常驻注册，
 * 每帧推进 appearAnim，并在收起过程中继续把面板画完，同时冻结最后一帧数据
 * 避免数字 / 进度条在动画里突变。
 */
public final class ScaffoldBpsOverlay {

    public static final ScaffoldBpsOverlay INSTANCE = new ScaffoldBpsOverlay();

    private static final Minecraft mc = Minecraft.getMinecraft();

    /** 收起期间冻结的最后一帧显示数据。 */
    public static final class PanelData {
        public String countText = "0";
        public String bpsText = "0.0 BPS";
        public String remainText = "100% remaining";
        public float remaining = 1f;

        public void capture(String count, String bps, String remain, float remainValue) {
            this.countText = count;
            this.bpsText = bps;
            this.remainText = remain;
            this.remaining = remainValue;
        }
    }

    private ScaffoldBpsOverlay() {}

    @Event(Priority.HIGH)
    public void onRender2D(Render2DEvent e) {
        if (mc.thePlayer == null) return;

        boolean islandOn = DynamicIsland.INSTANCE.isEnabled();

        Scaffold scaffold = Scaffold.INSTANCE;
        boolean scaffoldActive = scaffold.isEnabled()
                && scaffold.blockCount.isEnabled()
                && !islandOn;
        scaffold.appearAnim.update(scaffoldActive ? 1f : 0f);
        if (scaffold.appearAnim.get() > 0.01f) {
            scaffold.drawStandaloneHud(e, !scaffoldActive);
        }

        TellyBridge telly = TellyBridge.INSTANCE;
        boolean tellyActive = telly.isEnabled()
                && telly.blockCount.getValue()
                && !islandOn;
        telly.appearAnim.update(tellyActive ? 1f : 0f);
        if (telly.appearAnim.get() > 0.01f) {
            telly.drawStandaloneHud(e, !tellyActive);
        }
    }
}
