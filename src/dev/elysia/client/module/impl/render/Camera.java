package dev.elysia.client.module.impl.render;

import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import lombok.Getter;

public class Camera extends Module {

    public static final Camera INSTANCE = new Camera();

    @Getter
    public final Switch betterBobbing = new Switch("BetterBobbing", true);
    @Getter
    public final Switch noHurtShake = new Switch("NoHurtShake", true);

    /** Motion Camera：第三人称视角相机位置平滑插值（移植自 Aluminium Camera）。 */
    @Getter
    public final Switch motion = new Switch("Motion Camera", true);
    @Getter
    public final Slider motionInterpolation = new Slider("Motion Interpolation", 0.1f, 0.01f, 0.7f, 0.01f);

    protected Camera() {
        super("Camera", Category.RENDER);
        initialize();
    }
}
