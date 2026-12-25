package dev.elysia.client.util.pathfinder;

import java.util.ArrayList;

/**
 * A* 开放列表里的一个节点（移植自 NightX-Reborn 的 pathfinder.PathHub）。
 */
public class PathHub {
    private Vec3 loc;
    private ArrayList<Vec3> pathway;
    private double sqDist;
    private double currentCost;
    private double maxCost;

    public PathHub(Vec3 loc, PathHub parentPathHub, ArrayList<Vec3> pathway, double sqDist, double currentCost, double maxCost) {
        this.loc = loc;
        this.pathway = pathway;
        this.sqDist = sqDist;
        this.currentCost = currentCost;
        this.maxCost = maxCost;
    }

    public Vec3 getLoc() {
        return this.loc;
    }

    public ArrayList<Vec3> getPathway() {
        return this.pathway;
    }

    public double getSqDist() {
        return this.sqDist;
    }

    public double getCurrentCost() {
        return this.currentCost;
    }

    public void setLoc(Vec3 loc) {
        this.loc = loc;
    }

    public void setParentPathHub(PathHub parentPathHub) {
    }

    public void setPathway(ArrayList<Vec3> pathway) {
        this.pathway = pathway;
    }

    public void setSqDist(double sqDist) {
        this.sqDist = sqDist;
    }

    public void setCurrentCost(double currentCost) {
        this.currentCost = currentCost;
    }

    public double getMaxCost() {
        return this.maxCost;
    }

    public void setMaxCost(double maxCost) {
        this.maxCost = maxCost;
    }
}
