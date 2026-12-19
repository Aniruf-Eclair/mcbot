package mcbot.mcp.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Associates a tool with Markdown under classpath {@code mcbot/skills/}. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Skill {
    /**
     * Skill file path relative to {@code mcbot/skills/}. Omit {@link #prefix()} when the path has no {@code /}.
     * Omit {@code .md} to append it. Empty value uses the method name in snake_case (e.g. {@code moveTo} → {@code move_to.md}).
     */
    String value() default "";

    /** Optional model-specific Markdown resource, resolved like {@link #value()}. */
    String agent() default "";

    /** Prepended when {@link #value()} has no {@code /} (default {@code player/}). */
    String prefix() default "player/";

    /**
     * Value points to the classpath directory containing the generated preset index.
     * The Lua header declares parameters as `---@param name type required|optional [min=N] [max=N] | description`.
     */
    boolean luaPresets() default false;

    /** Named return shapes for a tool whose Java return type varies by call. */
    Result[] results() default {};

    @Retention(RetentionPolicy.RUNTIME)
    @Target({})
    @interface Result {
        String value();
        Class<?> type();
    }
}
