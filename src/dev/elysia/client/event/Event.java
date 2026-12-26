package dev.elysia.client.event;

import java.lang.annotation.*;

@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Event {
    Priority value() default Priority.NORMAL;
}