package mcbot.attention.information;

import static mcbot.attention.information.TaggedFrame.*;
import static mcbot.attention.information.TaggedObservation.nonObservation;
import static mcbot.common.information.enums.MethodTag.*;
import static mcbot.common.information.enums.ParamTag.*;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import mcbot.attention.information.domain.Appearance;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.attention.information.domain.VisionFrame;
import mcbot.attention.information.domain.VisualSample;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** A visual sample can stand alone. Neither nearby rows nor distances certify a hit. */
public final class TaggedVision {
    private TaggedVision() {}

    @InfoMethod({OBSERVATION, VISION})
    public static VisionFrame read(@InfoParam(RESULT) Object result) throws IllegalAccessException {
        return read(result, false);
    }

    @InfoMethod({OBSERVATION, VISION})
    public static VisionFrame read(@InfoParam(RESULT) Object result, boolean trusted) throws IllegalAccessException {
        if (result == null || nonObservation(result.getClass())) return null;
        var time = unique(result, f -> tagged(f, SAMPLE_TICK, CURRENT) && topic(f, VISION)
                && f.getAnnotation(InfoParam.class).unit() == InfoUnit.TICK);
        if (time == null || !(time.get(result) instanceof Long tick) || tick < 0) return null;
        var binding = unique(result, f -> tagged(f, SUBJECT, REFERENCE) && topic(f, SELF));
        if (binding == null) return null;
        var owner = binding.get(result);
        var self = TaggedObservation.subject(owner);
        if (self == null) return null;
        var frame = new VisionFrame(owner, tick);
        var kinds = EnumSet.noneOf(MethodTag.class);
        for (var list : fields(result)) {
            if (!tagged(list, EVIDENCE, VISIBILITY) || !topic(list, VISION)
                    || (!trusted && !list.getAnnotation(InfoParam.class).sortable())
                    || Modifier.isTransient(list.getModifiers())) continue;
            var kind = topic(list, ENTITY) ? ENTITY : BLOCK;
            if (topic(list, ENTITY) == topic(list, BLOCK) || !kinds.add(kind)
                    || !(list.get(result) instanceof List<?> rows) || rows.size() > MAX_ROWS) return null;
            var order = new ArrayList<SubjectKey>(rows.size());
            for (Object row : rows) {
                if (row == null || nonObservation(row.getClass())) return null;
                var evidence = unique(row, f -> tagged(f, VISIBILITY, EVIDENCE) && topic(f, OBSERVATION)
                        && topic(f, VISION) && topic(f, kind) && Modifier.isPrivate(f.getModifiers()));
                if (evidence == null || topic(evidence, ENTITY) == topic(evidence, BLOCK)) return null;
                var hit = evidence.get(row);
                if (hit == null) {
                    order.add(null);
                    continue;
                }
                if (nonObservation(hit.getClass())) return null;
                var key = positive(frame, kind, row, hit);
                if (key == null || self.equals(key) || !self.getDimension().equals(key.getDimension())) return null;
                order.add(key);
            }
            frame.getLists().put(list, order);
        }
        return frame.getLists().isEmpty() ? null : frame;
    }

    @InfoMethod({OBSERVATION, VISION})
    public static VisualSample sample(@InfoParam(RESULT) Object result, @InfoParam(EVIDENCE) VisionFrame frame,
            @InfoParam(PRIORITY) Predicate<SubjectKey> ordinary)
            throws IllegalAccessException {
        var camera = unique(result, f -> tagged(f, ORIENTATION, EYE) && topic(f, VISION)
                && Modifier.isTransient(f.getModifiers()));
        var pose = camera == null ? null : camera.get(result);
        if (pose == null) return null;
        var eye = unique(pose, f -> tagged(f, POSITION, EYE));
        var yaw = unique(pose, f -> tagged(f, ORIENTATION, YAW));
        var pitch = unique(pose, f -> tagged(f, ORIENTATION, PITCH));
        if (eye == null || yaw == null || pitch == null || !(eye.get(pose) instanceof VecCoords point)
                || !(yaw.get(pose) instanceof Float bearing) || !(pitch.get(pose) instanceof Float tilt)) return null;
        var truncated = unique(result, f -> tagged(f, TRUNCATED));
        var entities = unique(result, f -> frame.getLists().containsKey(f) && topic(f, ENTITY));
        if (entities == null) return null;
        var refs = new HashMap<SubjectKey, String>();
        frame.getReferences().forEach((id, key) -> {
            if (key.getIdentity() != null) refs.put(key, id);
        });
        var rows = (List<?>) entities.get(result);
        var keys = frame.getLists().get(entities);
        Map<ParamTag, Field> shape = rows.isEmpty() ? Map.of() : TaggedDisplay.shape(rows.get(0).getClass());
        var eligible = new HashMap<SubjectKey, Appearance>();
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            if (row.getClass() != rows.get(0).getClass()) return null;
            var key = keys.get(i);
            if (key == null || !ordinary.test(key) || !frame.getConfirmedOrdinary().contains(key)) continue;
            var appearance = TaggedDisplay.appearance(row, null, false, true);
            if (appearance != null && appearance.getCategory().isReferenced()
                    && appearance.getCategory().getDirection() != null && appearance.getCategory().getVisibility() != null) {
                eligible.put(key, appearance);
            }
        }
        return new VisualSample(frame.getBinding(), frame.getTick(), point, bearing, tilt,
                truncated == null || !Boolean.FALSE.equals(truncated.get(result)), entities, Map.copyOf(refs), shape, Map.copyOf(eligible));
    }

    @InfoMethod({OBSERVATION, VISION})
    private static SubjectKey positive(@InfoParam(EVIDENCE) VisionFrame frame, @InfoParam(CATEGORY) MethodTag kind,
            @InfoParam(RESULT) Object row, @InfoParam(EVIDENCE) Object hit) throws IllegalAccessException {
        SubjectKey key;
        String type = null;
        if (kind == ENTITY) {
            var subject = unique(hit, f -> tagged(f, SUBJECT, REFERENCE));
            if (subject == null) return null;
            key = TaggedObservation.subject(subject.get(hit));
            if (key == null) return null;
            var threat = unique(hit, f -> tagged(f, THREAT, CURRENT));
            if (threat != null && Boolean.TRUE.equals(threat.get(hit))) {
                frame.getThreats().add(key);
                // Assessment only orders already confirmed threats. It cannot create hostility.
                var risk = unique(row, f -> tagged(f, RISK) && topic(f, COMBAT) && topic(f, ASSESSMENT));
                if (risk != null && risk.get(row) instanceof Integer score && score >= 0 && score <= 100) {
                    frame.getRisk().put(key, score);
                }
            } else {
                var hint = unique(row, f -> tagged(f, PRIORITY) && topic(f, COMBAT) && topic(f, ASSESSMENT)
                        && Modifier.isTransient(f.getModifiers()));
                if (hint != null && hint.get(row) instanceof Integer value && value > 0 && value <= 100) {
                    frame.getVigilance().put(key, value);
                } else if (threat != null && Boolean.FALSE.equals(threat.get(hit))) {
                    frame.getConfirmedOrdinary().add(key);
                }
            }
        } else {
            var dimension = unique(hit, f -> tagged(f, DIMENSION));
            var position = unique(hit, f -> tagged(f, POSITION));
            var blockType = unique(row, f -> tagged(f, TYPE) && !Modifier.isTransient(f.getModifiers()));
            if (dimension == null || !(dimension.get(hit) instanceof String world)
                    || position == null || !(position.get(hit) instanceof Coords cell)
                    || blockType == null || !(blockType.get(row) instanceof String value) || value.isBlank()) return null;
            key = new SubjectKey(world, null, cell);
            type = value;
        }
        if (frame.getHits().containsKey(key)) return null;
        frame.getHits().put(key, type);
        Field reference = unique(row, f -> tagged(f, REFERENCE) && !Modifier.isTransient(f.getModifiers()));
        Object value = reference == null ? null : reference.get(row);
        if (value != null && (!(value instanceof String id) || id.isBlank() || id.length() > 128
                || frame.getReferences().put(id, key) != null)) return null;
        return key;
    }
}
