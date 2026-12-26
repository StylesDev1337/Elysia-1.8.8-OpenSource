package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;

public class BlockBBEvent extends CancellableEvent {
    private final BlockPos blockPos;
    private AxisAlignedBB axisAlignedBB;

    public BlockBBEvent(BlockPos blockPos, AxisAlignedBB axisAlignedBB) {
        this.blockPos = blockPos;
        this.axisAlignedBB = axisAlignedBB;
    }

    public BlockPos getBlockPos() {
        return blockPos;
    }

    public AxisAlignedBB getAxisAlignedBB() {
        return axisAlignedBB;
    }

    public void setAxisAlignedBB(AxisAlignedBB axisAlignedBB) {
        this.axisAlignedBB = axisAlignedBB;
    }

    @Override
    public boolean isCancellable() {
        return false;
    }
}
