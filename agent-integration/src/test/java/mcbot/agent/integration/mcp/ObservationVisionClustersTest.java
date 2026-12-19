package mcbot.agent.integration.mcp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import mcbot.attention.visual.encoding.VisionSceneGroups;
import mcbot.attention.visual.encoding.domain.VisionSceneMark;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.domain.VisionCaptureMark;
import org.junit.Test;

public class ObservationVisionClustersTest {
    @Test
    public void clusterCaptureMarksUsesSpatialEntitySets() {
        var refA = new EntityRef(UUID.randomUUID(), "minecraft:overworld");
        var refB = new EntityRef(UUID.randomUUID(), "minecraft:overworld");
        var marks = List.of(
                capture(1, refA, VecCoords.of(7, 64, 10)),
                capture(2, refB, VecCoords.of(8, 64, 11)),
                capture(3, new EntityRef(UUID.randomUUID(), "minecraft:overworld"), VecCoords.of(40, 64, 40)));
        var groups = ObservationVisionClusters.clusterCaptureMarks(marks, Set.of(3));
        assertEquals(1, groups.size());
        assertEquals(2, groups.get(0).getVisibleCount());
    }

    @Test
    public void sceneClusterSkipsLabeledIndividuals() {
        var marks = List.of(
                scene(1, VecCoords.of(0, 0, 2)),
                scene(2, VecCoords.of(1, 0, 2.2)),
                scene(3, VecCoords.of(1.5, 0, 2.1)),
                scene(4, VecCoords.of(7, 0, 10.2)),
                scene(5, VecCoords.of(7.5, 0, 10.5)),
                scene(6, VecCoords.of(30, 0, 30)));
        var selection = VisionSceneGroups.selectIndividuals(marks, VecCoords.of(0, 0, 0));
        var groups = ObservationVisionClusters.clusterSceneMarks(marks, selection);
        assertTrue(groups.stream().anyMatch(g -> g.getVisibleCount() >= 2));
    }

    private static VisionCaptureMark capture(int number, EntityRef ref, VecCoords center) {
        var mark = new VisionCaptureMark(number, ref, "minecraft:husk", 10, 10, null);
        mark.setRenderedCenter(center);
        mark.setVisiblePixels(50);
        return mark;
    }

    private static VisionSceneMark scene(int number, VecCoords center) {
        return new VisionSceneMark(number, 10, 10, true, "尸壳", center, VecCoords.of(0, 0, 0), 50, true);
    }
}