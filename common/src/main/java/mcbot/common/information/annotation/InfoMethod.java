package mcbot.common.information.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import mcbot.common.information.InfoRelationProvider;
import mcbot.common.information.enums.MethodTag;

/** Describes the subject and nature of the information conveyed by a method. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface InfoMethod {
    MethodTag[] value();

    /** Explicit input-to-output rules owned by this method's capability. */
    Class<? extends InfoRelationProvider<?>>[] relations() default {};
}
