package mcbot.mcp.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongSupplier;
import mcbot.common.tool.ToolGuard;
import mcbot.common.tool.ToolThread;
import mcbot.mcp.catalog.enums.ToolCapability;

/**
 * Declares an MCP tool method. By convention, the tool name is derived from the camelCase method name
 * (e.g. placeBlock -> place_block), and guard/failure policies inherit from @McpTool.Group on the class.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface McpTool {
    enum ResultFormat { JSON, PNG }

    /** Tick results that intentionally span several scheduled actions can extend the default wait. */
    final class ResultFuture<T> extends CompletableFuture<T> {
        public final long additionalWaitMs;
        /** Optional nonblocking, thread-safe marker. Only an increase during the wait earns another window. */
        public final transient LongSupplier progress;

        public ResultFuture(long additionalWaitMs) {
            this(additionalWaitMs, null);
        }

        public ResultFuture(long additionalWaitMs, LongSupplier progress) {
            this.additionalWaitMs = additionalWaitMs;
            this.progress = progress;
        }
    }

    /** Fallback catalog text when no {@code mcbot.mcp.annotation.Skill} is present. */
    String description() default "";
    ToolThread thread() default ToolThread.INHERIT;
    ToolGuard guard() default ToolGuard.INHERIT;
    boolean trackFailure() default false;
    boolean skipFailure() default false;
    ResultFormat resultFormat() default ResultFormat.JSON;
    String[] agentExclude() default {};
    ToolCapability agentCapability() default ToolCapability.NONE;

    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.TYPE)
    @interface Group {
        /** Never list or dispatch these methods through the external MCP transport, including WORKER calls. */
        boolean inProcessOnly() default false;
        ToolGuard guard() default ToolGuard.COMPANION;
        boolean trackFailure() default false;
        ToolThread thread() default ToolThread.TICK;
    }
}
