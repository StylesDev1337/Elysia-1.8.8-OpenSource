package dev.elysia.client.music.util.data.image;

public class HSL {
    private float h;
    private float s;
    private float l;

    public HSL() {
    }

    public HSL(float h, float s, float l) {
        setH(h);
        setS(s);
        setL(l);
    }

    public float getH() {
        return h;
    }

    public float getS() {
        return s;
    }

    public float getL() {
        return l;
    }

    public void setH(float h) {
        this.h = Math.max(0, Math.min(h, 360));
    }

    public void setS(float s) {
        this.s = Math.max(0, Math.min(s, 255));
    }

    public void setL(float l) {
        this.l = Math.max(0, Math.min(l, 255));
    }

    @Override
    public boolean equals(Object obj) {
        if (!(obj instanceof HSL)) return false;
        HSL theHSL = (HSL) obj;
        return this.getH() == theHSL.getH() && this.getS() == theHSL.getS() && this.getL() == theHSL.getL();
    }

    @Override
    public int hashCode() {
        return Float.valueOf(this.getH() * 1000000 + this.getS() * 1000 + this.getL()).intValue();
    }

    public String toString() {
        return "HSL {" + h + ", " + s + ", " + l + "}";
    }
}
