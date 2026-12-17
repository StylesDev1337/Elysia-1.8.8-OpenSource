package dev.elysia.client.music.gui.component.impl.composed;
import dev.elysia.client.music.MusicManager;

import dev.elysia.client.music.gui.MusicScreen;
import dev.elysia.client.music.gui.component.Component;
import dev.elysia.client.music.gui.component.impl.button.IconButton;
import dev.elysia.client.music.util.data.ResourceType;
import dev.elysia.client.music.util.data.ResourceUtil;

public class NavigationComponent extends Component {
    private final IconButton back;
    private final IconButton forward;

    public NavigationComponent() {
        back = new IconButton(ResourceUtil.getResource("arrow_left.png", ResourceType.ICON));
        forward = new IconButton(ResourceUtil.getResource("arrow_right.png", ResourceType.ICON));

        back.setAction(() -> {
            MusicScreen screen = MusicManager.INSTANCE.getScreen();
            if (screen.getCurrentPage().getParent() != null) {
                screen.changePage(screen.getCurrentPage().getParent(), true);
                back.setAvailable(screen.getCurrentPage().getParent() != null);
                forward.setAvailable(screen.getCurrentPage().getChild() != null);
            }
        });

        forward.setAction(() -> {
            MusicScreen screen = MusicManager.INSTANCE.getScreen();
            if (screen.getCurrentPage().getChild() != null) {
                screen.changePage(screen.getCurrentPage().getChild(), false);

                back.setAvailable(screen.getCurrentPage().getParent() != null);
                forward.setAvailable(screen.getCurrentPage().getChild() != null);
            }
        });
    }

    public void onChangePage() {
        MusicScreen screen = MusicManager.INSTANCE.getScreen();
        back.setAvailable(screen.getCurrentPage().getParent() != null);
        forward.setAvailable(screen.getCurrentPage().getChild() != null);
    }

    @Override
    public void update(float x, float y, float width, float height, int mouseX, int mouseY) {
        super.update(x, y, width, height, mouseX, mouseY);
        back.update(x, y, height, height, mouseX, mouseY);
        forward.update(x + width - height, y, height, height, mouseX, mouseY);
    }

    @Override
    public void render() {
        back.render();
        forward.render();
    }

    @Override
    public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        back.mouseClicked(mouseX, mouseY, mouseButton);
        forward.mouseClicked(mouseX, mouseY, mouseButton);
    }
}
