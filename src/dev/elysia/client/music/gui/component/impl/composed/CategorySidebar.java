package dev.elysia.client.music.gui.component.impl.composed;

import dev.elysia.client.music.MusicManager;
import dev.elysia.client.music.gui.component.Component;
import dev.elysia.client.music.gui.component.impl.button.CategoryButton;
import dev.elysia.client.music.gui.page.Pages;
import dev.elysia.client.music.util.animation.Animation;
import dev.elysia.client.music.util.animation.Direction;
import dev.elysia.client.music.util.animation.composed.ColorAnimation;
import dev.elysia.client.music.util.animation.impl.DecelerateAnimation;
import dev.elysia.client.music.util.data.ResourceType;
import dev.elysia.client.music.util.data.ResourceUtil;
import dev.elysia.client.music.util.render.ColorUtil;
import dev.elysia.client.music.util.render.RenderUtil;
import dev.elysia.client.music.util.render.ShaderUtil;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;

public class CategorySidebar extends Component {
    private final List<CategoryButton> buttons = new ArrayList<>();
    private final Animation expandAnimation;
    private final ColorAnimation backgroundColor;

    public CategorySidebar() {
        buttons.add(new CategoryButton(ResourceUtil.getResource("home.png", ResourceType.ICON), "个性推荐", () -> MusicManager.INSTANCE.getScreen().changePage(Pages.recommendPage, false)));
        buttons.add(new CategoryButton(ResourceUtil.getResource("person.png", ResourceType.ICON), "专属定制", () -> MusicManager.INSTANCE.getScreen().changePage(Pages.customPage, false)));
        buttons.add(new CategoryButton(ResourceUtil.getResource("favorite_fill.png", ResourceType.ICON), "我喜欢的音乐", () -> MusicManager.INSTANCE.getScreen().changePage(Pages.likePage, false)));
        buttons.add(new CategoryButton(ResourceUtil.getResource("cloud.png", ResourceType.ICON), "我的音乐云盘", () -> MusicManager.INSTANCE.getScreen().changePage(Pages.cloudPage, false)));
        buttons.add(new CategoryButton(ResourceUtil.getResource("person.png", ResourceType.ICON), "个人主页", () -> MusicManager.INSTANCE.getScreen().changePage(Pages.userPage, false)));
        expandAnimation = new DecelerateAnimation(200, 1.0d, Direction.BACKWARDS);
        backgroundColor = new ColorAnimation(ColorUtil.TRANSPARENT_COLOR, ColorUtil.TRANSPARENT_COLOR, 200);
    }

    @Override
    public void update(float x, float y, float width, float height, int mouseX, int mouseY) {
        super.update(x, y, width, height, mouseX, mouseY);
        this.width = width + 60 * expandAnimation.getOutput().floatValue();
        this.hovering = RenderUtil.hovering(mouseX, mouseY, x, y, this.width, height);
        float buttonY = y + 10f;
        for (CategoryButton button : buttons) {
            button.update(x + 10f, buttonY, this.width - 20f, 20f, mouseX, mouseY);
            buttonY += 23f;
        }
    }

    @Override
    public void render() {
        if (hovering) {
            buttons.forEach(CategoryButton::expand);
            if (expandAnimation.getDirection().backwards()) {
                expandAnimation.changeDirection();
                backgroundColor.change(ColorUtil.applyOpacity(new Color(20, 20, 20), 0.5f));
            }
            ShaderUtil.drawBlurVaryingRound(x, y, width, height, 0f, 5f, 5f, 0f, backgroundColor.getOutput());
        } else {
            if (expandAnimation.getDirection().forwards()) {
                expandAnimation.changeDirection();
                buttons.forEach(CategoryButton::fold);
                backgroundColor.change(ColorUtil.TRANSPARENT_COLOR);
            }
            ShaderUtil.drawVaryingRound(x, y, width, height, 0f, 5f, 5f, 0f, backgroundColor.getOutput());
        }
        buttons.forEach(CategoryButton::render);
    }

    @Override
    public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        if (hovering) {
            buttons.forEach(it -> it.mouseClicked(mouseX, mouseY, mouseButton));
        }
    }
}
