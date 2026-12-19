package mcbot.mcp.wire;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import mcbot.common.basic.BasicResult;
import mcbot.common.http.JsonArgumentValues;
import mcbot.common.http.ReflectiveTool;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.result.append.ResultAppendManager;
import mcbot.common.result.append.ResultAppendScope;
import mcbot.common.result.append.domain.ResultAppend;
import mcbot.mcp.exception.McpException;

/**
 * Protocol boundary serializer for JavaBean domain entities.
 * Protocol flattening, field naming, and explicit-null rules live here.
 */
public final class ModJson {
    private static final List<String> SUMMARY_FIELDS = List.of(
            "id", "kind", "action", "status", "state", "operation", "expected_call_id", "expires_at_ms",
            "request_message_id", "message_id", "lua_program_id", "task_id", "body_task_ids", "archived", "last_status",
            "reason_code", "reason", "error", "done", "total", "remaining", "mined", "picked_up",
            "item", "count", "total_count", "used", "free", "queued_count", "queue_paused",
            "name", "path", "revision", "exists", "changed", "ok", "success", "arrival_result",
            "chat_status", "lua_status", "lua_queued", "lua_awaiting_trigger");
    private static final Set<String> FLAT_FIELDS = Set.of(
            "PlayerStateView.base",
            "PlayerStateView.water",
            "ObservationView.state",
            "TaskView.excavateStop",
            "WorldEvent.chat");

    private static final Set<String> KEEP_NULL_FIELDS = Set.of(
            "CellBlock.block",
            "TerrainSector.horizontal",
            "TerrainSector.upward",
            "TerrainSector.downward",
            "TerrainSummary.coverDepth",
            "TerrainSummary.overheadClearance",
            "WaterSurfaceState.surfaceBlocked",
            "HandsView.main",
            "HandsView.off",
            "InventorySlotChange.before",
            "InventorySlotChange.after",
            "ExcavateStop.movementDelta",
            "ExcavateStop.nearbyBlocks",
            "ExcavateStop.nearbyBlockSnapshot",
            "MotionPrediction.crosshairBlock",
            "TaskQueueView.current",
            "Stack.durabilityRemaining");

    private static final Set<String> CAMEL_CASE_FIELDS = Set.of(
            "McpClientInfo.lastSeen",
            "McpClientInfo.lastTool");

    private static final Gson GSON = new GsonBuilder()
            .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
            .create();

    private ModJson() {}

    public static String stringify(Object value) {
        return toTree(value).toString();
    }

    public static JsonObject contextSummary(Object value, JsonElement wire) {
        var summary = new JsonObject();
        if (wire instanceof JsonObject fields) {
            for (var key : SUMMARY_FIELDS) addSummaryField(summary, key, fields.get(key));
            for (var key : List.of("action", "operation", "current", "breakpoint", "result")) {
                if (!(fields.get(key) instanceof JsonObject child)) continue;
                var detail = new JsonObject();
                for (var property : SUMMARY_FIELDS) addSummaryField(detail, property, child.get(property));
                if (detail.size() > 0) summary.add(key, detail);
            }
            for (var key : List.of("slots", "items", "methods", "entries", "queued", "recent", "files")) {
                if (fields.get(key) instanceof JsonArray list) summary.addProperty(key + "_count", list.size());
            }
            for (var key : List.of("position", "target", "arrived_at", "destination")) {
                if (!summary.has(key) && fields.get(key) instanceof JsonObject position) {
                    var coordinates = new JsonObject();
                    for (var axis : List.of("x", "y", "z")) {
                        if (position.get(axis) instanceof JsonPrimitive number && number.isNumber()) coordinates.add(axis, number);
                    }
                    if (coordinates.size() == 3) summary.add(key, coordinates);
                }
            }
            if (fields.get("result") instanceof JsonPrimitive primitive &&
                    (!primitive.isString() || fields.has("action") && primitive.getAsString().matches("[A-Za-z][A-Za-z0-9_]{0,63}")))
                addSummaryField(summary, "result", primitive);
            if (summary.size() == 0 && fields.size() > 0) summary.addProperty("field_count", fields.size());
        } else if (wire instanceof JsonArray array) {
            summary.addProperty("count", array.size());
        } else if (wire instanceof JsonPrimitive scalar && !scalar.isString()) {
            addSummaryField(summary, "value", scalar);
        }
        return summary;
    }

    private static void addSummaryField(JsonObject summary, String key, JsonElement value) {
        if (value == null || value.isJsonNull()) return;
        if ((key.equals("reason") || key.equals("error")) && value instanceof JsonPrimitive text && text.isString()) {
            String detail = text.getAsString();
            summary.addProperty(key, detail.substring(0, Math.min(200, detail.length())));
        } else if (value.toString().length() <= 320) summary.add(key, value.deepCopy());
    }

    public static JsonElement attachmentTree(Object attachment) {
        return strict(toTree(attachment).deepCopy());
    }

    // Validate strict JSON before putting an independent attachment on the wire.
    private static JsonElement strict(JsonElement json) {
        try (var writer = new JsonWriter(Writer.nullWriter())) {
            GSON.getAdapter(JsonElement.class).write(writer, json);
            return json;
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    public static <T> T parse(String json, Class<T> type) {
        return GSON.fromJson(json, type);
    }

    public static <T> T fromTree(JsonElement element, Class<T> type) {
        return GSON.fromJson(element, type);
    }

    public static JsonObject parseObject(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    public static Map<String, Object> toMap(JsonObject obj) {
        return JsonArgumentValues.toMap(obj);
    }

    public static JsonElement toTree(Object value) {
        return toTree(value, null);
    }

    /** Only tool results supply an invocation snapshot. Ordinary serialization never sees another call's data. */
    public static JsonElement toTree(Object value, ResultAppendScope.Snapshot attachments) {
        return toTree(value, attachments, Map.of());
    }

    /** Only change the display order. The same row objects keep their own nested attachments. */
    public static JsonElement toTree(Object value, ResultAppendScope.Snapshot attachments,
                                     Map<Field, List<Integer>> ordering) {
        var ordered = orderedLists(value, ordering, null, false);
        return new TreeWriter(attachments, value, ordered == null ? Map.of() : ordered).tree(value);
    }

    /** Null rejects the entire optional view. The caller still holds the immutable business snapshot. */
    public static JsonElement modelTree(Object value, ResultAppendScope.Snapshot attachments,
                                        Map<Field, List<Integer>> ordering, ResultAppend addition) {
        return modelTree(value, attachments, ordering, addition, false);
    }

    /** A host-installed policy owns selection and order, subject to the same wire visibility checks. */
    public static JsonElement trustedModelTree(Object value, ResultAppendScope.Snapshot attachments,
                                               Map<Field, List<Integer>> ordering, ResultAppend addition) {
        return modelTree(value, attachments, ordering, addition, true);
    }

    private static JsonElement modelTree(Object value, ResultAppendScope.Snapshot attachments,
                                         Map<Field, List<Integer>> ordering, ResultAppend addition, boolean trusted) {
        if (ordering.isEmpty() && addition == null) return null;
        if (value == null || (!trusted && value.getClass().isRecord()) || value instanceof Collection<?>
                || value instanceof Map<?, ?> || value instanceof Enum<?>) return null;
        var ordered = orderedLists(value, ordering, attachments, trusted);
        if (ordered == null) return null;
        if (addition != null) {
            if (!(value instanceof BasicResult target)) return null;
            var derived = attachments.withAppend(target, addition);
            if (derived == attachments) return null;
            attachments = derived;
        }
        var tree = new TreeWriter(attachments, value, ordered).tree(value);
        return addition == null ? tree : strict(tree);
    }

    /** The legacy order-only entry point never grants removal, even on a filterable field. */
    private static Map<Field, List<?>> orderedLists(Object root, Map<Field, List<Integer>> ordering,
                                                    ResultAppendScope.Snapshot filterScope, boolean trusted) {
        try {
            if (ordering == null || ordering.isEmpty()) return Map.of();
            if (!trusted && root.getClass().isRecord()) return null;
            var lists = new LinkedHashMap<Field, List<?>>();
            for (var entry : ordering.entrySet()) {
                var field = entry.getKey();
                var info = field.getAnnotation(InfoParam.class);
                boolean filter = filterScope != null && (trusted || info != null && info.filterable());
                boolean sort = trusted || info != null && info.sortable();
                if ((!sort && !filter) || !field.getDeclaringClass().isInstance(root)
                        || !serializes(field) || flattens(field) || !field.trySetAccessible()) return null;
                Object source = root.getClass().isRecord() ? readRecordComponent(root, field) : field.get(root);
                if (!(source instanceof List<?> rows)) return null;
                var indices = entry.getValue();
                if (indices.size() > rows.size() || !filter && indices.size() != rows.size()) return null;
                var items = rows.toArray();
                var seen = new boolean[items.length];
                var ordered = new ArrayList<>(indices.size());
                int previous = -1;
                for (int i : indices) {
                    if (i < 0 || i >= items.length || seen[i] || !sort && i < previous) return null;
                    seen[i] = true;
                    previous = i;
                    ordered.add(items[i]);
                }
                if (ordered.size() != items.length) {
                    if (!filter) return null;
                    // Hiding a row must not mask a broken tool result or discard a nested business note.
                    var omitted = new TreeWriter(filterScope, root, Map.of());
                    for (int i = 0; i < items.length; i++) {
                        if (!seen[i]) omitted.tree(items[i]);
                    }
                    if (omitted.foundAttachment) return null;
                }
                if (lists.put(field, ordered) != null) return null;
            }
            return lists;
        } catch (IllegalAccessException | RuntimeException invalid) {
            return null;
        }
    }

    private static final class TreeWriter {
        private final ResultAppendScope.Snapshot attachments;
        private final Set<Object> active;
        private final Object root;
        private final Map<Field, List<?>> orderedLists;
        private boolean foundAttachment;

        private TreeWriter(ResultAppendScope.Snapshot attachments, Object root, Map<Field, List<?>> orderedLists) {
            this.attachments = attachments == null || attachments.isEmpty() ? null : attachments;
            active = attachments == null ? null : Collections.newSetFromMap(new IdentityHashMap<>());
            this.root = orderedLists.isEmpty() ? null : root;
            this.orderedLists = orderedLists;
        }

        private ResultAppendManager<?> viewOf(Object value) {
            return attachments != null && value instanceof BasicResult target ? attachments.viewOf(target) : null;
        }

        private JsonElement tree(Object value) {
            return tree(value, viewOf(value), null);
        }

        private JsonElement tree(Object value, ResultAppendManager<?> view, BiConsumer<Object, JsonElement> flattenInto) {
            if (value == null) return JsonNull.INSTANCE;
            if (value instanceof JsonElement el) return el;
            if (value instanceof String s) return new JsonPrimitive(s);
            if (value instanceof Number n) return new JsonPrimitive(n);
            if (value instanceof Boolean b) return new JsonPrimitive(b);
            if (value instanceof Enum<?> e) return GSON.toJsonTree(e);
            if (active != null && !active.add(value)) throw McpException.invalidState("Circular tool result");
            try {
                if (value instanceof Collection<?> list) {
                    JsonArray arr = new JsonArray();
                    for (Object item : list) arr.add(tree(item));
                    return arr;
                }
                if (!(value instanceof Map<?, ?>) && value.getClass().getName().startsWith("java."))
                    return GSON.toJsonTree(value);
                // Ordinary output writes directly to Gson. Only attachment views need to defer names.
                var fields = attachments == null ? null : new LinkedHashMap<Object, JsonElement>();
                var object = new JsonObject();
                BiConsumer<Object, JsonElement> out = fields == null
                        ? (key, child) -> object.add((String) key, child) : fields::put;
                if (value instanceof Map<?, ?> map) {
                    map.forEach((key, child) -> out.accept(String.valueOf(key), tree(child)));
                } else {
                    writeFields(value, value.getClass(), out);
                }
                if (fields == null) return object;
                return withAttachments(object, fields, view, flattenInto);
            } finally {
                if (active != null) active.remove(value);
            }
        }

        // Keep generated keys anonymous until all flattened fields and business names are known.
        private JsonObject withAttachments(JsonObject object, Map<Object, JsonElement> fields,
                                           ResultAppendManager<?> view, BiConsumer<Object, JsonElement> flattenInto) {
            Collection<Map.Entry<Object, JsonElement>> members = fields.entrySet();
            if (view != null) {
                foundAttachment = true;
                members = view.orderedFields(List.copyOf(members), relation -> Map.entry(new Object(),
                        tree(relation.getResult(), attachments.viewOf(view, relation), null)));
            }
            if (flattenInto != null) {
                for (var member : members) flattenInto.accept(member.getKey(), member.getValue());
                return null;
            }
            int next = 1;
            for (var member : members) {
                String name;
                if (member.getKey() instanceof String key) name = key;
                else {
                    do {
                        name = next == 1 ? "append" : "append_" + next;
                        next++;
                    } while (fields.containsKey(name));
                }
                object.add(name, member.getValue());
            }
            return object;
        }

        private void writeFields(Object bean, Class<?> type, BiConsumer<Object, JsonElement> out) {
            String simpleName = type.getSimpleName();
            if (type.isRecord()) {
                for (RecordComponent rc : type.getRecordComponents()) {
                    String ruleKey = simpleName + "." + rc.getName();
                    var ordered = bean == root ? orderedRecordField(rc) : null;
                    Object fieldVal = ordered != null ? ordered : readRecordComponent(bean, rc);
                    writeMember(out, snakeCase(rc.getName()), fieldVal, keepsNull(ruleKey), flattens(ruleKey));
                }
                return;
            }
            if (type.getSuperclass() != null && type.getSuperclass() != Object.class) {
                writeFields(bean, type.getSuperclass(), out);
            }
            for (Field field : type.getDeclaredFields()) {
                if (!serializes(field)) continue;
                field.setAccessible(true);
                try {
                    var ordered = bean == root ? orderedLists.get(field) : null;
                    Object fieldVal = ordered != null ? ordered : field.get(bean);
                    writeMember(out, fieldName(field), fieldVal, keepsNull(fieldKey(field)), flattens(field));
                } catch (IllegalAccessException impossible) {
                    throw McpException.invalidState("Cannot read tool result field", impossible);
                }
            }
        }

        private List<?> orderedRecordField(RecordComponent component) {
            for (var field : orderedLists.entrySet()) {
                if (field.getKey().getName().equals(component.getName())) return field.getValue();
            }
            return null;
        }

        private void writeMember(BiConsumer<Object, JsonElement> out, String key, Object val, boolean keepNull, boolean flat) {
            if (val == null) {
                if (keepNull) out.accept(key, JsonNull.INSTANCE);
                return;
            }
            var child = tree(val, viewOf(val), flat ? out : null);
            if (child == null) return; // Object members were flattened directly.
            if (flat && child.isJsonObject()) {
                child.getAsJsonObject().entrySet().forEach(e -> out.accept(e.getKey(), e.getValue()));
            } else {
                out.accept(key, child);
            }
        }
    }

    public static boolean serializes(Field field) {
        int mods = field.getModifiers();
        return !Modifier.isStatic(mods) && !Modifier.isTransient(mods) && !field.isSynthetic();
    }

    public static String fieldName(Field field) {
        return CAMEL_CASE_FIELDS.contains(fieldKey(field)) ? field.getName() : snakeCase(field.getName());
    }

    public static boolean flattens(Field field) { return flattens(fieldKey(field)); }

    public static boolean keepsNull(Field field) { return keepsNull(fieldKey(field)); }

    private static String fieldKey(Field field) {
        return field.getDeclaringClass().getSimpleName() + "." + field.getName();
    }

    private static boolean flattens(String key) { return FLAT_FIELDS.contains(key); }

    private static boolean keepsNull(String key) { return KEEP_NULL_FIELDS.contains(key); }

    private static Object readRecordComponent(Object bean, RecordComponent rc) {
        try {
            var accessor = rc.getAccessor();
            accessor.setAccessible(true);
            return accessor.invoke(bean);
        } catch (ReflectiveOperationException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static Object readRecordComponent(Object bean, Field field) {
        for (var component : bean.getClass().getRecordComponents()) {
            if (component.getName().equals(field.getName())) return readRecordComponent(bean, component);
        }
        return null;
    }

    public static String snakeCase(String camel) {
        return ReflectiveTool.snakeCase(camel);
    }
}
