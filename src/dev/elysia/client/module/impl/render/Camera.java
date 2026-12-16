package dev.elysia.client.module.impl.render;

import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Switch;
import lombok.Getter;

public class Camera extends Module {

    public static final Camera INSTANCE = new Camera();

    @Getter
    public final Switch betterBobbing = new Switch("BetterBobbing", true);
    @Getter
    public final Switch noHurtShake = new Switch("NoHurtShake", true);

    protected Camera() {
        super("Camera", Category.RENDER);
        initialize();
    }
}
