package mcbot.platform.ui;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Builds template placeholder maps from a host's public template fields. */
public final class UiTemplateContext {
    private UiTemplateContext() {}

    public static Map<String, String> templateFieldsFromHost(Object host) {
        if (host == null) {
            return Collections.emptyMap();
        }
        final Map<String, String> values = new LinkedHashMap<>();
        for (Field field : host.getClass().getFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            final String text = templateValue(field, host);
            if (text != null) {
                values.put(field.getName(), text);
            }
        }
        return values;
    }

    public static String templateValueByName(final Object host, final String fieldName) {
        if (host == null) {
            return "";
        }
        try {
            final Field field = host.getClass().getField(fieldName);
            if (Modifier.isStatic(field.getModifiers())) {
                return "";
            }
            final String text = templateValue(field, host);
            return text != null ? text : "";
        } catch (final NoSuchFieldException e) {
            return "";
        }
    }

    static String templateValue(Field field, Object host) {
        Bind binding = field.getAnnotation(Bind.class);
        if (binding != null && binding.password()) return null;
        final Class<?> type = field.getType();
        if (type != String.class && type != int.class && type != Integer.class) {
            return null;
        }
        try {
            final Object value = field.get(host);
            if (value == null) {
                return "";
            }
            return value.toString();
        } catch (IllegalAccessException e) {
            throw new UiException("Cannot read template field " + field.getName(), e);
        }
    }
}