package mcbot.common.information.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.ParamTag;

/** Describes the role of a method parameter or a field in an input, result or nested value. */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.PARAMETER, ElementType.FIELD})
public @interface InfoParam {
    ParamTag[] value();
    InfoUnit unit() default InfoUnit.UNSPECIFIED;
    InfoFrame frame() default InfoFrame.UNSPECIFIED;

    /** Display permissions apply only to the annotated value. */
    boolean filterable() default false;
    boolean sortable() default false;
}
