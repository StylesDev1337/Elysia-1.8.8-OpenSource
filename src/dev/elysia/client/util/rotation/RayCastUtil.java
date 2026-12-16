package dev.elysia.client.util.rotation;

import com.google.common.base.Predicates;
import dev.elysia.client.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.EntitySelectors;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

import java.util.ArrayList;
import java.util.List;

public class RayCastUtil extends Util {

    private RayCastUtil() {
    }

    private static Minecraft mc() {
        return Minecraft.getMinecraft();
    }

    public static MovingObjectPosition rayCast(final Rotation rotation, final double range, final float expand, Entity entity, boolean throughWall, float predict, float predictPlayer) {
        MovingObjectPosition objectMouseOver;
        if (entity != null && mc().theWorld != null) {
            objectMouseOver = entity.rayTraceCustom(range, rotation.yaw, rotation.pitch, predictPlayer);
            double d1 = range;
            final Vec3 vec3 = entity.getPositionEyes(predictPlayer);

            if (objectMouseOver != null && objectMouseOver.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK && !throughWall) {
                d1 = objectMouseOver.hitVec.distanceTo(vec3);
            }

            final Vec3 vec31 = RotationUtil.getVectorForRotation(rotation);
            final Vec3 vec32 = vec3.addVector(vec31.xCoord * range, vec31.yCoord * range, vec31.zCoord * range);
            Entity pointedEntity = null;
            Vec3 vec33 = null;
            final float f = 1.0F;
            final List<Entity> list = mc().theWorld.getEntitiesInAABBexcluding(entity, entity.getEntityBoundingBox().addCoord(vec31.xCoord * range, vec31.yCoord * range, vec31.zCoord * range).expand(f, f, f), Predicates.and(EntitySelectors.NOT_SPECTATING, Entity::canBeCollidedWith));
            double d2 = d1;

            for (final Entity entity1 : list) {
                if (entity1.getUniqueID().equals(mc().thePlayer.getUniqueID())) continue;

                final float f1 = entity1.getCollisionBorderSize() + expand;
                AxisAlignedBB axisalignedbb = entity1.getEntityBoundingBox().expand(f1, f1, f1);

                if (predict != 0) {
                    axisalignedbb = axisalignedbb.offset(
                            (entity1.posX - entity1.lastTickPosX) * predict,
                            (entity1.posY - entity1.lastTickPosY) * predict,
                            (entity1.posZ - entity1.lastTickPosZ) * predict
                    );
                }

                final MovingObjectPosition movingobjectposition = axisalignedbb.calculateIntercept(vec3, vec32);

                if (axisalignedbb.isVecInside(vec3)) {
                    if (d2 >= 0.0D) {
                        pointedEntity = entity1;
                        vec33 = movingobjectposition == null ? vec3 : movingobjectposition.hitVec;
                        d2 = 0.0D;
                    }
                } else if (movingobjectposition != null) {
                    final double d3 = vec3.distanceTo(movingobjectposition.hitVec);

                    if (d3 < d2 || d2 == 0.0D) {
                        pointedEntity = entity1;
                        vec33 = movingobjectposition.hitVec;
                        d2 = d3;
                    }
                }
            }

            if (pointedEntity != null && (d2 < d1 || objectMouseOver == null)) {
                objectMouseOver = new MovingObjectPosition(pointedEntity, vec33);
            }

            return objectMouseOver;
        }

        return null;
    }

    public static List<MovingObjectPosition> rayCastList(final Rotation rotation, final double range, final float expand, Entity entity, boolean throughWall, float predict, float predictPlayer) {
        List<MovingObjectPosition> result = new ArrayList<>();
        if (entity != null && mc().theWorld != null) {
            final Vec3 vec3 = entity.getPositionEyes(predictPlayer);

            final Vec3 vec31 = RotationUtil.getVectorForRotation(rotation);
            final Vec3 vec32 = vec3.addVector(vec31.xCoord * range, vec31.yCoord * range, vec31.zCoord * range);
            Vec3 vec33 = null;
            final float f = 1.0F;
            final List<Entity> list = mc().theWorld.getEntitiesInAABBexcluding(entity, entity.getEntityBoundingBox().addCoord(vec31.xCoord * range, vec31.yCoord * range, vec31.zCoord * range).expand(f, f, f), Predicates.and(EntitySelectors.NOT_SPECTATING, Entity::canBeCollidedWith));

            for (final Entity entity1 : list) {
                Entity pointedEntity = null;

                if (entity1.getUniqueID().equals(mc().thePlayer.getUniqueID())) continue;

                final float f1 = entity1.getCollisionBorderSize() + expand;
                AxisAlignedBB axisalignedbb = entity1.getEntityBoundingBox().expand(f1, f1, f1);

                if (predict != 0) {
                    axisalignedbb = axisalignedbb.offset(
                            (entity1.posX - entity1.lastTickPosX) * predict,
                            (entity1.posY - entity1.lastTickPosY) * predict,
                            (entity1.posZ - entity1.lastTickPosZ) * predict
                    );
                }

                final MovingObjectPosition movingobjectposition = axisalignedbb.calculateIntercept(vec3, vec32);

                if (axisalignedbb.isVecInside(vec3)) {
                    pointedEntity = entity1;
                    vec33 = movingobjectposition == null ? vec3 : movingobjectposition.hitVec;
                } else if (movingobjectposition != null) {
                    pointedEntity = entity1;
                    vec33 = movingobjectposition.hitVec;
                }

                if (pointedEntity != null) {
                    result.add(new MovingObjectPosition(pointedEntity, vec33));
                }
            }
        }

        return result;
    }

    public static boolean overBlock(final Rotation rotation, final net.minecraft.util.EnumFacing enumFacing, final net.minecraft.util.BlockPos pos, final boolean strict) {
        final MovingObjectPosition movingObjectPosition = mc().thePlayer.rayTraceCustom(4.5f, rotation.yaw, rotation.pitch);

        if (movingObjectPosition == null) return false;

        final Vec3 hitVec = movingObjectPosition.hitVec;
        if (hitVec == null) return false;

        return movingObjectPosition.getBlockPos().equals(pos) && (!strict || movingObjectPosition.sideHit == enumFacing);
    }
}
