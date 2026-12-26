package dev.elysia.client.module.impl.render;

import dev.elysia.client.config.OneColor;
import dev.elysia.client.config.option.ColorOption;
import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.RenderWorldLastEvent;
import dev.elysia.client.event.events.ScreenEvent;
import dev.elysia.client.event.events.WorldEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import net.minecraft.block.Block;
import net.minecraft.block.BlockChest;
import net.minecraft.block.BlockEnderChest;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.tileentity.TileEntityEnderChest;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;

import java.util.Iterator;

/**
 * ChestESP：在世界上高亮箱子（普通箱 / 陷阱箱 / 末影箱）。
 *
 * <p>区分「打开过」与「没打开过」的箱子：
 * <ul>
 *   <li>玩家打开箱子界面（GuiChest）时，用准星射线 / 视线射线确定所开的箱子坐标并记入 {@link #opened}；</li>
 *   <li>已记录的箱子用 {@code Opened Color}，从未打开过的用 {@code Unopened Color}；</li>
 *   <li>双箱合并成一个大包围盒，打开任意一半整组都算已打开；</li>
 *   <li>切世界 / 断线时清空记录（{@link WorldEvent}），方块被破坏后自动剔除旧记录。</li>
 * </ul>
 *
 * <p>渲染走 {@link RenderWorldLastEvent}（世界渲染末尾、相机矩阵已就位），
 * 所以顶点直接用世界坐标；填充盒子 + 外轮廓，可选穿墙。
 */
public class ChestESP extends Module {

    public static final ChestESP INSTANCE = new ChestESP();

    public final Switch chest = new Switch("Chest", "", true);
    public final Switch enderChest = new Switch("EnderChest", "", true);

    public final dev.elysia.client.config.option.ColorOption openedColor =
            new dev.elysia.client.config.option.ColorOption(
                    "Opened Color", "Color of chests you have already opened", true,
                    new OneColor(80, 220, 120, 70));
    public final dev.elysia.client.config.option.ColorOption unopenedColor =
            new dev.elysia.client.config.option.ColorOption(
                    "Unopened Color", "Color of chests you have never opened", true,
                    new OneColor(255, 95, 70, 70));

    public final Switch fill = new Switch("Fill", "", true);
    public final Switch outline = new Switch("Outline", "", true);
    public final Switch throughWalls = new Switch("ThroughWalls", "", true);
    public final Slider lineWidth = new Slider("LineWidth", 2f, 1f, 5f, 0.5f);
    public final Slider range = new Slider("Range", 96f, 16f, 256f, 16f);

    /** 打开过的箱子坐标集合（BlockPos.toLong）。 */
    private final java.util.HashSet<Long> opened = new java.util.HashSet<Long>();

    private ChestESP() {
        super("ChestESP", Category.RENDER);
        initialize();
    }

    // ============================================================
    //  生命周期
    // ============================================================

    @Override
    protected void onEnable() {
        opened.clear();
    }

    @Override
    protected void onDisable() {
        opened.clear();
    }

    @Event
    public void onWorld(WorldEvent event) {
        opened.clear();
    }

    // ============================================================
    //  打开过的箱子追踪
    // ============================================================

    @Event
    public void onScreen(ScreenEvent event) {
        if (!(event.getGuiScreen() instanceof GuiChest)) return;
        if (mc.theWorld == null || mc.thePlayer == null) return;
        BlockPos pos = findOpenedChest();
        if (pos == null) return;
        markOpened(pos);
    }

    /** 玩家刚右键打开箱子：优先准星命中，其次视线射线，最后找正前方最近的箱子。 */
    private BlockPos findOpenedChest() {
        MovingObjectPosition mop = mc.objectMouseOver;
        if (mop != null && mop.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                && isChestAt(mc.theWorld, mop.getBlockPos())) {
            return mop.getBlockPos();
        }

        EntityPlayerSP player = mc.thePlayer;
        Vec3 eye = new Vec3(player.posX, player.posY + (double) player.getEyeHeight(), player.posZ);
        Vec3 look = player.getLook(mc.getTimer().renderPartialTicks);
        double reach = Math.max(5.0, mc.playerController.getBlockReachDistance());
        Vec3 end = eye.addVector(look.xCoord * reach, look.yCoord * reach, look.zCoord * reach);
        MovingObjectPosition hit = mc.theWorld.rayTraceBlocks(eye, end, false, true, false);
        if (hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                && isChestAt(mc.theWorld, hit.getBlockPos())) {
            return hit.getBlockPos();
        }

        // 服务器插件直接弹界面等准星没对上的情况：取视线前方最近的箱子。
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (TileEntity te : mc.theWorld.loadedTileEntityList) {
            if (!(te instanceof TileEntityChest) && !(te instanceof TileEntityEnderChest)) continue;
            BlockPos p = te.getPos();
            double dx = p.getX() + 0.5 - player.posX;
            double dy = p.getY() + 0.5 - (player.posY + player.getEyeHeight());
            double dz = p.getZ() + 0.5 - player.posZ;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist > reach + 1.0) continue;
            double dot = (dx * look.xCoord + dy * look.yCoord + dz * look.zCoord) / dist;
            if (dot < 0.35) continue;
            if (dist < bestDist) {
                bestDist = dist;
                best = p;
            }
        }
        return best;
    }

    private void markOpened(BlockPos pos) {
        opened.add(pos.toLong());
        // 双箱：两半一起标记，合并后的包围盒按任意一半判断都算"打开过"。
        Block block = mc.theWorld.getBlockState(pos).getBlock();
        if (block instanceof BlockChest) {
            markIfSame(pos.north(), block);
            markIfSame(pos.south(), block);
            markIfSame(pos.west(), block);
            markIfSame(pos.east(), block);
        }
    }

    private void markIfSame(BlockPos pos, Block block) {
        if (mc.theWorld.getBlockState(pos).getBlock() == block) {
            opened.add(pos.toLong());
        }
    }

    private static boolean isChestAt(World world, BlockPos pos) {
        if (world == null || pos == null) return false;
        Block block = world.getBlockState(pos).getBlock();
        return block instanceof BlockChest || block instanceof BlockEnderChest;
    }

    // ============================================================
    //  3D 渲染
    // ============================================================

    @Event
    public void onRenderWorld(RenderWorldLastEvent event) {
        if (mc.theWorld == null || mc.thePlayer == null) return;

        World world = mc.theWorld;
        pruneOpened(world);

        double px = mc.thePlayer.posX;
        double py = mc.thePlayer.posY + (double) mc.thePlayer.getEyeHeight();
        double pz = mc.thePlayer.posZ;
        double rangeSq = (double) range.getValue() * (double) range.getValue();

        // 1.8.8 的 GL 模型视图矩阵只有相机旋转、没有平移（原版渲染都是把顶点减去相机坐标），
        // 所以直接用 Tessellator 的 translation 把世界坐标换算到相机空间，否则盒子会飞到天上。
        net.minecraft.entity.Entity view = mc.getRenderViewEntity();
        float pt = event.getPartialTicks();
        double camX = view.lastTickPosX + (view.posX - view.lastTickPosX) * (double) pt;
        double camY = view.lastTickPosY + (view.posY - view.lastTickPosY) * (double) pt;
        double camZ = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * (double) pt;

        int fillR = 0, fillG = 0, fillB = 0, fillA = 0;
        int lineR = 0, lineG = 0, lineB = 0, lineA = 255;
        // 延迟到真正有箱子要画时才改 GL 状态，避免无谓的状态切换。
        boolean statePushed = false;
        boolean anyDrawn = false;

        try {
            for (TileEntity te : world.loadedTileEntityList) {
                AxisAlignedBB box = null;
                boolean isOpened = false;

                if (te instanceof TileEntityChest) {
                    if (!chest.getValue()) continue;
                    BlockPos pos = te.getPos();
                    if (distSq(pos, px, py, pz) > rangeSq) continue;

                    Block block = world.getBlockState(pos).getBlock();
                    if (!(block instanceof BlockChest)) continue;
                    // 双箱只从"西/北 那半"画一次合并盒，另一半跳过。
                    if (isSameChest(world, pos.west(), block) || isSameChest(world, pos.north(), block)) continue;

                    double x1 = pos.getX();
                    double y1 = pos.getY();
                    double z1 = pos.getZ();
                    double x2 = x1 + 1.0;
                    double z2 = z1 + 1.0;
                    isOpened = isOpened(pos);
                    if (isSameChest(world, pos.east(), block)) {
                        x2 += 1.0;
                        isOpened |= isOpened(pos.east());
                    }
                    if (isSameChest(world, pos.south(), block)) {
                        z2 += 1.0;
                        isOpened |= isOpened(pos.south());
                    }
                    box = new AxisAlignedBB(x1, y1, z1, x2, y1 + 1.0, z2);
                } else if (te instanceof TileEntityEnderChest) {
                    if (!enderChest.getValue()) continue;
                    BlockPos pos = te.getPos();
                    if (distSq(pos, px, py, pz) > rangeSq) continue;
                    if (!(world.getBlockState(pos).getBlock() instanceof BlockEnderChest)) continue;
                    isOpened = isOpened(pos);
                    // 末影箱实际模型略小（14/16 宽、14/16 高），包围盒跟着缩一点。
                    box = new AxisAlignedBB(
                            pos.getX() + 0.0625, pos.getY(), pos.getZ() + 0.0625,
                            pos.getX() + 0.9375, pos.getY() + 0.875, pos.getZ() + 0.9375);
                }

                if (box == null) continue;

                int argb = (isOpened ? openedColor.getValue() : unopenedColor.getValue()).getRGB();
                int r = (argb >> 16) & 0xFF;
                int g = (argb >> 8) & 0xFF;
                int b = argb & 0xFF;
                int a = (argb >>> 24) & 0xFF;

                if (!statePushed) {
                    beginRender(camX, camY, camZ);
                    statePushed = true;
                }

                // 略微外扩，避免与原方块表面 z-fighting。
                AxisAlignedBB drawBox = box.expand(0.002D, 0.002D, 0.002D);
                if (fill.getValue() && a > 0) {
                    drawFilledBox(drawBox, r, g, b, a);
                }
                if (outline.getValue()) {
                    drawOutline(drawBox, r, g, b, lineA);
                }
                anyDrawn = true;
            }
        } finally {
            if (statePushed) {
                endRender();
            }
        }
        if (!anyDrawn) return;
    }

    private void beginRender(double camX, double camY, double camZ) {
        GlStateManager.pushMatrix();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.disableCull();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.depthMask(false);
        if (throughWalls.getValue()) {
            GlStateManager.disableDepth();
        } else {
            GlStateManager.enableDepth();
        }
        GL11.glLineWidth(lineWidth.getValue());
        Tessellator.getInstance().getWorldRenderer().setTranslation(-camX, -camY, -camZ);
    }

    private void endRender() {
        Tessellator.getInstance().getWorldRenderer().setTranslation(0.0D, 0.0D, 0.0D);
        GL11.glLineWidth(1.0F);
        GlStateManager.depthMask(true);
        GlStateManager.enableDepth();
        GlStateManager.enableCull();
        GlStateManager.disableBlend();
        GlStateManager.enableTexture2D();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.popMatrix();
    }

    private static void drawFilledBox(AxisAlignedBB bb, int r, int g, int b, int a) {
        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        wr.begin(7, DefaultVertexFormats.POSITION_COLOR);
        // 底面 (minY)
        wr.pos(bb.minX, bb.minY, bb.minZ).color(r, g, b, a).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.minZ).color(r, g, b, a).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.maxZ).color(r, g, b, a).endVertex();
        wr.pos(bb.minX, bb.minY, bb.maxZ).color(r, g, b, a).endVertex();
        // 顶面 (maxY)
        wr.pos(bb.minX, bb.maxY, bb.minZ).color(r, g, b, a).endVertex();
        wr.pos(bb.minX, bb.maxY, bb.maxZ).color(r, g, b, a).endVertex();
        wr.pos(bb.maxX, bb.maxY, bb.maxZ).color(r, g, b, a).endVertex();
        wr.pos(bb.maxX, bb.maxY, bb.minZ).color(r, g, b, a).endVertex();
        // 北面 (minZ)
        wr.pos(bb.minX, bb.minY, bb.minZ).color(r, g, b, a).endVertex();
        wr.pos(bb.minX, bb.maxY, bb.minZ).color(r, g, b, a).endVertex();
        wr.pos(bb.maxX, bb.maxY, bb.minZ).color(r, g, b, a).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.minZ).color(r, g, b, a).endVertex();
        // 南面 (maxZ)
        wr.pos(bb.minX, bb.minY, bb.maxZ).color(r, g, b, a).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.maxZ).color(r, g, b, a).endVertex();
        wr.pos(bb.maxX, bb.maxY, bb.maxZ).color(r, g, b, a).endVertex();
        wr.pos(bb.minX, bb.maxY, bb.maxZ).color(r, g, b, a).endVertex();
        // 西面 (minX)
        wr.pos(bb.minX, bb.minY, bb.minZ).color(r, g, b, a).endVertex();
        wr.pos(bb.minX, bb.minY, bb.maxZ).color(r, g, b, a).endVertex();
        wr.pos(bb.minX, bb.maxY, bb.maxZ).color(r, g, b, a).endVertex();
        wr.pos(bb.minX, bb.maxY, bb.minZ).color(r, g, b, a).endVertex();
        // 东面 (maxX)
        wr.pos(bb.maxX, bb.minY, bb.minZ).color(r, g, b, a).endVertex();
        wr.pos(bb.maxX, bb.maxY, bb.minZ).color(r, g, b, a).endVertex();
        wr.pos(bb.maxX, bb.maxY, bb.maxZ).color(r, g, b, a).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.maxZ).color(r, g, b, a).endVertex();
        tess.draw();
    }

    private static void drawOutline(AxisAlignedBB bb, int r, int g, int b, int a) {
        RenderGlobal.func_181563_a(bb, r, g, b, a);
    }

    // ============================================================
    //  工具
    // ============================================================

    private boolean isOpened(BlockPos pos) {
        return opened.contains(pos.toLong());
    }

    private static boolean isSameChest(World world, BlockPos pos, Block block) {
        return world.getBlockState(pos).getBlock() == block;
    }

    private static double distSq(BlockPos pos, double x, double y, double z) {
        double dx = pos.getX() + 0.5 - x;
        double dy = pos.getY() + 0.5 - y;
        double dz = pos.getZ() + 0.5 - z;
        return dx * dx + dy * dy + dz * dz;
    }

    /** 剔除已被破坏 / 改换成其他方块的旧记录，避免同坐标新箱子误判成"打开过"。 */
    private void pruneOpened(World world) {
        if (opened.isEmpty()) return;
        Iterator<Long> it = opened.iterator();
        while (it.hasNext()) {
            long key = it.next();
            BlockPos pos = BlockPos.fromLong(key);
            Block block = world.getBlockState(pos).getBlock();
            if (!(block instanceof BlockChest) && !(block instanceof BlockEnderChest)) {
                it.remove();
            }
        }
    }
}
