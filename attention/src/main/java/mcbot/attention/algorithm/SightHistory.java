package mcbot.attention.algorithm;

import static mcbot.attention.algorithm.enums.FocusPriority.*;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import mcbot.attention.algorithm.domain.Sighting;
import mcbot.attention.algorithm.enums.FocusPriority;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Only positive evidence updates recency. A missing row says nothing about disappearance. */
@RequiredArgsConstructor
public final class SightHistory<K> {
    private final int maxGap;
    private final int capacity;
    private final Map<K, Sighting> recent = new LinkedHashMap<>();
    @Getter private long tick = -1;
    private boolean baseline;

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    public Map<K, FocusPriority> observe(@InfoParam(ParamTag.SAMPLE_TICK) long now,
            @InfoParam(ParamTag.EVIDENCE) Map<K, String> hits) {
        if (now < tick) return Map.of();
        if (now > tick) {
            baseline = tick < 0 || now - tick > maxGap;
            tick = now;
            recent.values().removeIf(hit -> now - hit.getTick() > maxGap);
        }
        var changes = new HashMap<K, FocusPriority>();
        hits.forEach((key, type) -> {
            var prior = recent.get(key);
            if (prior != null && prior.getTick() == now) {
                if (Objects.equals(type, prior.getType())) changes.put(key, prior.getChange());
                return;
            }
            var change = ORIGINAL;
            if (!baseline && prior == null) change = FIRST_SEEN;
            else if (prior != null && type != null && !type.equals(prior.getType())) change = BLOCK_CHANGE;
            changes.put(key, change);
            recent.remove(key);
            recent.put(key, new Sighting(now, type, change));
        });
        while (recent.size() > capacity) recent.remove(recent.keySet().iterator().next());
        return changes;
    }
}
