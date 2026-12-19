package mcbot.aniruf.behavior.runtime;

import static mcbot.aniruf.behavior.runtime.WalkSession.WORLD;
import static mcbot.platform.api.world.terrain.enums.TerrainStatus.LOADED;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import mcbot.aniruf.posture.PostureQuery;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.behavior.move.domain.MoveAccess;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.spatial.Box3d;
import mcbot.aniruf.navigation.route.RouteQuery;
import mcbot.aniruf.navigation.route.domain.RouteParam;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.navigation.terrain.TerrainSampler;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.inventory.backpack.AnirufBackpackAccess;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufReadBackpackResult;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufSelectHotbarParam;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufSelectHotbarResult;
import mcbot.platform.api.aniruf.inventory.domain.AnirufInventoryOccupiedSlotView;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;
import mcbot.platform.api.block.BlockRead;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.block.domain.BlockSnapshot;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntityIdentity;
import mcbot.platform.api.entity.EntityKinematics;
import mcbot.platform.api.entity.EntityPlacement;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.player.PlayerRead;
import mcbot.platform.api.entity.player.PlayerRef;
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

/** Mutable columns shared by the actual sampler, execution-time probes and test observations. */
final class MoveWorld implements EntityDetailRead, WorldTerrainRead, WorldCollisionRead, BlockRead,
        AnirufBackpackAccess, PlayerRead, AutoCloseable {
    static final String DIRT = "minecraft:dirt";
    static final String STONE = "minecraft:stone";
    private static final String AIR = "minecraft:air";

    final WalkSession body;
    final Map<EntityRef, VecCoords> players = new HashMap<>();
    boolean playerAlive = true;
    int playerReads;
    final Set<Integer> gaps = new HashSet<>();
    final Set<Integer> unknownColumns = new HashSet<>();
    final Map<Coords, String> edits = new HashMap<>();
    final AnirufReadBackpackResult stock = new AnirufReadBackpackResult();
    final List<RouteParam> plans = new ArrayList<>();
    int plateau = Integer.MAX_VALUE;
    double rise;

    MoveWorld(AnirufQuery<RouteParam, RouteResult> route) {
        body = new WalkSession(param -> {
            plans.add(param);
            return route.prepare(param);
        }, route, new MoveAccess(this, this, this, this, this));
    }

    MoveWorld() {
        var posture = new PostureQuery(entity -> { throw new AssertionError(); }, this);
        var route = new RouteQuery(new TerrainSampler(posture, this, this));
        body = new WalkSession(param -> {
            plans.add(param);
            return route.prepare(param);
        }, route, new MoveAccess(this, this, this, this, this));
    }

    /** Plan routes complete immediately; prefetch routes defer {@code prefetchDeferSamples} slices first. */
    MoveWorld(int prefetchDeferSamples) {
        var posture = new PostureQuery(entity -> { throw new AssertionError(); }, this);
        var route = new RouteQuery(new TerrainSampler(posture, this, this));
        var defer = new int[] { prefetchDeferSamples };
        body = new WalkSession(param -> {
            plans.add(param);
            return route.prepare(param);
        }, param -> {
            plans.add(param);
            var sampler = route.prepare(param);
            return frame -> defer[0]-- > 0 ? QueryStep.defer() : sampler.sample(frame);
        }, new MoveAccess(this, this, this, this, this));
    }

    void put(int slot, String item, int count) {
        stock.getOccupiedSlots().removeIf(row -> row.getSlotIndex() == slot);
        if (count == 0) return;
        var stack = new AnirufItemStackView();
        stack.setItemId(item);
        stack.setCount(count);
        var row = new AnirufInventoryOccupiedSlotView();
        row.setSlotIndex(slot);
        row.setStack(stack);
        stock.getOccupiedSlots().add(row);
    }

    void commitUse() {
        assertEquals(1, body.uses.size());
        var use = body.uses.get(0).getUse();
        assertTrue(use.isMainHand());
        var support = use.getBlock().orElseThrow();
        var guard = use.getPlacement();
        assertEquals(guard.getSupportId(), read(support).typeKey());
        assertTrue(read(guard.getTarget()).air());
        assertEquals(0, body.control.forward(), 0);
        assertTrue(body.pitch > 65);
        var slot = stock.getOccupiedSlots().stream().filter(s -> s.getSlotIndex() == guard.getHotbarIndex())
                .findFirst().orElseThrow();
        assertEquals(guard.getItemId(), slot.getStack().getItemId());
        assertEquals(guard.getStackCount().intValue(), slot.getStack().getCount());
        edits.put(guard.getTarget().block(), guard.getItemId());
        put(guard.getHotbarIndex(), guard.getItemId(), guard.getStackCount() - 1);
    }

    @Override public boolean online(PlayerRef player) {
        assertSame(body.server, Thread.currentThread());
        return players.containsKey(player.entity());
    }

    @Override public EntitySnapshot read(PlayerRef player) {
        assertTrue(online(player));
        playerReads++;
        var point = players.get(player.entity());
        var placement = new EntityPlacement(VecCoords.of(point.x(), point.y(), point.z()),
                new Coords((int) Math.floor(point.x()), (int) Math.floor(point.y()), (int) Math.floor(point.z())),
                body.time, body.time);
        return new EntitySnapshot(player.entity(), playerAlive, placement,
                new EntityIdentity(player.uuid(), "Player", "minecraft:player"),
                new EntityKinematics(VecCoords.of(0, 0, 0), true, false, false), Optional.empty(), Optional.empty());
    }

    @Override public EntityGeometryView geometry(EntityRef entity) {
        assertSame(body.server, Thread.currentThread());
        var player = players.get(entity);
        if (player != null) return new EntityGeometryView("standing", .6f, 1.8f, 1.62f,
                new Box3d(player.x() - .3, player.y(), player.z() - .3, player.x() + .3, player.y() + 1.8, player.z() + .3));
        return new EntityGeometryView("standing", .6f, 1.8f, 1.62f, new Box3d(body.x - .3, body.y, body.z - .3,
                body.x + .3, body.y + 1.8, body.z + .3));
    }

    @Override public AnirufReadBackpackResult readBackpack(AnirufRef self) { return stock; }
    @Override public AnirufSelectHotbarResult selectHotbarSlot(AnirufRef self, AnirufSelectHotbarParam param) {
        throw new AssertionError("Only the native placement may select a slot");
    }

    private double height(Coords pos) {
        if (edits.containsKey(pos)) return AIR.equals(edits.get(pos)) ? 0 : 1;
        if (gaps.contains(pos.x())) return 0;
        double surface = 64 + (pos.x() >= plateau ? rise : 0);
        return Math.min(1, Math.max(0, surface - pos.y()));
    }

    @Override public BlockSnapshot read(BlockRef ref) {
        if (unknownColumns.contains(ref.block().x())) {
            return new BlockSnapshot(ref, null, null, TerrainStatus.UNLOADED, null);
        }
        boolean air = height(ref.block()) == 0;
        return new BlockSnapshot(ref, air, edits.getOrDefault(ref.block(), air ? AIR : STONE));
    }

    @Override public Optional<WorldBounds> bounds(String dimension) {
        return Optional.of(new WorldBounds(-64, 320, -100., -100., 100., 100.));
    }

    @Override public TerrainQueryResult sample(TerrainQueryParam param) {
        assertSame(body.server, Thread.currentThread());
        var start = param.getMin();
        var cells = new ArrayList<TerrainCell>();
        for (int y = start.y(); y <= param.getMax().y(); y++) {
            var pos = new Coords(start.x(), y, start.z());
            var state = read(new BlockRef(WORLD, pos));
            cells.add(new TerrainCell(pos, state.status(), state.typeKey(), state.air()));
        }
        return new TerrainQueryResult(cells);
    }

    @Override public CollisionShapeResult shape(CollisionShapeParam param) {
        var p = param.getBlock().block();
        double h = height(p);
        return new CollisionShapeResult(LOADED, h > 0
                ? List.of(new Box3d(p.x(), p.y(), p.z(), p.x() + 1, p.y() + h, p.z() + 1)) : List.of());
    }

    @Override public CollisionQueryResult query(CollisionQueryParam param) {
        var b = param.getBox();
        var supports = new ArrayList<Box3d>();
        boolean collision = false;
        for (int x = (int) Math.floor(b.minX()); x < b.maxX(); x++) {
            for (int z = (int) Math.floor(b.minZ()); z < b.maxZ(); z++) {
                for (int y = (int) Math.floor(b.minY()) - 1; y < b.maxY(); y++) {
                    double h = height(new Coords(x, y, z));
                    if (h == 0) continue;
                    if (y + h == b.minY()) supports.add(new Box3d(x, y, z, x + 1, y + h, z + 1));
                    if (y + h > b.minY()) collision = true;
                }
            }
        }
        return new CollisionQueryResult(LOADED, collision, false, supports);
    }

    @Override public TerrainStatus status(BlockRef block) { return LOADED; }
    @Override public Optional<List<EntityEffectView>> effects(EntityRef entity) { return Optional.empty(); }
    @Override public Optional<EntityEquipmentView> equipment(EntityRef entity) { throw new AssertionError(); }
    @Override public Optional<AnirufItemStackView> droppedItem(EntityRef entity) { throw new AssertionError(); }
    @Override public void close() { body.close(); }
}
