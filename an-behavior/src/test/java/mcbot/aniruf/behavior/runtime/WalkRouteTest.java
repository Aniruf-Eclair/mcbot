package mcbot.aniruf.behavior.runtime;

import static mcbot.aniruf.behavior.runtime.WalkSession.WORLD;
import static mcbot.platform.api.world.terrain.enums.TerrainStatus.LOADED;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import mcbot.aniruf.posture.PostureQuery;
import mcbot.aniruf.query.constant.QueryLimits;
import mcbot.aniruf.behavior.move.domain.MoveParam;
import mcbot.aniruf.behavior.move.enums.MoveOutcome;
import mcbot.common.domain.Coords;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.constant.NavigationLimits;
import mcbot.aniruf.navigation.route.RouteQuery;
import mcbot.aniruf.navigation.terrain.TerrainSampler;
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
import mcbot.platform.api.world.terrain.WorldTerrainRead;
import mcbot.platform.api.world.terrain.domain.TerrainCell;
import mcbot.platform.api.world.terrain.domain.TerrainQueryParam;
import mcbot.platform.api.world.terrain.domain.TerrainQueryResult;
import mcbot.platform.api.world.terrain.domain.WorldBounds;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
import org.junit.Test;

/** Real multi-tick terrain sampling and A* around a block directly between start and goal. */
public class WalkRouteTest implements EntityDetailRead, WorldTerrainRead, WorldCollisionRead {
    private static final Coords WALL = new Coords(-2, 64, -1);
    private final Thread server = Thread.currentThread();
    private int reads;
    private int plans;

    @Test public void walksAroundObstacleAndStopsAtObservedFeet() throws Exception {
        var target = new Vec3d(.5, 64, -1.5);
        var posture = new PostureQuery(entity -> { throw new AssertionError(); }, this);
        var route = new RouteQuery(new TerrainSampler(posture, this, this));
        try (var world = new WalkSession(route)) {
            world.x = -3.5;
            world.yaw = 90;
            var result = world.moves.move(new MoveParam(WORLD, target)).getCompletion().toCompletableFuture();
            boolean moved = false;
            boolean slowed = false;
            for (int i = 0; i < 500 && !result.isDone(); i++) {
                reads = 0;
                world.frame();
                // Seven vertical cells, each with one terrain and one shape read.
                assertTrue(reads <= NavigationLimits.COLUMNS_PER_SLICE * 7 * 2);
                assertTrue(reads <= QueryLimits.UNITS_PER_TICK - QueryLimits.PENDING);
                if (reads != 0) assertTrue(world.control.neutral());
                moved |= world.control.forward() > 0;
                slowed |= world.control.forward() > 0 && world.control.forward() < 1;
                world.travel();
                assertFalse("Crossed the wall at " + world.x + ", " + world.z,
                        Math.abs(world.x + 1.5) < .8 && Math.abs(world.z + .5) < .8);
                if (!moved && reads == 0) Thread.sleep(1);
            }
            assertTrue(result.isDone());
            assertEquals(MoveOutcome.ARRIVED, result.join().getOutcome());
            assertEquals(1, plans);
            assertTrue(moved && slowed);
            for (int i = 0; i < 10; i++) {
                world.frame();
                assertTrue(world.control.neutral());
                world.travel();
            }
            assertTrue(Math.hypot(target.x() - world.x, target.z() - world.z) < .20);
        }
    }

    @Override public EntityGeometryView geometry(EntityRef entity) {
        assertSame(server, Thread.currentThread());
        plans++;
        return new EntityGeometryView("standing", .6f, 1.8f, 1.62f, new Box3d(-3.8, 64, .2, -3.2, 65.8, .8));
    }

    @Override public Optional<WorldBounds> bounds(String dimension) {
        return Optional.of(new WorldBounds(-64, 320, -100., -100., 100., 100.));
    }

    private static boolean solid(Coords point) {
        return point.y() == 63 || WALL.equals(point);
    }

    @Override public TerrainQueryResult sample(TerrainQueryParam param) {
        assertSame(server, Thread.currentThread());
        var from = param.getMin();
        var cells = new ArrayList<TerrainCell>();
        for (int y = from.y(); y <= param.getMax().y(); y++) {
            var p = new Coords(from.x(), y, from.z());
            cells.add(new TerrainCell(p, LOADED, solid(p) ? "minecraft:stone" : "minecraft:air", !solid(p)));
            reads++;
        }
        return new TerrainQueryResult(cells);
    }

    @Override public CollisionShapeResult shape(CollisionShapeParam param) {
        assertSame(server, Thread.currentThread());
        reads++;
        var p = param.getBlock().block();
        return new CollisionShapeResult(LOADED, solid(p)
                ? List.of(new Box3d(p.x(), p.y(), p.z(), p.x() + 1, p.y() + 1, p.z() + 1)) : List.of());
    }

    @Override public TerrainStatus status(BlockRef block) { throw new AssertionError(); }
    @Override public CollisionQueryResult query(CollisionQueryParam param) { throw new AssertionError(); }
    @Override public Optional<List<EntityEffectView>> effects(EntityRef entity) { throw new AssertionError(); }
    @Override public Optional<EntityEquipmentView> equipment(EntityRef entity) { throw new AssertionError(); }
    @Override public Optional<AnirufItemStackView> droppedItem(EntityRef entity) { throw new AssertionError(); }
}
