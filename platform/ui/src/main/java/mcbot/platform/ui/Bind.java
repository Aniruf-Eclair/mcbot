package mcbot.platform.ui;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Binds a field to an {@code <input>} id or a no-arg method to a {@code <button>} id. */
@Target({ElementType.FIELD, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface Bind {
    /** Pane id in XML; empty uses the field or method name. */
    String value() default "";

    /** Only a private String backed by a masked input may use this binding. */
    boolean password() default false;
}