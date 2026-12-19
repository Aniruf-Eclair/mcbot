package mcbot.attention.wake.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import mcbot.attention.wake.enums.WakePriority;

/**
 * Marks a source-side wrapper method as a wake-capable edge. The annotation only carries stable source metadata;
 * the wrapper method converts the fact into a {@code WakeSignal} and hands it to a {@code WakeSink}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Wake {
    /** Stable unique source id, e.g. {@code attention.gaze.onset}. */
    String id();

    /** Priority hint; attention may still re-order by deadline. */
    WakePriority priority() default WakePriority.NORMAL;

    /** Minimum tick gap between independent events from this source. 0 disables the source cooldown. */
    int cooldownTicks() default 0;

    /** Default proposal lifetime in ticks when a signal does not carry an explicit expiry. 0 uses the runtime default. */
    int ttlTicks() default 0;
}
