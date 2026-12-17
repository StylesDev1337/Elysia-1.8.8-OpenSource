package dev.elysia.client.music.gui.component.impl.button;

import dev.elysia.client.music.gui.component.Component;
import dev.elysia.client.music.util.animation.Animation;
import dev.elysia.client.music.util.animation.Direction;
import dev.elysia.client.music.util.animation.impl.EaseOutCubic;
import dev.elysia.client.music.util.render.RenderUtil;
import net.minecraft.util.ResourceLocation;

import java.awt.Color;

public class IconButton extends Component {
    private final Animation scaleAnim = new EaseOutCubic(200, 0.05, Direction.BACKWARDS);
    protected ResourceLocation currentIcon;
    private Runnable action;
    private boolean available = true;

    public IconButton(ResourceLocation currentIcon, Runnable action) {
        this.currentIcon = currentIcon;
        this.action = action;
    }

    public IconButton(ResourceLocation currentIcon) {
        this.currentIcon = currentIcon;
    }

    public Runnable getAction() {
        return action;
    }

    public void setAction(Runnable action) {
        this.action = action;
    }

    public boolean isAvailable() {
        return available;
    }

    public void setAvailable(boolean available) {
        this.available = available;
    }

    @Override
    public void update(float x, float y, float width, float height, int mouseX, int mouseY) {
        super.update(x, y, width, height, mouseX, mouseY);
        if (hovering && available) {
            if (scaleAnim.getDirection().backwards())
                scaleAnim.changeDirection();
        } else {
            if (scaleAnim.getDirection().forwards())
                scaleAnim.changeDirection();
        }
    }

    @Override
    public void render() {
        RenderUtil.scaleStart(x + width / 2f, y + height / 2f, 1f + scaleAnim.getOutput().floatValue());
        RenderUtil.drawImage(currentIcon, x, y, width, height, available ? Color.WHITE : new Color(200, 200, 200, 200));
        RenderUtil.scaleEnd();
    }

    @Override
    public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        if (hovering && action != null) action.run();
    }
}
