package mcbot.attention.algorithm;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Consecutive identical observations within one channel. Absence resets a run without erasing visual memory. */
@RequiredArgsConstructor
public final class RepeatHistory<K, V> {
    private static final int HIDE_FROM = 3;
    private static final int REFRESH_EVERY = 6;
    private final int maxGap;
    private long tick = -1;
    private Map<K, Map.Entry<V, Integer>> previous = Map.of();

    @InfoMethod(MethodTag.ASSESSMENT)
    public Set<K> redundant(@InfoParam(ParamTag.SAMPLE_TICK) long now, @InfoParam(ParamTag.EVIDENCE) Map<K, V> samples) {
        if (now < tick) return Set.of();
        var next = new HashMap<K, Map.Entry<V, Integer>>();
        var hidden = new HashSet<K>();
        samples.forEach((key, sample) -> {
            var prior = previous.get(key);
            int count = prior != null && now - tick <= maxGap && sample.equals(prior.getKey())
                    ? prior.getValue() + (now == tick ? 0 : 1) : 1;
            next.put(key, Map.entry(sample, count));
            if (count >= HIDE_FROM && count % REFRESH_EVERY != 0) hidden.add(key);
        });
        previous = next;
        tick = now;
        return hidden;
    }
}
