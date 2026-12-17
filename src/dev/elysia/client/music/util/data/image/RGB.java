package dev.elysia.client.music.util.data.image;

public class RGB {
    private int red;
    private int green;
    private int blue;

    public RGB() {
    }

    public RGB(int red, int green, int blue) {
        setRed(red);
        setBlue(blue);
        setGreen(green);
    }

    public int getRed() {
        return red;
    }

    public int getGreen() {
        return green;
    }

    public int getBlue() {
        return blue;
    }

    public void setRed(int red) {
        this.red = Math.max(0, Math.min(red, 255));
    }

    public void setGreen(int green) {
        this.green = Math.max(0, Math.min(green, 255));
    }

    public void setBlue(int blue) {
        this.blue = Math.max(0, Math.min(blue, 255));
    }

    @Override
    public boolean equals(Object obj) {
        if (!(obj instanceof RGB)) return false;
        RGB theRGB = (RGB) obj;
        return this.getRed() == theRGB.getRed() && this.getGreen() == theRGB.getGreen() && this.getBlue() == theRGB.getBlue();
    }

    @Override
    public int hashCode() {
        return this.getRed() * 1000000 + this.getGreen() * 1000 + this.getBlue();
    }

    public String toString() {
        return "RGB {" + this.red + ", " + this.green + ", " + this.blue + "}";
    }
}
