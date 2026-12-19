package mcbot.mcp.task;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;

import mcbot.mcp.domain.TaskSubmitOptions;
import mcbot.task.scheduler.TaskEnqueueAttributes;
import mcbot.task.scheduler.TaskOrigin;
import mcbot.task.scheduler.TaskQueue;

import static mcbot.common.http.ReflectiveTool.snakeCase;

/** Extracts {@link TaskSubmitOptions} from MCP tool arguments and maps them to task scheduler types. */
public final class McpTaskSubmitSupport {
    private McpTaskSubmitSupport() {}

    public static TaskSubmitOptions optionalOptions(Object args, String taskField) {
        if (args == null || taskField == null || taskField.isBlank()) return emptyOptions();
        Field field = findBeanField(args.getClass(), taskField);
        if (field == null) return emptyOptions();
        try {
            Object value = field.get(args);
            if (value instanceof TaskSubmitOptions options) return options == null ? emptyOptions() : options;
            return emptyOptions();
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Cannot read task field " + taskField + " on " + args.getClass().getName(), e);
        }
    }

    public static TaskSubmitOptions optionalOptions(Method method, Object[] args, String taskField) {
        if (method == null || args == null) return emptyOptions();
        Parameter[] params = method.getParameters();
        for (int i = 0; i < params.length && i < args.length; i++) {
            if (!matchesTaskField(params[i], taskField)) continue;
            if (args[i] instanceof TaskSubmitOptions options) return options == null ? emptyOptions() : options;
            return emptyOptions();
        }
        if (params.length == 1 && args.length == 1 && args[0] != null && !(args[0] instanceof TaskSubmitOptions)) {
            return optionalOptions(args[0], taskField);
        }
        return emptyOptions();
    }

    public static int toUrgency(TaskSubmitOptions options) {
        if (options == null || options.getUrgency() == null) return 0;
        return options.getUrgency();
    }

    public static TaskQueue.Priority toPriority(TaskSubmitOptions options) {
        if (options != null && Boolean.TRUE.equals(options.getPreempt())) return TaskQueue.Priority.FIRST;
        return TaskQueue.Priority.NORMAL;
    }

    public static TaskEnqueueAttributes enqueueAttributes(TaskOrigin origin, TaskSubmitOptions options) {
        return new TaskEnqueueAttributes(origin, toUrgency(options));
    }

    public static TaskSubmitOptions emptyOptions() {
        return new TaskSubmitOptions();
    }

    private static boolean matchesTaskField(Parameter parameter, String taskField) {
        String name = parameter.getName();
        return name.equals(taskField)
                || snakeCase(name).equals(snakeCase(taskField))
                || name.equals(snakeCase(taskField));
    }

    private static Field findBeanField(Class<?> type, String taskField) {
        for (Class<?> cursor = type; cursor != null && cursor != Object.class; cursor = cursor.getSuperclass()) {
            for (Field field : cursor.getDeclaredFields()) {
                if (field.isSynthetic() || java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                String name = field.getName();
                if (name.equals(taskField)
                        || snakeCase(name).equals(snakeCase(taskField))
                        || name.equals(snakeCase(taskField))) {
                    field.setAccessible(true);
                    return field;
                }
            }
        }
        return null;
    }
}