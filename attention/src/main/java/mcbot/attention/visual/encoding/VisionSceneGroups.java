package mcbot.attention.visual.encoding;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import mcbot.attention.visual.encoding.domain.VisionSceneMark;
import mcbot.common.domain.VecCoords;

public final class VisionSceneGroups {
    public record Selection(List<VisionSceneMark> individuals, List<List<VisionSceneMark>> clusters) {}

    private VisionSceneGroups() {}

    public static Selection selectIndividuals(List<VisionSceneMark> marks, VecCoords eye) {
        var threats = marks.stream().filter(VisionSceneMark::isThreat)
                .sorted(Comparator.comparingDouble(m -> dist(eye, m.getCenterWorld()))).toList();
        int budget = VisionSceneConstants.MAX_INDIVIDUAL_LABELS;
        var individuals = new ArrayList<VisionSceneMark>(Math.min(budget, threats.size()));
        Set<Integer> labeled = new HashSet<>();
        for (var threat : threats) {
            if (individuals.size() >= budget) break;
            individuals.add(threat);
            labeled.add(threat.getNumber());
        }
        marks.stream().filter(m -> m.isHighAttention() && !m.isThreat())
                .sorted(Comparator.comparingDouble(m -> dist(eye, m.getCenterWorld())))
                .filter(m -> !labeled.contains(m.getNumber()))
                .forEach(m -> {
                    if (individuals.size() < budget) {
                        individuals.add(m);
                        labeled.add(m.getNumber());
                    }
                });
        return new Selection(List.copyOf(individuals), List.of());
    }

    /** @deprecated clustering is supplied detached; kept for tests calling partition by name. */
    @Deprecated
    static Selection partition(List<VisionSceneMark> marks, VecCoords eye) {
        return selectIndividuals(marks, eye);
    }

    private static double dist(VecCoords eye, VecCoords p) {
        return Math.hypot(p.x() - eye.x(), Math.hypot(p.y() - eye.y(), p.z() - eye.z()));
    }
}