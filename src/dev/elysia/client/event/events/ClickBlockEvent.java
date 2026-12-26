package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.BlockPos;

public class ClickBlockEvent extends CancellableEvent {
    private final BlockPos blockPos;
    private final EnumFacing enumFacing;

    public ClickBlockEvent(BlockPos blockPos, EnumFacing enumFacing) {
        this.blockPos = blockPos;
        this.enumFacing = enumFacing;
    }

    public BlockPos getBlockPos() {
        return blockPos;
    }

    public EnumFacing getEnumFacing() {
        return enumFacing;
    }

    @Override
    public boolean isCancellable() {
        return false;
    }
}
