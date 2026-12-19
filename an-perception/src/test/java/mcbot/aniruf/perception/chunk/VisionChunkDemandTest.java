package mcbot.aniruf.perception.chunk;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import mcbot.aniruf.chunk.AnirufViewChunks;
import mcbot.aniruf.chunk.domain.ChunkView;
import mcbot.aniruf.chunk.enums.ChunkNeed;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.world.chunk.WorldChunkAccess;
import mcbot.platform.api.world.chunk.domain.ChunkRef;
import mcbot.platform.api.world.raycast.domain.RaycastHitKind;
import mcbot.platform.api.world.raycast.domain.RaycastParam;
import mcbot.platform.api.world.raycast.domain.RaycastResult;
import org.junit.Test;

public class VisionChunkDemandTest {
    private final AnirufRef body = new AnirufRef(new EntityRef(UUID.randomUUID(), "world"));
    private final VecCoords eye = new VecCoords(8, 65.623, 8);
    private final List<RaycastParam> rays = new ArrayList<>();

    @Test
    public void sharedTerrainSkipsAllRaycasts() {
        var demand = new VisionChunkDemand(ray -> { throw new AssertionError("unexpected cast"); });
        assertTrue(demand.sample(view(0, 0, 12), ref -> ChunkNeed.IGNORE).isEmpty());
    }

    @Test
    public void castsSparseBlockRaysFromActualEyeLimitedByViewDistanceAndVision() {
        var demand = new VisionChunkDemand(ray -> {
            rays.add(ray);
            return hit(ray, RaycastHitKind.BLOCK, 1);
        });
        for (int distance : List.of(6, 12)) {
            rays.clear();
            assertTrue(demand.sample(view(-90, 10, distance), ref -> ChunkNeed.REQUEST).isEmpty());
            assertFalse(rays.isEmpty());
            assertTrue(rays.size() <= 15);
            VecCoords center = rays.get(0).getDirection();
            assertEquals(Math.cos(Math.toRadians(10)), center.x(), 1e-8);
            assertEquals(-Math.sin(Math.toRadians(10)), center.y(), 1e-8);
            for (var ray : rays) {
                assertEquals(eye, ray.getFrom());
                assertEquals(body.entity(), ray.getObserver());
                assertTrue(ray.getDirection().x() > 0.6);
                assertTrue(ray.isHitBlocks());
                assertFalse(ray.isHitEntities());
                assertEquals(distance == 6 ? 96 : 128, ray.getMaxRange(), 0);
            }
        }
    }

    @Test
    public void negativeEdgesAndCornersSelectTheNewChunkInTravelDirection() {
        assertEquals(List.of(ref(-5, 0)), onlyCentralRay(view(90, 0, 12), 72));
        assertEquals(List.of(ref(0, -5)), onlyCentralRay(view(180, 0, 12), 72));
        assertEquals(List.of(ref(-5, -5)), onlyCentralRay(view(135, 0, 12), Math.sqrt(2) * 72));
        assertEquals(List.of(ref(-6, -1)), onlyCentralRay(
                new ChunkView(body, new VecCoords(-8, 66, -8), 90f, 0f, 12), 72));
        assertEquals(List.of(ref(-5, 0)), onlyCentralRay(
                new ChunkView(body, new VecCoords(0, 66, 0), 90f, 0f, 12), 64));
        assertEquals(0, rays.get(0).getDirection().z(), 0);
    }

    @Test
    public void clearRaysKeepExistingTerrainButDoNotSpeculativelyLoadBeyondTheFrontier() {
        var demand = new VisionChunkDemand(ray -> hit(ray, RaycastHitKind.MISS, 0));
        assertTrue(demand.sample(view(0, 0, 12), ref -> ChunkNeed.REQUEST).isEmpty());
        assertEquals(List.of(ref(0, 5)), demand.sample(view(0, 0, 12),
                ref -> ref.equals(ref(0, 5)) ? ChunkNeed.RETAIN : ChunkNeed.IGNORE));
    }

    @Test
    public void centerFirstThenNearToFarWithNoDuplicatesAcrossProbes() {
        var demand = new VisionChunkDemand(ray -> hit(ray, RaycastHitKind.MISS, 0));
        List<ChunkRef> refs = demand.sample(view(0, 0, 12),
                ref -> ref.getZ() >= 5 ? ChunkNeed.RETAIN : ChunkNeed.IGNORE);
        assertEquals(List.of(ref(0, 5), ref(0, 6), ref(0, 7), ref(0, 8)), refs.subList(0, 4));
        assertEquals(new HashSet<>(refs).size(), refs.size());
    }

    @Test
    public void advancesOneMissingColumnPerSampleAndKeepsThePathUntilObstructed() {
        var chunks = new Corridor();
        var manager = new AnirufViewChunks(chunks, new VisionChunkDemand(chunks::cast));
        for (int tick = 0; tick <= 240; tick++) {
            manager.tick(tick, view(0, 0, 12));
            assertEquals(Math.min(tick / 5, 4), chunks.requests.size());
        }
        assertEquals(List.of(ref(0, 5), ref(0, 6), ref(0, 7), ref(0, 8)), chunks.requests);
        assertEquals(4, chunks.held.size());
        chunks.wall = true;
        for (int tick = 241; tick <= 345; tick++) manager.tick(tick, view(0, 0, 12));
        assertEquals(Set.of(ref(0, 5)), chunks.held);
        manager.close();
        assertTrue(chunks.held.isEmpty());
    }

    private List<ChunkRef> onlyCentralRay(ChunkView view, double distance) {
        rays.clear();
        var demand = new VisionChunkDemand(ray -> {
            rays.add(ray);
            return rays.size() == 1 ? hit(ray, RaycastHitKind.UNLOADED, distance)
                    : hit(ray, RaycastHitKind.BLOCK, 1);
        });
        return demand.sample(view, ref -> ChunkNeed.REQUEST);
    }

    private ChunkView view(float yaw, float pitch, int distance) {
        return new ChunkView(body, eye, yaw, pitch, distance);
    }

    private static ChunkRef ref(int x, int z) {
        return new ChunkRef("world", x, z);
    }

    private static RaycastResult hit(RaycastParam ray, RaycastHitKind kind, double distance) {
        var origin = ray.getFrom();
        var dir = ray.getDirection();
        var point = new VecCoords(origin.x() + dir.x() * distance, origin.y() + dir.y() * distance,
                origin.z() + dir.z() * distance);
        return new RaycastResult(kind, point, distance, Optional.empty(), Optional.empty());
    }

    private static final class Corridor implements WorldChunkAccess {
        final List<ChunkRef> requests = new ArrayList<>();
        final Set<ChunkRef> held = new HashSet<>();
        boolean wall;

        RaycastResult cast(RaycastParam ray) {
            if (ray.getDirection().z() < 0.999) return hit(ray, RaycastHitKind.BLOCK, 2);
            if (wall) return hit(ray, RaycastHitKind.BLOCK, 75);
            for (int z = 5; z <= 8; z++) {
                if (!held.contains(ref(0, z))) return hit(ray, RaycastHitKind.UNLOADED, z * 16 - 8);
            }
            return hit(ray, RaycastHitKind.MISS, 0);
        }

        @Override public boolean isLoaded(ChunkRef chunk) {
            return held.contains(chunk);
        }

        @Override public boolean request(ChunkRef chunk) {
            requests.add(chunk);
            return held.add(chunk);
        }

        @Override public void release(ChunkRef chunk) {
            assertTrue(held.remove(chunk));
        }
    }
}
