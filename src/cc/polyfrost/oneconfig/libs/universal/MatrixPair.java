package cc.polyfrost.oneconfig.libs.universal;

import org.lwjgl.util.vector.Matrix3f;
import org.lwjgl.util.vector.Matrix4f;

/**
 * A pair of the model and normal matrices, used by {@link UMatrixStack}.
 * <p>
 * Ported from the Java record used by the Southside fork to a plain class so
 * that this project compiles with Java 8.
 */
public final class MatrixPair {

    private final Matrix4f model;
    private final Matrix3f normal;

    public MatrixPair(Matrix4f model, Matrix3f normal) {
        this.model = model;
        this.normal = normal;
    }

    public Matrix4f model() {
        return model;
    }

    public Matrix3f normal() {
        return normal;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof MatrixPair)) return false;
        MatrixPair that = (MatrixPair) o;
        return model.equals(that.model) && normal.equals(that.normal);
    }

    @Override
    public int hashCode() {
        return 31 * model.hashCode() + normal.hashCode();
    }

    @Override
    public String toString() {
        return "MatrixPair[model=" + model + ", normal=" + normal + "]";
    }
}
