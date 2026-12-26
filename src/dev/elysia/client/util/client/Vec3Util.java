package dev.elysia.client.util.client;

import net.minecraft.util.Vec3;

public final class Vec3Util {

    private Vec3Util() {
    }

    /** 等价于 1.12.2 的 Vec3d#add(double, double, double)。 */
    public static Vec3 add(Vec3 vec, double x, double y, double z) {
        return vec.addVector(x, y, z);
    }

    /** 等价于 1.12.2 的 Vec3d#scale(double)。 */
    public static Vec3 scale(Vec3 vec, double factor) {
        return new Vec3(vec.xCoord * factor, vec.yCoord * factor, vec.zCoord * factor);
    }

    /** 等价于 1.12.2 的 Vec3d#lengthSquared()。 */
    public static double lengthSquared(Vec3 vec) {
        return vec.xCoord * vec.xCoord + vec.yCoord * vec.yCoord + vec.zCoord * vec.zCoord;
    }
}