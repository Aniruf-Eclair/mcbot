package mcbot.task;

import mcbot.common.exception.McbotException;
import mcbot.task.spec.TaskSpec;

import java.util.function.Supplier;

public final class TaskException extends McbotException {
    public static final String INVALID_ARGUMENT = "task.invalid_argument";
    public static final String INVALID_STATE = "task.invalid_state";
    public static final String INVALID_PROGRESS = "task.invalid_progress";
    public static final String NOT_FOUND = "task.not_found";
    public static final String STALE_RUN = "task.stale_run";
    public static final String HANDLER_MISSING = "task.handler_missing";
    public static final String DUPLICATE_HANDLER = "task.duplicate_handler";
    public static final String HANDLER_FAILED = "task.handler_failed";

    public TaskException(String code, String message) { this(code, message, null); }

    public TaskException(String code, String message, Throwable cause) { super(code, message, cause); }

    public static <T> T required(T value, String name) {
        if (value == null) throw new TaskException(INVALID_ARGUMENT, name + " is required");
        return value;
    }

    public static <T> T fromModule(String operation, Supplier<T> callback) {
        try {
            return callback.get();
        } catch (McbotException domainFailure) {
            throw domainFailure;
        } catch (RuntimeException unexpected) {
            throw new TaskException(HANDLER_FAILED, "Task module failed during " + operation, unexpected);
        }
    }

    public static void fromModule(String operation, Runnable callback) {
        fromModule(operation, () -> {
            callback.run();
            return null;
        });
    }

    public static Integer total(TaskSpec spec) {
        Integer total = fromModule("reading total", spec::total);
        if (total == null || total <= 0) throw new TaskException(INVALID_ARGUMENT, "Expected positive total");
        return total;
    }
}
