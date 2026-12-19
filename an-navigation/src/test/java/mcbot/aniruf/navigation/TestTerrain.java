package mcbot.aniruf.navigation;

import static mcbot.platform.api.world.terrain.enums.TerrainStatus.*;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import mcbot.aniruf.posture.PostureQuery;
import mcbot.aniruf.posture.domain.PostureParam;
import mcbot.aniruf.posture.domain.PostureResult;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.aniruf.query.constant.QueryLimits;
import mcbot.common.domain.Coords;
import mcbot.common.spatial.Box3d;
import mcbot.aniruf.navigation.terrain.TerrainSampler;
import mcbot.aniruf.navigation.terrain.domain.NavigationBounds;
import mcbot.aniruf.navigation.terrain.domain.TerrainSnapshot;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.detail.EntityDetailRead;
import mcbot.platform.api.entity.detail.domain.EntityEffectView;
import mcbot.platform.api.entity.detail.domain.EntityEquipmentView;
import mcbot.platform.api.entity.detail.domain.EntityGeometryView;
import mcbot.platform.api.world.collision.WorldCollisionRead;
import mcbot.platform.api.world.collision.domain.CollisionQueryParam;
import mcbot.platform.api.world.collision.domain.CollisionQueryResult;
import mcbot.platform.api.world.collision.domain.CollisionShapeParam;
import mcbot.platform.api.world.collision.domain.CollisionShapeResult;
import mcbot.platform.api.world.terrain.TerrainVolumes;
import mcbot.platform.api.world.terrain.TerrainRevision;
import mcbot.platform.api.world.terrain.WorldTerrainRead;
import mcbot.platform.api.world.terrain.domain.TerrainCell;
import mcbot.platform.api.world.terrain.domain.TerrainQueryParam;
import mcbot.platform.api.world.terrain.domain.TerrainQueryResult;
import mcbot.platform.api.world.terrain.domain.WorldBounds;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

/** Flat world with an editable block map and real query scheduling. */
final class TestTerrain implements WorldTerrainRead, WorldCollisionRead, EntityDetailRead, AutoCloseable {
    static final NavigationBounds BOUNDS = new NavigationBounds(3, 2, 2, 128);
    final AnirufRef self = new AnirufRef(new EntityRef(new UUID(1, 2), "test"));
    final AnirufQueryQueue queue = new AnirufQueryQueue(() -> Optional.of(self));
    final TerrainSampler sampler = new TerrainSampler(new PostureQuery(e -> {
        throw new AssertionError("Use exact geometry");
    }, this), this, this);
    final Map<Coords, List<Box3d>> blocks = new HashMap<>();
    final Map<Coords, String> types = new HashMap<>();
    final Set<Coords> unloaded = new HashSet<>();
    final Set<Coords> unknownShapes = new HashSet<>();
    final Set<Coords> volatileShapes = new HashSet<>();
    final Map<Coords, Integer> versions = new HashMap<>();
    boolean tracked;
    final List<Coords> columns = new ArrayList<>();
    final Map<Long, Integer> columnsPerTick = new HashMap<>();
    final Thread server = Thread.currentThread();
    Box3d body = new Box3d(.2, 64, .2, .8, 65.8, .8);
    long tick;
    int cells;
    int shapes;
    int geometry;

    void block(int x, int y, int z, double height) {
        blocks.put(new Coords(x, y, z), height == 0 ? List.of()
                : List.of(new Box3d(x, y, z, x + 1, y + height, z + 1)));
    }

    TerrainSnapshot snapshot() throws Exception {
        var captured = new CompletableFuture<TerrainSnapshot>();
        await(queue.submit(p -> sampler.prepare(BOUNDS, snapshot -> {
            assertNotSame(server, Thread.currentThread());
            captured.complete(snapshot);
            return new PostureResult(snapshot.getSampling().getFirstTick(), null, null);
        }), new PostureParam(false)));
        return captured.join();
    }

    <T> T await(CompletableFuture<T> request) throws Exception {
        long until = System.nanoTime() + 5_000_000_000L;
        while (!request.isDone()) {
            assertTrue("Query stalled", System.nanoTime() < until);
            int reads = cells + shapes;
            queue.tick(++tick);
            assertTrue(cells + shapes - reads <= QueryLimits.UNITS_PER_TICK);
            if (cells + shapes == reads) Thread.sleep(1);
        }
        return request.get();
    }

    @Override public EntityGeometryView geometry(EntityRef entity) {
        assertSame(server, Thread.currentThread());
        assertEquals(self.entity(), entity);
        geometry++;
        return new EntityGeometryView("standing", .6f, 1.8f, 1.62f, body);
    }

    @Override public Optional<WorldBounds> bounds(String dimensionKey) {
        assertSame(server, Thread.currentThread());
        return Optional.of(new WorldBounds(-64, 320, -100., -100., 100., 100.));
    }

    @Override public TerrainQueryResult sample(TerrainQueryParam param) {
        assertSame(server, Thread.currentThread());
        assertEquals(self.dimensionKey(), param.getDimensionKey());
        var from = param.getMin();
        var to = param.getMax();
        columns.add(from);
        columnsPerTick.merge(tick, 1, Integer::sum);
        int count = TerrainVolumes.cellCount(from, to);
        assertTrue(count > 0);
        cells += count;
        var result = new ArrayList<TerrainCell>();
        for (int y = from.y(); y <= to.y(); y++) {
            var p = new Coords(from.x(), y, from.z());
            var type = types.getOrDefault(p, p.y() == 63 || blocks.containsKey(p) ? "stone" : "air");
            result.add(unloaded.contains(p) ? new TerrainCell(p, UNLOADED, null, null)
                    : new TerrainCell(p, LOADED, type, type.equals("air")));
        }
        return new TerrainQueryResult(result);
    }

    @Override public Optional<TerrainRevision> watch(BlockRef block) {
        assertSame(server, Thread.currentThread());
        if (!tracked) return Optional.empty();
        int version = versions.getOrDefault(block.block(), 0);
        return Optional.of(() -> {
            assertSame(server, Thread.currentThread());
            return version == versions.getOrDefault(block.block(), 0);
        });
    }

    @Override public CollisionShapeResult shape(CollisionShapeParam param) {
        assertSame(server, Thread.currentThread());
        assertEquals(self.entity(), param.getActor());
        Coords p = param.getBlock().block();
        assertFalse(unloaded.contains(p));
        shapes++;
        if (unknownShapes.contains(p)) return new CollisionShapeResult(UNLOADED, null);
        var boxes = blocks.get(p);
        if (boxes == null) boxes = p.y() == 63 ? List.of(new Box3d(p.x(), 63, p.z(), p.x() + 1, 64, p.z() + 1)) : List.of();
        return new CollisionShapeResult(LOADED, boxes, !volatileShapes.contains(p));
    }

    @Override public TerrainStatus status(BlockRef block) { throw new AssertionError(); }
    @Override public CollisionQueryResult query(CollisionQueryParam param) { throw new AssertionError(); }
    @Override public Optional<List<EntityEffectView>> effects(EntityRef entity) { throw new AssertionError(); }
    @Override public Optional<EntityEquipmentView> equipment(EntityRef entity) { throw new AssertionError(); }
    @Override public Optional<AnirufItemStackView> droppedItem(EntityRef entity) { throw new AssertionError(); }
    @Override public void close() { queue.close(); }
}
