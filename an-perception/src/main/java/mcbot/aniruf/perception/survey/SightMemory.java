package mcbot.aniruf.perception.survey;

import static mcbot.aniruf.perception.survey.constant.SurveyLimits.*;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import mcbot.aniruf.perception.survey.domain.RecentView;
import mcbot.aniruf.perception.survey.domain.SpatialView;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.aniruf.perception.threat.ThreatAssessment;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;

/** Server thread only. Binding identity deliberately distinguishes a rebind to the same UUID. */
public final class SightMemory {
    // Keep native eye/box samples separate from the nearby scan's rounded feet/box samples.
    final ThreatAssessment threats = new ThreatAssessment();
    final ContactMotion visualMotion = new ContactMotion();
    final ContactMotion nearbyMotion = new ContactMotion();
    @InfoParam(ParamTag.REFERENCE)
    private AnirufRef owner;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private long now;
    @InfoParam(ParamTag.PREVIOUS)
    private final LinkedHashMap<EntityRef, RecentView.Sighting> last = new LinkedHashMap<>();
    @InfoParam(ParamTag.PREVIOUS)
    private SpatialView impressions;

    @InfoMethod({MethodTag.MEMORY, MethodTag.STATE})
    void advance(@InfoParam(ParamTag.REFERENCE) AnirufRef binding, @InfoParam(ParamTag.TIMESTAMP) long tick) {
        visualMotion.expire(binding, tick);
        nearbyMotion.expire(binding, tick);
        if (binding != owner || tick < now) {
            last.clear();
            impressions = null;
            owner = binding;
        }
        now = tick;
        last.values().removeIf(row -> now - row.getSampleTick() > MEMORY_TICKS);
        if (impressions != null && now - impressions.getSampleTick() > MEMORY_TICKS) impressions = null;
    }

    @InfoMethod({MethodTag.MEMORY, MethodTag.VISION})
    void remember(@InfoParam(ParamTag.REFERENCE) EntityRef ref,
            @InfoParam(ParamTag.EVIDENCE) RecentView.Sighting row) {
        if (owner == null || ref.uuid().equals(owner.uuid()) || !ref.dimensionKey().equals(owner.dimensionKey())
                || row.getSampleTick() > now || now - row.getSampleTick() > MEMORY_TICKS) return;
        var prior = last.get(ref);
        if (prior != null && prior.getSampleTick() >= row.getSampleTick()) return;
        last.remove(ref);
        last.put(ref, row);
        if (last.size() > ENTITY_LIMIT * 4) last.remove(last.keySet().iterator().next());
    }

    @InfoMethod({MethodTag.MEMORY, MethodTag.CONTACT})
    void remember(@InfoParam(ParamTag.EVIDENCE) SpatialView view) {
        if (view == null || view.getIntuition().isEmpty() && view.getPeripheral().isEmpty()
                || view.getSampleTick() > now || now - view.getSampleTick() > MEMORY_TICKS
                || impressions != null && impressions.getSampleTick() >= view.getSampleTick()) return;
        impressions = new SpatialView(view.getSampleTick(), List.of(), view.getPeripheral(), view.getIntuition(),
                view.isPartial());
    }

    @InfoMethod({MethodTag.MEMORY, MethodTag.OBSERVATION})
    RecentView recent() {
        var sightings = last.values().stream()
                .sorted(Comparator.comparing(RecentView.Sighting::getSampleTick).reversed()
                        .thenComparing(RecentView.Sighting::getDistance))
                .limit(ENTITY_LIMIT).toList();
        return new RecentView(now, sightings, impressions);
    }
}
