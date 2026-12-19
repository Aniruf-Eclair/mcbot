package mcbot.mcp.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks an MCP tool method whose arguments carry optional task enqueue metadata.
 * {@link mcbot.mcp.task.McpTaskSubmitSupport} reads {@link #taskField()} from the bound args
 * (nested bean field or method parameter name).
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface McpTaskSubmit {
    /** JSON / parameter / bean field name for {@link mcbot.mcp.domain.TaskSubmitOptions} (default {@code task}). */
    String taskField() default "task";
}