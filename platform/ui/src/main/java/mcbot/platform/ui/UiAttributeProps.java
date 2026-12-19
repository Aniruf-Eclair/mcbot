package mcbot.platform.ui;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses XML tag attributes into {@link UiHost} public prop fields when embedding components. */
public final class UiAttributeProps {
    private static final Pattern PARENT_FIELD_REF = Pattern.compile("^\\{([A-Za-z_][A-Za-z0-9_]*)}$");
    private static final Set<String> RESERVED = Set.of(
            "id",
            "pos",
            "size",
            "align",
            "visible",
            "enabled",
            "padding",
            "onhoverid",
            "tooltip",
            "cursor",
            "xmlns",
            "xmlns:xsi",
            "xsi:nonamespaceschemalocation");

    private UiAttributeProps() {}

    public static boolean isReserved(final String attributeName) {
        return RESERVED.contains(attributeName.toLowerCase(Locale.ROOT));
    }

    public static String resolveAttributeValue(final String rawValue, final UiHost parent) {
        if (rawValue == null || parent == null) {
            return rawValue;
        }
        final Matcher matcher = PARENT_FIELD_REF.matcher(rawValue.trim());
        if (!matcher.matches()) {
            return rawValue;
        }
        final String fieldName = matcher.group(1);
        return UiTemplateContext.templateValueByName(parent, fieldName);
    }

    public static Field publicPropField(final Class<?> hostClass, final String name) {
        try {
            final Field field = hostClass.getField(name);
            if (Modifier.isStatic(field.getModifiers())) {
                return null;
            }
            final Class<?> type = field.getType();
            if (type != String.class && type != int.class && type != Integer.class) {
                return null;
            }
            return field;
        } catch (final NoSuchFieldException e) {
            return null;
        }
    }

    public static void writePropField(final Field field, final UiHost host, final String text) {
        final Class<?> type = field.getType();
        try {
            if (type == String.class) {
                field.set(host, text);
                return;
            }
            if (type == int.class) {
                field.setInt(host, UiFieldParsing.parseIntOrDefault(text, field.getInt(host), 0));
                return;
            }
            if (type == Integer.class) {
                field.set(host, UiFieldParsing.parseIntegerOrNull(text, (Integer) field.get(host)));
            }
        } catch (final IllegalAccessException e) {
            throw new UiException("Cannot write prop field " + field.getName(), e);
        }
    }
}