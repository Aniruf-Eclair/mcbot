package mcbot.attention.information;

import static mcbot.attention.information.TaggedFrame.*;
import static mcbot.attention.information.TaggedObservation.nonObservation;
import static mcbot.common.information.enums.MethodTag.*;
import static mcbot.common.information.enums.ParamTag.*;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import mcbot.attention.information.domain.Appearance;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

/** Only compare rows whose full public shape we understand. Extra facts must never disappear silently. */
public final class TaggedDisplay {
    private static final Pattern TYPE_KEY = Pattern.compile("(?:[a-z0-9_.-]+:)?[a-z0-9_./-]+");
    private static final Set<ParamTag> KNOWN = Set.of(TYPE, DIRECTION, DISTANCE, VISIBILITY, REFERENCE, RISK);
    private static final ClassValue<Map<ParamTag, Field>> SHAPE = new ClassValue<>() {
        @Override protected Map<ParamTag, Field> computeValue(Class<?> type) {
            var result = new EnumMap<ParamTag, Field>(ParamTag.class);
            for (var c = type; c != null; c = c.getSuperclass()) {
                for (var field : c.getDeclaredFields()) {
                    int flags = field.getModifiers();
                    if (Modifier.isStatic(flags) || Modifier.isTransient(flags) || field.isSynthetic()) continue;
                    var info = field.getAnnotation(InfoParam.class);
                    if (info == null || nonObservation(field)) return Map.of();
                    var tag = tagged(field, ORIENTATION, EVIDENCE) ? ORIENTATION
                            : info.value().length == 1 && KNOWN.contains(info.value()[0]) ? info.value()[0] : null;
                    if (tag == null || result.put(tag, field) != null || !field.trySetAccessible()) return Map.of();
                }
            }
            return result;
        }
    };

    private TaggedDisplay() {}

    static Map<ParamTag, Field> shape(Class<?> type) {
        return SHAPE.get(type);
    }

    public static boolean block(Field field) {
        return topic(field, BLOCK);
    }

    @InfoMethod(OBSERVATION)
    public static Appearance appearance(@InfoParam(EVIDENCE) Object row, @InfoParam(POSITION) Vec3d point,
            @InfoParam(THREAT) boolean confirmedThreat)
            throws IllegalAccessException {
        return appearance(row, point, confirmedThreat, false);
    }

    @InfoMethod(OBSERVATION)
    static Appearance appearance(@InfoParam(EVIDENCE) Object row, @InfoParam(POSITION) Vec3d point,
            @InfoParam(THREAT) boolean confirmedThreat, boolean keepOrientation) throws IllegalAccessException {
        var fields = SHAPE.get(row.getClass());
        // Threats need geometry for recall but are never compacted. The image path preserves orientation in text.
        if (!confirmedThreat && (fields.containsKey(RISK) && fields.get(RISK).get(row) != null
                || !keepOrientation && fields.containsKey(ORIENTATION) && fields.get(ORIENTATION).get(row) != null)) return null;
        var range = fields.get(DISTANCE);
        if (range == null || !(range.get(row) instanceof Double distance) || !Double.isFinite(distance) || distance < 0)
            return null;
        Object type = fields.containsKey(TYPE) ? fields.get(TYPE).get(row) : null;
        Object direction = fields.containsKey(DIRECTION) ? fields.get(DIRECTION).get(row) : null;
        Object visibility = fields.containsKey(VISIBILITY) ? fields.get(VISIBILITY).get(row) : null;
        Object reference = fields.containsKey(REFERENCE) ? fields.get(REFERENCE).get(row) : null;
        if (reference != null && (!(reference instanceof String id) || id.isBlank() || id.length() > 128)
                || type != null && (!(type instanceof String key) || key.length() > 96 || !TYPE_KEY.matcher(key).matches())
                || direction != null && (!(direction instanceof Enum<?> e) || e.name().length() > 32)
                || fields.containsKey(VISIBILITY) && !(visibility instanceof Enum<?>)) return null;
        var category = new Appearance.Category((String) type, direction == null ? null : ((Enum<?>) direction).name(),
                visibility == null ? null : ((Enum<?>) visibility).name(), reference != null);
        return new Appearance(category, distance, point);
    }

    @InfoMethod(OUTCOME)
    public static long completion(@InfoParam(RESULT) Object result, @InfoParam(SUBJECT) Object expected)
            throws IllegalAccessException {
        if (expected == null || nonObservation(result.getClass())) return -1;
        var owner = unique(result, f -> topic(f, SELF) && tagged(f, SUBJECT, REFERENCE));
        var time = unique(result, f -> topic(f, SELF) && tagged(f, SAMPLE_TICK, CURRENT)
                && f.getAnnotation(InfoParam.class).unit() == InfoUnit.TICK);
        if (!internal(owner) || !internal(time) || owner.get(result) != expected) return -1;
        for (var field : fields(result)) {
            if (tagged(field, RESULT) && (field.getType() == boolean.class || field.getType() == Boolean.class)
                    && !Boolean.TRUE.equals(field.get(result))) return -1;
        }
        return time.get(result) instanceof Long tick ? tick : -1;
    }

    private static boolean internal(Field field) {
        return field != null && Modifier.isPrivate(field.getModifiers()) && Modifier.isTransient(field.getModifiers());
    }
}
