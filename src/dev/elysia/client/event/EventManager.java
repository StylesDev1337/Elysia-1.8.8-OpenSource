package dev.elysia.client.event;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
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
 * <p>分发性能：
 * <ul>
 *   <li>注册时把 {@code method} 编译成 {@link MethodHandle}（绑定 target、擦除参数为 Object），
 *       {@link #post} 里直接 {@code invokeExact}，不再走 {@code Method.invoke} 反射（省掉每次调用的
 *       Object[] 参数数组分配与访问检查）。</li>
 *   <li>注入点（Block / FontRenderer 这类每秒上万次的热路径）先调用
 *       {@link #hasListeners(Class)}，没有监听者时连事件对象都不分配。</li>
 * </ul>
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

            MethodHandle handle = null;
            try {
                // (Object target, TEvent event) -> void 绑定成 (Object event) -> void
                handle = MethodHandles.lookup()
                        .unreflect(method)
                        .bindTo(target)
                        .asType(MethodType.methodType(void.class, Object.class));
            } catch (Throwable ignored) {
                // 拿不到 MethodHandle 时回退到反射调用（见 Handler / post）
            }

            handlers.computeIfAbsent(eventType, k -> new CopyOnWriteArrayList<>())
                    .add(new Handler(target, method, annotation.value(), handle));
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

    /** 该事件类型当前是否有监听者；无监听者时调用方应直接跳过事件对象的创建。 */
    public boolean hasListeners(Class<?> eventType) {
        List<Handler> list = handlers.get(eventType);
        return list != null && !list.isEmpty();
    }

    @SuppressWarnings("unchecked")
    public <T> T post(T event) {
        List<Handler> list = handlers.get(event.getClass());
        if (list == null || list.isEmpty()) return event;

        final Object ev = event;
        final boolean cancellable = event instanceof CancellableEvent;
        final int size = list.size();
        for (int i = 0; i < size; i++) {
            // 事件被取消后停止向后续（低优先级）监听器传播
            if (cancellable && ((CancellableEvent) ev).isCancelled()) {
                break;
            }
            Handler handler = list.get(i);
            try {
                if (handler.handle != null) {
                    handler.handle.invokeExact(ev);
                } else {
                    handler.method.invoke(handler.target, event);
                }
            } catch (Throwable e) {
                throw new RuntimeException("Event handler failed: " + handler.method, e);
            }
        }
        return event;
    }

    private static final class Handler {
        final Object target;
        final Method method;
        final Priority priority;
        final MethodHandle handle;

        Handler(Object target, Method method, Priority priority, MethodHandle handle) {
            this.target = target;
            this.method = method;
            this.priority = priority;
            this.handle = handle;
        }
    }
}
