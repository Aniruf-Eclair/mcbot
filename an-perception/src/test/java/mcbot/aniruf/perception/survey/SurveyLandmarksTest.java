package mcbot.aniruf.perception.survey;

import static mcbot.aniruf.perception.survey.constant.SurveyLimits.*;
import static mcbot.platform.api.world.raycast.domain.RaycastHitKind.*;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import mcbot.aniruf.perception.block.BlockQuery;
import mcbot.aniruf.perception.survey.domain.PerceptionParam;
import mcbot.aniruf.perception.survey.enums.PerceptionSection;
import mcbot.aniruf.perception.survey.enums.SurveyDirection;
import mcbot.aniruf.perception.visible.domain.VisibleResult;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.aniruf.query.QueryStep;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.block.domain.BlockSnapshot;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.domain.VisionBlockHit;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.world.raycast.WorldRaycastRead;
import mcbot.platform.api.world.raycast.domain.RaycastResult;
import org.junit.Test;

public class SurveyLandmarksTest {
    private static final VecCoords EYE = new VecCoords(.5, 2.5, .5);
    private final Map<BlockRef, String> types = new HashMap<>();
    private final List<BlockRef> inspected = new ArrayList<>();

    @Test public void distantBlockEntitiesSurviveCrowdedBandAndDuplicateFacesWithoutCrowdingOutOtherTypes() {
        var hits = new ArrayList<VisionBlockHit>();
        for (int z = 14; z < 23; z++) {
            for (int x = -3; x <= 3; x++) hits.add(hit(x, z, "test:stone_" + x + "_" + z, false));
        }
        var first = hit(0, 24, "test:machine", true);
        var second = hit(2, 24, "test:machine", null);
        hits.add(first);
        hits.add(second);
        hits.add(hit(0, 26, "test:terminal", true));
        hits.add(hit(0, 27, "test:extra", true));
        var next = List.of(hit(0, 24, "test:machine", null), hit(2, 24, "test:machine", true));
        var read = survey(hits, next, null, null);
        assertEquals(LANDMARK_INSPECTIONS, inspected.size());
        assertEquals(4, read.getBeHits());
        assertEquals(3, read.getBeSelected());
        assertEquals(3, read.getBeInspected());
        assertTrue(inspected.containsAll(List.of(first.getBlock(), second.getBlock())));
        assertEquals(2, read.getBeFront());
        assertEquals(2, read.getBeSummary());
        var front = read.getFront().stream().map(sample -> sample.getBlock().getTypeKey()).toList();
        var around = read.getSummary().getLandmarks().stream().map(group -> group.getTypeKey()).toList();
        assertEquals(LANDMARK_LIMIT, front.stream().distinct().count());
        assertEquals(SUMMARY_LIMIT, around.stream().distinct().count());
        assertEquals(List.of("test:machine", "test:terminal"), front.subList(0, 2));
        assertEquals(front.subList(0, 2), around.subList(0, 2));
    }

    @Test public void panoramaOnlySuppliesEvidenceAndCannotGiveRearCellsAFrontReference() {
        var face = hit(0, 4, "test:station", null);
        var rear = hit(0, -4, "test:vault", true);
        WorldRaycastRead rays = param -> {
            double z = param.getDirection().z();
            if (Math.abs(z) < .99) return new RaycastResult(MISS, EYE, 0, Optional.empty(), Optional.empty());
            var target = z > 0 ? face : rear;
            return new RaycastResult(BLOCK, new VecCoords(.5, 2.5, z > 0 ? 4 : -3), 3.5,
                    Optional.of(target.getBlock()), Optional.empty(), Optional.empty(), true);
        };
        var read = survey(List.of(face), List.of(), rays, null);
        assertEquals(2, read.getBeHits());
        assertEquals(2, read.getBeSummary());
        assertEquals(1, read.getBeFront());
        assertEquals(1, read.getFront().size());
        assertEquals(face.getBlock(), read.getFront().get(0).getHit().getRef());
        assertEquals(face.getFaces().get(InteractBlockFace.NORTH), read.getFront().get(0).getHit().getPoint());
        var behind = survey(List.of(face), List.of(), rays, SurveyDirection.backward);
        assertEquals(1, behind.getBeHits());
        assertEquals(1, behind.getBeSummary());
        assertTrue(behind.getFront().isEmpty());
    }

    @Test public void invalidFacesAndAirNeverBecomeLandmarks() {
        var air = hit(0, 4, "minecraft:air", true);
        var missing = hit(0, 5, "test:missing", true);
        var noFace = new VisionBlockHit(missing.getBlock(), missing.getDistance(), Map.of(), true);
        var distant = hit(0, 35, "test:far", true);
        var read = survey(List.of(air, noFace, distant), List.of(), null, null);
        assertEquals(List.of(air.getBlock()), inspected);
        assertEquals(1, read.getBeHits());
        assertEquals(1, read.getBeInspected());
        assertEquals(0, read.getBeValid());
        assertTrue(read.getFront().isEmpty());
        assertTrue(read.getSummary().getLandmarks().isEmpty());
    }

    private VisionBlockHit hit(int x, int z, String type, Boolean capability) {
        var ref = new BlockRef("test", new Coords(x, 2, z));
        types.put(ref, type);
        var point = new VecCoords(x + .25, 2.5, z);
        return new VisionBlockHit(ref, SurveyDirectionFilter.distance(EYE, point),
                Map.of(InteractBlockFace.NORTH, point), capability);
    }

    private SurveyLandmarks.Read survey(List<VisionBlockHit> hits, List<VisionBlockHit> more,
            WorldRaycastRead rays, SurveyDirection direction) {
        var param = new PerceptionParam(List.of(PerceptionSection.visible), 32d, direction, null, null, null);
        var view = new VisionQueryResult(EYE, 0, 0, Optional.empty(), List.of(), hits);
        var survey = new SurveyLandmarks("test", param, new VisibleResult(1L, view, false, false, false));
        var blocks = new BlockQuery(ref -> {
            inspected.add(ref);
            String type = types.get(ref);
            return new BlockSnapshot(ref, "minecraft:air".equals(type), type);
        }, null);
        var self = new AnirufRef(new EntityRef(UUID.randomUUID(), "test"));
        try (var queue = new AnirufQueryQueue(() -> Optional.of(self))) {
            var request = queue.<PerceptionParam, VisibleResult>submit(ignored -> frame -> {
                assertTrue(survey.panorama(frame, rays, () -> true));
                survey.append(more);
                survey.mergeAndSelect();
                assertTrue(survey.inspect(frame, blocks, () -> true));
                survey.group();
                return QueryStep.ready(survey.getSight());
            }, param);
            queue.tick(1);
            assertTrue(request.isDone());
            request.join();
            return survey.getRead();
        }
    }
}
