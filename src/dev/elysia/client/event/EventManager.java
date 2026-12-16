package dev.elysia.client.event;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 事件总线（单例）。
 *
 * <p>监听器列表用 {@link CopyOnWriteArrayList}：分发过程中（比如某个 handler 里 toggle 了模块，
 * 触发 register / unregister）修改监听器不会破坏正在遍历的迭代器，避免 ConcurrentModificationException。
 *
 * <p>用法：
 * <pre>{@code
 * EventManager.INSTANCE.register(listener);          // 注册带 @Event 方法的对象
 * EventManager.INSTANCE.post(new TickEvent());       // 分发事件
 * }</pre>
 */
public final class EventManager {

    public static final EventManager INSTANCE = new EventManager();
    private EventManager() {}

    private final Map<Class<?>, List<Handler>> handlers = new ConcurrentHashMap<>();
    private final Map<Object, List<Method>> registered = new ConcurrentHashMap<>();

    public void register(Object target) {
        // 防止同一个对象重复注册（重复注册会导致一次事件被调用多次）
        if (registered.containsKey(target)) return;

        List<Method> methods = new ArrayList<>();
        for (Method method : target.getClass().getDeclaredMethods()) {
            Event annotation = method.getAnnotation(Event.class);
            if (annotation == null || method.getParameterCount() != 1) continue;

            method.setAccessible(true);
            Class<?> eventType = method.getParameterTypes()[0];
            handlers.computeIfAbsent(eventType, k -> new CopyOnWriteArrayList<>())
                    .add(new Handler(target, method, annotation.value()));
            methods.add(method);
        }

        if (methods.isEmpty()) return;
        registered.put(target, methods);

        for (List<Handler> list : handlers.values()) {
            list.sort(Comparator.comparing(h -> h.priority));
        }
    }

    public void unregister(Object target) {
        if (registered.remove(target) == null) return;
        for (List<Handler> list : handlers.values()) {
            list.removeIf(h -> h.target == target);
        }
    }

    public boolean isRegistered(Object target) {
        return registered.containsKey(target);
    }

    @SuppressWarnings("unchecked")
    public <T> T post(T event) {
        List<Handler> list = handlers.get(event.getClass());
        if (list == null) return event;

        for (Handler handler : list) {
            // 事件被取消后停止向后续（低优先级）监听器传播
            if (event instanceof CancellableEvent && ((CancellableEvent) event).isCancelled()) {
                break;
            }
            try {
                handler.method.invoke(handler.target, event);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException("Event handler failed: " + handler.method, e);
            }
        }
        return event;
    }

    private static final class Handler {
        final Object target;
        final Method method;
        final Priority priority;

        Handler(Object target, Method method, Priority priority) {
            this.target = target;
            this.method = method;
            this.priority = priority;
        }
    }
}
