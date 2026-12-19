package mcbot.common.information.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.ParamTag;

/** Roles of the returned value itself, including scalars and completed asynchronous results. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface InfoReturn {
    ParamTag[] value();
    InfoUnit unit() default InfoUnit.UNSPECIFIED;
    InfoFrame frame() default InfoFrame.UNSPECIFIED;
    boolean filterable() default false;
    boolean sortable() default false;
}
