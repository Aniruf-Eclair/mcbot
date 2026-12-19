package mcbot.aniruf.perception;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import mcbot.aniruf.posture.PostureQuery;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.aniruf.vision.VisionQuery;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.spatial.Box3d;
import mcbot.aniruf.perception.block.BlockQuery;
import mcbot.aniruf.perception.drop.DropQuery;
import mcbot.aniruf.perception.nearby.NearbyQuery;
import mcbot.aniruf.perception.common.PerceptionQueries;
import mcbot.aniruf.perception.visible.VisibleQuery;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.block.domain.BlockDetailView;
import mcbot.platform.api.block.domain.BlockFluidView;
import mcbot.platform.api.block.domain.BlockSnapshot;
import mcbot.platform.api.entity.EntityIdentity;
import mcbot.platform.api.entity.EntityKinematics;
import mcbot.platform.api.entity.EntityPlacement;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.EntityView;
import mcbot.platform.api.entity.detail.EntityDetailRead;
import mcbot.platform.api.entity.detail.domain.EntityEffectView;
import mcbot.platform.api.entity.detail.domain.EntityEquipmentView;
import mcbot.platform.api.entity.detail.domain.EntityGeometryView;
import mcbot.platform.api.entity.vision.domain.VisionBlockHit;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import mcbot.platform.api.entity.vision.domain.VisionQueryParam;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.world.entities.domain.WorldEntitiesQueryParam;
import mcbot.platform.api.world.entities.domain.WorldEntitiesQueryResult;
import mcbot.platform.api.world.entities.domain.WorldEntityRefEntry;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
import org.junit.After;

public abstract class ObservationFixture implements EntityDetailRead {
    final Thread server = Thread.currentThread();
    final AnirufRef self = new AnirufRef(ref(0));
    final AnirufQueryQueue queue = new AnirufQueryQueue(() -> Optional.of(self));
    final EntityRef seen = ref(1), behindWall = ref(2), item = ref(3);
    final BlockRef floor = new BlockRef("world", new Coords(0, 0, 0));
    final BlockRef unknown = new BlockRef("world", new Coords(0, 3, 0));
    final List<WorldEntityRefEntry> entries = new ArrayList<>();
    final Map<EntityRef, VecCoords> positions = new HashMap<>();
    final Map<BlockRef, String> landmarkTypes = new HashMap<>();
    final EntityRead entities = this::snapshot;
    final PostureQuery posture = new PostureQuery(entities, this);
    final VisionQuery vision = new VisionQuery(this::observe);
    final PerceptionQueries queries = new PerceptionQueries(posture, vision, this::query, entities, this, this::inspect);
    final NearbyQuery nearby = queries.getNearby();
    final DropQuery drop = queries.getDrop();
    final VisibleQuery visible = queries.getVisible();
    final BlockQuery block = queries.getBlock();
    final AnirufItemStackView stack = new AnirufItemStackView();
    final BlockFluidView fluid = new BlockFluidView("minecraft:water", 8, true);
    int bodyReads, geometryReads, lookups, entityReads, itemReads, equipmentReads, inspections, scans;
    Box3d bounds = new Box3d(-0.3, 1, -0.3, 0.3, 2.8, 0.3);
    Float yaw = 0f;
    float pitch;
    VisionEntityHit fieldEntityHit;
    List<VisionBlockHit> fieldHits;
    boolean dimensionMissing;

    ObservationFixture() {
        positions.put(self.entity(), VecCoords.of(0, 1, 0));
        add(behindWall, 2, 0);
        add(item, 3, 0);
        add(seen, 1, 0);
        stack.setItemId("minecraft:apple");
        stack.setCount(4);
    }

    @After public void close() { queue.close(); }

    static EntityRef ref(int index) { return new EntityRef(new UUID(0, index), "world"); }

    void add(EntityRef entity, double x, double z) {
        var point = VecCoords.of(x, 1, z);
        positions.put(entity, point);
        entries.add(new WorldEntityRefEntry(entity, Optional.of(point)));
    }

    private EntitySnapshot snapshot(EntityRef ref) {
        assertSame(server, Thread.currentThread());
        if (ref.equals(self.entity())) bodyReads++;
        else entityReads++;
        var point = positions.get(ref);
        var pos = new Coords((int) Math.floor(point.x()), 1, (int) Math.floor(point.z()));
        var view = yaw == null ? Optional.<EntityView>empty()
                : Optional.of(new EntityView(yaw, pitch, VecCoords.of(0, 2.6, 0), Optional.empty(), Optional.empty()));
        String type = ref.equals(item) ? "minecraft:item"
                : ref.equals(behindWall) ? "minecraft:player" : "minecraft:sheep";
        return new EntitySnapshot(ref, true, new EntityPlacement(point, pos, 0L, 1),
                new EntityIdentity(ref.uuid(), "Private Display Name", type),
                new EntityKinematics(VecCoords.of(ref.equals(seen) ? 1 : -1, 0, 0), true, false, false),
                view, Optional.empty());
    }

    WorldEntitiesQueryResult query(WorldEntitiesQueryParam param) {
        assertSame(server, Thread.currentThread());
        assertFalse(param.isPickableOnly());
        assertEquals(self.entity(), param.getExclude());
        assertNotNull(param.getLimit());
        lookups++;
        return new WorldEntitiesQueryResult(entries.stream().limit(param.getLimit()).toList());
    }

    protected VisionQueryResult observe(VisionQueryParam param) {
        assertSame(server, Thread.currentThread());
        assertEquals(self.entity(), param.getObserver());
        assertTrue(param.isCheckLineOfSight());
        assertFalse(param.isPickRay());
        scans++;
        var hit = fieldEntityHit == null ? new VisionEntityHit(seen, 1d, positions.get(seen)) : fieldEntityHit;
        var target = param.getBlockTarget();
        var face = target == null ? InteractBlockFace.UP : InteractBlockFace.NORTH;
        var cell = new VisionBlockHit(floor, 1.5d, Map.of(face, VecCoords.of(0, 1, 0)));
        var blocks = floor.equals(target) ? List.of(cell)
                : param.getMaxBlockHits() == 0 ? List.<VisionBlockHit>of()
                : fieldHits == null ? List.of(cell) : fieldHits.stream().limit(param.getMaxBlockHits()).toList();
        return new VisionQueryResult(VecCoords.of(0, 2.6, 0), yaw == null ? Float.NaN : yaw, pitch, Optional.empty(),
                param.getMaxHits() > 0 ? List.of(hit) : List.of(), blocks);
    }

    BlockSnapshot inspect(BlockRef ref) {
        assertSame(server, Thread.currentThread());
        inspections++;
        if (dimensionMissing) return new BlockSnapshot(ref, null, null, TerrainStatus.UNKNOWN_DIMENSION, null);
        if (ref.equals(unknown)) return new BlockSnapshot(ref, null, null, TerrainStatus.UNLOADED, null);
        var details = new BlockDetailView(Map.of(), List.of(), floor.equals(ref) ? fluid : null, 1f, 11, 4);
        String type = ref.equals(floor) ? "stone" : landmarkTypes.getOrDefault(ref, "air");
        return new BlockSnapshot(ref, type.equals("air"), type, TerrainStatus.LOADED, details);
    }

    @Override public EntityGeometryView geometry(EntityRef ref) {
        assertSame(server, Thread.currentThread());
        assertEquals(self.entity(), ref);
        geometryReads++;
        return new EntityGeometryView("standing", 0.6f, 1.8f, 1.6f, bounds);
    }

    @Override public Optional<AnirufItemStackView> droppedItem(EntityRef ref) {
        assertSame(server, Thread.currentThread());
        itemReads++;
        return ref.equals(item) ? Optional.of(stack) : Optional.empty();
    }

    @Override public Optional<EntityEquipmentView> equipment(EntityRef ref) {
        equipmentReads++;
        return Optional.empty();
    }

    @Override public Optional<List<EntityEffectView>> effects(EntityRef ref) {
        throw new AssertionError("Unexpected effects read");
    }
}
