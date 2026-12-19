package mcbot.common.json.table.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Marks a type persisted as a UTF-8 JSON array file under a data directory. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface JsonTable {
    /**
     * Optional file name stem (without {@code .json}). When empty, derived from the class simple name
     * in snake_case.
     */
    String value() default "";
}