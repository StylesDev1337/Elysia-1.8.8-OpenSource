package dev.elysia.client.util.pathfinder;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Blocks;
import net.minecraft.util.BlockPos;

import java.util.ArrayList;

/**
 * 寻路入口（移植自 NightX-Reborn 的 pathfinder.MainPathFinder）：
 * 跑一次 {@link PathFinder} 后把连续的可直达节点合并成折线路径点。
 */
public class MainPathFinder {
    private final ArrayList<Vec3> path = new ArrayList<Vec3>();

    public MainPathFinder(Vec3 startVec3, Vec3 endVec3) {
        Vec3 startVec31 = startVec3.addVector(0.0, 0.0, 0.0).floor();
        Vec3 endVec31 = endVec3.addVector(0.0, 0.0, 0.0).floor();
    }

    public ArrayList<Vec3> getPath() {
        return this.path;
    }

    public static boolean isValid(int x, int y, int z, boolean checkGround) {
        if (Minecraft.getMinecraft() == null || Minecraft.getMinecraft().theWorld == null) return false;
        BlockPos block1 = new BlockPos(x, y, z);
        BlockPos block2 = new BlockPos(x, y + 1, z);
        BlockPos block3 = new BlockPos(x, y - 1, z);
        return !isNotPassable(block1) && !isNotPassable(block2)
                && (isNotPassable(block3) || !checkGround) && canWalkOn(block3);
    }

    private static boolean isNotPassable(BlockPos block) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.theWorld == null) return true;
        Block b = mc.theWorld.getBlockState(block).getBlock();
        return b.isOpaqueCube() || b instanceof net.minecraft.block.BlockSlab
                || b instanceof net.minecraft.block.BlockStairs || b instanceof net.minecraft.block.BlockCactus
                || b instanceof net.minecraft.block.BlockChest || b instanceof net.minecraft.block.BlockEnderChest
                || b instanceof net.minecraft.block.BlockSkull || b instanceof net.minecraft.block.BlockPane
                || b instanceof net.minecraft.block.BlockFence || b instanceof net.minecraft.block.BlockWall
                || b instanceof net.minecraft.block.BlockGlass || b instanceof net.minecraft.block.BlockPistonBase
                || b instanceof net.minecraft.block.BlockPistonExtension || b instanceof net.minecraft.block.BlockPistonMoving
                || b instanceof net.minecraft.block.BlockStainedGlass || b instanceof net.minecraft.block.BlockTrapDoor
                || b instanceof net.minecraft.block.BlockEndPortalFrame || b instanceof net.minecraft.block.BlockEndPortal
                || b instanceof net.minecraft.block.BlockBed || b instanceof net.minecraft.block.BlockWeb
                || b instanceof net.minecraft.block.BlockBarrier || b instanceof net.minecraft.block.BlockLadder
                || b instanceof net.minecraft.block.BlockCarpet;
    }

    private static boolean canWalkOn(BlockPos block) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.theWorld == null) return false;
        Block b = mc.theWorld.getBlockState(block).getBlock();
        return !(b instanceof net.minecraft.block.BlockFence) && !(b instanceof net.minecraft.block.BlockWall);
    }

    public static boolean canPassThrough(BlockPos pos) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.theWorld == null) return false;
        Block block = mc.theWorld.getBlockState(pos).getBlock();
        return block.getMaterial() == Material.air || block.getMaterial() == Material.plants
                || block.getMaterial() == Material.vine || block == Blocks.ladder || block == Blocks.water
                || block == Blocks.flowing_water || block == Blocks.fire || block == Blocks.portal;
    }

    public static ArrayList<Vec3> computePath(Vec3 topFrom, Vec3 to) {
        if (!canPassThrough(new BlockPos(topFrom.mc()))) {
            topFrom = topFrom.addVector(0.0, 1.0, 0.0);
        }
        PathFinder pathfinder = new PathFinder(topFrom, to);
        pathfinder.compute();
        int i = 0;
        Vec3 lastLoc = null;
        Vec3 lastDashLoc = null;
        ArrayList<Vec3> path = new ArrayList<Vec3>();
        ArrayList<Vec3> pathFinderPath = pathfinder.getPath();
        if (pathFinderPath.isEmpty()) return path;
        for (Vec3 pathElm : pathFinderPath) {
            if (i == 0 || i == pathFinderPath.size() - 1) {
                if (lastLoc != null) {
                    path.add(lastLoc.addVector(0.5, 0.0, 0.5));
                }
                path.add(pathElm.addVector(0.5, 0.0, 0.5));
                lastDashLoc = pathElm;
            } else {
                boolean canContinue = true;
                if (pathElm.squareDistanceTo(lastDashLoc) > 25.0) {
                    canContinue = false;
                } else {
                    double smallX = Math.min(lastDashLoc.getX(), pathElm.getX());
                    double smallY = Math.min(lastDashLoc.getY(), pathElm.getY());
                    double smallZ = Math.min(lastDashLoc.getZ(), pathElm.getZ());
                    double bigX = Math.max(lastDashLoc.getX(), pathElm.getX());
                    double bigY = Math.max(lastDashLoc.getY(), pathElm.getY());
                    double bigZ = Math.max(lastDashLoc.getZ(), pathElm.getZ());
                    int x = (int) smallX;
                    block1:
                    while ((double) x <= bigX) {
                        int y2 = (int) smallY;
                        while ((double) y2 <= bigY) {
                            int z = (int) smallZ;
                            while ((double) z <= bigZ) {
                                if (!isValid(x, y2, z, false)) {
                                    canContinue = false;
                                    break block1;
                                }
                                ++z;
                            }
                            ++y2;
                        }
                        ++x;
                    }
                }
                if (!canContinue) {
                    path.add(lastLoc.addVector(0.5, 0.0, 0.5));
                    lastDashLoc = lastLoc;
                }
            }
            lastLoc = pathElm;
            ++i;
        }
        // 折线太多说明地形绕，交给 TPAura 判定放弃，避免一次攻击刷几十个位置包
        return path.size() > 24 ? new ArrayList<Vec3>() : path;
    }
}
