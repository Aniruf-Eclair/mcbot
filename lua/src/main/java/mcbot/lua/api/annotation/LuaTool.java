package mcbot.lua.api.annotation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import mcbot.common.tool.ToolGuard;
import mcbot.common.tool.ToolThread;

/** Marks a game method, or a composed tool annotation, for discovery by Lua. */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.METHOD, ElementType.ANNOTATION_TYPE})
public @interface LuaTool {
    /** Fallback when no {@code @Skill}; normally use Skill markdown only. */
    String description() default "";
    String[] arguments() default {"*"};
    String[] exclude() default {};
    ToolGuard guard() default ToolGuard.INHERIT;

    /** Allows this method to be called while a Lua hook is checking its condition. */
    boolean hookQuery() default false;

    /** Arguments that prevent a call from qualifying as a hook query. */
    String[] hookExclude() default {};

    /** Additional arguments excluded from temporary hook queries. */
    String[] temporaryHookExclude() default {};

    /** Supplies alternative Lua signatures that share this tool's invocation and guards. */
    Class<? extends Variants> variants() default Variants.class;

    interface Variants {
        List<Variant> variants(JsonObject inputSchema);
    }

    record Variant(String name, String description, JsonObject inputSchema, String guide,
                     UnaryOperator<JsonObject> arguments, Consumer<JsonObject> validate,
                     UnaryOperator<JsonElement> result) {}

    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.TYPE)
    @interface Group {
        ToolGuard guard() default ToolGuard.COMPANION;
        boolean trackFailure() default false;
        ToolThread thread() default ToolThread.TICK;
    }
}