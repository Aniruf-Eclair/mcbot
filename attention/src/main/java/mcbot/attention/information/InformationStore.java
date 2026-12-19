package mcbot.attention.information;

import java.util.HashMap;
import java.util.Map;
import mcbot.attention.algorithm.SampleMerge;
import mcbot.attention.algorithm.domain.SampleParam;
import mcbot.attention.algorithm.domain.SampleState;
import mcbot.attention.information.domain.InformationKey;
import mcbot.attention.information.domain.ObservationParam;
import mcbot.attention.information.domain.ObservationResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

/**
 * Single writer, one store per session and binding generation. Route late work to its original store.
 * Only detached observations are accepted. No live call objects are retained.
 */
public final class InformationStore {
    private static final int MAX_ATTRIBUTES = 4096;
    private final Map<InformationKey, SampleState<Double>> values = new HashMap<>();
    private final Map<InformationKey, SampleState<Vec3d>> vectors = new HashMap<>();

    /** Reject an unresolved, conflicting or stale batch as a whole. Never evict newer facts to admit it. */
    @InfoMethod({MethodTag.OBSERVATION, MethodTag.STATE})
    public ObservationResult merge(@InfoParam(ParamTag.EVIDENCE) ObservationParam observation) {
        var facts = TaggedObservation.read(observation);
        if (facts.isEmpty()) return rejected();
        var updates = new HashMap<InformationKey, SampleState<Double>>();
        var vectorUpdates = new HashMap<InformationKey, SampleState<Vec3d>>();
        int size = values.size() + vectors.size();
        for (var fact : facts.entrySet()) {
            var key = fact.getKey();
            if (fact.getValue() instanceof Vec3d vector) {
                var previous = vectors.get(key);
                if (previous == null && ++size > MAX_ATTRIBUTES) return rejected();
                var next = SampleMerge.advanceVector(previous, new SampleParam<>(observation.getTick(),
                        observation.getSampleId(), observation.getSource(), vector));
                if (next == null) return rejected();
                vectorUpdates.put(key, next);
            } else if (fact.getValue() instanceof Double value) {
                var previous = values.get(key);
                if (previous == null && ++size > MAX_ATTRIBUTES) return rejected();
                boolean yaw = key.getAttribute() == ParamTag.ORIENTATION && key.getRole() != ParamTag.PITCH;
                var next = SampleMerge.advance(previous, new SampleParam<>(observation.getTick(),
                        observation.getSampleId(), observation.getSource(), value), yaw);
                if (next == null) return rejected();
                updates.put(key, next);
            } else return rejected();
        }
        values.putAll(updates);
        vectors.putAll(vectorUpdates);
        return new ObservationResult(true, Map.copyOf(updates), Map.copyOf(vectorUpdates));
    }

    private static ObservationResult rejected() {
        return new ObservationResult(false, Map.of(), Map.of());
    }

    @InfoMethod(MethodTag.STATE)
    public SampleState<Double> latest(@InfoParam(ParamTag.REFERENCE) InformationKey key) {
        return values.get(key);
    }

    @InfoMethod(MethodTag.STATE)
    public SampleState<Vec3d> latestVector(@InfoParam(ParamTag.REFERENCE) InformationKey key) {
        return vectors.get(key);
    }
}
