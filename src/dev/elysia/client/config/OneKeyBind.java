package dev.elysia.client.config;

import java.util.ArrayList;

/**
 * 自研按键绑定值（原 OneConfig {@code OneKeyBind} 的替代）。
 * JSON 格式保持 {@code {"keyBinds":[...]}}。
 */
public class OneKeyBind {

    public final ArrayList<Integer> keyBinds = new ArrayList<Integer>();

    protected transient Runnable runnable;
    protected transient boolean hasRun;

    public OneKeyBind(int... keys) {
        for (int key : keys) {
            keyBinds.add(key);
        }
    }

    public boolean isActive() {
        return false;
    }

    public void run() {
        if (runnable == null || hasRun) return;
        runnable.run();
        hasRun = true;
    }

    public void addKey(int key) {
        if (!keyBinds.contains(key)) keyBinds.add(key);
    }

    public void clearKeys() {
        keyBinds.clear();
    }

    public int getSize() {
        return keyBinds.size();
    }

    public void setRunnable(Runnable runnable) {
        this.runnable = runnable;
    }

    public Runnable getRunnable() {
        return runnable;
    }

    public ArrayList<Integer> getKeyBinds() {
        return keyBinds;
    }

    public OneKeyBind copy() {
        OneKeyBind k = new OneKeyBind();
        k.keyBinds.addAll(keyBinds);
        return k;
    }
}
