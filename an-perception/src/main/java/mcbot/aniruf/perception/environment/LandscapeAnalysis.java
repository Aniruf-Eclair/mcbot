package mcbot.aniruf.perception.environment;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import mcbot.aniruf.perception.block.domain.BlockView;
import mcbot.aniruf.perception.environment.domain.LandscapeResult;
import mcbot.aniruf.perception.environment.domain.LandscapeResult.Feature;
import mcbot.aniruf.perception.environment.domain.LandscapeResult.Fork;
import mcbot.aniruf.perception.environment.domain.LandscapeResult.Opening;
import mcbot.aniruf.perception.environment.domain.LandscapeResult.Surface;
import mcbot.aniruf.perception.environment.domain.LandscapeSnapshot;
import mcbot.aniruf.perception.environment.domain.LandscapeSnapshot.Ray;
import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.interact.domain.InteractBlockFace;

/** Pure reductions over the observer's first hits. No secondary ray from behind an obstruction. */
final class LandscapeAnalysis {
    private static final Set<String> TAGS = Set.of("minecraft:doors", "minecraft:trapdoors",
            "minecraft:stairs", "minecraft:rails", "minecraft:fence_gates", "minecraft:buttons",
            "minecraft:pressure_plates", "minecraft:beds");
    private static final Set<String> FIXTURES = Set.of("minecraft:ladder", "minecraft:rail",
            "minecraft:lever", "minecraft:chest", "minecraft:trapped_chest", "minecraft:spawner",
            "minecraft:repeater", "minecraft:comparator", "minecraft:redstone_wire",
            "minecraft:stone_bricks", "minecraft:chiseled_stone_bricks", "minecraft:bookshelf");

    private LandscapeAnalysis() {}

    @InfoMethod({MethodTag.STRUCTURE, MethodTag.ASSESSMENT})
    static boolean constructed(@InfoParam(ParamTag.EVIDENCE) BlockView block) {
        String key = block.getTypeKey();
        if (FIXTURES.contains(key) || key.endsWith("_door") || key.endsWith("_stairs")
                || key.endsWith("_trapdoor") || key.endsWith("_fence_gate")) return true;
        if (block.getDetails() != null) {
            for (String tag : block.getDetails().getTags()) if (TAGS.contains(tag)) return true;
        }
        return false;
    }

    @InfoMethod({MethodTag.STRUCTURE, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    static LandscapeResult describe(@InfoParam(ParamTag.EVIDENCE) LandscapeSnapshot snapshot) {
        var features = new LinkedHashMap<Coords, Feature>();
        var columns = new HashMap<Coords, Ray>();
        var floors = new HashMap<Integer, Ray>();
        var ceilings = new HashMap<Integer, Ray>();
        var horizontal = new TreeMap<Integer, Ray>();
        for (var ray : snapshot.getRays()) {
            int angle = ray.getAzimuth();
            if (ray.getElevation() == 0) horizontal.put(angle, ray);
            var block = ray.getBlock();
            if (block == null) continue;
            var cell = block.getRef().block();
            if (constructed(block)) {
                var props = block.getDetails() == null ? Map.<String, String>of() : block.getDetails().getProperties();
                features.putIfAbsent(cell, new Feature(cell, block.getTypeKey(), props.get("facing"),
                        props.get("open"), ray.getPiece()));
            }
            if (ray.getPoint() == null) continue;
            if (ray.getElevation() < 0 && ray.getFace() == InteractBlockFace.UP) {
                columns.putIfAbsent(new Coords(cell.x(), 0, cell.z()), ray);
                floors.putIfAbsent(angle, ray);
            } else if (ray.getElevation() > 0 && ray.getFace() == InteractBlockFace.DOWN) {
                ceilings.putIfAbsent(angle, ray);
            }
        }
        var openings = new TreeMap<Integer, Opening>();
        for (var entry : horizontal.entrySet()) {
            int angle = entry.getKey();
            var floor = floors.get(angle);
            var roof = ceilings.get(angle);
            double depth = entry.getValue().getDistance();
            if (depth < 3 || floor == null) continue;
            openings.put(angle, new Opening(angle, depth, floor.getBlock().getRef().block(),
                    roof == null ? null : roof.getBlock().getRef().block()));
        }
        var forks = new ArrayList<Fork>();
        for (var ray : horizontal.values()) {
            if (ray.getBlock() == null) continue;
            var left = openings.get(ray.getAzimuth() - LandscapeQuery.STEP);
            var right = openings.get(ray.getAzimuth() + LandscapeQuery.STEP);
            if (left == null || right == null || left.getCeiling() == null || right.getCeiling() == null) continue;
            if (Math.min(left.getClearSight(), right.getClearSight()) >= ray.getDistance() + 2) {
                forks.add(new Fork(left.getAngle(), right.getAngle(), ray.getBlock().getRef().block()));
            }
        }
        return new LandscapeResult(snapshot.getSampleTick(), snapshot.getEndTick(), snapshot.getClimate(),
                true, snapshot.getUnknownRays(), snapshot.isTruncated(), surface(columns, snapshot.getFeetY()),
                List.copyOf(openings.values()), List.copyOf(forks), List.copyOf(features.values()));
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    private static Surface surface(@InfoParam(ParamTag.EVIDENCE) Map<Coords, Ray> columns,
            @InfoParam(ParamTag.POSITION) double feetY) {
        if (columns.isEmpty()) return null;
        double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
        Coords low = null;
        for (var ray : columns.values()) {
            double y = ray.getPoint().y();
            if (y < min) {
                min = y;
                low = ray.getBlock().getRef().block();
            }
            max = Math.max(y, max);
        }
        return new Surface(columns.size(), min, max, max - min, columns.size() > 1 ? max - min <= .5 : null,
                min <= feetY - 1 ? low : null);
    }
}
