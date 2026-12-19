package mcbot.common.http.binding;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import mcbot.common.http.JsonArgumentValues;
import mcbot.common.http.ReflectiveTool.Binder;

import static mcbot.common.http.ReflectiveTool.snakeCase;

/** Reflective JSON-to-entity binding and JSON Schema generation for tool methods and beans. */
public final class JsonEntityBinding {
    private final Class<?> contextType;
    private final String nullableAnnotationName;
    private final JsonArgumentValues values;
    private final JsonFieldMetaReader fieldMeta;

    public JsonEntityBinding(Class<?> contextType, String nullableAnnotationName,
                             JsonArgumentValues values, JsonFieldMetaReader fieldMeta) {
        this.contextType = contextType;
        this.nullableAnnotationName = nullableAnnotationName;
        this.values = values;
        this.fieldMeta = fieldMeta;
    }

    private record FieldSpec(String name, Field beanField, Class<?> rawType, Type genericType, boolean nullable, JsonFieldMeta meta) {
        boolean required() {
            return JsonFieldMeta.required(nullable, meta);
        }

        FieldSpec unwrapSupplier() {
            Class<?> inner = firstTypeArg(genericType, Object.class);
            return new FieldSpec(name, null, inner, inner, nullable, meta);
        }
    }

    /** A host binder takes precedence over normal argument binding when present. */
    public <C> List<Binder<C>> binders(Method method, Function<Parameter, Binder<C>> hostBinder,
                                       Predicate<Parameter> implicitArgument) {
        Parameter[] params = method.getParameters();
        List<Binder<C>> binders = new ArrayList<>(params.length);
        for (Parameter param : params) {
            var injected = hostBinder.apply(param);
            if (injected != null) {
                binders.add(injected);
            } else if (implicitArgument.test(param)) {
                binders.add((args, context, arguments) -> arguments);
            } else if (param.getType() == Supplier.class) {
                var spec = parameterSpec(param).unwrapSupplier();
                binders.add((args, context, arguments) -> (Supplier<Object>) () -> bindField(args, spec));
            } else {
                var spec = parameterSpec(param);
                binders.add((args, context, arguments) -> bindField(args, spec));
            }
        }
        return binders;
    }

    /** Excluded parameters (host-provided, implicit raw maps, etc.) are omitted from the schema. */
    public JsonObject methodSchema(Method method, Predicate<Parameter> excludeParameter) {
        var specs = new ArrayList<FieldSpec>();
        for (Parameter param : method.getParameters()) {
            if (excludeParameter.test(param)) continue;
            var spec = parameterSpec(param);
            specs.add(param.getType() == Supplier.class ? spec.unwrapSupplier() : spec);
        }
        return objectSchema(specs);
    }

    public boolean isNullable(AnnotatedElement element) {
        for (var annotation : element.getAnnotations()) {
            if (annotation.annotationType().getName().equals(nullableAnnotationName)) return true;
        }
        return false;
    }

    private boolean isJavaBeanType(Class<?> type) {
        return !type.isPrimitive() && !type.isEnum() && !type.isArray()
                && !type.getName().startsWith("java.")
                && type != contextType && type != JsonObject.class && type != JsonElement.class;
    }

    private FieldSpec parameterSpec(Parameter p) {
        return new FieldSpec(snakeCase(p.getName()), null, p.getType(), p.getParameterizedType(),
                isNullable(p), fieldMeta.read(p));
    }

    private List<FieldSpec> beanSpecs(Class<?> beanType) {
        if (beanType.isRecord()) return recordSpecs(beanType, false);
        List<FieldSpec> specs = new ArrayList<>();
        for (Field f : beanType.getDeclaredFields()) {
            int mods = f.getModifiers();
            if (Modifier.isStatic(mods) || Modifier.isTransient(mods) || f.isSynthetic()) continue;
            f.setAccessible(true);
            specs.add(new FieldSpec(snakeCase(f.getName()), f, f.getType(), f.getGenericType(),
                    isNullable(f), fieldMeta.read(f)));
        }
        return specs;
    }

    private List<FieldSpec> recordSpecs(Class<?> type, boolean optional) {
        var names = new HashSet<String>();
        return Arrays.stream(recordConstructor(type).getParameters()).map(parameter -> {
            var spec = parameterSpec(parameter);
            if (!names.add(spec.name()))
                throw new IllegalArgumentException("Duplicate input field " + spec.name() + " in " + type.getName());
            if (!optional) return spec;
            if (spec.rawType().isPrimitive() && !spec.meta().hasDefault())
                throw new IllegalArgumentException("Optional input " + spec.name() + " needs a reference type or a default");
            return new FieldSpec(spec.name(), null, spec.rawType(), spec.genericType(), true, spec.meta());
        }).toList();
    }

    private static Constructor<?> recordConstructor(Class<?> type) {
        if (!type.isRecord()) throw new IllegalArgumentException("Expected an input record: " + type.getName());
        try {
            var components = type.getRecordComponents();
            var constructor = type.getDeclaredConstructor(Arrays.stream(components).map(c -> c.getType()).toArray(Class<?>[]::new));
            constructor.setAccessible(true);
            return constructor;
        } catch (NoSuchMethodException impossible) {
            throw new IllegalArgumentException("Cannot bind input record " + type.getName(), impossible);
        }
    }

    public JsonObject inputRecordSchema(Class<? extends Record> type) {
        return objectSchema(recordSpecs(type, true));
    }

    public <A extends Record> A bindInputRecord(Class<A> type, JsonObject args) {
        return type.cast(instantiateRecord(type, args, true));
    }

    public <T> T bindBean(Class<T> type, JsonObject args) {
        return type.cast(instantiateBean(type, args == null ? new JsonObject() : args));
    }

    private Object instantiateRecord(Class<?> type, JsonObject args, boolean optional) {
        var specs = recordSpecs(type, optional);
        var values = specs.stream().map(spec -> bindField(args, spec)).toArray();
        try {
            return recordConstructor(type).newInstance(values);
        } catch (InvocationTargetException wrapped) {
            if (wrapped.getCause() instanceof RuntimeException error) throw error;
            throw new IllegalStateException(wrapped.getCause());
        } catch (ReflectiveOperationException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private Object instantiateBean(Class<?> beanType, JsonObject obj) {
        if (beanType.isRecord()) return instantiateRecord(beanType, obj, false);
        try {
            Constructor<?> ctor = beanType.getDeclaredConstructor();
            ctor.setAccessible(true);
            Object instance = ctor.newInstance();
            for (FieldSpec spec : beanSpecs(beanType)) {
                spec.beanField.set(instance, bindField(obj, spec));
            }
            return instance;
        } catch (ReflectiveOperationException err) {
            if (err instanceof InvocationTargetException ite && ite.getCause() instanceof RuntimeException re) throw re;
            throw new IllegalStateException(err);
        }
    }

    private Object bindField(JsonObject args, FieldSpec spec) {
        JsonFieldMeta meta = spec.meta;
        String key = spec.name;
        Class<?> type = spec.rawType;
        boolean present = args != null && args.has(key);
        if (!present) {
            if (meta.hasDefault()) return parseDefault(type, meta.defaultValueOrEmpty());
            if (!spec.required()) return null;
            String hint = meta.descriptionOrEmpty();
            if (!hint.isEmpty()) throw values.invalidArgument(hint);
            if (type == Boolean.class || type == boolean.class) return values.flag(args, key);
            if (isNumeric(type)) return values.number(args, key, -30_000_000, 30_000_000);
            throw values.invalidArgument("Expected " + key);
        }
        JsonElement raw = args.get(key);
        if (type == JsonElement.class) return raw;
        if (type == Boolean.class || type == boolean.class) return values.flag(args, key);
        if (type == Integer.class || type == int.class) {
            double min = !Double.isNaN(meta.minimum()) ? meta.minimum() : -30_000_000.0;
            double max = !Double.isNaN(meta.maximum()) ? meta.maximum() : 30_000_000.0;
            return values.wholeInt(args, key, min, max, "Expected whole number " + key);
        }
        if (type == Long.class || type == long.class) {
            long n = values.wholeLong(raw, key);
            if (!Double.isNaN(meta.minimum()) && n < (long) meta.minimum()
                    || !Double.isNaN(meta.maximum()) && n > (long) meta.maximum())
                throw values.invalidArgument("Invalid " + key);
            return n;
        }
        if (type == Double.class || type == double.class || type == Float.class || type == float.class) {
            double min = !Double.isNaN(meta.minimum()) ? meta.minimum() : -30_000_000.0;
            double max = !Double.isNaN(meta.maximum()) ? meta.maximum() : 30_000_000.0;
            Double n = values.number(args, key, min, max);
            if (type == Float.class || type == float.class) return n.floatValue();
            return n;
        }
        if (type.isEnum()) return parseEnum(type, raw, key);
        if (type == String.class) {
            String errMsg = !meta.descriptionOrEmpty().isEmpty() ? meta.descriptionOrEmpty() : "Expected " + key;
            if (raw == null || !raw.isJsonPrimitive() || !raw.getAsJsonPrimitive().isString())
                throw values.invalidArgument(errMsg);
            String text = raw.getAsString();
            String pat = meta.patternOrEmpty();
            if (!pat.isEmpty() && !Pattern.matches(pat, text)) throw values.invalidArgument(errMsg);
            int length = text.codePointCount(0, text.length());
            int minLen = meta.minLength();
            int maxLen = meta.maxLength();
            if (minLen > 0 && length < minLen || maxLen != Integer.MAX_VALUE && length > maxLen)
                throw values.invalidArgument("Invalid length for " + key);
            return text;
        }
        if (type == Map.class) {
            if (raw == null || !raw.isJsonObject()) throw values.invalidArgument("Expected object " + key);
            return JsonArgumentValues.toMap(raw.getAsJsonObject());
        }
        if (type == List.class) {
            if (raw == null || !raw.isJsonArray()) throw values.invalidArgument("Expected array " + key);
            JsonArray arr = raw.getAsJsonArray();
            Class<?> elemType = firstTypeArg(spec.genericType, String.class);
            List<Object> items = new ArrayList<>(arr.size());
            for (JsonElement el : arr) {
                if (elemType.isEnum()) items.add(parseEnum(elemType, el, key));
                else if (isJavaBeanType(elemType)) {
                    if (el == null || !el.isJsonObject()) throw values.invalidArgument("Expected object items in " + key);
                    items.add(instantiateBean(elemType, el.getAsJsonObject()));
                } else if (el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) items.add(el.getAsString());
                else throw values.invalidArgument("Expected string items in " + key);
            }
            return List.copyOf(items);
        }
        if (isJavaBeanType(type)) {
            if (raw == null || !raw.isJsonObject()) throw values.invalidArgument("Expected object " + key);
            return instantiateBean(type, raw.getAsJsonObject());
        }
        throw new IllegalStateException("Unsupported parameter type: " + type);
    }

    private Object parseEnum(Class<?> enumType, JsonElement raw, String key) {
        if (raw == null || !raw.isJsonPrimitive() || !raw.getAsJsonPrimitive().isString())
            throw values.invalidArgument("Expected " + key);
        String text = raw.getAsString();
        for (Object constant : enumType.getEnumConstants()) {
            if (((Enum<?>) constant).name().toLowerCase(Locale.ROOT).equals(text)) return constant;
        }
        throw values.invalidArgument("Invalid " + key + ": " + text);
    }

    private static Object parseDefault(Class<?> type, String raw) {
        if (type == Boolean.class || type == boolean.class) return Boolean.parseBoolean(raw);
        if (type == Integer.class || type == int.class) return Integer.parseInt(raw);
        if (type == Long.class || type == long.class) return Long.parseLong(raw);
        if (type == Double.class || type == double.class) return Double.parseDouble(raw);
        if (type == Float.class || type == float.class) return Float.parseFloat(raw);
        if (type.isEnum()) {
            for (Object c : type.getEnumConstants())
                if (((Enum<?>) c).name().toLowerCase(Locale.ROOT).equals(raw)) return c;
        }
        return raw;
    }

    private static boolean isNumeric(Class<?> type) {
        return type == Integer.class || type == int.class || type == Long.class || type == long.class
                || type == Double.class || type == double.class || type == Float.class || type == float.class;
    }

    public JsonObject beanSchema(Class<?> beanType) {
        return objectSchema(beanSpecs(beanType));
    }

    private JsonObject objectSchema(List<FieldSpec> specs) {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        JsonObject props = new JsonObject();
        JsonArray required = new JsonArray();
        for (FieldSpec spec : specs) {
            props.add(spec.name, propertySchema(spec));
            if (spec.required()) required.add(spec.name);
        }
        schema.add("properties", props);
        if (!required.isEmpty()) schema.add("required", required);
        schema.addProperty("additionalProperties", false);
        return schema;
    }

    private JsonObject propertySchema(FieldSpec spec) {
        Class<?> type = spec.rawType;
        JsonFieldMeta meta = spec.meta;
        if (isJavaBeanType(type)) {
            JsonObject nested = beanSchema(type);
            String desc = meta.descriptionOrEmpty();
            if (!desc.isEmpty()) nested.addProperty("description", desc);
            return nested;
        }
        JsonObject prop = new JsonObject();
        if (type == Integer.class || type == int.class || type == Long.class || type == long.class) {
            prop.addProperty("type", "integer");
            if (!Double.isNaN(meta.minimum())) prop.addProperty("minimum", (long) meta.minimum());
            if (!Double.isNaN(meta.maximum())) prop.addProperty("maximum", (long) meta.maximum());
            if (meta.hasDefault()) prop.addProperty("default", Long.parseLong(meta.defaultValueOrEmpty()));
        } else if (type == Double.class || type == double.class || type == Float.class || type == float.class) {
            prop.addProperty("type", "number");
            if (!Double.isNaN(meta.minimum())) prop.addProperty("minimum", meta.minimum());
            if (!Double.isNaN(meta.maximum())) prop.addProperty("maximum", meta.maximum());
            if (meta.hasDefault()) prop.addProperty("default", Double.parseDouble(meta.defaultValueOrEmpty()));
        } else if (type == Boolean.class || type == boolean.class) {
            prop.addProperty("type", "boolean");
            if (meta.hasDefault()) prop.addProperty("default", Boolean.parseBoolean(meta.defaultValueOrEmpty()));
        } else if (type.isEnum()) {
            prop.addProperty("type", "string");
            prop.add("enum", enumValues(type));
            if (meta.hasDefault()) prop.addProperty("default", meta.defaultValueOrEmpty());
        } else if (type == String.class) {
            prop.addProperty("type", "string");
            int minLen = meta.minLength();
            int maxLen = meta.maxLength();
            if (minLen > 0) prop.addProperty("minLength", minLen);
            if (maxLen != Integer.MAX_VALUE) prop.addProperty("maxLength", maxLen);
            String pat = meta.patternOrEmpty();
            if (!pat.isEmpty()) prop.addProperty("pattern", pat);
            if (meta.hasDefault()) prop.addProperty("default", meta.defaultValueOrEmpty());
        } else if (type == Map.class) {
            prop.addProperty("type", "object");
        } else if (type == List.class) {
            prop.addProperty("type", "array");
            Class<?> elemType = firstTypeArg(spec.genericType, String.class);
            JsonObject items = new JsonObject();
            if (isJavaBeanType(elemType)) items = beanSchema(elemType);
            else if (elemType.isEnum()) {
                items.addProperty("type", "string");
                items.add("enum", enumValues(elemType));
            } else items.addProperty("type", "string");
            prop.add("items", items);
        }
        String desc = meta.descriptionOrEmpty();
        if (!desc.isEmpty()) prop.addProperty("description", desc);
        return prop;
    }

    private static JsonArray enumValues(Class<?> enumType) {
        JsonArray arr = new JsonArray();
        for (Object constant : enumType.getEnumConstants())
            arr.add(((Enum<?>) constant).name().toLowerCase(Locale.ROOT));
        return arr;
    }

    private static Class<?> firstTypeArg(Type genericType, Class<?> fallback) {
        if (genericType instanceof ParameterizedType pt && pt.getActualTypeArguments().length == 1
                && pt.getActualTypeArguments()[0] instanceof Class<?> c) return c;
        return fallback;
    }
}