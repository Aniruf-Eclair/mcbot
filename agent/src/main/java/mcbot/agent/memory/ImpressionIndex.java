package mcbot.agent.memory;

import static mcbot.agent.memory.constant.ImpressionLimits.MAX_IMPRESSIONS;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import mcbot.agent.memory.domain.MemoryImpression;

/** In-memory impression index parallel to {@link SegmentIndex}. */
public final class ImpressionIndex {
    private final Map<String, MemoryImpression> byId = new LinkedHashMap<>();

    public List<MemoryImpression> all() {
        return List.copyOf(byId.values());
    }

    public MemoryImpression get(String impressionId) {
        return byId.get(impressionId);
    }

    public boolean put(MemoryImpression impression) {
        if (impression == null || !MemoryImpressions.valid(impression)) return false;
        if (!byId.containsKey(impression.getImpressionId()) && byId.size() >= MAX_IMPRESSIONS) return false;
        byId.put(impression.getImpressionId(), impression);
        return true;
    }

    public boolean replaceAll(List<MemoryImpression> impressions) {
        byId.clear();
        if (impressions == null) return true;
        for (MemoryImpression impression : impressions) {
            if (!put(impression)) {
                byId.clear();
                return false;
            }
        }
        return true;
    }

    public int size() {
        return byId.size();
    }

    public List<MemoryImpression> matchingGeneration(Long sessionGeneration) {
        if (sessionGeneration == null) return all();
        List<MemoryImpression> rows = new ArrayList<>();
        for (MemoryImpression impression : byId.values()) {
            var provenance = impression.getProvenance();
            if (provenance == null || sessionGeneration.equals(provenance.getSessionGeneration())) {
                rows.add(impression);
            }
        }
        return List.copyOf(rows);
    }
}