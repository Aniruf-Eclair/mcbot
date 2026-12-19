package mcbot.common.http;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Invokes an accessible tool method using its positional argument binders. */
public final class ReflectiveTool {
    @FunctionalInterface
    public interface Binder<C> {
        Object bind(JsonObject args, C context, Map<String, Object> arguments);
    }

    private ReflectiveTool() {}

    public static String snakeCase(String camel) {
        return camel.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
    }

    public static <C> void validate(List<Binder<C>> binders, JsonObject args, C context, Map<String, Object> arguments) {
        for (var binder : binders) binder.bind(args, context, arguments);
    }

    public static <C> Object invoke(Object target, Method method, List<Binder<C>> binders,
                                    JsonObject args, C context, Map<String, Object> arguments) throws IOException {
        Object[] values = new Object[binders.size()];
        for (int i = 0; i < binders.size(); i++) values[i] = binders.get(i).bind(args, context, arguments);
        try {
            return method.invoke(target, values);
        } catch (InvocationTargetException wrapped) {
            Throwable cause = wrapped.getTargetException();
            if (cause instanceof UncheckedIOException io) throw io.getCause();
            if (cause instanceof IOException io) throw io;
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new IllegalStateException(cause);
        } catch (IllegalAccessException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
