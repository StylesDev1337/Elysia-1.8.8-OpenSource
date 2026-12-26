package me.kbrewster.eventbus.invokers;

import java.lang.invoke.*;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

public class LMFInvoker implements InvokerType {

    private MethodLookup lookup;

    @SuppressWarnings("valuegoeshere")
    public SubscriberMethod setup(Object object, Class clazz, Class parameterClazz, Method method) throws Throwable {
        method.setAccessible(true);
        final MethodHandles.Lookup caller = lazyPrivateLookup(clazz);
        final MethodType subscription = MethodType.methodType(void.class, parameterClazz);
        final MethodHandle target = caller.findVirtual(clazz, method.getName(), subscription);

        String methodName = "invoke";

        for (Method declaredMethod : SubscriberMethod.class.getDeclaredMethods()) {
            Class<?>[] types = declaredMethod.getParameterTypes();
            if (types.length == 1) {
                if (types[0].equals(Object.class)) {
                    methodName = declaredMethod.getName();
                }
            }
        }

        final CallSite site = LambdaMetafactory.metafactory(
                caller,
                methodName,
                MethodType.methodType(SubscriberMethod.class, clazz),
                subscription.changeParameterType(0, Object.class),
                target,
                subscription);

        final MethodHandle factory = site.getTarget();
        return (SubscriberMethod) factory.bindTo(object).invokeExact();

    }

    @SuppressWarnings("valuegoeshere")
    private MethodHandles.Lookup lazyPrivateLookup(Class clazz) throws Exception {
        if(this.lookup == null) { // try java 9 lookup
            try {
                this.lookup = MethodLookup.JAVA_9; // cache
                return this.lookup.privateLookup(clazz);
            } catch (NoSuchMethodException e) { // try java 8 lookup
                this.lookup = MethodLookup.JAVA_8; // cache
                return this.lookup.privateLookup(clazz);
            }
        }
        return this.lookup.privateLookup(clazz);
    }

    enum MethodLookup {
        JAVA_8 { // Java 8
            @Override
            MethodHandles.Lookup privateLookup(Class clazz) throws Exception {
                final MethodHandles.Lookup lookupIn = MethodHandles.lookup().in(clazz);

                // and then we mark it as trusted for private lookup via reflection on private field
                final Field modes = MethodHandles.Lookup.class.getDeclaredField("allowedModes");
                modes.setAccessible(true);
                modes.setInt(lookupIn, -1); // -1 == TRUSTED
                return lookupIn;
            }
        },
        JAVA_9 { // Java 9+
            @Override
            MethodHandles.Lookup privateLookup(Class clazz) throws Exception {
                // sun.misc.Unsafe 走反射：编译用 --release 8，符号表里没有该内部类，
                // 直接 import 会编译失败（行为与原实现完全一致）。
                final Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
                final Field theUnsafe = unsafeClass.getDeclaredField("theUnsafe");
                theUnsafe.setAccessible(true);
                final Object unsafe = theUnsafe.get(null);
                final Field implLookup = MethodHandles.Lookup.class.getDeclaredField("IMPL_LOOKUP");
                final Object base = unsafeClass.getMethod("staticFieldBase", Field.class)
                        .invoke(unsafe, implLookup);
                final long offset = (Long) unsafeClass.getMethod("staticFieldOffset", Field.class)
                        .invoke(unsafe, implLookup);
                final Object lookup = unsafeClass.getMethod("getObject", Object.class, long.class)
                        .invoke(unsafe, base, offset);

                return ((MethodHandles.Lookup) lookup).in(clazz);
            }
        };

        abstract MethodHandles.Lookup privateLookup(Class clazz) throws Exception;
    }


}
