package mcbot.agent.integration.memory;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.UUID;
import mcbot.agent.memory.constant.ImpressionLimits;
import mcbot.agent.memory.domain.ObservationSource;
import mcbot.attention.information.domain.VisualSample;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;

/** One workspace. Local scope tokens distinguish rebindings and restarts, never resolve a native sample. */
public final class ObservationCues {
    private WeakReference<AnirufRef> binding = new WeakReference<>(null);
    private long generation;

    @InfoMethod({MethodTag.VISION, MethodTag.MEMORY})
    public synchronized List<ObservationSource> from(@InfoParam(ParamTag.EVIDENCE) VisualSample sample) {
        if (sample == null || !(sample.getBinding() instanceof AnirufRef owner)
                || sample.getTick() == null || sample.getTick() < 0 || sample.getReferences() == null) return List.of();
        // Like SightWindow, compare the binding handle itself, never just its entity UUID.
        if (binding.get() != owner) {
            binding = new WeakReference<>(owner);
            generation = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
        }
        String sampleId = "local:visual:" + UUID.randomUUID();
        return sample.getReferences().keySet().stream()
                .filter(key -> key != null && key.getIdentity() != null && !owner.uuid().equals(key.getIdentity())
                        && owner.dimensionKey().equals(key.getDimension()))
                .sorted(java.util.Comparator.comparing(key -> key.getIdentity()))
                .limit(ImpressionLimits.MAX_SOURCES)
                .map(key -> ObservationMemoryAdapter.visualIdentity(
                        generation, sampleId, sample.getTick(), key.getDimension(), key.getIdentity()))
                .toList();
    }
}
