package mcbot.attention.information;

import static mcbot.common.information.enums.ParamTag.*;

import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import mcbot.attention.information.domain.InformationKey;
import mcbot.attention.information.domain.ObservationParam;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.information.enums.ParamTagKind;
import mcbot.common.spatial.Vec3d;

/** A short-lived reader. Only identity paths and explicitly tagged attribute containers are followed. */
final class TaggedObservation {
    private static final Set<MethodTag> NON_OBSERVATIONS =
            Set.of(MethodTag.PREDICTION, MethodTag.INTENTION, MethodTag.EXPECTATION);
    private static final ClassValue<Map<Field, Set<ParamTag>>> FIELDS = new ClassValue<>() {
        @Override protected Map<Field, Set<ParamTag>> computeValue(Class<?> type) {
            var fields = new HashMap<Field, Set<ParamTag>>();
            for (var c = type; c != null; c = c.getSuperclass()) {
                for (var field : c.getDeclaredFields()) {
                    var info = field.getAnnotation(InfoParam.class);
                    if (info == null || Modifier.isStatic(field.getModifiers())) continue;
                    var tags = Set.copyOf(List.of(info.value()));
                    if (relevant(tags)) {
                        field.trySetAccessible();
                        fields.put(field, tags);
                    }
                }
            }
            return Map.copyOf(fields);
        }
    };

    private UUID identity;
    private String dimension;
    private boolean hasPair;
    private int remaining = 64;
    // Only detached Double and Vec3d values. Identity may be encountered after the measurements.
    private final Map<ParamTag, Map<ParamTag, Object>> readings = new EnumMap<>(ParamTag.class);

    private static boolean spatial(ParamTag tag) {
        return tag == POSITION || tag == ORIENTATION || tag == VELOCITY;
    }

    private static boolean relevant(Set<ParamTag> tags) {
        boolean relevant = false;
        for (var tag : tags) {
            var kind = tag.getKind();
            if (tag == COLLECTION || (kind == ParamTagKind.RELATION && tag != SUBJECT)) return false;
            if (tag == SUBJECT || kind == ParamTagKind.IDENTITY || kind == ParamTagKind.ATTRIBUTE) relevant = true;
            if (kind == ParamTagKind.SPATIAL_ROLE || (spatial(tag)
                    && (tags.contains(STATUS) || tags.contains(EVIDENCE) || tags.contains(CURRENT)))) relevant = true;
        }
        return relevant;
    }

    static boolean nonObservation(AnnotatedElement element) {
        var info = element.getAnnotation(InfoEntity.class);
        return predicted(info) || info != null && List.of(info.value()).contains(MethodTag.MEMORY);
    }

    @InfoMethod(MethodTag.OBSERVATION)
    static SubjectKey subject(@InfoParam(SUBJECT) Object value) throws IllegalAccessException {
        var reader = new TaggedObservation();
        if (value == null || nonObservation(value.getClass()) || !reader.scan(value, false, 0) || !reader.hasPair)
            return null;
        return new SubjectKey(reader.dimension, reader.identity, null);
    }

    @InfoMethod(MethodTag.OBSERVATION)
    static Map<InformationKey, Object> read(@InfoParam(EVIDENCE) ObservationParam observation) {
        if (observation == null || observation.getResult() == null) return Map.of();
        var tags = observation.getTags();
        if (tags == null || !tags.contains(MethodTag.OBSERVATION)
                || tags.stream().anyMatch(tag -> tag == null || NON_OBSERVATIONS.contains(tag))) return Map.of();
        var reader = new TaggedObservation();
        try {
            if (observation.getSubject() != null
                    && (!reader.scan(observation.getSubject(), false, 0) || !reader.hasPair)) return Map.of();
            if (!reader.scan(observation.getResult(), true, 0) || !reader.hasPair) return Map.of();
        } catch (IllegalAccessException inaccessible) {
            return Map.of();
        }
        var facts = new HashMap<InformationKey, Object>();
        reader.readings.forEach((role, attributes) -> attributes.forEach((attribute, value) ->
                facts.put(new InformationKey(reader.dimension, reader.identity, attribute, role), value)));
        return facts;
    }

    /** Keep UUID and dimension together. A second identity may corroborate the pair or invalidate it. */
    @InfoMethod(MethodTag.OBSERVATION)
    private boolean scan(@InfoParam(EVIDENCE) Object bean, boolean measure, int depth) throws IllegalAccessException {
        if (depth > 4 || collection(bean) || predicted(bean.getClass().getAnnotation(InfoEntity.class))) return false;
        boolean localId = false;
        boolean localDimension = false;
        for (var entry : FIELDS.get(bean.getClass()).entrySet()) {
            if (--remaining < 0) return false;
            var field = entry.getKey();
            var tags = entry.getValue();
            Object value = field.get(bean);
            if (value instanceof Optional<?> optional) value = optional.orElse(null);
            if (value == null) continue;
            if (predicted(field.getAnnotation(InfoEntity.class))) return false;
            if (tags.contains(IDENTITY) && value instanceof UUID id) {
                if (identity != null && !identity.equals(id)) return false;
                identity = id;
                localId = true;
            } else if (tags.contains(DIMENSION) && value instanceof String key) {
                if (key.isBlank() || dimension != null && !dimension.equals(key)) return false;
                dimension = key;
                localDimension = true;
            } else if (tags.equals(Set.of(REFERENCE)) || tags.equals(Set.of(IDENTITY))
                    || (tags.contains(SUBJECT) && !(value instanceof Number))) {
                if (!scan(value, false, depth + 1)) return false;
            } else if (measure && !readAttribute(field, tags, value, depth)) return false;
        }
        if (localId && localDimension) hasPair = true;
        return true;
    }

    /** Containers carry no implied qualifier, frame or unit. Each leaf supplies its own metadata. */
    @InfoMethod(MethodTag.OBSERVATION)
    private boolean readAttribute(Field field, @InfoParam(METADATA) Set<ParamTag> tags,
            @InfoParam(EVIDENCE) Object value, int depth) throws IllegalAccessException {
        ParamTag attribute = null;
        ParamTag role = null;
        ParamTag point = null;
        for (var tag : tags) {
            var kind = tag.getKind();
            if (kind == ParamTagKind.ATTRIBUTE || spatial(tag)) {
                if (attribute != null) return false;
                attribute = tag;
            } else if (kind == ParamTagKind.QUALIFIER) {
                if (role != null) return false;
                role = tag;
            } else if (kind == ParamTagKind.SPATIAL_ROLE) {
                if (point != null) return false;
                point = tag;
            }
        }
        if (attribute == null || (role != null && role != CURRENT && role != CAPACITY)) return true;
        if (spatial(attribute)) {
            var info = field.getAnnotation(InfoParam.class);
            if (info.frame() != InfoFrame.UNSPECIFIED && info.frame() != InfoFrame.WORLD) return true;
            if (point == null && role == null && (tags.contains(EVIDENCE) || tags.contains(STATUS))) {
                return collection(value) || scan(value, true, depth + 1);
            }
            if (info.frame() != InfoFrame.WORLD || info.unit() == InfoUnit.UNSPECIFIED) return true;
            if (role == CAPACITY) return false;
            if (attribute == VELOCITY) {
                if (point != null) return false;
                if (role != CURRENT) return true;
                point = CURRENT;
            } else if (point == null) return true;
            var reading = spatialValue(attribute, point, info.unit(), value);
            return reading != null && add(attribute, point, reading);
        }
        if (point != null) return false;
        if (value instanceof Number number) {
            return role != null && add(attribute, role, number.doubleValue());
        }
        return role != null || collection(value) || scan(value, true, depth + 1);
    }

    private static boolean collection(Object value) {
        return value instanceof Iterable<?> || value instanceof Map<?, ?> || value.getClass().isArray();
    }

    @InfoMethod(MethodTag.OBSERVATION)
    private boolean add(@InfoParam(CATEGORY) ParamTag attribute, @InfoParam(CATEGORY) ParamTag role,
            @InfoParam(EVIDENCE) Object value) {
        return readings.computeIfAbsent(role, ignored -> new EnumMap<>(ParamTag.class)).put(attribute, value) == null;
    }

    /** Each accepted key has exactly one unit and value shape. */
    @InfoMethod(MethodTag.OBSERVATION)
    private static Object spatialValue(@InfoParam(CATEGORY) ParamTag attribute, @InfoParam(CATEGORY) ParamTag role,
            @InfoParam(METADATA) InfoUnit unit, @InfoParam(EVIDENCE) Object value) {
        if (attribute == ORIENTATION) {
            if (unit != InfoUnit.DEGREE || !(value instanceof Number angle)) return null;
            return switch (role) {
                case YAW, HEAD_YAW, BODY_YAW, PITCH -> angle.doubleValue();
                default -> null;
            };
        }
        if (attribute == POSITION) {
            if (unit != InfoUnit.BLOCK) return null;
            if (role == BLOCK_CELL) {
                return value instanceof Coords cell ? Vec3d.of(cell.x(), cell.y(), cell.z()) : null;
            }
            if (role != ENTITY_ORIGIN && role != BOUNDING_BOX_CENTER && role != EYE) return null;
        } else if (unit != InfoUnit.BLOCK_PER_TICK) return null;
        if (value instanceof VecCoords coords) return Vec3d.of(coords.x(), coords.y(), coords.z());
        return value instanceof Vec3d vector ? vector : null;
    }

    static boolean predicted(InfoEntity info) {
        if (info != null) {
            for (var topic : info.value()) if (NON_OBSERVATIONS.contains(topic)) return true;
        }
        return false;
    }
}
