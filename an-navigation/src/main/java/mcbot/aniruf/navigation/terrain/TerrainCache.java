package mcbot.aniruf.navigation.terrain;

import static mcbot.aniruf.navigation.constant.NavigationLimits.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.exception.QueryBudgetException;
import mcbot.aniruf.navigation.terrain.domain.ColumnObservation;
import mcbot.aniruf.navigation.terrain.domain.TerrainColumn;
import mcbot.aniruf.query.QueryFrame;
import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.world.collision.WorldCollisionRead;
import mcbot.platform.api.world.collision.domain.CollisionShapeParam;
import mcbot.platform.api.world.terrain.WorldTerrainRead;
import mcbot.platform.api.world.terrain.domain.TerrainQueryParam;
import mcbot.platform.api.world.terrain.domain.WorldBounds;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

/** Server thread only. The query frame still owns same-slice sharing, including volatile columns. */
@RequiredArgsConstructor
final class TerrainCache {
    private static final class Allowance {
        int reads;
    }

    private final WorldTerrainRead terrain;
    private final WorldCollisionRead collisions;
    @InfoParam(ParamTag.EVIDENCE)
    private final LinkedHashMap<TerrainQueryParam, ColumnObservation> entries = new LinkedHashMap<>(256, .75f, true);
    @InfoParam(ParamTag.REFERENCE)
    private AnirufRef binding;
    @InfoParam(ParamTag.AREA)
    private WorldBounds world;

    void clear() {
        entries.clear();
        binding = null;
        world = null;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    WorldBounds bind(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
        var bounds = frame.read(WorldBounds.class, terrain,
                () -> terrain.bounds(frame.self().dimensionKey()).orElse(null));
        if (frame.self() != binding || !Objects.equals(world, bounds)) {
            entries.clear();
            binding = frame.self();
            world = bounds;
        }
        return world;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    ColumnObservation observe(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.RANGE) TerrainQueryParam range, boolean idle) {
        frame.checkTime();
        var previous = entries.get(range);
        if (previous != null && previous.getRevision().current()) return previous;
        int height = range.getMax().y() - range.getMin().y() + 1;
        return frame.read(ColumnObservation.class, range, 2 * height, () -> {
            var allowance = frame.read(Allowance.class, Allowance.class, Allowance::new);
            if (allowance.reads >= (idle ? IDLE_COLUMNS : COLUMNS_PER_SLICE)) throw new QueryBudgetException();
            allowance.reads++;
            var observation = readColumn(frame, range);
            if (observation.isStable()) {
                entries.put(range, observation);
                if (entries.size() > MAX_CACHED_COLUMNS) entries.remove(entries.keySet().iterator().next());
            }
            return observation;
        });
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    private ColumnObservation readColumn(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.RANGE) TerrainQueryParam range) {
        var revision = terrain.watch(new BlockRef(range.getDimensionKey(), range.getMin())).orElse(null);
        boolean stable = revision != null;
        var solids = new ArrayList<Box3d>();
        var hazards = new ArrayList<Box3d>();
        var unknown = new ArrayList<Box3d>();
        long airMask = 0;
        frame.checkTime();
        for (var cell : terrain.sample(range).getCells()) {
            Coords pos = cell.getPosition();
            if (cell.getStatus() == TerrainStatus.OUT_OF_BOUNDS) continue; // Exact border checked on each sweep.
            if (cell.getStatus() == TerrainStatus.LOADED) {
                var param = new CollisionShapeParam(new BlockRef(range.getDimensionKey(), pos));
                param.setActor(frame.self().entity());
                frame.checkTime();
                var shape = collisions.shape(param);
                stable &= shape.isStable();
                if (shape.getStatus() == TerrainStatus.LOADED && shape.getBoxes() != null) {
                    solids.addAll(shape.getBoxes());
                    if (hazardous(cell.getTypeKey())) {
                        hazards.add(unitBox(pos));
                    } else if (Boolean.TRUE.equals(cell.getAir()) && shape.getBoxes().isEmpty()) {
                        // The largest permitted vertical sample fits in a single word.
                        airMask |= 1L << (pos.y() - range.getMin().y());
                    }
                    continue;
                }
            }
            unknown.add(unitBox(pos));
        }
        var column = new TerrainColumn(List.copyOf(solids), List.copyOf(hazards), List.copyOf(unknown), airMask);
        return new ColumnObservation(column, revision, stable && unknown.isEmpty());
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    private static Box3d unitBox(@InfoParam(ParamTag.POSITION) Coords p) {
        return new Box3d(p.x(), p.y(), p.z(), p.x() + 1, p.y() + 1, p.z() + 1);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    private static boolean hazardous(@InfoParam(ParamTag.TYPE) String type) {
        return switch (type) {
            case "minecraft:water", "minecraft:lava", "minecraft:fire", "minecraft:soul_fire",
                    "minecraft:powder_snow", "minecraft:cactus", "minecraft:magma_block" -> true;
            default -> false;
        };
    }
}
