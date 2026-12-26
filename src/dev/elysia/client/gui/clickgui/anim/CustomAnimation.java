package dev.elysia.client.gui.clickgui.anim;

/**
 * 简洁的缓动动画（EaseOutCubic），对应 Aluminium 的 CustomAnimation。
 */
public class CustomAnimation {

    private double startPoint;
    private double endPoint;
    private long startTime;
    private int duration;

    public CustomAnimation(int duration) {
        this.duration = Math.max(1, duration);
        this.startTime = System.currentTimeMillis();
    }

    public CustomAnimation(int duration, double startPoint, double endPoint) {
        this(duration);
        this.startPoint = startPoint;
        this.endPoint = endPoint;
    }

    public void setEndPoint(double endPoint) {
        setEndPoint(endPoint, true);
    }

    public void setEndPoint(double endPoint, boolean reset) {
        if (this.endPoint == endPoint) return;
        if (reset) {
            this.startPoint = getOutput();
            this.startTime = System.currentTimeMillis();
        }
        this.endPoint = endPoint;
    }

    public void snapTo(double value) {
        this.startPoint = value;
        this.endPoint = value;
        this.startTime = System.currentTimeMillis();
    }

    public double getEndPoint() {
        return endPoint;
    }

    public double getStartPoint() {
        return startPoint;
    }

    public void setDuration(int duration) {
        this.duration = Math.max(1, duration);
    }

    public double getOutput() {
        long elapsed = System.currentTimeMillis() - startTime;
        if (elapsed <= 0) return startPoint;
        double t = elapsed / (double) duration;
        if (t >= 1.0) return endPoint;
        double ease = 1.0 - Math.pow(1.0 - t, 3.0);
        return startPoint + (endPoint - startPoint) * ease;
    }
}
