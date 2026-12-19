package mcbot.attention.focus;

import static mcbot.common.information.enums.MethodTag.*;
import static mcbot.common.information.enums.ParamTag.*;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import mcbot.attention.algorithm.SightHistory;
import mcbot.attention.algorithm.enums.FocusPriority;
import mcbot.attention.algorithm.spatial.RelativeMotion;
import mcbot.attention.algorithm.spatial.domain.Approach;
import mcbot.attention.append.ObservationRecall;
import mcbot.attention.append.domain.AttentionResult;
import mcbot.attention.append.enums.ObservationChannel;
import mcbot.attention.focus.domain.FocusReference;
import mcbot.attention.information.TaggedDisplay;
import mcbot.attention.information.TaggedFrame;
import mcbot.attention.information.TaggedVision;
import mcbot.attention.information.domain.FocusFrame;
import mcbot.attention.information.domain.InformationKey;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.attention.information.domain.VisionFrame;
import mcbot.attention.information.domain.VisualSample;
import mcbot.common.basic.BasicResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.result.append.domain.ResultAppend;
import mcbot.common.spatial.Vec3d;
import org.slf4j.LoggerFactory;

/** One query, one writer. The resulting indices refer to the original rows, never to prior display order. */
public final class AttentionFocus {
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(AttentionFocus.class);
    private static final int MAX_GAP = 200;
    private static final int MAX_REFERENCES = 128;
    private static final int INTENT_FRAMES = 2;

    private WeakReference<Object> binding = new WeakReference<>(null);
    private long nearbyTick = -1;
    private SightHistory<SubjectKey> sight = new SightHistory<>(MAX_GAP, MAX_REFERENCES);
    private Vec3d origin;
    private Map<InformationKey, Approach> motion = Map.of();
    private final Map<String, FocusReference> references = new LinkedHashMap<>();
    private FocusReference selected;
    private int remaining;
    private ObservationRecall recall;
    private FocusProjection proximity;
    private FocusProjection entities;
    private FocusProjection blocks;

    /** Empty means no change. The callback exposes explicit string inputs by zero-based argument index. */
    @InfoMethod(ASSESSMENT)
    public Map<Field, List<Integer>> order(Method method, @InfoParam(GOAL) IntFunction<String> explicitString,
            @InfoParam(RESULT) Object result) {
        return apply(method, explicitString, result, null, false, null);
    }

    /** A single pass over observations. Only the model view may omit rows and explain those omissions. */
    @InfoMethod(ASSESSMENT)
    public Map<Field, List<Integer>> project(Method method, @InfoParam(GOAL) IntFunction<String> explicitString,
            @InfoParam(RESULT) Object result, @InfoParam(SUMMARY) Consumer<ResultAppend> append) {
        return apply(method, explicitString, result, append, true, null);
    }

    @InfoMethod({ASSESSMENT, VISION})
    public Map<Field, List<Integer>> project(Method method, @InfoParam(GOAL) IntFunction<String> explicitString,
            @InfoParam(RESULT) Object result, @InfoParam(SUMMARY) Consumer<ResultAppend> append,
            @InfoParam(VISIBILITY) Consumer<VisualSample> image) {
        return apply(method, explicitString, result, append, true, image);
    }

    @InfoMethod(ASSESSMENT)
    private Map<Field, List<Integer>> apply(Method method, @InfoParam(GOAL) IntFunction<String> explicitString,
            @InfoParam(RESULT) Object result, @InfoParam(SUMMARY) Consumer<ResultAppend> append, boolean trusted,
            @InfoParam(VISIBILITY) Consumer<VisualSample> image) {
        if (method == null) return Map.of();
        var info = method.getAnnotation(InfoMethod.class);
        if (info == null && !trusted) return Map.of();
        Set<MethodTag> tags = info == null ? Set.of() : Set.copyOf(List.of(info.value()));
        if (tags.contains(PREDICTION) || tags.contains(EXPECTATION) || tags.contains(MEMORY)) return Map.of();
        if (!(result instanceof BasicResult)) append = null;
        try {
            if (trusted || tags.contains(OBSERVATION) && !tags.contains(INTENTION)) {
                var observed = tags.contains(OBSERVATION) ? tags : Set.of(OBSERVATION);
                var nearby = TaggedFrame.read(observed, result, trusted);
                var vision = TaggedVision.read(result, trusted);
                if (nearby != null || vision != null) return rank(nearby, vision, result, append, image);
            }
            boolean intent = tags.contains(INTENTION) && !tags.contains(OBSERVATION);
            if (intent || append != null) select(method, explicitString, result, append, intent);
            return Map.of();
        } catch (IllegalAccessException unavailable) {
            LOG.debug("attention_order reason=unreadable");
            return Map.of();
        }
    }

    @InfoMethod(INTENTION)
    private void select(Method method, @InfoParam(GOAL) IntFunction<String> explicitString,
            @InfoParam(RESULT) Object result, @InfoParam(SUMMARY) Consumer<ResultAppend> append, boolean intent)
            throws IllegalAccessException {
        int index = -1;
        var parameters = method.getParameters();
        for (int i = 0; i < parameters.length; i++) {
            var info = parameters[i].getAnnotation(InfoParam.class);
            if (info == null) continue;
            var tags = List.of(info.value());
            if (!tags.contains(TARGET) || !tags.contains(REFERENCE)) continue;
            if (index >= 0 || tags.size() != 2 || parameters[i].getType() != String.class) return;
            index = i;
        }
        if (index >= 0 && explicitString == null) return;
        var id = index < 0 ? null : explicitString.apply(index);
        var target = id == null || id.length() > 128 ? null : references.get(id);
        if (intent && index >= 0) {
            selected = target;
            remaining = selected == null ? 0 : INTENT_FRAMES;
        }
        if (append == null || recall == null || id != null && target == null) return;
        long now = TaggedDisplay.completion(result, binding.get());
        if (now < Math.max(nearbyTick, sight.getTick()) || target != null && now - target.getTick() > MAX_GAP) return;
        recall.recall(now, target == null ? null : target.getKey(), append);
    }

    @InfoMethod(ASSESSMENT)
    private Map<Field, List<Integer>> rank(@InfoParam(EVIDENCE) FocusFrame nearby,
            @InfoParam({VISIBILITY, EVIDENCE}) VisionFrame vision, @InfoParam(RESULT) Object result,
            @InfoParam(SUMMARY) Consumer<ResultAppend> append, @InfoParam(VISIBILITY) Consumer<VisualSample> image)
            throws IllegalAccessException {
        if (nearby == null && vision == null) return Map.of();
        var owner = nearby != null ? nearby.getBinding() : vision.getBinding();
        long latest = Math.max(nearbyTick, sight.getTick());
        long now = Math.max(nearby == null ? -1 : nearby.getTick(), vision == null ? -1 : vision.getTick());
        if (binding.get() != owner) {
            if (now < latest) return Map.of();
            binding = new WeakReference<>(owner);
            latest = nearbyTick = -1;
            motion = Map.of();
            origin = null;
            sight = new SightHistory<>(MAX_GAP, MAX_REFERENCES);
            recall = new ObservationRecall(MAX_GAP, MAX_REFERENCES);
            proximity = new FocusProjection(MAX_GAP, ObservationChannel.PROXIMITY);
            entities = new FocusProjection(MAX_GAP, ObservationChannel.VISION_ENTITY);
            blocks = new FocusProjection(MAX_GAP, ObservationChannel.VISION_BLOCK);
            references.clear();
            selected = null;
            remaining = 0;
        }

        // Deferred reads use independent clocks. Reject a late half without rolling back the other.
        long newest = Math.max(latest, now);
        if (nearby != null && (nearby.getTick() < nearbyTick || newest - nearby.getTick() > MAX_GAP
                || nearby.getTick() == nearbyTick && !consistent(nearby))) nearby = null;
        if (vision != null && (vision.getTick() < sight.getTick() || newest - vision.getTick() > MAX_GAP)) vision = null;
        if (nearby == null && vision == null) return Map.of();

        var pending = new LinkedHashMap<String, FocusReference>();
        if (nearby != null && !stage(nearby.getReferences(), nearby.getTick(), pending)
                || vision != null && !stage(vision.getReferences(), vision.getTick(), pending)) return Map.of();
        references.values().removeIf(ref -> newest - ref.getTick() > MAX_GAP);
        references.putAll(pending);
        while (references.size() > MAX_REFERENCES) references.remove(references.keySet().iterator().next());

        boolean simultaneous = nearby != null && vision != null && nearby.getTick().equals(vision.getTick());
        boolean nearReplay = nearby != null && nearbyTick == nearby.getTick();
        boolean visionReplay = vision != null && sight.getTick() == vision.getTick();
        boolean replay = (nearby == null || nearReplay || nearby.getTick() == sight.getTick())
                && (vision == null || visionReplay || vision.getTick() == nearbyTick);
        var movement = nearby == null ? Map.<SubjectKey, Approach>of() : measure(nearby, nearReplay);
        Map<SubjectKey, FocusPriority> visual = Map.of();
        if (vision != null) {
            visual = sight.observe(vision.getTick(), vision.getHits());
            for (var key : vision.getThreats()) visual.put(key, FocusPriority.THREAT);
        }

        var note = append == null ? null : new AttentionResult();
        var orders = new LinkedHashMap<Field, List<Integer>>();
        if (nearby != null) {
            var ranker = new FocusOrder(nearbyTick, intent(nearbyTick, replay), simultaneous ? visual : Map.of(),
                    movement, simultaneous ? vision.getRisk() : Map.of(), simultaneous ? vision.getVigilance() : Map.of());
            var keys = List.copyOf(nearby.getReferences().values());
            var order = ranker.rank(keys, nearReplay, false);
            if (note != null) order = proximity.project(result, nearby.getList(), keys, order, ranker, note, recall, nearReplay);
            if (!order.isEmpty()) orders.put(nearby.getList(), order);
        }
        if (vision != null) {
            var ranker = new FocusOrder(vision.getTick(), intent(vision.getTick(), replay), visual,
                    simultaneous ? movement : Map.of(), vision.getRisk(), vision.getVigilance());
            recall.beginVision(vision);
            if (image != null) image.accept(TaggedVision.sample(result, vision, key -> {
                var approach = ranker.getMotion().get(key);
                return ranker.priority(key) == FocusPriority.ORIGINAL
                        && (approach == null || approach.getStreak() == 0 && approach.getVelocity().lengthSquared() == 0);
            }));
            for (var list : vision.getLists().entrySet()) {
                var order = ranker.rank(list.getValue(), visionReplay, true);
                if (note != null) {
                    var column = TaggedDisplay.block(list.getKey()) ? blocks : entities;
                    order = column.project(result, list.getKey(), list.getValue(), order, ranker, note, recall, visionReplay);
                }
                if (!order.isEmpty()) orders.put(list.getKey(), order);
            }
        }
        // Two clocks in one receipt consume at most one of the selected subject's two observations.
        if (!replay && selected != null && now >= selected.getTick()) {
            if (remaining > 0 && now - selected.getTick() <= MAX_GAP) remaining--;
            else selected = null;
        }
        if (note != null && (note.getProximity() != null || note.getVisionEntities() != null || note.getVisionBlocks() != null)) {
            ObservationRecall.publish(note, append);
        }
        return Map.copyOf(orders);
    }

    @InfoMethod(INTENTION)
    private SubjectKey intent(@InfoParam(SAMPLE_TICK) long tick, boolean replay) {
        if (selected == null || tick < selected.getTick() || tick - selected.getTick() > MAX_GAP) return null;
        return remaining > 0 || replay ? selected.getKey() : null;
    }

    @InfoMethod(OBSERVATION)
    private boolean stage(@InfoParam(REFERENCE) Map<String, SubjectKey> incoming,
            @InfoParam(SAMPLE_TICK) long tick, @InfoParam(REFERENCE) Map<String, FocusReference> pending) {
        for (var ref : incoming.entrySet()) {
            var old = pending.getOrDefault(ref.getKey(), references.get(ref.getKey()));
            if (old != null && tick - old.getTick() <= MAX_GAP) {
                if (!old.getKey().equals(ref.getValue())) return false;
                if (old.getTick() >= tick) continue;
            }
            pending.put(ref.getKey(), new FocusReference(ref.getValue(), tick));
        }
        return true;
    }

    @InfoMethod(ASSESSMENT)
    private boolean consistent(@InfoParam(EVIDENCE) FocusFrame frame) {
        if (!origin.equals(frame.getOrigin())) return false;
        for (var entry : frame.getPoints().entrySet()) {
            var prior = motion.get(entry.getKey());
            if (prior == null || !prior.getPoint().equals(entry.getValue())) return false;
        }
        return true;
    }

    @InfoMethod(ASSESSMENT)
    private Map<SubjectKey, Approach> measure(@InfoParam(EVIDENCE) FocusFrame frame, boolean replay) {
        long elapsed = frame.getTick() - nearbyTick;
        var next = new HashMap<InformationKey, Approach>();
        var measured = new HashMap<SubjectKey, Approach>();
        for (var entry : frame.getPoints().entrySet()) {
            var key = entry.getKey();
            var prior = elapsed > MAX_GAP ? null : motion.get(key);
            var current = replay ? prior : RelativeMotion.measure(prior, entry.getValue(), origin, frame.getOrigin(), elapsed);
            next.put(key, current);
            measured.put(new SubjectKey(key.getDimension(), key.getIdentity(), null), current);
        }
        if (!replay) {
            nearbyTick = frame.getTick();
            origin = frame.getOrigin();
            motion = next;
        }
        return measured;
    }
}
