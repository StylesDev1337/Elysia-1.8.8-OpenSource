package dev.elysia.client.util.pathfinder;

import net.minecraft.block.Block;
import net.minecraft.block.BlockBarrier;
import net.minecraft.block.BlockBed;
import net.minecraft.block.BlockCactus;
import net.minecraft.block.BlockCarpet;
import net.minecraft.block.BlockChest;
import net.minecraft.block.BlockEndPortal;
import net.minecraft.block.BlockEndPortalFrame;
import net.minecraft.block.BlockEnderChest;
import net.minecraft.block.BlockFence;
import net.minecraft.block.BlockGlass;
import net.minecraft.block.BlockLadder;
import net.minecraft.block.BlockPane;
import net.minecraft.block.BlockPistonBase;
import net.minecraft.block.BlockPistonExtension;
import net.minecraft.block.BlockPistonMoving;
import net.minecraft.block.BlockSkull;
import net.minecraft.block.BlockSlab;
import net.minecraft.block.BlockStainedGlass;
import net.minecraft.block.BlockStairs;
import net.minecraft.block.BlockTrapDoor;
import net.minecraft.block.BlockWall;
import net.minecraft.block.BlockWeb;
import net.minecraft.client.Minecraft;
import net.minecraft.util.BlockPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * 格点 A* 寻路（基于 NightX-Reborn 的 pathfinder.PathFinder 重写）。
 *
 * <p>修复了移植版把 {@code continue block0} 误写成 {@code break block0} 导致搜索第一轮就中止的问题，
 * 同时用标准 g/h 评估 + HashMap 去重取代原来的 O(n²) 线性扫描与恒为 0 的 cost。
 * 找不到路时 {@link #getPath()} 返回空列表，不再抛 IndexOutOfBoundsException。
 */
public class PathFinder {
    private static final Vec3[] directions = new Vec3[]{
            new Vec3(1.0, 0.0, 0.0), new Vec3(-1.0, 0.0, 0.0),
            new Vec3(0.0, 0.0, 1.0), new Vec3(0.0, 0.0, -1.0)
    };
    private final Vec3 startVec3Path;
    private final Vec3 endVec3Path;
    private ArrayList<Vec3> path = new ArrayList<Vec3>();

    public PathFinder(Vec3 startVec3Path, Vec3 endVec3Path) {
        this.startVec3Path = startVec3Path.floor();
        this.endVec3Path = endVec3Path.floor();
    }

    public static boolean isValid(Vec3 loc, boolean checkGround) {
        return isValid((int) loc.getX(), (int) loc.getY(), (int) loc.getZ(), checkGround);
    }

    public static boolean isValid(int x, int y, int z, boolean checkGround) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.theWorld == null) return false;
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
        return b.isOpaqueCube() || b instanceof BlockSlab || b instanceof BlockStairs || b instanceof BlockCactus
                || b instanceof BlockChest || b instanceof BlockEnderChest || b instanceof BlockSkull
                || b instanceof BlockPane || b instanceof BlockFence || b instanceof BlockWall
                || b instanceof BlockGlass || b instanceof BlockPistonBase || b instanceof BlockPistonExtension
                || b instanceof BlockPistonMoving || b instanceof BlockStainedGlass || b instanceof BlockTrapDoor
                || b instanceof BlockEndPortalFrame || b instanceof BlockEndPortal || b instanceof BlockBed
                || b instanceof BlockWeb || b instanceof BlockBarrier || b instanceof BlockLadder
                || b instanceof BlockCarpet;
    }

    private static boolean canWalkOn(BlockPos block) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.theWorld == null) return false;
        Block b = mc.theWorld.getBlockState(block).getBlock();
        return !(b instanceof BlockFence) && !(b instanceof BlockWall);
    }

    public ArrayList<Vec3> getPath() {
        return this.path;
    }

    public void compute() {
        this.compute(600, 0);
    }

    /**
     * @param loops 最大展开节点数（防止极端地形卡主线程）
     * @param depth 兼容旧签名，已不使用
     */
    public void compute(int loops, int depth) {
        this.path = new ArrayList<Vec3>();
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.theWorld == null) return;

        Vec3 start = this.startVec3Path;
        if (!isValid(start, false)) {
            start = start.addVector(0.0, 1.0, 0.0).floor();
            if (!isValid(start, false)) return;
        }

        PriorityQueue<PathHub> open = new PriorityQueue<PathHub>(new CompareHub());
        Map<String, Double> bestG = new HashMap<String, Double>();
        ArrayList<Vec3> initPath = new ArrayList<Vec3>();
        initPath.add(start);
        open.add(new PathHub(start, null, initPath,
                Math.sqrt(start.squareDistanceTo(this.endVec3Path)), 0.0, 0.0));
        bestG.put(key(start), 0.0);

        int maxExpanded = Math.max(1, loops);
        int expanded = 0;
        while (!open.isEmpty() && expanded < maxExpanded) {
            PathHub current = open.poll();
            Vec3 cur = current.getLoc();
            double g = current.getMaxCost();
            Double recorded = bestG.get(key(cur));
            if (recorded == null || g > recorded + 1e-6) continue;

            expanded++;
            // 到达目标格或相邻格即算成功（目标格本身可能是实体/预测偏差格）
            if (cur.squareDistanceTo(this.endVec3Path) <= 2.0) {
                this.path = current.getPathway();
                return;
            }

            for (int d = 0; d < 7; d++) {
                Vec3 next;
                double stepCost;
                if (d < 4) {
                    next = cur.add(directions[d]).floor();
                    stepCost = 1.0;
                } else if (d == 4) {
                    next = cur.addVector(0.0, 1.0, 0.0).floor();
                    stepCost = 1.2;
                } else {
                    next = cur.addVector(0.0, -1.0, 0.0).floor();
                    stepCost = 1.2;
                }
                if (!isValid(next, false)) continue;

                double ng = g + stepCost;
                String nk = key(next);
                Double old = bestG.get(nk);
                if (old != null && old <= ng + 1e-6) continue;

                bestG.put(nk, ng);
                ArrayList<Vec3> nextPath = new ArrayList<Vec3>(current.getPathway());
                nextPath.add(next);
                double h = Math.sqrt(next.squareDistanceTo(this.endVec3Path));
                open.add(new PathHub(next, null, nextPath, h, stepCost, ng));
            }
        }
        // 未到达目标：保持空路径，由调用方判定寻路失败
    }

    private static String key(Vec3 v) {
        return (int) v.getX() + "," + (int) v.getY() + "," + (int) v.getZ();
    }

    public static class CompareHub implements Comparator<PathHub> {
        @Override
        public int compare(PathHub o1, PathHub o2) {
            return Double.compare(o1.getSqDist() + o1.getMaxCost(),
                    o2.getSqDist() + o2.getMaxCost());
        }
    }
}
