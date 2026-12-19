package mcbot.common.json.table.mapper;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import mcbot.common.exception.CommonException;
import mcbot.common.json.table.annotation.JsonId;
import mcbot.common.json.table.annotation.JsonTable;
import mcbot.common.json.table.domain.JsonTableRaw;
import mcbot.common.json.table.query.JsonQuery;

final class JsonTableEntityMeta<T> {

    private final Class<T> type;
    private final Field idField;
    private final Map<String, Field> fieldsByName = new HashMap<>();

    private JsonTableEntityMeta(Class<T> type, Field idField) {
        this.type = type;
        this.idField = idField;
        Class<?> cursor = type;
        while (cursor != null && cursor != Object.class) {
            for (Field field : cursor.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                field.setAccessible(true);
                fieldsByName.putIfAbsent(field.getName(), field);
            }
            cursor = cursor.getSuperclass();
        }
        idField.setAccessible(true);
    }

    static <T> JsonTableEntityMeta<T> of(Class<T> type) {
        if (!hasJsonTable(type)) {
            throw new CommonException(
                    "common.json_table.missing_json_table",
                    "Type " + type.getName() + " must be annotated with @JsonTable");
        }
        if (!JsonTableRaw.class.isAssignableFrom(type)) {
            throw new CommonException(
                    "common.json_table.must_extend_raw",
                    "Type " + type.getName() + " must extend JsonTableRaw");
        }
        Field idField = null;
        Class<?> cursor = type;
        while (cursor != null && cursor != Object.class) {
            for (Field field : cursor.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                if (hasJsonId(field)) {
                    if (idField != null) {
                        throw new CommonException(
                                "common.json_table.multiple_ids",
                                "At most one @JsonId field allowed on " + type.getName());
                    }
                    idField = field;
                }
            }
            cursor = cursor.getSuperclass();
        }
        if (idField == null) {
            Field fallback = fieldsByNameIncluding(type).get("id");
            if (fallback == null) {
                throw new CommonException(
                        "common.json_table.missing_json_id",
                        "No @JsonId (or field named 'id') on " + type.getName());
            }
            idField = fallback;
        }
        return new JsonTableEntityMeta<>(type, idField);
    }

    private static boolean hasJsonTable(Class<?> type) {
        return type.isAnnotationPresent(JsonTable.class)
                || type.isAnnotationPresent(mcbot.common.json.table.JsonTable.class);
    }

    private static boolean hasJsonId(Field field) {
        return field.isAnnotationPresent(JsonId.class)
                || field.isAnnotationPresent(mcbot.common.json.table.JsonId.class);
    }

    private static Map<String, Field> fieldsByNameIncluding(Class<?> type) {
        Map<String, Field> map = new HashMap<>();
        Class<?> cursor = type;
        while (cursor != null && cursor != Object.class) {
            for (Field field : cursor.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                map.putIfAbsent(field.getName(), field);
            }
            cursor = cursor.getSuperclass();
        }
        return map;
    }

    Class<T> type() {
        return type;
    }

    Object idValue(T row) {
        try {
            return idField.get(row);
        } catch (IllegalAccessException ex) {
            throw new CommonException("common.json_table.reflect", "Cannot read id on " + type.getName(), ex);
        }
    }

    Object fieldValue(T row, String fieldName) {
        Field field = fieldsByName.get(fieldName);
        if (field == null) {
            throw new CommonException(
                    "common.json_table.unknown_field",
                    "No field '" + fieldName + "' on " + type.getName());
        }
        try {
            return field.get(row);
        } catch (IllegalAccessException ex) {
            throw new CommonException(
                    "common.json_table.reflect",
                    "Cannot read field '" + fieldName + "' on " + type.getName(),
                    ex);
        }
    }

    boolean matches(T row, JsonQuery query) {
        for (JsonQuery.Criterion criterion : query.criteria()) {
            if (!Objects.equals(fieldValue(row, criterion.fieldName()), criterion.value())) {
                return false;
            }
        }
        return true;
    }
}