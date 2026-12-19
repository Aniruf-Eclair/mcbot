package mcbot.aniruf.perception;

import static mcbot.aniruf.perception.scene.enums.RelativeDirection.*;
import static mcbot.aniruf.perception.survey.enums.LandmarkKind.*;
import static mcbot.aniruf.perception.survey.enums.PerceptionSection.*;
import static mcbot.platform.api.world.raycast.domain.RaycastHitKind.*;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.IntStream;
import mcbot.aniruf.perception.common.PerceptionQueries;
import mcbot.aniruf.perception.mcp.PerceptionMcpController;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.aniruf.perception.scene.domain.SceneReferenceParam;
import mcbot.aniruf.perception.survey.domain.PerceptionParam;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.aniruf.perception.survey.enums.PerceptionSection;
import mcbot.aniruf.perception.survey.enums.SurveyDirection;
import mcbot.aniruf.perception.visible.VisibleQuery;
import mcbot.aniruf.perception.visible.domain.VisibleParam;
import mcbot.aniruf.vision.VisionQuery;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.mcp.wire.ModJson;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.block.domain.BlockDetailView;
import mcbot.platform.api.block.domain.BlockSnapshot;
import mcbot.platform.api.entity.vision.constant.VisionLimits;
import mcbot.platform.api.entity.vision.domain.VisionBlockHit;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import mcbot.platform.api.entity.vision.domain.VisionQueryParam;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.world.raycast.domain.RaycastParam;
import mcbot.platform.api.world.raycast.domain.RaycastResult;
import org.junit.Test;

public class SurroundingsTest extends ObservationFixture {
    private static final String LOG = "example:flowering_trunk";
    private static final String LEAF = "example:flowering_crown";
    private final SceneReferenceResolver references = new SceneReferenceResolver();
    private final PerceptionQueries withRays = new PerceptionQueries(posture, new VisionQuery(this::front),
            this::query, entities, this, this::details, this::cast);
    private final List<RaycastParam> casts = new ArrayList<>();
    private Function<RaycastParam, RaycastResult> ray = SurroundingsTest::miss;
    private String axis = "y";
    private boolean crowd;
    private BlockRef missingDetails;
    private long tick = 10;

    @Test public void denseForegroundCannotSpendEverySlotBeforeAVisibleTree() {
        var hits = new ArrayList<VisionBlockHit>();
        for (int z = 2; z <= 8; z++) {
            for (int x = -z; x <= z; x++) {
                hits.add(hit(x, 0, z, (x + z) % 2 == 0 ? "minecraft:pink_petals" : "minecraft:grass_block"));
            }
        }
        var trunk = hit(0, 2, 14, LOG);
        hits.add(trunk);
        hits.add(hit(0, 3, 14, LOG));
        hits.add(hit(0, 5, 14, LEAF));
        hits.sort(Comparator.comparingDouble(VisionBlockHit::getDistance));
        fieldHits = hits;
        assertTrue(hits.indexOf(trunk) > 40);
        for (int radius : List.of(24, 32)) {
            int reads = inspections, rays = casts.size(), grids = scans;
            var result = survey(withRays, radius == 24 ? List.of(body, PerceptionSection.nearby, PerceptionSection.visible) : List.of(PerceptionSection.nearby, PerceptionSection.visible),
                    radius, null);
            assertTrue(result.isTruncated());
            assertEquals(1, scans - grids);
            assertEquals(24, casts.size() - rays);
            assertEquals(40, inspections - reads); // four body cells and 36 landmark inspections
            assertEquals(8, result.getVisibleBlocks().size());
            var row = result.getVisibleBlocks().get(0);
            assertEquals(LOG, row.getTypeKey());
            var ref = references.resolve(new SceneReferenceParam(row.getReferenceId(), self, tick));
            assertEquals(trunk.getBlock(), ref.getBlock());
            assertEquals(trunk.getFaces().get(InteractBlockFace.NORTH), ref.getWorldPoint());
            assertEquals(AHEAD, row.getDirection());
            var summary = result.getSurroundings();
            assertEquals(8, summary.getSightDistance().size());
            assertTrue(summary.isSampleOnly());
            assertFalse(summary.isTurned());
            assertEquals(0, summary.getUnknownRays().intValue());
            assertEquals(radius, summary.getSightDistance().get(RIGHT).getUp(), 0);
            var tree = summary.getLandmarks().get(0);
            assertEquals(likely_tree, tree.getKind());
            assertEquals(LEAF, tree.getLeavesAbove());
            assertEquals(2, tree.getSampledBlocks().intValue());
            assertEquals(14, tree.getDistance(), 0);
            String json = ModJson.stringify(summary);
            assertFalse(json.contains("reference_id"));
            assertTrue(json.length() <= 1500);
            assertTrue(ModJson.stringify(result).length() < 8192);
            System.out.println("radius=" + radius + " front_hits=" + hits.size() + " scans=" + (scans - grids)
                    + " extra_rays=" + (casts.size() - rays) + " inspections=" + (inspections - reads)
                    + " summary_chars=" + json.length() + " surroundings=" + json);
        }
    }

    @Test public void rearHitNeverEntersFrontReferencesAndTurnsWithTheObserver() {
        fieldHits = List.of(hit(0, 1, 3, "minecraft:grass_block"));
        ray = param -> {
            var d = param.getDirection();
            if (d.z() > -0.9 || d.y() < 0) return miss(param);
            return contact(param, d.y() == 0 ? LOG : LEAF, 6);
        };
        var result = survey(withRays, List.of(PerceptionSection.visible), 12, null);
        assertEquals(1, result.getVisibleBlocks().size());
        assertEquals("minecraft:grass_block", result.getVisibleBlocks().get(0).getTypeKey());
        var rear = result.getSurroundings().getLandmarks().get(0);
        assertEquals(BEHIND, rear.getDirection());
        assertEquals(likely_tree, rear.getKind());
        assertEquals(6, result.getSurroundings().getSightDistance().get(BEHIND).getLevel(), 0);
        casts.clear();
        var backward = survey(withRays, List.of(PerceptionSection.visible), 12, SurveyDirection.backward);
        assertTrue(backward.getVisibleBlocks().isEmpty());
        assertEquals(9, casts.size());
        assertEquals(Set.of(BEHIND, BEHIND_LEFT, BEHIND_RIGHT),
                backward.getSurroundings().getSightDistance().keySet());
        yaw = 90f;
        fieldHits = List.of();
        var rotated = survey(withRays, List.of(PerceptionSection.visible), 12, SurveyDirection.right);
        assertEquals(RIGHT, rotated.getSurroundings().getLandmarks().get(0).getDirection());
        var away = survey(withRays, List.of(PerceptionSection.visible), 12, SurveyDirection.left);
        assertTrue(away.getSurroundings().getLandmarks().isEmpty());
    }

    @Test public void unsupportedTreeGuessesAreRejectedAndAdjacentCellsNeedTheirOwnEvidence() {
        var log = hit(0, 2, 5, LOG);
        var leaves = hit(0, 5, 5, LEAF);
        var second = hit(0, 3, 5, LOG);
        missingDetails = second.getBlock();
        for (var observations : List.of(List.of(log), List.of(leaves), List.of(log, hit(0, 1, 5, LEAF)),
                List.of(log, hit(0, 5, 11, LEAF)), List.of(leaves, hit(1, 2, 5, "minecraft:oak_planks")))) {
            fieldHits = observations;
            var groups = survey(withRays, List.of(PerceptionSection.visible), 20, null).getSurroundings().getLandmarks();
            assertTrue(groups.stream().noneMatch(g -> g.getKind() == likely_tree));
            if (observations.contains(log)) assertEquals(unconfirmed_log, groups.get(0).getKind());
            if (observations.contains(leaves)) assertEquals(foliage, groups.get(0).getKind());
        }
        axis = "x";
        fieldHits = List.of(log, second, leaves);
        var horizontal = survey(withRays, List.of(PerceptionSection.visible), 20, null).getSurroundings().getLandmarks();
        assertEquals(unconfirmed_log, horizontal.get(0).getKind());
        assertEquals(2, horizontal.get(0).getSampledBlocks().intValue());
        axis = "y";
        missingDetails = log.getBlock();
        var upright = survey(withRays, List.of(PerceptionSection.visible), 20, null).getSurroundings().getLandmarks();
        assertEquals(likely_tree, upright.get(0).getKind());
    }

    @Test public void unknownAndOccludedRaysDoNotImplyOpenTerrainOrHiddenLandmarks() {
        fieldHits = List.of();
        ray = param -> {
            if (param.getDirection().z() < -0.9) {
                return new RaycastResult(UNLOADED, param.getFrom(), 1, Optional.empty(), Optional.empty());
            }
            if (param.getDirection().x() < -0.9) return contact(param, "minecraft:stone", 3);
            return miss(param);
        };
        var summary = survey(withRays, List.of(PerceptionSection.visible), 12, null).getSurroundings();
        assertEquals(3, summary.getUnknownRays().intValue());
        assertFalse(summary.getSightDistance().containsKey(BEHIND));
        assertEquals(12, summary.getSightDistance().get(AHEAD).getDown(), 0);
        assertEquals(3, summary.getSightDistance().get(RIGHT).getLevel(), 0);
        assertTrue(summary.getLandmarks().stream().allMatch(g -> g.getTypeKey().equals("minecraft:stone")));
        var unavailable = survey(queries, List.of(PerceptionSection.visible), 12, null).getSurroundings();
        assertEquals(24, unavailable.getUnknownRays().intValue());
        assertTrue(unavailable.getSightDistance().isEmpty());
        yaw = null;
        var noView = survey(withRays, List.of(PerceptionSection.visible), 12, null).getSurroundings();
        assertEquals(24, noView.getUnknownRays().intValue());
        assertEquals(24, casts.size());
    }

    @Test public void aSharedVisionFrameWithOnlyFourSpareRaysReportsPartialCoverageWithoutRescanning() {
        var param = new PerceptionParam(List.of(PerceptionSection.visible), 12d, null, null, null, null);
        var sampler = withRays.survey(references).prepare(param);
        var request = queue.<PerceptionParam, PerceptionResult>submit(ignored -> frame -> {
            var same = VisibleQuery.request(new VisibleParam(12d, 60f, 45f, 8, VisionLimits.MAX_BLOCK_HITS));
            withRays.getVisible().read(frame, same);
            assertTrue(frame.tryAcquire(frame.remaining() - 12)); // four body cells, four rays, four reserved
            var step = sampler.sample(frame);
            assertEquals(4, frame.remaining());
            return step;
        }, param);
        queue.tick(++tick);
        assertTrue(request.isDone());
        var result = request.join();
        assertEquals(1, scans);
        assertEquals(4, casts.size());
        assertEquals(20, result.getSurroundings().getUnknownRays().intValue());
        assertTrue(result.isTruncated());
        assertTrue(result.getVisibleBlocks().isEmpty());
    }

    @Test public void narrowRequestsDoNotCastAndCrowdsLeaveRoomForConfirmedLandmarks() {
        for (var section : List.of(body, PerceptionSection.nearby)) {
            var result = survey(withRays, List.of(section), 12, null);
            assertNull(result.getSurroundings());
            assertFalse(ModJson.stringify(result).contains("surroundings"));
        }
        assertEquals(0, scans + casts.size());
        for (int i = 4; i <= 8; i++) add(ref(i), i, 1);
        crowd = true;
        fieldHits = IntStream.range(2, 10).mapToObj(i -> hit(0, 2, i, "example:stone_" + i)).toList();
        var result = survey(withRays, List.of(PerceptionSection.visible, PerceptionSection.nearby), 12, null);
        assertEquals(8, result.getNearby().size());
        assertEquals(8, result.getVisibleEntities().size());
        assertEquals(8, result.getVisibleBlocks().size());
        assertTrue(result.isTruncated());
        assertEquals(1, scans);
    }

    private PerceptionResult survey(PerceptionQueries source, List<PerceptionSection> sections, double radius,
            SurveyDirection filter) {
        var request = new PerceptionMcpController(queue, source, references)
                .perception(sections, radius, filter, null, null, null);
        for (int i = 0; i < 5 && !request.isDone(); i++) queue.tick(++tick);
        assertTrue(request.isDone());
        return request.join();
    }

    private VisionQueryResult front(VisionQueryParam param) {
        assertEquals(60f, param.getHalfHorizontalFov(), 0);
        assertEquals(45f, param.getHalfVerticalFov(), 0);
        assertEquals(8, param.getMaxHits());
        var result = observe(param);
        if (!crowd) return result;
        var hits = IntStream.range(10, 18).mapToObj(i -> new VisionEntityHit(ref(i), 3d, VecCoords.of(0, 2, 3))).toList();
        return new VisionQueryResult(result.eye(), result.yaw(), result.pitch(), result.pick(), hits, result.blockHits());
    }

    private VisionBlockHit hit(int x, int y, int z, String type) {
        var ref = new BlockRef("world", new Coords(x, y, z));
        landmarkTypes.put(ref, type);
        var point = new VecCoords(x + .1, y + .5, z);
        return new VisionBlockHit(ref, Math.hypot(Math.hypot(point.x(), z), point.y() - 2.6),
                Map.of(InteractBlockFace.NORTH, point));
    }

    private BlockSnapshot details(BlockRef ref) {
        var cell = inspect(ref);
        var type = cell.typeKey();
        if (ref.equals(missingDetails)) return new BlockSnapshot(ref, cell.air(), type, cell.status(), null);
        if (!LOG.equals(type) && !LEAF.equals(type)) return cell;
        var props = LOG.equals(type) ? Map.of("axis", axis) : Map.<String, String>of();
        var tags = List.of(LOG.equals(type) ? "minecraft:logs" : "minecraft:leaves");
        return new BlockSnapshot(ref, false, type, cell.status(), new BlockDetailView(props, tags, null, 1f, 11, 4));
    }

    private RaycastResult cast(RaycastParam param) {
        assertSame(server, Thread.currentThread());
        assertEquals(new VecCoords(0, 2.6, 0), param.getFrom());
        assertEquals(self.entity(), param.getObserver());
        assertTrue(param.isHitBlocks());
        assertFalse(param.isHitEntities() || param.isHitFluids());
        casts.add(param);
        return ray.apply(param);
    }

    private static RaycastResult miss(RaycastParam param) {
        return new RaycastResult(MISS, param.getFrom(), 0, Optional.empty(), Optional.empty());
    }

    private RaycastResult contact(RaycastParam param, String type, double distance) {
        var d = param.getDirection();
        var point = new VecCoords(d.x() * distance, 2.6 + d.y() * distance, d.z() * distance);
        var ref = new BlockRef("world", new Coords((int) Math.floor(point.x()), (int) Math.floor(point.y()),
                (int) Math.floor(point.z())));
        landmarkTypes.put(ref, type);
        return new RaycastResult(BLOCK, point, distance, Optional.of(ref), Optional.empty());
    }
}
