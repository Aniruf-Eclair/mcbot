package mcbot.mcp.bind;

import com.google.gson.JsonObject;
import io.swagger.v3.oas.annotations.media.Schema;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import mcbot.common.http.JsonArgumentValues;
import mcbot.common.http.ReflectiveTool.Binder;
import mcbot.common.http.binding.JsonEntityBinding;

/** MCP-facing facade: {@link Schema} metadata, implicit raw {@link Map} arguments, and shared binding. */
public final class McpInputs {
    private final JsonEntityBinding binding;

    public McpInputs(Class<?> contextType, Class<? extends Annotation> nullable, JsonArgumentValues values) {
        this(contextType, nullable.getName(), values);
    }

    public McpInputs(Class<?> contextType, String nullable, JsonArgumentValues values) {
        this.binding = new JsonEntityBinding(contextType, nullable, values, SchemaFieldMeta.READER);
    }

    public <C> List<Binder<C>> binders(Method method, Function<Parameter, Binder<C>> hostBinder) {
        return binding.binders(method, hostBinder, this::isRawArguments);
    }

    public JsonObject methodSchema(Method method, Predicate<Parameter> hostParameter) {
        return binding.methodSchema(method, parameter -> hostParameter.test(parameter) || isRawArguments(parameter));
    }

    public JsonObject inputRecordSchema(Class<? extends Record> type) {
        return binding.inputRecordSchema(type);
    }

    public <A extends Record> A bindInputRecord(Class<A> type, JsonObject args) {
        return binding.bindInputRecord(type, args);
    }

    public <T> T bindParam(Class<T> type, JsonObject args) {
        return binding.bindBean(type, args);
    }

    public JsonObject paramSchema(Class<?> type) {
        return binding.beanSchema(type);
    }

    public <T> T bindBean(Class<T> type, JsonObject args) {
        return bindParam(type, args);
    }

    public JsonObject beanSchema(Class<?> beanType) {
        return paramSchema(beanType);
    }

    private boolean isRawArguments(Parameter param) {
        return param.getType() == Map.class && param.getAnnotation(Schema.class) == null && !binding.isNullable(param);
    }
}