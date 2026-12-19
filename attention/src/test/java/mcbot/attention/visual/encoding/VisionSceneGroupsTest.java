package mcbot.attention.visual.encoding;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.List;
import mcbot.attention.visual.encoding.domain.VisionSceneMark;
import mcbot.common.domain.VecCoords;
import org.junit.Test;

public class VisionSceneGroupsTest {
    @Test
    public void highAttentionNonThreatGetsLabelWithinBudget() {
        var eye = VecCoords.of(0, 0, 0);
        var marks = List.of(
                mark(1, true, false, 4),
                mark(2, true, false, 8),
                mark(3, true, false, 12),
                mark(4, false, true, 2));
        var individuals = VisionSceneGroups.selectIndividuals(marks, eye).individuals();
        assertEquals(3, individuals.size());
        assertFalse(individuals.stream().anyMatch(m -> m.getNumber() == 4));
        var speaker = new VisionSceneMark(5, 50, 50, false, "玩家", VecCoords.of(0, 0, 3), VecCoords.of(0, 0, 0), 40,
                true);
        var withSpeaker = VisionSceneGroups.selectIndividuals(List.of(marks.get(0), marks.get(1), speaker), eye)
                .individuals();
        assertEquals(3, withSpeaker.size());
        assertEquals(5, withSpeaker.get(2).getNumber());
    }

    private static VisionSceneMark mark(int id, boolean threat, boolean high, double z) {
        return new VisionSceneMark(id, 100, 60, threat, threat ? "尸壳" : "牛", VecCoords.of(0, 0, z),
                VecCoords.of(0.1, 0, 0), 50, high);
    }
}