package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;
import dev.elysia.client.event.EventState;
import net.minecraft.client.gui.ScaledResolution;

public class Bloom2DEvent extends CancellableEvent {
    private final EventState state;
    private final ScaledResolution sr;
    private final float partialTicks;

    public Bloom2DEvent(EventState state, ScaledResolution sr, float partialTicks) {
        this.state = state;
        this.sr = sr;
        this.partialTicks = partialTicks;
    }

    public EventState getState() {
        return state;
    }

    public ScaledResolution getSr() {
        return sr;
    }

    public float getPartialTicks() {
        return partialTicks;
    }

    @Override
    public boolean isCancellable() {
        return false;
    }
}
