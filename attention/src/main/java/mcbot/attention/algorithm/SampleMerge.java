package mcbot.attention.algorithm;

import java.util.HashSet;
import java.util.Set;
import mcbot.attention.algorithm.domain.SampleParam;
import mcbot.attention.algorithm.domain.SampleState;
import mcbot.attention.algorithm.spatial.SpatialChange;
import mcbot.common.spatial.Vec3d;

/** Pure, constant-history update. Null signals an old or inconsistent sample. */
public final class SampleMerge {
    private static final int MAX_SOURCES = 32;

    private SampleMerge() {}

    public static SampleState<Double> advance(SampleState<Double> prior, SampleParam<Double> sample) {
        return advance(prior, sample, false);
    }

    public static SampleState<Double> advance(SampleState<Double> prior, SampleParam<Double> sample, boolean wrapYaw) {
        if (!valid(sample) || !Double.isFinite(sample.getValue())) return null;
        if (prior == null) return first(sample);
        double delta = wrapYaw ? SpatialChange.yawDelta(sample.getValue(), prior.getValue())
                : sample.getValue() - prior.getValue();
        long elapsed = sample.getTick() - prior.getTick();
        return update(prior, sample, delta, Math.abs(delta), elapsed > 0 ? delta / elapsed : null);
    }

    public static SampleState<Vec3d> advanceVector(SampleState<Vec3d> prior, SampleParam<Vec3d> sample) {
        if (!valid(sample) || !SpatialChange.finite(sample.getValue())) return null;
        if (prior == null) return first(sample);
        var delta = sample.getValue().subtract(prior.getValue());
        long elapsed = sample.getTick() - prior.getTick();
        return update(prior, sample, delta, SpatialChange.magnitude(delta),
                elapsed > 0 ? delta.scale(1.0 / elapsed) : null);
    }

    private static boolean valid(SampleParam<?> sample) {
        return sample != null && sample.getTick() != null && sample.getSampleId() != null
                && sample.getSource() != null && !sample.getSource().isBlank() && sample.getValue() != null;
    }

    private static <T> SampleState<T> first(SampleParam<T> sample) {
        return new SampleState<>(sample.getTick(), sample.getSampleId(), Set.of(sample.getSource()),
                sample.getValue(), null, null, null, null, null, 1L);
    }

    private static <T> SampleState<T> update(SampleState<T> prior, SampleParam<T> sample,
            T delta, double magnitude, T rate) {
        long tick = sample.getTick();
        long id = sample.getSampleId();
        String source = sample.getSource();
        if (!Double.isFinite(magnitude) || id < prior.getSampleId() || tick < prior.getTick()) return null;
        if (id == prior.getSampleId()) {
            if (tick != prior.getTick() || magnitude != 0) return null;
            if (prior.getSources().contains(source)) return prior;
            if (prior.getSources().size() >= MAX_SOURCES) return null;
            var sources = new HashSet<>(prior.getSources());
            sources.add(source);
            return new SampleState<>(tick, id, Set.copyOf(sources), prior.getValue(), prior.getPrevious(),
                    prior.getDelta(), prior.getMagnitude(), prior.getRate(),
                    prior.getLastChangedTick(), prior.getObservations());
        }
        Long changed = prior.getLastChangedTick();
        if (magnitude != 0) changed = tick;
        return new SampleState<>(tick, id, Set.of(source), sample.getValue(), prior.getValue(),
                delta, magnitude, rate, changed, prior.getObservations() + 1);
    }
}
