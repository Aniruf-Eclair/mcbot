package mcbot.attention.information;

import static mcbot.attention.information.TaggedObservation.nonObservation;
import static mcbot.common.information.enums.ParamTag.*;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import mcbot.attention.algorithm.spatial.SpatialChange;
import mcbot.attention.information.domain.FocusFrame;
import mcbot.attention.information.domain.InformationKey;
import mcbot.attention.information.domain.ObservationParam;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

/** A single sortable list with a shared observer, clock and exactly one position per subject. */
public final class TaggedFrame {
    static final int MAX_ROWS = 32;
    private static final ClassValue<List<Field>> FIELDS = new ClassValue<>() {
        @Override protected List<Field> computeValue(Class<?> type) {
            List<Field> fields = new ArrayList<>();
            int remaining = 64;
            for (var c = type; c != null; c = c.getSuperclass()) {
                for (var field : c.getDeclaredFields()) {
                    if (--remaining < 0) return List.of();
                    if (!Modifier.isStatic(field.getModifiers()) && field.isAnnotationPresent(InfoParam.class)) {
                        if (!field.trySetAccessible()) return List.of();
                        fields.add(field);
                    }
                }
            }
            return List.copyOf(fields);
        }
    };

    private TaggedFrame() {}

    static List<Field> fields(Object bean) {
        return FIELDS.get(bean.getClass());
    }

    static Field unique(Object bean, Predicate<Field> test) {
        Field found = null;
        for (var field : fields(bean)) {
            if (!test.test(field)) continue;
            if (found != null) return null;
            found = field;
        }
        return found;
    }

    static boolean tagged(Field field, ParamTag... tags) {
        return !nonObservation(field) && Set.copyOf(List.of(field.getAnnotation(InfoParam.class).value())).equals(Set.of(tags));
    }

    static boolean topic(Field field, MethodTag topic) {
        var info = field.getAnnotation(InfoEntity.class);
        return info != null && List.of(info.value()).contains(topic);
    }

    @InfoMethod(MethodTag.OBSERVATION)
    public static FocusFrame read(@InfoParam(METADATA) Set<MethodTag> tags, @InfoParam(RESULT) Object result)
            throws IllegalAccessException {
        return read(tags, result, false);
    }

    @InfoMethod(MethodTag.OBSERVATION)
    public static FocusFrame read(@InfoParam(METADATA) Set<MethodTag> tags, @InfoParam(RESULT) Object result,
            boolean trusted) throws IllegalAccessException {
        if (result == null || nonObservation(result.getClass())) return null;
        var list = unique(result, f -> (trusted || f.getAnnotation(InfoParam.class).sortable()) && tagged(f, EVIDENCE)
                && topic(f, MethodTag.ENTITY) && !Modifier.isTransient(f.getModifiers()));
        if (list == null || !(list.get(result) instanceof List<?> rows) || rows.size() > MAX_ROWS) return null;
        var binding = unique(result, f -> tagged(f, SUBJECT, REFERENCE) && topic(f, MethodTag.SELF));
        var time = unique(result, f -> tagged(f, SAMPLE_TICK));
        var origin = unique(result, f -> tagged(f, POSITION, ENTITY_ORIGIN) && topic(f, MethodTag.SELF));
        if (binding == null || binding.get(result) == null || origin == null
                || time == null || !(time.get(result) instanceof Long tick) || tick < 0) return null;
        var self = position(tags, result, tick);
        if (self == null || self.getKey().getRole() != ENTITY_ORIGIN) return null;
        var points = new LinkedHashMap<InformationKey, Vec3d>();
        var references = new LinkedHashMap<String, SubjectKey>();
        for (Object row : rows) {
            if (row == null || nonObservation(row.getClass()) || unique(row, f -> tagged(f, POSITION, EVIDENCE)) == null)
                return null;
            var reference = unique(row, f -> tagged(f, REFERENCE) && !Modifier.isTransient(f.getModifiers()));
            if (reference == null || !(reference.get(row) instanceof String id) || id.isBlank() || id.length() > 128)
                return null;
            var target = position(tags, row, tick);
            if (target == null || !self.getKey().getDimension().equals(target.getKey().getDimension())
                    || self.getKey().getIdentity().equals(target.getKey().getIdentity())
                    || points.put(target.getKey(), target.getValue()) != null
                    || references.put(id, new SubjectKey(target.getKey().getDimension(),
                            target.getKey().getIdentity(), null)) != null) return null;
        }
        return new FocusFrame(list, binding.get(result), tick, self.getValue(), points, references);
    }

    @InfoMethod(MethodTag.OBSERVATION)
    private static Map.Entry<InformationKey, Vec3d> position(@InfoParam(METADATA) Set<MethodTag> tags,
            @InfoParam(EVIDENCE) Object value, @InfoParam(SAMPLE_TICK) long tick) {
        var sample = new ObservationParam(tick, tick, "focus", tags, null, value);
        Map.Entry<InformationKey, Vec3d> found = null;
        for (var fact : TaggedObservation.read(sample).entrySet()) {
            if (fact.getKey().getAttribute() != POSITION) continue;
            if (found != null || !(fact.getValue() instanceof Vec3d point) || !SpatialChange.finite(point)) return null;
            found = Map.entry(fact.getKey(), point);
        }
        return found;
    }
}
