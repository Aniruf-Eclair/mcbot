package mcbot.common.information.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import mcbot.common.information.enums.MethodTag;

/** Topics of a structured value or of the occurrence holding it. */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.FIELD, ElementType.PARAMETER})
public @interface InfoEntity {
    MethodTag[] value();
}
